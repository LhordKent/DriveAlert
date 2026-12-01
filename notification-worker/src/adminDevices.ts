import { verifyFirebaseToken } from './auth'
import { DRIVEALERT_WEB_ORIGINS } from './connectionDetails'
import { googleFetch, text, type FirestoreDocument } from './firestore'
import type { Env } from './types'

export const ADMIN_DEVICES_PATH = '/v1/admin/devices'
const DEVICE_ID = /^[A-F0-9]{12}$/
const USER_ID = /^[A-Za-z0-9_-]{1,128}$/
const ownershipFields = ['deviceId', 'ownerUserId', 'displayName']

function ownership(document: FirestoreDocument) {
  const id = document.name.split('/').at(-1) ?? ''
  const ownerUid = text(document.fields?.ownerUserId)
  if (!DEVICE_ID.test(id) || text(document.fields?.deviceId) !== id || !USER_ID.test(ownerUid)) return null
  return { id, ownerUid, name: text(document.fields?.displayName).trim() || 'DriveAlert device' }
}

type Ownership = NonNullable<ReturnType<typeof ownership>>
type Read = (url: string, init?: RequestInit) => Promise<Response>

async function profiles(root: string, read: Read, uids: string[]) {
  const names = new Map<string, string>()
  const ids = [...new Set(uids)]
  for (let offset = 0; offset < ids.length; offset += 50) {
    const response = await read(root + ':batchGet', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({
        documents: ids.slice(offset, offset + 50).map((uid) => root.replace('https://firestore.googleapis.com/v1/', '') + '/users/' + uid),
        mask: { fieldPaths: ['firstName', 'middleName', 'lastName', 'suffix'] },
      }),
    })
    if (!response.ok) throw new Error('FIRESTORE_READ_FAILED')
    const rows = await response.json<Array<{ found?: FirestoreDocument }>>()
    for (const { found } of rows) {
      if (!found) continue
      const name = ['firstName', 'middleName', 'lastName', 'suffix']
        .map((field) => text(found.fields?.[field]).trim()).filter(Boolean).join(' ')
      if (name) names.set(found.name.split('/').at(-1) ?? '', name)
    }
  }
  return names
}

function deviceSummary(device: Ownership, names: Map<string, string>, ownerLabel?: string) {
  return { id: device.id, name: device.name, mainDriver: names.get(device.ownerUid) || ownerLabel || 'Name unavailable' }
}

async function listDevices(root: string, read: Read, pageToken: string | null) {
  const url = new URL(root + '/deviceOwnership')
  url.searchParams.set('pageSize', '30')
  for (const field of ownershipFields) url.searchParams.append('mask.fieldPaths', field)
  if (pageToken) url.searchParams.set('pageToken', pageToken)
  const response = await read(url.toString())
  if (!response.ok) throw new Error(response.status === 400 && pageToken ? 'INVALID_PAGE' : 'FIRESTORE_READ_FAILED')
  const result = await response.json<{ documents?: FirestoreDocument[]; nextPageToken?: string }>()
  const devices = (result.documents ?? []).flatMap((document) => {
    const device = ownership(document)
    return device ? [device] : []
  })
  const names = await profiles(root, read, devices.map(({ ownerUid }) => ownerUid))
  return { devices: devices.map((device) => deviceSummary(device, names)), nextPageToken: result.nextPageToken ?? null }
}

async function deviceDetails(root: string, read: Read, id: string) {
  const url = new URL(root + '/deviceOwnership/' + id)
  for (const field of ownershipFields) url.searchParams.append('mask.fieldPaths', field)
  const response = await read(url.toString())
  if (response.status === 404) return null
  if (!response.ok) throw new Error('FIRESTORE_READ_FAILED')
  const device = ownership(await response.json<FirestoreDocument>())
  if (!device || device.id !== id) return null

  const result = await read(root + ':runQuery', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ structuredQuery: {
      from: [{ collectionId: 'deviceDriverAccess' }],
      where: { fieldFilter: { field: { fieldPath: 'deviceId' }, op: 'EQUAL', value: { stringValue: id } } },
      select: { fields: ['deviceId', 'ownerUserId', 'driverUserId', 'ownerDisplayName', 'driverDisplayName', 'status']
        .map((fieldPath) => ({ fieldPath })) },
    } }),
  })
  if (!result.ok) throw new Error('FIRESTORE_READ_FAILED')
  const rows = await result.json<Array<{ document?: FirestoreDocument }>>()
  const members = rows.flatMap(({ document }) => {
    const fields = document?.fields
    const uid = text(fields?.driverUserId)
    const status = text(fields?.status)
    if (!USER_ID.test(uid) || uid === device.ownerUid || text(fields?.deviceId) !== id ||
        text(fields?.ownerUserId) !== device.ownerUid || document?.name.split('/').at(-1) !== id + '__' + uid ||
        (status !== 'ACTIVE' && status !== 'PENDING')) return []
    return [{ uid, status, name: text(fields?.driverDisplayName).trim(), ownerLabel: text(fields?.ownerDisplayName).trim() }]
  })
  const names = await profiles(root, read, [device.ownerUid, ...members.map(({ uid }) => uid)])
  const drivers = members.map(({ uid, status, name }) => ({
    name: names.get(uid) || name || 'Name unavailable',
    status,
  })).sort((a, b) => a.name.localeCompare(b.name))
  return { device: deviceSummary(device, names, members.find((member) => member.ownerLabel)?.ownerLabel), drivers }
}

const paymentCursor = /^(\d{1,15})\.([a-f0-9-]{36})$/
const paymentPageSize = 20

async function sandboxPayments(root: string, read: Read, id: string, token: string | null) {
  const parent = root + '/deviceOwnership/' + id
  const cursor = token ? paymentCursor.exec(token) : null
  if (token && !cursor) throw new Error('INVALID_PAGE')
  const response = await read(parent + ':runQuery', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ structuredQuery: {
      from: [{ collectionId: 'sandboxPayments' }],
      orderBy: ['confirmedAtMs', '__name__'].map((fieldPath) => ({ field: { fieldPath }, direction: 'DESCENDING' })),
      select: { fields: ['reference', 'driverName', 'amountCentavos', 'currency', 'confirmedAtMs', 'needsAttention']
        .map((fieldPath) => ({ fieldPath })) },
      ...(cursor ? { startAt: { before: false, values: [
        { integerValue: cursor[1] },
        { referenceValue: parent.replace('https://firestore.googleapis.com/v1/', '') + '/sandboxPayments/' + cursor[2] },
      ] } } : {}),
      limit: paymentPageSize + 1,
    } }),
  })
  if (!response.ok) throw new Error('FIRESTORE_READ_FAILED')
  const rows = await response.json<Array<{ document?: FirestoreDocument }>>()
  const payments = rows.flatMap(({ document }) => {
    const fields = document?.fields
    const reference = text(fields?.reference)
    const driverName = text(fields?.driverName)
    const confirmedAtMs = Number(fields?.confirmedAtMs?.integerValue)
    const amountCentavos = Number(fields?.amountCentavos?.integerValue)
    if (!reference || document?.name.split('/').at(-1) !== reference || !driverName || !Number.isFinite(confirmedAtMs) ||
      amountCentavos !== 50_000 || text(fields?.currency) !== 'PHP' ||
      typeof fields?.needsAttention?.booleanValue !== 'boolean') return []
    return [{ reference, driverName, confirmedAtMs, amountCentavos, currency: 'PHP', needsAttention: fields.needsAttention.booleanValue }]
  })
  const lastShown = payments[paymentPageSize - 1]
  return {
    payments: payments.slice(0, paymentPageSize),
    nextPageToken: lastShown && payments.length > paymentPageSize ? lastShown.confirmedAtMs + '.' + lastShown.reference : null,
  }
}

export async function adminDevicesRequest(
  request: Request,
  env: Env,
  verify = verifyFirebaseToken,
  read: Read = (url, init) => googleFetch(env, url, init),
) {
  const origin = request.headers.get('origin')
  const headers = new Headers({ 'cache-control': 'no-store', vary: 'Origin' })
  const json = (status: number, body: object) => Response.json(body, { status, headers })
  if (origin && !DRIVEALERT_WEB_ORIGINS.has(origin)) return json(403, { status: 'ORIGIN_NOT_ALLOWED' })
  if (origin) headers.set('access-control-allow-origin', origin)
  if (request.method === 'OPTIONS') {
    headers.set('access-control-allow-methods', 'GET')
    headers.set('access-control-allow-headers', 'Authorization')
    return new Response(null, { status: 204, headers })
  }
  if (request.method !== 'GET') return json(405, { status: 'METHOD_NOT_ALLOWED' })

  try {
    const user = await verify(request.headers.get('authorization'), env)
    if (user.isAdmin !== true) return json(403, { status: 'ADMIN_REQUIRED' })
  } catch {
    return json(401, { status: 'AUTH_REQUIRED' })
  }

  const url = new URL(request.url)
  const parts = url.pathname === ADMIN_DEVICES_PATH ? [] : url.pathname.slice(ADMIN_DEVICES_PATH.length + 1).split('/')
  const id = parts[0] ?? null
  const paymentHistory = parts[1] === 'sandbox-payments'
  if (parts.length > 2 || (parts.length === 2 && !paymentHistory)) return json(400, { status: 'INVALID_REQUEST' })
  const pageToken = url.searchParams.get('pageToken')
  if ((id !== null && !DEVICE_ID.test(id)) || (pageToken && pageToken.length > 2048)) {
    return json(400, { status: 'INVALID_REQUEST' })
  }
  const root = `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents`
  try {
    if (id === null) return json(200, await listDevices(root, read, pageToken))
    if (paymentHistory) {
      const owner = await read(root + '/deviceOwnership/' + id + '?mask.fieldPaths=deviceId')
      if (owner.status === 404) return json(404, { status: 'DEVICE_NOT_FOUND' })
      if (!owner.ok) throw new Error('FIRESTORE_READ_FAILED')
      return json(200, await sandboxPayments(root, read, id, pageToken))
    }
    const result = await deviceDetails(root, read, id)
    return result ? json(200, result) : json(404, { status: 'DEVICE_NOT_FOUND' })
  } catch (error) {
    if (error instanceof Error && error.message === 'INVALID_PAGE') return json(400, { status: 'INVALID_REQUEST' })
    return json(503, { status: 'DEVICE_DIRECTORY_UNAVAILABLE' })
  }
}
