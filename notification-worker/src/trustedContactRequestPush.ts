import { sendFcm, type NotificationContent } from './fcm'
import { googleFetch, text, type FirestoreDocument } from './firestore'
import type { Env } from './types'

const LOOKBACK_MS = 15 * 60_000
const LEASE_MS = 30_000
const UID = /^[A-Za-z0-9_-]{1,128}$/
const content: NotificationContent = {
  title: 'New Trusted Contact request',
  body: 'Open DriveAlert to review the connection request.',
  audible: true,
  priority: 'NORMAL',
}

async function recentPendingRequests(env: Env, earliest: number) {
  const response = await googleFetch(env, `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents:runQuery`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ structuredQuery: {
      from: [{ collectionId: 'trustedContactConnections' }],
      select: { fields: ['driverUserId', 'trustedContactUserId', 'requestedByUserId', 'requestedAt', 'status'].map((fieldPath) => ({ fieldPath })) },
      where: { fieldFilter: {
        field: { fieldPath: 'requestedAt' }, op: 'GREATER_THAN_OR_EQUAL',
        value: { timestampValue: new Date(earliest).toISOString() },
      } },
    } }),
  })
  if (!response.ok) throw new Error('Unable to read recent Trusted Contact requests')
  const rows = await response.json<Array<{ document?: FirestoreDocument }>>()
  return rows.flatMap(({ document }) => {
    const fields = document?.fields
    const driver = text(fields?.driverUserId)
    const recipient = text(fields?.trustedContactUserId)
    const id = document?.name.split('/').at(-1)
    const rawTime = fields?.requestedAt?.timestampValue
    const requestedAt = typeof rawTime === 'string' ? Date.parse(rawTime) : Number.NaN
    if (!UID.test(driver) || !UID.test(recipient) || driver === recipient || id !== driver + '__' + recipient ||
        text(fields?.status) !== 'PENDING' || text(fields?.requestedByUserId) !== driver || !(requestedAt >= earliest)) return []
    return [{ id, requestedAt, recipient }]
  })
}

type PendingRequest = Awaited<ReturnType<typeof recentPendingRequests>>[number]

async function deliver(env: Env, request: PendingRequest, installationId: string) {
  const now = Date.now()
  const lease = now + LEASE_MS
  const key = [request.id, request.requestedAt, installationId] as const
  const claimed = await env.DB.prepare(`INSERT INTO trusted_contact_request_deliveries
    (request_id, requested_at, installation_id, lease_until)
    SELECT ?, ?, installation_id, ? FROM installations
    WHERE installation_id = ? AND user_id = ? AND request_push_since <= ?
    ON CONFLICT(request_id, requested_at, installation_id) DO UPDATE SET lease_until=excluded.lease_until
    WHERE finished = 0 AND trusted_contact_request_deliveries.lease_until <= ?
    RETURNING (SELECT fcm_token FROM installations WHERE installation_id = ?) AS token`)
    .bind(request.id, request.requestedAt, lease, installationId, request.recipient, request.requestedAt, now, installationId)
    .first<{ token: string }>()
  if (!claimed) return

  const result = await sendFcm(env, claimed.token, null, request.recipient, content, `request:${request.id}:${request.requestedAt}`)
  if (result === 'RETRY') return
  const finish = env.DB.prepare(`UPDATE trusted_contact_request_deliveries SET finished = 1
    WHERE request_id = ? AND requested_at = ? AND installation_id = ? AND lease_until = ?`).bind(...key, lease)
  if (result === 'SENT') {
    await finish.run()
    return
  }
  await env.DB.batch([
    env.DB.prepare(`DELETE FROM installations WHERE installation_id = ? AND user_id = ? AND fcm_token = ?
      AND EXISTS (SELECT 1 FROM trusted_contact_request_deliveries
        WHERE request_id = ? AND requested_at = ? AND installation_id = ? AND lease_until = ?)`)
      .bind(installationId, request.recipient, claimed.token, ...key, lease),
    env.DB.prepare(`UPDATE trusted_contact_request_deliveries SET finished = CASE WHEN EXISTS
      (SELECT 1 FROM installations WHERE installation_id = ? AND user_id = ? AND request_push_since <= ?)
      THEN 0 ELSE 1 END WHERE request_id = ? AND requested_at = ? AND installation_id = ? AND lease_until = ?`)
      .bind(installationId, request.recipient, request.requestedAt, ...key, lease),
  ])
}

export async function pushTrustedContactRequests(env: Env) {
  const earliest = Date.now() - LOOKBACK_MS
  await env.DB.prepare('DELETE FROM trusted_contact_request_deliveries WHERE requested_at < ?').bind(earliest - LEASE_MS).run()
  const enabled = await env.DB.prepare('SELECT 1 FROM installations WHERE request_push_since IS NOT NULL LIMIT 1').first()
  if (!enabled) return
  const requests = await recentPendingRequests(env, earliest)
  for (const request of requests) {
    const { results } = await env.DB.prepare('SELECT installation_id FROM installations WHERE user_id = ? AND request_push_since <= ?')
      .bind(request.recipient, request.requestedAt).all<{ installation_id: string }>()
    const outcomes = await Promise.allSettled(results.map(({ installation_id }) => deliver(env, request, installation_id)))
    if (outcomes.some(({ status }) => status === 'rejected')) console.error('Trusted Contact request push failed and will retry')
  }
}
