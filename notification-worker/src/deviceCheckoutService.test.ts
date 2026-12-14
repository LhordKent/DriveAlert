import { describe, expect, it, vi } from 'vitest'
import type { CheckoutDocument, CheckoutStore } from './checkoutStore'
import { DeviceCheckoutService, delegateCheckoutCredential, publicOrder } from './deviceCheckoutService'
import type { MayaPayment, MayaSandbox } from './mayaSandbox'

const device = 'AABBCCDDEEFF'
const ownerCode = 'DA' + 'A'.repeat(26)
const driverCode = 'DA' + 'B'.repeat(26)
const target = { uid: 'driver', code: driverCode }
const paymentId = '892282f0-0f5f-4e2b-9e83-beaaa598b629'
const browser = 'https://payments-web-sandbox.maya.ph/v2/checkout'
const access = 'deviceDriverAccess/' + device + '__driver'
const credential = 'deviceCredentials/' + device + '__driver'
const receiptPrefix = 'deviceOwnership/' + device + '/sandboxPayments/'

function fixture() {
  let now = Date.parse('2026-11-29T09:00:00Z')
  const records = new Map<string, CheckoutDocument>()
  const set = (path: string, data: CheckoutDocument['data']) => records.set(path, { path, data, version: 'fixture' })
  for (const [uid, code] of [['owner', ownerCode], ['driver', driverCode]]) {
    set('users/' + uid, { connectionCode: code, userRole: 'DRIVER', accountStatus: 'ACTIVE' })
    set('connectionCodes/' + code, { ownerUserId: uid, active: true, displayName: uid })
  }
  set('deviceOwnership/' + device, { ownerUserId: 'owner', displayName: 'Camera' })
  set('deviceCredentials/' + device + '__owner', { ownerUserId: 'owner', kind: 'OWNER', secret: 'AB'.repeat(32) })
  const read = async (paths: string[]) => new Map(paths.flatMap((path) => records.has(path) ? [[path, records.get(path)!]] : []))
  let previous = Promise.resolve()
  const store: CheckoutStore = {
    read,
    async query(collection, filters, order, limit) {
      return [...records.values()].filter((doc) => doc.path.startsWith(collection + '/') &&
        filters.every(([field, operator, value]) => operator === 'EQUAL' ? doc.data[field] === value : Number(doc.data[field]) <= Number(value)))
        .sort((a, b) => order === 'nextCheckAt' ? Number(a.data[order]) - Number(b.data[order]) : Number(b.data[order]) - Number(a.data[order]))
        .slice(0, limit)
    },
    async transaction(paths, prepare) {
      const waiting = previous
      let release!: () => void
      previous = new Promise<void>((done) => { release = done })
      await waiting
      try {
        const { result, writes } = await prepare(await read(paths))
        for (const write of writes) set(write.path, write.data)
        return result
      } finally {
        release()
      }
    },
  }
  const maya = {
    create: vi.fn<MayaSandbox['create']>().mockResolvedValue({ paymentId, url: browser }),
    get: vi.fn<MayaSandbox['get']>().mockResolvedValue(null),
    find: vi.fn<MayaSandbox['find']>().mockResolvedValue([]),
  }
  const verify = vi.fn().mockResolvedValue(true)
  const service = new DeviceCheckoutService(store, maya, verify, true, () => now)
  const advance = (duration = 25_000) => { now += duration }
  return { service, records, maya, advance, set, verify, store, now: () => now }
}

function payment(orderId: string, status = 'PAYMENT_SUCCESS'): MayaPayment {
  return { id: paymentId, status, isPaid: status === 'PAYMENT_SUCCESS', requestReferenceNumber: orderId, amount: '500.00', currency: 'PHP' }
}

describe('additional driver sandbox checkout', () => {
  it('verifies concurrent confirmations once, grants access with a hardware-compatible credential, and never regrants after removal', async () => {
    const { service, records, maya, set } = fixture()
    const [order, duplicate] = await Promise.all([service.start('owner', device, target), service.start('owner', device, target)])
    expect(duplicate.id).toBe(order.id)
    expect(maya.create).toHaveBeenCalledTimes(1)
    expect(records.has(access)).toBe(false)
    const confirmed = payment(order.id)
    await Promise.all([service.reconcile(order, confirmed), service.reconcile(order, confirmed)])
    expect(records.get(access)?.data).toMatchObject({ status: 'ACTIVE', revision: 2, billingMode: 'MAYA_SANDBOX' })
    expect(records.get(credential)?.data).toMatchObject({ serial: 1, kind: 'DRIVER' })
    expect(records.get(receiptPrefix + order.id)?.data).toMatchObject({ reference: order.id, amountCentavos: 50_000, needsAttention: false })
    expect([...records.keys()].filter((key) => key.startsWith(receiptPrefix))).toHaveLength(1)
    set(access, { status: 'REMOVED', revision: 3 })
    await service.reconcile(order, confirmed)
    expect(records.get(access)?.data.status).toBe('REMOVED')
    const next = await service.start('owner', device, target)
    expect(next.id).not.toBe(order.id)
    await service.reconcile(next, payment(next.id))
    expect(records.get(credential)?.data.serial).toBe(4)
  })

  it('recovers a lost create response and grants access in background by querying the saved reference', async () => {
    const { service, records, maya, advance } = fixture()
    maya.create.mockRejectedValueOnce(new Error('response lost'))
    const order = await service.start('owner', device, target)
    expect(order.status).toBe('VERIFYING')
    expect((await service.start('owner', device, target)).id).toBe(order.id)
    expect(maya.create).toHaveBeenCalledTimes(1)
    expect((await service.ownerOrders('owner', device))[0].id).toBe(order.id)
    advance()
    maya.find.mockResolvedValue([payment(order.id)])
    await service.due()
    expect(maya.find).toHaveBeenCalledWith(order.id)
    expect(records.get(access)?.data.status).toBe('ACTIVE')
  })

  it('recovers a checkout that Maya never created and returns the hosted link once', async () => {
    const { service, maya, advance } = fixture()
    maya.create.mockRejectedValueOnce(new Error('creation unavailable'))
    const order = await service.start('owner', device, target)
    expect(order.status).toBe('VERIFYING')
    advance(91_000)
    await Promise.all([service.reconcile(order), service.reconcile(order)])
    expect(maya.find).toHaveBeenCalledWith(order.id)
    expect(maya.create).toHaveBeenCalledTimes(2)
    expect(maya.create.mock.calls[1]).toEqual([order.id])
    expect(await service.get(order.id)).toMatchObject({ status: 'PENDING', url: browser })
  })

  it.each([
    ['PAYMENT_FAILED', 'FAILED'], ['PAYMENT_CANCELLED', 'CANCELLED'], ['PAYMENT_EXPIRED', 'EXPIRED'],
  ])('accepts a confirmed %s outcome and permits a fresh attempt', async (providerStatus, status) => {
    const { service, records } = fixture()
    const order = await service.start('owner', device, target)
    expect((await service.reconcile(order, payment(order.id, providerStatus))).status).toBe(status)
    expect(records.has(access)).toBe(false)
    expect(records.has(receiptPrefix + order.id)).toBe(false)
    expect((await service.start('owner', device, target)).id).not.toBe(order.id)
  })

  it.each([
    { amount: '499.00' }, { currency: 'USD' }, { requestReferenceNumber: 'different' }, { id: '892282f0-0f5f-4e2b-9e83-beaaa598b623' },
  ])('rejects a payment with mismatched verification fields %j', async (mismatch) => {
    const { service, records } = fixture()
    const order = await service.start('owner', device, target)
    await expect(service.reconcile(order, { ...payment(order.id), ...mismatch })).rejects.toThrow('MAYA_PAYMENT_MISMATCH')
    expect(records.has(access)).toBe(false)
    expect(records.has(receiptPrefix + order.id)).toBe(false)
  })

  it('requires ownership, an eligible driver, and no existing invitation or access', async () => {
    const { service, maya, set, verify } = fixture()
    await expect(service.start('stranger', device, target)).rejects.toMatchObject({ status: 403 })
    await expect(service.ownerOrders('stranger', device)).rejects.toMatchObject({ status: 403 })
    verify.mockResolvedValueOnce(false)
    await expect(service.start('owner', device, target)).rejects.toThrow('DRIVER_NOT_ELIGIBLE')
    set(access, { status: 'PENDING', revision: 1 })
    await expect(service.start('owner', device, target)).rejects.toThrow('DRIVER_ALREADY_ADDED')
    set(access, { status: 'REMOVING', revision: 3 })
    await expect(service.start('owner', device, target)).rejects.toThrow('DRIVER_ALREADY_ADDED')
    expect(maya.create).not.toHaveBeenCalled()
  })

  it('keeps a successful receipt marked for attention if eligibility changes', async () => {
    const { service, records, set } = fixture()
    const order = await service.start('owner', device, target)
    set('users/driver', { connectionCode: driverCode, userRole: 'DRIVER', accountStatus: 'DEACTIVATED' })
    expect((await service.reconcile(order, payment(order.id))).status).toBe('NEEDS_ATTENTION')
    expect(records.has(access)).toBe(false)
    expect(records.get(receiptPrefix + order.id)?.data.needsAttention).toBe(true)
  })

  it('can pause creation without pausing failed-session resolution or leaking private data', async () => {
    const { service, maya, verify, store, now } = fixture()
    const order = await service.start('owner', device, target)
    const paused = new DeviceCheckoutService(store, maya, verify, false, now)
    expect((await paused.start('owner', device, target)).id).toBe(order.id)
    const cancelled = await paused.reconcile(order, payment(order.id, 'PAYMENT_CANCELLED'))
    expect(publicOrder(cancelled)).toEqual({
      id: order.id, deviceId: device, driverName: 'driver', status: 'CANCELLED', amountCentavos: 50_000,
      currency: 'PHP', createdAtMs: order.createdAtMs, url: null,
    })
    await expect(paused.start('owner', device, target)).rejects.toThrow('SANDBOX_CHECKOUT_PAUSED')
  })

  it('uses the Android and firmware credential derivation contract', async () => {
    const expected = {
      accountId: 'B4DEF8217CADAE26D4DA633FD2A4E58E',
      secret: 'C444050950BE93458E1BC0CF192DEB9EF9D88947638303B85CBC91C3AF570702',
      certificate: 'AE4D8958DA16317A68A042E36CC9A8A2C2009639F129755332C5881D43A122AC',
    }
    expect(await delegateCheckoutCredential('AB'.repeat(32), device, 'driver', 1, paymentId)).toEqual(expected)
  })
})
