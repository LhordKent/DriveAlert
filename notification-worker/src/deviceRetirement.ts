import { verifyFirebaseToken } from './auth'
import { firestoreCheckoutStore, type CheckoutDocument, type CheckoutStore, type CheckoutWrite } from './checkoutStore'
import { accountActive, CheckoutError, delegateCheckoutCredential, devicePattern, driverPattern, hardwareKeyPath, hex } from './deviceCheckoutService'
import { verifyCheckoutAccounts } from './emailLookup'
import type { Env } from './types'

export const DEVICE_RETIREMENT_PATH = '/v1/device-retirement'
const operationPattern = /^[A-F0-9]{32}$/
const proofPattern = /^[A-F0-9]{64}$/
const memberships = 'deviceDriverAccess'
const ownerPath = (device: string) => 'deviceOwnership/' + device
const markerPath = (device: string) => 'devices/' + device
const operationPath = (device: string) => 'deviceRetirements/' + device
const formerPrimaryPath = (device: string, uid: string) => operationPath(device) + '/formerDrivers/' + uid
const credentialPath = (device: string, uid: string) => 'deviceCredentials/' + device + '__' + uid
const profilePath = (uid: string) => 'users/' + uid
const matchingMemberships = (device: string) => ({ collection: memberships, filter: ['deviceId', 'EQUAL', device] as [string, 'EQUAL', string] })
const encoder = new TextEncoder()

function randomHex(size: number) {
  return hex(crypto.getRandomValues(new Uint8Array(size)).buffer)
}

async function sign(secret: string, message: string): Promise<string> {
  if (!proofPattern.test(secret)) throw new Error('INVALID_DEVICE_KEY')
  const bytes = Uint8Array.from(secret.match(/../g)!, (byte) => parseInt(byte, 16))
  const key = await crypto.subtle.importKey('raw', bytes, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  return hex(await crypto.subtle.sign('HMAC', key, encoder.encode(message)))
}

function matchesProof(expected: string, supplied: string): boolean {
  if (!proofPattern.test(expected) || !proofPattern.test(supplied)) return false
  let difference = 0
  for (let index = 0; index < 64; index++) difference |= expected.charCodeAt(index) ^ supplied.charCodeAt(index)
  return difference === 0
}

function visibleMemberships(docs: Map<string, CheckoutDocument>, device: string, owner: string) {
  const membershipsForOwner = [...docs.values()].filter(({ path, data }) =>
    path.startsWith(memberships + '/') && data.deviceId === device && data.ownerUserId === owner &&
    ['ACTIVE', 'PENDING', 'REMOVING'].includes(String(data.status)),
  )
  if (membershipsForOwner.some(({ data }) => data.status === 'REMOVING')) {
    throw new CheckoutError(409, 'REMOVAL_PENDING')
  }
  return membershipsForOwner
}

function put(docs: Map<string, CheckoutDocument>, path: string, data: CheckoutWrite['data'], patch = false): CheckoutWrite {
  return { path, data, previous: docs.get(path), patch }
}

function remove(docs: Map<string, CheckoutDocument>, path: string): CheckoutWrite {
  return { ...put(docs, path, {}), remove: true }
}

async function newOwnerCredential(deviceId: string, uid: string, operation: string, claimKey: string) {
  const accountId = hex(await crypto.subtle.digest('SHA-256', encoder.encode(uid))).slice(0, 32)
  const secret = randomHex(32)
  const certificate = await sign(claimKey, `CLAIM|${deviceId}|${operation}|${accountId}|${secret}`)
  return { deviceId, accountId, secret, certificate, kind: 'OWNER', serial: 0, registrationId: operation,
    ownerUserId: uid, driverUserId: uid, createdAt: 'SERVER_TIMESTAMP' }
}

export class DeviceRetirementService {
  constructor(private store: CheckoutStore, private verifyAccount: (uid: string) => Promise<boolean>) {}

  async retireOnline(uid: string, device: string, successor: string | null, registration: string) {
    const ownership = ownerPath(device)
    const operation = operationPath(device)
    const root = credentialPath(device, uid)
    const anchor = hardwareKeyPath(device)
    const marker = markerPath(device)
    const formerPrimary = formerPrimaryPath(device, uid)
    const recipient = successor ? credentialPath(device, successor) : null
    const eligibleSuccessor = successor !== null && await this.verifyAccount(successor)
    return this.store.transaction([ownership, operation, root, anchor, marker, formerPrimary,
      ...(successor && recipient ? [profilePath(successor), recipient] : [])], async (docs) => {
      const owner = docs.get(ownership)?.data
      const previous = docs.get(operation)?.data
      if (previous?.mode === 'ONLINE' && previous.formerOwner === uid && previous.previousRegistration === registration &&
        previous.successor === successor && (owner?.ownerUserId !== uid || owner.registrationId !== registration)) {
        return { result: { released: previous.status === 'RELEASED' }, writes: [] }
      }
      if (owner?.ownerUserId !== uid) throw new CheckoutError(403, 'PRIMARY_DRIVER_REQUIRED')
      if (owner.retirementId || (owner.registrationId ?? '') !== registration) throw new CheckoutError(409, 'RETIREMENT_CHANGED')
      if (!docs.has(marker)) throw new Error('DEVICE_MARKER_MISSING')
      const rows = visibleMemberships(docs, device, uid)
      const active = rows.filter(({ data }) => data.status === 'ACTIVE')
      if (active.length && !successor) throw new CheckoutError(409, 'SUCCESSOR_REQUIRED')
      const promoted = active.find(({ data }) => data.driverUserId === successor)
      if (successor && (!promoted || !eligibleSuccessor || !accountActive(docs.get(profilePath(successor))))) {
        throw new CheckoutError(409, 'SUCCESSOR_UNAVAILABLE')
      }
      if (active.length + rows.length > 490 || rows.some(({ data }) => Number(data.revision) >= 2147483645)) {
        throw new CheckoutError(409, 'DEVICE_ACCESS_LIMIT')
      }
      const credential = docs.get(root)?.data
      const key = String(owner.onlineManaged === true ? docs.get(anchor)?.data.secret : credential?.secret)
      if (credential?.kind !== 'OWNER' || credential.ownerUserId !== uid || !proofPattern.test(key)) {
        throw new Error('OWNER_CREDENTIAL_UNAVAILABLE')
      }
      const id = randomHex(16)
      const displayName = String(owner.displayName || 'DriveAlert device')
      const writes = [
        remove(docs, root),
        put(docs, operation, { id, mode: 'ONLINE', status: successor ? 'ASSIGNED' : 'RELEASED', formerOwner: uid,
          successor, previousRegistration: registration, displayName }),
        put(docs, formerPrimary, { createdAt: 'SERVER_TIMESTAMP' }),
        put(docs, marker, { released: !successor, onlineRelease: !successor }, true),
      ]
      if (!docs.has(anchor)) writes.push(put(docs, anchor, { secret: key }))
      if (successor && recipient && promoted) {
        writes.push(put(docs, recipient, await this.onlineCredential(key, device, successor, successor, id, 1, true)),
          put(docs, ownership, { ownerUserId: successor, registrationId: id, onlineManaged: true }, true))
      } else {
        writes.push(remove(docs, ownership))
      }
      const memberWrites = await Promise.all(rows.map(async (member) => {
        const driver = String(member.data.driverUserId)
        const revision = Number(member.data.revision)
        if (successor && member.data.status === 'ACTIVE' && driver !== successor) {
          const serial = revision + 1
          return [
            put(docs, member.path, { ownerUserId: successor, ownerDisplayName: String(promoted?.data.driverDisplayName || 'Primary driver'),
              revision: serial + 1 }, true),
            put(docs, credentialPath(device, driver), await this.onlineCredential(key, device, successor, driver, id, serial, false)),
          ]
        }
        return [put(docs, member.path, { status: member.data.status === 'PENDING' ? 'CANCELLED' : 'REMOVED',
          revision: revision + 1, endedAt: 'SERVER_TIMESTAMP' }, true)]
      }))
      return { result: { released: !successor }, writes: [...writes, ...memberWrites.flat()] }
    }, { ...matchingMemberships(device),
      related: (row) => successor && row.data.ownerUserId === uid && row.data.status === 'ACTIVE'
        ? [credentialPath(device, String(row.data.driverUserId))] : [] })
  }

  async claimOnline(uid: string, device: string) {
    const operation = operationPath(device)
    const ownership = ownerPath(device)
    const marker = markerPath(device)
    const root = credentialPath(device, uid)
    const anchor = hardwareKeyPath(device)
    const formerPrimary = formerPrimaryPath(device, uid)
    return this.store.transaction([operation, ownership, marker, root, anchor, profilePath(uid), formerPrimary], async (docs) => {
      const current = docs.get(operation)?.data
      const owner = docs.get(ownership)?.data
      if (current?.mode !== 'ONLINE') throw new CheckoutError(409, 'DEVICE_NOT_AVAILABLE')
      if (owner?.ownerUserId === uid && owner.registrationId === current.id && current.status === 'ASSIGNED') {
        return { result: {}, writes: [] }
      }
      if (owner || current.status !== 'RELEASED' || docs.get(marker)?.data.onlineRelease !== true) {
        throw new CheckoutError(409, 'DEVICE_NOT_AVAILABLE')
      }
      if (docs.has(formerPrimary) || current.formerOwner === uid) throw new CheckoutError(403, 'FORMER_PRIMARY_DRIVER')
      if (!accountActive(docs.get(profilePath(uid)))) throw new CheckoutError(403, 'DRIVER_REQUIRED')
      const id = String(current.id)
      const key = String(docs.get(anchor)?.data.secret)
      return { result: {}, writes: [
        put(docs, root, await this.onlineCredential(key, device, uid, uid, id, 1, true)),
        put(docs, ownership, { deviceId: device, ownerUserId: uid, displayName: String(current.displayName), onlineManaged: true,
          createdAt: 'SERVER_TIMESTAMP', schemaVersion: 1, registrationId: id }),
        put(docs, marker, { released: false, onlineRelease: false }, true),
        put(docs, operation, { status: 'ASSIGNED' }, true),
      ] }
    })
  }

  private async onlineCredential(key: string, device: string, owner: string, driver: string, registration: string, serial: number, primary: boolean) {
    const credential = await delegateCheckoutCredential(key, device, driver + '/' + registration, serial, registration)
    return { ...credential, deviceId: device, ownerUserId: owner, driverUserId: driver,
      kind: primary ? 'OWNER' : 'DRIVER', hardwareOwner: false, scopedAccount: true, registrationId: registration,
      serial, createdAt: 'SERVER_TIMESTAMP' }
  }

  async prepare(uid: string, device: string, successor: string | null) {
    const ownership = ownerPath(device)
    const operation = operationPath(device)
    const root = credentialPath(device, uid)
    const eligibleSuccessor = successor !== null && await this.verifyAccount(successor)
    return this.store.transaction([ownership, operation, root, ...(successor ? [profilePath(successor)] : [])], async (docs) => {
      const owner = docs.get(ownership)?.data
      const existing = docs.get(operation)?.data
      if (owner?.ownerUserId !== uid) throw new CheckoutError(403, 'PRIMARY_DRIVER_REQUIRED')
      if (owner.onlineManaged === true) throw new CheckoutError(409, 'RETIREMENT_CHANGED')
      if (owner.retirementId) {
        if (typeof existing?.id !== 'string' || typeof existing.permit !== 'string' || existing.id !== owner.retirementId ||
          existing.formerOwner !== uid || existing.status !== 'PREPARED') {
          throw new Error('RETIREMENT_RECORD_MISSING')
        }
        if (existing.successor !== successor) throw new CheckoutError(409, 'RETIREMENT_CHANGED')
        // The confirmation can be retried after a lost response or an app restart.
        return { result: { id: existing.id, permit: existing.permit }, writes: [] }
      }
      const rows = visibleMemberships(docs, device, uid)
      const active = rows.filter(({ data }) => data.status === 'ACTIVE')
      if (active.length > 0 && !successor) throw new CheckoutError(409, 'SUCCESSOR_REQUIRED')
      if (successor && (!eligibleSuccessor || !accountActive(docs.get(profilePath(successor))) ||
        !active.some(({ data }) => data.driverUserId === successor))) {
        throw new CheckoutError(409, 'SUCCESSOR_UNAVAILABLE')
      }
      // Firestore allows up to 500 writes. Active grants each need two.
      if (active.length * 2 + rows.length - active.length > 490 ||
        active.some(({ data }) => Number(data.revision) >= 2147483645)) {
        throw new CheckoutError(409, 'DEVICE_ACCESS_LIMIT')
      }
      const credential = docs.get(root)?.data
      if (credential?.kind !== 'OWNER' || credential.ownerUserId !== uid) throw new Error('OWNER_CREDENTIAL_UNAVAILABLE')
      const id = randomHex(16)
      const oldKey = String(credential.secret)
      const [permit, receipt, claimKey] = await Promise.all([
        sign(oldKey, `RETIRE|${device}|${id}`),
        sign(oldKey, `RETIRED|${device}|${id}`),
        sign(oldKey, `RECLAIM|${device}|${id}`),
      ])
      const result = { id, permit }
      return { result, writes: [
        put(docs, operation, { ...result, receipt, claimKey, status: 'PREPARED',
          formerOwner: uid, successor, displayName: String(owner.displayName || 'DriveAlert device') }),
        put(docs, ownership, { retirementId: id, retirementSuccessor: successor }, true),
      ] }
    }, matchingMemberships(device))
  }

  async complete(uid: string, device: string, id: string, receipt: string) {
    const ownership = ownerPath(device)
    const operation = operationPath(device)
    // Discover the paths to read; the transaction verifies the operation again.
    const pending = (await this.store.read([operation])).get(operation)?.data
    if (pending?.id !== id || !matchesProof(String(pending.receipt), receipt)) throw new CheckoutError(409, 'RETIREMENT_CHANGED')
    const former = String(pending.formerOwner)
    const successor = typeof pending.successor === 'string' ? pending.successor : null
    return this.store.transaction([operation, ownership, markerPath(device), credentialPath(device, former), formerPrimaryPath(device, former),
      ...(successor ? [profilePath(successor), credentialPath(device, successor)] : [])], async (docs) => {
      const current = docs.get(operation)?.data
      const owner = docs.get(ownership)?.data
      if (current?.id !== id || !matchesProof(String(current.receipt), receipt)) throw new CheckoutError(409, 'RETIREMENT_CHANGED')
      if (current.status !== 'PREPARED') {
        return { result: { status: current.status, isOwner: owner?.ownerUserId === uid, retired: current.formerOwner === uid }, writes: [] }
      }
      if (owner?.retirementId !== id || owner.ownerUserId !== former) throw new CheckoutError(409, 'RETIREMENT_CHANGED')
      const rows = visibleMemberships(docs, device, former)
      if (!docs.has(markerPath(device))) throw new Error('DEVICE_MARKER_MISSING')
      const assignments: CheckoutWrite[] = []
      const oldCredential = credentialPath(device, former)
      if (docs.has(oldCredential)) assignments.push(remove(docs, oldCredential))
      const displayName = String(current.displayName)
      const promotedMember = rows.find(({ data }) => data.driverUserId === successor)
      const promotedName = String(promotedMember?.data.driverDisplayName || 'Primary driver')
      const key = successor ? await newOwnerCredential(device, successor, id, String(current.claimKey)) : null
      // Memberships are read in this transaction. Load credential preconditions before writing.
      const writes = await Promise.all(rows.map(async (member): Promise<CheckoutWrite[]> => {
        const driver = String(member.data.driverUserId)
        const revision = Number(member.data.revision)
        if (key && member.data.status === 'ACTIVE' && driver !== successor) {
          const serial = revision + 1
          const credential = await delegateCheckoutCredential(key.secret, device, driver, serial, id)
          const path = credentialPath(device, driver)
          return [
            put(docs, member.path, { ownerUserId: successor, ownerDisplayName: promotedName, revision: serial + 1 }, true),
            put(docs, path, { ...credential, deviceId: device, ownerUserId: successor, driverUserId: driver,
              kind: 'DRIVER', serial, registrationId: id, createdAt: 'SERVER_TIMESTAMP' }),
          ]
        }
        return [put(docs, member.path, { status: member.data.status === 'PENDING' ? 'CANCELLED' : 'REMOVED',
          revision: revision + 1, endedAt: 'SERVER_TIMESTAMP' }, true)]
      }))
      if (key && successor) {
        assignments.push(put(docs, credentialPath(device, successor), key),
          put(docs, ownership, { ownerUserId: successor, registrationId: id, retirementId: null, retirementSuccessor: null }, true))
      } else {
        assignments.push(remove(docs, ownership))
      }
      const status = key ? 'ASSIGNED' : 'RELEASED'
      assignments.push(put(docs, formerPrimaryPath(device, former), { createdAt: 'SERVER_TIMESTAMP' }),
        put(docs, operation, { status, permit: null }, true),
        put(docs, markerPath(device), { released: !key }, true))
      return { result: { status, isOwner: successor === uid, retired: former === uid }, writes: [...assignments, ...writes.flat()] }
    }, {
      ...matchingMemberships(device),
      related: (row) => row.data.ownerUserId === former && row.data.status === 'ACTIVE' && successor
        ? [credentialPath(device, String(row.data.driverUserId))]
        : [],
    })
  }

  async claim(uid: string, device: string, id: string, receipt: string) {
    const operation = operationPath(device)
    const ownership = ownerPath(device)
    const marker = markerPath(device)
    const root = credentialPath(device, uid)
    const formerPrimary = formerPrimaryPath(device, uid)
    return this.store.transaction([operation, ownership, marker, root, profilePath(uid), formerPrimary], async (docs) => {
      const current = docs.get(operation)?.data
      if (current?.id !== id || !matchesProof(String(current.receipt), receipt)) throw new CheckoutError(409, 'RETIREMENT_CHANGED')
      const owner = docs.get(ownership)?.data
      if (current.status === 'ASSIGNED' && owner?.ownerUserId === uid && owner.registrationId === id) {
        return { result: { status: 'ASSIGNED' }, writes: [] }
      }
      if (owner || current.status !== 'RELEASED' || docs.get(marker)?.data.released !== true) {
        throw new CheckoutError(409, 'DEVICE_ALREADY_ASSIGNED')
      }
      if (docs.has(formerPrimary) || current.formerOwner === uid) throw new CheckoutError(403, 'FORMER_PRIMARY_DRIVER')
      if (!accountActive(docs.get(profilePath(uid)))) throw new CheckoutError(403, 'DRIVER_REQUIRED')
      const key = await newOwnerCredential(device, uid, id, String(current.claimKey))
      return { result: { status: 'ASSIGNED' }, writes: [
        put(docs, ownership, { deviceId: device, ownerUserId: uid, displayName: String(current.displayName),
          createdAt: 'SERVER_TIMESTAMP', schemaVersion: 1, registrationId: id }),
        put(docs, root, key), put(docs, marker, { released: false }, true),
        put(docs, operation, { status: 'ASSIGNED' }, true),
      ] }
    })
  }
}

export async function deviceRetirementRequest(request: Request, env: Env): Promise<Response> {
  function json(status: number, data: object) {
    return Response.json(data, { status, headers: { 'cache-control': 'no-store' } })
  }
  try {
    if (request.method !== 'POST') return json(405, { status: 'METHOD_NOT_ALLOWED' })
    const user = await verifyFirebaseToken(request.headers.get('authorization'), env)
      .catch(() => { throw new CheckoutError(401, 'AUTH_REQUIRED') })
    const body = await request.json<Record<string, unknown>>().catch(() => null)
    const device = body?.deviceId
    if (!body || !driverPattern.test(user.uid) || typeof device !== 'string' || !devicePattern.test(device)) {
      throw new CheckoutError(400, 'INVALID_REQUEST')
    }
    const service = new DeviceRetirementService(firestoreCheckoutStore(env), (uid) => verifyCheckoutAccounts(env, [uid]))
    if (body.action === 'prepare' || body.action === 'retire-online') {
      const successor = body.successor
      if (successor !== null && (typeof successor !== 'string' || !driverPattern.test(successor) || successor === user.uid)) {
        throw new CheckoutError(400, 'INVALID_REQUEST')
      }
      if (body.action === 'prepare') return json(200, await service.prepare(user.uid, device, successor))
      const registration = body.registration
      if (typeof registration !== 'string' || (registration !== '' && !operationPattern.test(registration))) {
        throw new CheckoutError(400, 'INVALID_REQUEST')
      }
      return json(200, await service.retireOnline(user.uid, device, successor, registration))
    }
    if (body.action === 'claim-online') return json(200, await service.claimOnline(user.uid, device))
    const { id, receipt } = body
    if (typeof id !== 'string' || !operationPattern.test(id) || typeof receipt !== 'string' || !proofPattern.test(receipt)) {
      throw new CheckoutError(400, 'INVALID_REQUEST')
    }
    if (body.action === 'complete') return json(200, await service.complete(user.uid, device, id, receipt))
    if (body.action === 'claim') return json(200, await service.claim(user.uid, device, id, receipt))
    return json(400, { status: 'INVALID_REQUEST' })
  } catch (error) {
    if (error instanceof CheckoutError) return json(error.status, { status: error.message })
    console.warn('Device retirement will retry', error instanceof Error ? error.name : 'Error')
    return json(503, { status: 'RETIREMENT_UNAVAILABLE' })
  }
}
