import { DEVICE_CHECKOUTS_PATH, MAYA_WEBHOOK_PATH, deviceCheckoutRequest, reconcileSandboxPayments } from './deviceCheckouts'
import { DEVICE_RETIREMENT_PATH, deviceRetirementRequest } from './deviceRetirement'
import { verifyFirebaseToken } from './auth'
import { approvedConnections, readStageRecord } from './firestore'
import { contentFor, sendFcm } from './fcm'
import { trustedContactEmailRequest } from './emailLookup'
import { CONNECTION_DETAILS_PATH, DEVICE_DRIVER_DETAILS_PATH, DRIVEALERT_WEB_ORIGINS, connectionDetailsRequest } from './connectionDetails'
import { ADMIN_DEVICES_PATH, adminDevicesRequest } from './adminDevices'
import { pushTrustedContactRequests } from './trustedContactRequestPush'
import type { DispatchRequest, Env, StageRecord } from './types'

const ID_PATTERN = /^[A-Za-z0-9:_-]{1,160}$/
const MAX_CHUNKS = 25
const MAX_RECORDS_PER_CHUNK = 20
const COMPLETED_RETENTION_MS = 30 * 24 * 60 * 60 * 1000
const DELIVERY_LEASE_MS = 30_000

function json(status: number, value: Record<string, unknown>): Response {
  return Response.json(value, { status, headers: { 'cache-control': 'no-store' } })
}

function errorCode(error: unknown): string {
  return error instanceof Error ? error.message : 'INTERNAL_ERROR'
}

async function parseBody<T>(request: Request): Promise<T> {
  if (!request.headers.get('content-type')?.toLowerCase().includes('application/json')) throw new Error('CONTENT_TYPE_REQUIRED')
  return request.json<T>()
}

function validateDispatch(value: DispatchRequest): void {
  if (!ID_PATTERN.test(value.dispatchGroupId) || !ID_PATTERN.test(value.batchId) ||
      !Number.isInteger(value.chunkIndex) || !Number.isInteger(value.chunkCount) ||
      value.chunkCount < 1 || value.chunkCount > MAX_CHUNKS || value.chunkIndex < 0 || value.chunkIndex >= value.chunkCount ||
      !Array.isArray(value.recordIds) || value.recordIds.length < 1 || value.recordIds.length > MAX_RECORDS_PER_CHUNK ||
      value.recordIds.some((id) => !ID_PATTERN.test(id)) || new Set(value.recordIds).size !== value.recordIds.length) {
    throw new Error('INVALID_REQUEST')
  }
}

async function registerDevice(request: Request, env: Env, uid: string): Promise<Response> {
  const body = await parseBody<{ installationId?: unknown; fcmToken?: unknown; supportsRequestPush?: unknown } | null>(request)
  if (typeof body?.installationId !== 'string' || !ID_PATTERN.test(body.installationId) ||
      typeof body.fcmToken !== 'string' || !body.fcmToken || body.fcmToken.length > 4096) {
    return json(400, { status: 'INVALID_REQUEST' })
  }
  const now = Date.now()
  const requestPushSince = body.installationId.startsWith('web:') && body.supportsRequestPush === true ? now : null
  await env.DB.batch([
    env.DB.prepare('DELETE FROM installations WHERE fcm_token = ? AND installation_id <> ?').bind(body.fcmToken, body.installationId),
    env.DB.prepare(`INSERT INTO installations(installation_id,user_id,fcm_token,updated_at,request_push_since) VALUES(?,?,?,?,?)
      ON CONFLICT(installation_id) DO UPDATE SET user_id=excluded.user_id,fcm_token=excluded.fcm_token,
        updated_at=excluded.updated_at,request_push_since=CASE
          WHEN installations.user_id=excluded.user_id AND excluded.request_push_since IS NOT NULL
          THEN COALESCE(installations.request_push_since,excluded.request_push_since) ELSE excluded.request_push_since END`)
      .bind(body.installationId, uid, body.fcmToken, now, requestPushSince),
    env.DB.prepare(`DELETE FROM installations WHERE user_id = ? AND installation_id NOT IN
      (SELECT installation_id FROM installations WHERE user_id = ? ORDER BY updated_at DESC LIMIT 5)`).bind(uid, uid),
  ])
  return json(200, { status: 'REGISTERED' })
}

async function deleteDevice(request: Request, env: Env, uid: string): Promise<Response> {
  const installationId = decodeURIComponent(new URL(request.url).pathname.split('/').pop() ?? '')
  if (!ID_PATTERN.test(installationId)) return json(400, { status: 'INVALID_REQUEST' })
  await env.DB.prepare('DELETE FROM installations WHERE installation_id = ? AND user_id = ?').bind(installationId, uid).run()
  return json(200, { status: 'DELETED' })
}

async function existingChunk(env: Env, uid: string, body: DispatchRequest): Promise<true | Response | null> {
  const stored = await env.DB.prepare(`SELECT g.driver_uid,g.chunk_count,c.batch_id,c.record_ids_json FROM dispatch_groups g
      LEFT JOIN dispatch_chunks c ON c.group_id=g.group_id AND c.chunk_index=? WHERE g.group_id=?`)
    .bind(body.chunkIndex, body.dispatchGroupId)
    .first<{ driver_uid: string; chunk_count: number; batch_id: string | null; record_ids_json: string | null }>()
  if (!stored) return null
  if (stored.driver_uid !== uid || stored.chunk_count !== body.chunkCount) return json(409, { status: 'GROUP_CONFLICT' })
  if (stored.batch_id === null) return null
  if (stored.batch_id !== body.batchId || stored.record_ids_json !== JSON.stringify(body.recordIds)) {
    return json(409, { status: 'CHUNK_CONFLICT' })
  }
  return true
}

async function storeChunk(env: Env, uid: string, body: DispatchRequest): Promise<Response | null> {
  const existing = await existingChunk(env, uid, body)
  if (existing) return existing === true ? null : existing
  const recordJson = JSON.stringify(body.recordIds)
  const validated = await Promise.all(body.recordIds.map((recordId) => readStageRecord(env, uid, recordId)))
  const duplicatePlaceholders = body.recordIds.map(() => '?').join(',')
  const findDuplicate = () => env.DB.prepare(`SELECT record_id FROM dispatch_records WHERE group_id = ? AND record_id IN (${duplicatePlaceholders}) LIMIT 1`)
    .bind(body.dispatchGroupId, ...body.recordIds).first()
  if (await findDuplicate()) {
    const replay = await existingChunk(env, uid, body)
    return replay === true ? null : replay ?? json(409, { status: 'DUPLICATE_RECORD' })
  }
  const statements = [
    env.DB.prepare(`INSERT OR IGNORE INTO dispatch_groups(group_id,driver_uid,chunk_count,status,created_at)
      VALUES(?,?,?,'RECEIVING',?)`).bind(body.dispatchGroupId, uid, body.chunkCount, Date.now()),
    // Abort the batch if a concurrent request created this group for a different driver or chunk count.
    env.DB.prepare(`INSERT INTO dispatch_chunks(group_id,chunk_index,batch_id,record_ids_json)
      VALUES((SELECT group_id FROM dispatch_groups WHERE group_id=? AND driver_uid=? AND chunk_count=?),?,?,?)`)
      .bind(body.dispatchGroupId, uid, body.chunkCount, body.chunkIndex, body.batchId, recordJson),
    ...validated.map((record) => env.DB.prepare(`INSERT INTO dispatch_records
      (group_id,record_id,record_type,period_started_at,uploaded_at) VALUES(?,?,?,?,?)`)
      .bind(body.dispatchGroupId, record.id, record.type, record.periodStartedAtMs, record.uploadedAtMs)),
  ]
  try {
    await env.DB.batch(statements)
  } catch (error) {
    const replay = await existingChunk(env, uid, body)
    if (replay) return replay === true ? null : replay
    if (await findDuplicate()) return json(409, { status: 'DUPLICATE_RECORD' })
    throw error
  }
  return null
}

type DeliveryTarget = { trusted_uid: string; installation_id: string }

async function sendDelivery(
  env: Env, groupId: string, driverUid: string, delivery: DeliveryTarget, driverName: string, records: StageRecord[],
) {
  const identity = [groupId, delivery.trusted_uid, delivery.installation_id] as const
  const leaseId = crypto.randomUUID()
  const now = Date.now()
  const claimed = await env.DB.prepare(`UPDATE device_deliveries SET lease_id=?,lease_until=?
      WHERE group_id=? AND trusted_uid=? AND installation_id=? AND status='PENDING'
        AND (lease_until IS NULL OR lease_until<=?)
        AND EXISTS (SELECT 1 FROM installations i WHERE i.installation_id=device_deliveries.installation_id AND i.user_id=device_deliveries.trusted_uid)
      RETURNING (SELECT i.fcm_token FROM installations i
        WHERE i.installation_id=device_deliveries.installation_id AND i.user_id=device_deliveries.trusted_uid) AS fcm_token`)
    .bind(leaseId, now + DELIVERY_LEASE_MS, ...identity, now).first<{ fcm_token: string }>()
  if (!claimed) return

  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(JSON.stringify([driverUid, ...identity])))
  const deliveryId = Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, '0')).join('')
  let result: Awaited<ReturnType<typeof sendFcm>>
  try {
    result = await sendFcm(env, claimed.fcm_token, driverUid, delivery.trusted_uid, contentFor(driverName, records), deliveryId)
  } catch {
    // A timeout or dropped connection can happen after FCM accepted the message.
    result = 'RETRY'
  }
  if (result === 'INVALID') {
    await env.DB.batch([
      env.DB.prepare(`DELETE FROM installations WHERE installation_id=? AND user_id=? AND fcm_token=?
        AND EXISTS (SELECT 1 FROM device_deliveries WHERE group_id=? AND trusted_uid=? AND installation_id=? AND lease_id=?)`)
        .bind(delivery.installation_id, delivery.trusted_uid, claimed.fcm_token, ...identity, leaseId),
      env.DB.prepare(`UPDATE device_deliveries SET status=CASE WHEN EXISTS
          (SELECT 1 FROM installations i WHERE i.installation_id=device_deliveries.installation_id AND i.user_id=device_deliveries.trusted_uid)
          THEN 'PENDING' ELSE 'TERMINAL' END,
        attempts=attempts+1,last_error='INVALID_TOKEN',updated_at=?,lease_id=NULL,lease_until=NULL
        WHERE group_id=? AND trusted_uid=? AND installation_id=? AND lease_id=?`)
        .bind(Date.now(), ...identity, leaseId),
    ])
    return
  }
  await env.DB.prepare(`UPDATE device_deliveries SET status=?,attempts=attempts+1,last_error=?,updated_at=?,lease_id=NULL,lease_until=NULL
      WHERE group_id=? AND trusted_uid=? AND installation_id=? AND lease_id=?`)
    .bind(result === 'SENT' ? 'SENT' : 'PENDING', result === 'SENT' ? null : 'FCM_RETRY', Date.now(), ...identity, leaseId).run()
}

async function finalizeGroup(env: Env, uid: string, body: DispatchRequest): Promise<Response> {
  const completedGroup = () => env.DB.prepare('SELECT status FROM dispatch_groups WHERE group_id=? AND completed_at IS NOT NULL')
    .bind(body.dispatchGroupId).first<{ status: string }>()
  const completed = await completedGroup()
  if (completed) return json(200, completed)
  const chunkCount = await env.DB.prepare('SELECT COUNT(*) AS count FROM dispatch_chunks WHERE group_id = ?')
    .bind(body.dispatchGroupId).first<{ count: number }>()
  if ((chunkCount?.count ?? 0) < body.chunkCount) return json(202, { status: 'AWAITING_CHUNKS' })

  const rows = await env.DB.prepare(`SELECT record_id,record_type,period_started_at,uploaded_at
      FROM dispatch_records WHERE group_id = ? ORDER BY period_started_at ASC`)
    .bind(body.dispatchGroupId).all<{ record_id: string; record_type: StageRecord['type']; period_started_at: number; uploaded_at: number }>()
  const records: StageRecord[] = rows.results.map((row) => ({
    id: row.record_id,
    driverUid: uid,
    type: row.record_type,
    periodStartedAtMs: row.period_started_at,
    uploadedAtMs: row.uploaded_at,
  }))
  if (records.length === 0) return json(400, { status: 'EMPTY_GROUP' })

  const connections = await approvedConnections(env, uid)
  const eligible = new Map<string, { driverName: string; records: StageRecord[] }>()
  for (const connection of connections) {
    const candidateRecords = records.filter((record) => connection.approvedAtMs <= record.periodStartedAtMs)
    if (candidateRecords.length === 0) continue
    eligible.set(connection.trustedUid, { driverName: connection.driverName, records: candidateRecords })
    await env.DB.prepare(`INSERT OR IGNORE INTO device_deliveries (group_id,trusted_uid,installation_id,updated_at)
      SELECT g.group_id,i.user_id,i.installation_id,? FROM installations i JOIN dispatch_groups g ON g.group_id=?
      WHERE i.user_id=? AND g.completed_at IS NULL`)
      .bind(Date.now(), body.dispatchGroupId, connection.trustedUid).run()
  }

  // A pending delivery whose installation was deleted (sign-out, token reuse, pruning, INVALID token)
  // or re-registered to another account can never be sent. Close it so the group can finish.
  const now = Date.now()
  await env.DB.prepare(`UPDATE device_deliveries SET status='TERMINAL',last_error='INSTALLATION_REMOVED',updated_at=?,lease_id=NULL,lease_until=NULL
      WHERE group_id=? AND status='PENDING' AND (lease_until IS NULL OR lease_until<=?) AND NOT EXISTS
      (SELECT 1 FROM installations i WHERE i.installation_id=device_deliveries.installation_id AND i.user_id=device_deliveries.trusted_uid)`)
    .bind(now, body.dispatchGroupId, now).run()

  const deliveries = await env.DB.prepare(`SELECT trusted_uid,installation_id FROM device_deliveries
      WHERE group_id=? AND status='PENDING' AND (lease_until IS NULL OR lease_until<=?) LIMIT 20`)
    .bind(body.dispatchGroupId, now).all<DeliveryTarget>()
  for (const delivery of deliveries.results) {
    const current = eligible.get(delivery.trusted_uid)
    if (!current) {
      const checkedAt = Date.now()
      await env.DB.prepare(`UPDATE device_deliveries SET status='TERMINAL',last_error='NO_ELIGIBLE_RECORDS',updated_at=?,lease_id=NULL,lease_until=NULL
        WHERE group_id=? AND trusted_uid=? AND installation_id=? AND status='PENDING' AND (lease_until IS NULL OR lease_until<=?)`)
        .bind(checkedAt, body.dispatchGroupId, delivery.trusted_uid, delivery.installation_id, checkedAt).run()
      continue
    }
    await sendDelivery(env, body.dispatchGroupId, uid, delivery, current.driverName, current.records)
  }

  const finished = await env.DB.prepare(`UPDATE dispatch_groups SET completed_at=?,status=CASE WHEN EXISTS
      (SELECT 1 FROM device_deliveries d WHERE d.group_id=dispatch_groups.group_id) THEN 'DELIVERED' ELSE 'NO_RECIPIENTS' END
      WHERE group_id=? AND completed_at IS NULL AND NOT EXISTS
        (SELECT 1 FROM device_deliveries d WHERE d.group_id=dispatch_groups.group_id AND d.status='PENDING')
      RETURNING status`).bind(Date.now(), body.dispatchGroupId).first<{ status: string }>()
  const outcome = finished ?? await completedGroup()
  return outcome ? json(200, outcome) : json(202, { status: 'DELIVERY_RETRY' })
}

async function dispatchStage3(request: Request, env: Env, uid: string): Promise<Response> {
  const body = await parseBody<DispatchRequest>(request)
  validateDispatch(body)
  const conflict = await storeChunk(env, uid, body)
  if (conflict) return conflict
  return finalizeGroup(env, uid, body)
}

async function route(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url)
  const user = await verifyFirebaseToken(request.headers.get('authorization'), env)
  if (request.method === 'PUT' && url.pathname === '/v1/devices') return registerDevice(request, env, user.uid)
  if (request.method === 'DELETE' && url.pathname.startsWith('/v1/devices/')) return deleteDevice(request, env, user.uid)
  if (request.method === 'POST' && url.pathname === '/v1/stage3-notifications') return dispatchStage3(request, env, user.uid)
  if (request.method === 'POST' && url.pathname === '/v1/trusted-contact-email-lookup') return trustedContactEmailRequest(request, env, user, 'lookup')
  if (request.method === 'POST' && url.pathname === '/v1/trusted-contact-email-invites') return trustedContactEmailRequest(request, env, user, 'invite')
  if (request.method === 'POST' && url.pathname === '/v1/device-driver-email-lookup') return trustedContactEmailRequest(request, env, user, 'device-lookup')
  if (request.method === 'POST' && url.pathname === '/v1/device-driver-email-target') return trustedContactEmailRequest(request, env, user, 'device-resolve')
  return json(404, { status: 'NOT_FOUND' })
}

async function handleRequest(request: Request, env: Env): Promise<Response> {
  try {
    await env.DB.prepare("DELETE FROM dispatch_groups WHERE completed_at IS NOT NULL AND completed_at < ?")
      .bind(Date.now() - COMPLETED_RETENTION_MS).run()
    return await route(request, env)
  } catch (error) {
    if (error instanceof SyntaxError) return json(400, { status: 'INVALID_REQUEST' })
    const code = errorCode(error)
    if (code.startsWith('AUTH_')) return json(401, { status: code })
    if (['INVALID_REQUEST', 'CONTENT_TYPE_REQUIRED', 'RECORD_INVALID', 'RECORD_NOT_FOUND'].includes(code)) {
      return json(400, { status: code })
    }
    return json(503, { status: code })
  }
}

export default {
  async scheduled(_event, env, context) {
    context.waitUntil(reconcileSandboxPayments(env))
    context.waitUntil(pushTrustedContactRequests(env))
  },
  async fetch(request: Request, env: Env): Promise<Response> {
    const path = new URL(request.url).pathname
    if (path === DEVICE_CHECKOUTS_PATH || path === MAYA_WEBHOOK_PATH) return deviceCheckoutRequest(request, env)
    if (path === DEVICE_RETIREMENT_PATH) return deviceRetirementRequest(request, env)
    if (path === ADMIN_DEVICES_PATH || path.startsWith(ADMIN_DEVICES_PATH + '/')) return adminDevicesRequest(request, env)
    if (path === CONNECTION_DETAILS_PATH || path === DEVICE_DRIVER_DETAILS_PATH) {
      return connectionDetailsRequest(request, env)
    }
    const origin = request.headers.get('origin')
    if (!origin || (path !== '/v1/devices' && !path.startsWith('/v1/devices/'))) return handleRequest(request, env)
    if (!DRIVEALERT_WEB_ORIGINS.has(origin)) return json(403, { status: 'ORIGIN_NOT_ALLOWED' })

    const headers = {
      'access-control-allow-origin': origin,
      'access-control-allow-methods': path === '/v1/devices' ? 'PUT' : 'DELETE',
      'access-control-allow-headers': 'Authorization, Content-Type',
      vary: 'Origin',
    }
    if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers })
    const response = await handleRequest(request, env)
    for (const [name, value] of Object.entries(headers)) response.headers.set(name, value)
    return response
  },
} satisfies ExportedHandler<Env>
