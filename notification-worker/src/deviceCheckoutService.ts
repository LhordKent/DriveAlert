import type { CheckoutDocument, CheckoutStore, CheckoutWrite } from './checkoutStore'
import { matchesMayaPayment, MayaCreationRejected, sandboxAmount, sandboxCheckoutUrl, type MayaPayment, type MayaSandbox } from './mayaSandbox'

export const checkoutCollection = 'sandboxCheckouts'
export const devicePattern = /^[A-F0-9]{12}$/
export const driverPattern = /^[A-Za-z0-9_-]{1,128}$/
export const codePattern = /^DA[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{26}$/
const checkDelay = 20_000
const missingCheckoutGrace = 90_000
const uncertainLifetime = 65 * 60_000
const finished = Number.MAX_SAFE_INTEGER

type Status = 'VERIFYING' | 'PENDING' | 'SUCCEEDED' | 'NEEDS_ATTENTION' | 'FAILED' | 'CANCELLED' | 'EXPIRED'
type Order = {
  id: string; ownerUid: string; deviceId: string; driverUid: string; driverName: string; driverCode: string;
  ownerCode: string; creationRetriedAt?: number; status: Status; createdAtMs: number; nextCheckAt: number; providerId: string | null; url: string | null;
  registrationId?: string;
}
type Target = { uid: string; code: string }
type Read = Map<string, CheckoutDocument>

export class CheckoutError extends Error {
  constructor(readonly status: number, message: string) { super(message) }
}

export function publicOrder(order: Order) {
  return {
    id: order.id, deviceId: order.deviceId, driverName: order.driverName, status: order.status,
    amountCentavos: sandboxAmount, currency: 'PHP', createdAtMs: order.createdAtMs,
    url: order.status === 'PENDING' ? order.url : null,
  }
}

export function accountActive(profile: CheckoutDocument | undefined): boolean {
  return profile?.data.accountStatus === 'ACTIVE' && ['DRIVER', 'BOTH'].includes(String(profile.data.userRole)) &&
    profile.data.deactivatedAt == null
}

function isOpen(order: Order): boolean { return order.status === 'VERIFYING' || order.status === 'PENDING' }
function orderPath(id: string): string { return checkoutCollection + '/' + id }
function slotPath(device: string, target: string): string { return 'sandboxCheckoutSlots/' + device + '__' + target }
function codePath(code: string): string { return 'connectionCodes/' + code }
function ownerPath(device: string): string { return 'deviceOwnership/' + device }
export function hardwareKeyPath(device: string): string { return 'deviceHardwareKeys/' + device }
function parse(doc: CheckoutDocument): Order { return doc.data as Order }

function change(read: Read, path: string, data: CheckoutWrite['data']): CheckoutWrite {
  return { path, previous: read.get(path), data }
}

function paymentStatus(payment: MayaPayment): Status {
  switch (payment.paymentStatus ?? payment.status) {
    case 'PAYMENT_SUCCESS': return payment.isPaid === false ? 'PENDING' : 'SUCCEEDED'
    case 'PAYMENT_EXPIRED': return 'EXPIRED'
    case 'PAYMENT_CANCELLED': return 'CANCELLED'
    case 'PAYMENT_FAILED':
    case 'AUTH_FAILED': return 'FAILED'
    default: return 'PENDING'
  }
}

export function hex(bytes: ArrayBuffer): string {
  return Array.from(new Uint8Array(bytes), (byte) => byte.toString(16).padStart(2, '0')).join('').toUpperCase()
}

export async function delegateCheckoutCredential(ownerSecret: string, deviceId: string, driverUid: string, serial: number, orderId: string) {
  if (!/^[A-F0-9]{64}$/.test(ownerSecret) || !Number.isInteger(serial) || serial < 1 || serial > 2147483647) {
    throw new Error('INVALID_OWNER_CREDENTIAL')
  }
  const encoder = new TextEncoder()
  const accountId = hex(await crypto.subtle.digest('SHA-256', encoder.encode(driverUid))).slice(0, 32)
  const keyBytes = Uint8Array.from(ownerSecret.match(/../g)!, (byte) => parseInt(byte, 16))
  const key = await crypto.subtle.importKey('raw', keyBytes, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  const sign = async (message: string) => hex(await crypto.subtle.sign('HMAC', key, encoder.encode(message)))
  const secret = await sign(`DRIVER|${deviceId}|${accountId}|${orderId}`)
  return { accountId, secret, certificate: await sign(`CERT|${deviceId}|${accountId}|${serial}|${secret}`) }
}

export class DeviceCheckoutService {
  constructor(
    private store: CheckoutStore,
    private maya: MayaSandbox,
    private verifiedAccounts: (uids: string[]) => Promise<boolean>,
    private allowNew: boolean,
    private now: () => number = Date.now,
  ) {}

  async targetByCode(code: string): Promise<Target> {
    const path = codePath(code)
    const entry = (await this.store.read([path])).get(path)?.data
    if (entry?.active !== true || !driverPattern.test(String(entry.ownerUserId))) throw new CheckoutError(404, 'DRIVER_NOT_FOUND')
    return { uid: String(entry.ownerUserId), code }
  }

  async start(ownerUid: string, deviceId: string, target: Target): Promise<Order> {
    if (target.uid === ownerUid) throw new CheckoutError(409, 'DRIVER_ALREADY_ADDED')
    const ownerProfilePath = 'users/' + ownerUid
    const targetProfilePath = 'users/' + target.uid
    const membershipPath = 'deviceDriverAccess/' + deviceId + '__' + target.uid
    const slot = slotPath(deviceId, target.uid)
    const id = crypto.randomUUID()
    const path = orderPath(id)
    const verified = await this.verifiedAccounts([ownerUid, target.uid])
    const created = await this.store.transaction<string | null>(
      [ownerPath(deviceId), slot, ownerProfilePath, targetProfilePath, codePath(target.code), membershipPath],
      async (read) => {
        const ownership = read.get(ownerPath(deviceId))?.data
        if (ownership?.ownerUserId !== ownerUid) throw new CheckoutError(403, 'PRIMARY_DRIVER_REQUIRED')
        if (ownership.retirementId) throw new CheckoutError(409, 'RETIREMENT_IN_PROGRESS')
        const registrationId = String(ownership.registrationId ?? '')
        const existing = read.get(slot)?.data
        if (existing?.open === true && existing.ownerUid === ownerUid && (existing.registrationId ?? '') === registrationId) {
          return { result: String(existing.orderId), writes: [] }
        }
        if (!this.allowNew) throw new CheckoutError(503, 'SANDBOX_CHECKOUT_PAUSED')
        const ownerProfile = read.get(ownerProfilePath)
        const targetProfile = read.get(targetProfilePath)
        const entry = read.get(codePath(target.code))?.data
        const ownerCode = String(ownerProfile?.data.connectionCode ?? '')
        if (!verified || !accountActive(ownerProfile) || !accountActive(targetProfile) || !codePattern.test(ownerCode) ||
          targetProfile?.data.connectionCode !== target.code || entry?.active !== true || entry.ownerUserId !== target.uid) {
          throw new CheckoutError(409, 'DRIVER_NOT_ELIGIBLE')
        }
        if (['PENDING', 'ACTIVE', 'REMOVING'].includes(String(read.get(membershipPath)?.data.status))) {
          throw new CheckoutError(409, 'DRIVER_ALREADY_ADDED')
        }
        const order: Order = {
          id, ownerUid, deviceId, driverUid: target.uid, driverName: String(entry.displayName || 'DriveAlert driver').slice(0, 180),
          driverCode: target.code, ownerCode, registrationId, createdAtMs: this.now(), nextCheckAt: this.now() + checkDelay,
          status: 'VERIFYING', providerId: null, url: null,
        }
        return { result: null, writes: [
          change(read, path, order),
          change(read, slot, { open: true, orderId: id, ownerUid, registrationId }),
        ] }
      },
    )
    if (created) {
      const existing = await this.get(created)
      if (!existing) throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
      return this.reconcile(existing)
    }

    const order = await this.get(id)
    if (!order) throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
    try {
      const { paymentId, url } = await this.maya.create(id)
      return this.updateOpen(order, { providerId: paymentId, url, status: 'PENDING' })
    } catch (error) {
      if (error instanceof MayaCreationRejected) return this.finish(order, 'FAILED', null)
      console.warn('Maya checkout creation will be reconciled', error instanceof Error ? error.name + ': ' + error.message : 'unknown error')
      // The request may have reached Maya. Keep the reservation and recover by reference.
      return order
    }
  }

  async get(id: string): Promise<Order | null> {
    const path = orderPath(id)
    const doc = (await this.store.read([path])).get(path)
    return doc ? parse(doc) : null
  }

  async ownerOrders(uid: string, deviceId: string): Promise<Order[]> {
    const path = ownerPath(deviceId)
    if ((await this.store.read([path])).get(path)?.data.ownerUserId !== uid) throw new CheckoutError(403, 'PRIMARY_DRIVER_REQUIRED')
    const rows = await this.store.query(checkoutCollection, [
      ['ownerUid', 'EQUAL', uid], ['deviceId', 'EQUAL', deviceId],
    ], 'createdAtMs', 25)
    return rows.map(parse)
  }

  async reconcile(order: Order, webhookPayment?: MayaPayment): Promise<Order> {
    if (!isOpen(order)) return order
    if (!webhookPayment) {
      if (order.nextCheckAt > this.now()) return order
      const reserved = await this.store.transaction([orderPath(order.id)], async (read) => {
        const doc = read.get(orderPath(order.id))
        if (!doc) return { result: false, writes: [] }
        const current = parse(doc)
        if (current.nextCheckAt > this.now() || !isOpen(current)) return { result: false, writes: [] }
        return { result: true, writes: [change(read, doc.path, { ...current, nextCheckAt: this.now() + checkDelay })] }
      })
      if (!reserved) return await this.get(order.id) ?? order
    }
    let payment = webhookPayment
    if (!payment) {
      const found = order.providerId ? await this.maya.get(order.providerId) : null
      const candidates = found ? [found] : await this.maya.find(order.id)
      const matching = candidates.filter((candidate) => matchesMayaPayment(candidate, order.id, order.providerId))
      if (matching.length !== candidates.length || matching.length > 1) throw new Error('MAYA_PAYMENT_MISMATCH')
      payment = matching[0]
    }
    if (!payment) {
      if (!order.providerId && this.now() >= (order.creationRetriedAt ?? order.createdAtMs) + missingCheckoutGrace) {
        if (order.creationRetriedAt) return this.finish(order, 'FAILED', null)
        const retry = await this.reserveCreationRetry(order)
        if (!retry) return await this.get(order.id) ?? order
        try {
          const { paymentId, url } = await this.maya.create(order.id)
          return this.updateOpen(retry, { providerId: paymentId, url, status: 'PENDING' })
        } catch (error) {
          if (error instanceof MayaCreationRejected) return this.finish(retry, 'FAILED', null)
          console.warn('Maya checkout creation retry failed', error instanceof Error ? error.name + ': ' + error.message : 'unknown error')
          return retry
        }
      }
      if (this.now() >= order.createdAtMs + uncertainLifetime) return this.finish(order, 'EXPIRED', null)
      return order
    }
    if (!matchesMayaPayment(payment, order.id, order.providerId)) throw new Error('MAYA_PAYMENT_MISMATCH')
    const status = paymentStatus(payment)
    if (status !== 'PENDING') return this.finish(order, status, payment)
    return this.updateOpen(order, { providerId: payment.id, status: 'PENDING', url: order.url ?? sandboxCheckoutUrl(payment.redirectUrl) })
  }

  async due(): Promise<void> {
    const rows = await this.store.query(checkoutCollection, [['nextCheckAt', 'LESS_THAN_OR_EQUAL', this.now()]], 'nextCheckAt', 2)
    await Promise.allSettled(rows.map((doc) => this.reconcile(parse(doc)).catch((error: unknown) => {
      console.warn('Sandbox checkout reconciliation will retry', error instanceof Error ? error.name + ': ' + error.message : 'Error')
    })))
  }

  private async reserveCreationRetry(order: Order): Promise<Order | null> {
    const path = orderPath(order.id)
    return this.store.transaction<Order | null>([path], async (read) => {
      const doc = read.get(path)
      if (!doc) return { result: null, writes: [] }
      const current = parse(doc)
      if (!isOpen(current) || current.providerId || current.creationRetriedAt) return { result: null, writes: [] }
      const result = { ...current, creationRetriedAt: this.now() }
      return { result, writes: [change(read, path, result)] }
    })
  }

  private async updateOpen(order: Order, changes: Partial<Order>): Promise<Order> {
    const path = orderPath(order.id)
    return this.store.transaction([path], async (read) => {
      const doc = read.get(path)
      if (!doc) throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
      const current = parse(doc)
      if (!isOpen(current)) return { result: current, writes: [] }
      if (changes.providerId && current.providerId && current.providerId !== changes.providerId) throw new Error('MAYA_PAYMENT_MISMATCH')
      const result = { ...current, ...changes, url: changes.url ?? current.url }
      return { result, writes: [change(read, path, result)] }
    })
  }

  private async finish(order: Order, status: Status, payment: MayaPayment | null): Promise<Order> {
    const checkout = orderPath(order.id)
    const slot = slotPath(order.deviceId, order.driverUid)
    const ownership = ownerPath(order.deviceId)
    const ownerProfile = 'users/' + order.ownerUid
    const targetProfile = 'users/' + order.driverUid
    const ownerEntry = codePath(order.ownerCode)
    const targetEntry = codePath(order.driverCode)
    const access = 'deviceDriverAccess/' + order.deviceId + '__' + order.driverUid
    const rootCredential = 'deviceCredentials/' + order.deviceId + '__' + order.ownerUid
    const hardwareKey = hardwareKeyPath(order.deviceId)
    const driverCredential = 'deviceCredentials/' + order.deviceId + '__' + order.driverUid
    const receipt = ownership + '/sandboxPayments/' + order.id
    const success = status === 'SUCCEEDED'
    const verified = success && await this.verifiedAccounts([order.ownerUid, order.driverUid])
    const paths = success ? [checkout, slot, ownership, ownerProfile, targetProfile, ownerEntry, targetEntry,
      access, rootCredential, hardwareKey, driverCredential, receipt] : [checkout, slot]
    return this.store.transaction(paths, async (read) => {
      const doc = read.get(checkout)
      if (!doc) throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
      const current = parse(doc)
      if (!isOpen(current)) return { result: current, writes: [] }
      if (payment && !matchesMayaPayment(payment, current.id, current.providerId)) throw new Error('MAYA_PAYMENT_MISMATCH')
      const currentSlot = read.get(slot)?.data.orderId === current.id
      const result: Order = {
        ...current, status, providerId: typeof payment?.id === 'string' ? payment.id : current.providerId,
        url: null, nextCheckAt: finished,
      }
      const writes: CheckoutWrite[] = []
      if (success) {
        const owner = read.get(ownership)?.data
        const driverCode = read.get(targetEntry)?.data
        const ownerCode = read.get(ownerEntry)?.data
        const oldAccess = read.get(access)?.data
        const root = read.get(rootCredential)?.data
        const eligible = verified && currentSlot && owner?.ownerUserId === order.ownerUid && !owner.retirementId &&
          (owner.registrationId ?? '') === (order.registrationId ?? '') &&
          accountActive(read.get(ownerProfile)) && accountActive(read.get(targetProfile)) &&
          read.get(ownerProfile)?.data.connectionCode === order.ownerCode && read.get(targetProfile)?.data.connectionCode === order.driverCode &&
          ownerCode?.ownerUserId === order.ownerUid && ownerCode.active === true &&
          driverCode?.ownerUserId === order.driverUid && driverCode.active === true &&
          !['ACTIVE', 'PENDING', 'REMOVING'].includes(String(oldAccess?.status))
        if (eligible) {
          if (root?.kind !== 'OWNER' || root.ownerUserId !== order.ownerUid || typeof root.secret !== 'string') {
            throw new Error('OWNER_CREDENTIAL_UNAVAILABLE')
          }
          const serial = Number(oldAccess?.revision ?? 0) + 1
          const scoped = owner.onlineManaged === true
          const signingKey = scoped ? String(read.get(hardwareKey)?.data.secret ?? '') : root.secret
          const registrationId = String(owner.registrationId ?? '')
          const account = scoped ? order.driverUid + '/' + registrationId : order.driverUid
          const credential = await delegateCheckoutCredential(signingKey, order.deviceId, account, serial, order.id)
          writes.push(change(read, access, {
            deviceId: order.deviceId, ownerUserId: order.ownerUid, driverUserId: order.driverUid,
            ownerDisplayName: String(ownerCode.displayName ?? ''), driverDisplayName: String(driverCode.displayName ?? order.driverName),
            deviceDisplayName: String(owner.displayName ?? 'DriveAlert device'), targetConnectionCode: order.driverCode,
            status: 'ACTIVE', revision: serial + 1, requestedAt: 'SERVER_TIMESTAMP', acceptedAt: 'SERVER_TIMESTAMP',
            endedAt: null, billingMode: 'MAYA_SANDBOX', demoActivationId: order.id,
          }), change(read, driverCredential, {
            ...credential, deviceId: order.deviceId, ownerUserId: order.ownerUid, driverUserId: order.driverUid,
            kind: 'DRIVER', serial, createdAt: 'SERVER_TIMESTAMP',
            ...(scoped ? { scopedAccount: true, registrationId } : {}),
          }))
        } else {
          result.status = 'NEEDS_ATTENTION'
        }
        const providerUpdatedAt = typeof payment?.updatedAt === 'string' ? Date.parse(payment.updatedAt) : Number.NaN
        writes.push(change(read, receipt, {
          reference: order.id, driverName: order.driverName, amountCentavos: sandboxAmount, currency: 'PHP',
          confirmedAtMs: Number.isFinite(providerUpdatedAt) ? providerUpdatedAt : this.now(), needsAttention: !eligible,
        }))
      }
      if (currentSlot) writes.push(change(read, slot, { open: false, orderId: order.id, ownerUid: order.ownerUid }))
      writes.push(change(read, checkout, result))
      return { result, writes }
    })
  }
}
