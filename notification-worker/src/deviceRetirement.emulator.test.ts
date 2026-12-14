import { describe, expect, it } from 'vitest'
import { firestoreCheckoutStore, type CheckoutDocument } from './checkoutStore'
import { DeviceRetirementService } from './deviceRetirement'
import { DeviceCheckoutService } from './deviceCheckoutService'
import type { Env } from './types'

const emulator = process.env.FIRESTORE_EMULATOR_HOST
const secret = 'AB'.repeat(32)
const former = 'retirement-former'
const successor = 'retirement-successor'
const other = 'retirement-other'
const pending = 'retirement-pending'
const code = (letter: string) => 'DA' + letter.repeat(26)
async function mac(key: string, message: string) {
  const signer = await crypto.subtle.importKey('raw', Buffer.from(key, 'hex'), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  return Buffer.from(await crypto.subtle.sign('HMAC', signer, new TextEncoder().encode(message))).toString('hex').toUpperCase()
}

async function fixture(device: string, active: boolean) {
  const env = { FIREBASE_PROJECT_ID: 'drivealert-lhordkent' } as Env
  const send: typeof fetch = (input, init) => fetch(String(input).replace('https://firestore.googleapis.com', 'http://' + emulator), init)
  const store = firestoreCheckoutStore(env, send, async () => 'owner')
  const owner = 'deviceOwnership/' + device
  const marker = 'devices/' + device
  const credential = (uid: string) => 'deviceCredentials/' + device + '__' + uid
  const access = (uid: string) => 'deviceDriverAccess/' + device + '__' + uid
  const receipts = owner + '/sandboxPayments/previous-payment'
  const fixtures: Record<string, CheckoutDocument['data']> = {
    [owner]: { deviceId: device, ownerUserId: former, displayName: 'Test camera', createdAt: 'SERVER_TIMESTAMP', schemaVersion: 1 },
    [marker]: { deviceId: device, claimed: true, createdAt: 'SERVER_TIMESTAMP', schemaVersion: 1 },
    [credential(former)]: { kind: 'OWNER', ownerUserId: former, secret },
    [receipts]: { reference: 'previous-payment' },
  }
  for (const [uid, letter] of [[former, 'A'], [successor, 'B'], [other, 'C'], [pending, 'D']]) {
    fixtures['users/' + uid] = { accountStatus: 'ACTIVE', userRole: 'DRIVER', connectionCode: code(letter) }
    fixtures['connectionCodes/' + code(letter)] = { ownerUserId: uid, active: true, displayName: uid }
  }
  for (const uid of active ? [successor, other, pending] : [pending]) {
    const isPending = uid === pending
    fixtures[access(uid)] = { deviceId: device, ownerUserId: former, driverUserId: uid, driverDisplayName: uid,
      status: isPending ? 'PENDING' : 'ACTIVE', revision: isPending ? 1 : 2, requestedAt: 'SERVER_TIMESTAMP' }
    fixtures[credential(uid)] = { kind: 'DRIVER', ownerUserId: former, secret, serial: 1 }
  }
  await store.transaction(Object.keys(fixtures), async (read) => ({
    result: undefined,
    writes: Object.entries(fixtures).map(([path, data]) => ({ path, data, previous: read.get(path) })),
  }))
  return { store, marker, credential, access, owner, receipts, service: new DeviceRetirementService(store, async () => true) }
}

describe.skipIf(!emulator)('primary driver retirement with Firestore transactions', () => {
  it('requires camera removal to finish before either retirement path', async () => {
    const device = 'AA4BCCDDEE77'
    const { store, service, access } = await fixture(device, true)
    const path = access(other)
    await store.transaction([path], async docs => ({
      result: undefined,
      writes: [{ path, data: { status: 'REMOVING' }, previous: docs.get(path), patch: true }],
    }))
    await expect(service.prepare(former, device, successor)).rejects.toThrow('REMOVAL_PENDING')
    await expect(service.retireOnline(former, device, successor, '')).rejects.toThrow('REMOVAL_PENDING')
  })

  it('promotes and reassigns a sealed camera using credentials supported by the existing firmware', async () => {
    const device = 'AA6BCCDDEEFF'
    const { store, service, owner, marker, access, credential } = await fixture(device, true)
    await expect(service.retireOnline(other, device, successor, '')).rejects.toThrow('PRIMARY_DRIVER_REQUIRED')
    await expect(service.retireOnline(former, device, null, '')).rejects.toThrow('SUCCESSOR_REQUIRED')
    await expect(service.retireOnline(former, device, pending, '')).rejects.toThrow('SUCCESSOR_UNAVAILABLE')
    expect(await service.retireOnline(former, device, successor, '')).toEqual({ released: false })
    expect(await service.retireOnline(former, device, successor, '')).toEqual({ released: false })
    const state = await store.read([owner, marker, access(other), access(pending), credential(former), credential(successor),
      credential(other), 'deviceHardwareKeys/' + device])
    const registration = String(state.get(owner)?.data.registrationId)
    expect(state.get(owner)?.data).toMatchObject({ ownerUserId: successor, onlineManaged: true })
    expect(state.get(marker)?.data).toMatchObject({ released: false, onlineRelease: false })
    expect(state.has(credential(former))).toBe(false)
    expect(state.get(access(other))?.data).toMatchObject({ ownerUserId: successor, status: 'ACTIVE', revision: 4 })
    expect(state.get(access(pending))?.data.status).toBe('CANCELLED')
    expect(state.get('deviceHardwareKeys/' + device)?.data.secret).toBe(secret)
    const newOwner = state.get(credential(successor))!.data
    expect(newOwner).toMatchObject({ kind: 'OWNER', hardwareOwner: false, scopedAccount: true, registrationId: registration })
    expect(newOwner.secret).not.toBe(secret)
    expect(newOwner.certificate).toBe(await mac(secret, `CERT|${device}|${newOwner.accountId}|1|${newOwner.secret}`))
    const retained = state.get(credential(other))!.data
    expect(retained.certificate).toBe(await mac(secret, `CERT|${device}|${retained.accountId}|3|${retained.secret}`))
    const paymentId = '892282f0-0f5f-4e2b-9e03-beaaa598b629'
    const checkout = new DeviceCheckoutService(store, {
      async create() { return { paymentId, url: 'https://payments-web-sandbox.maya.ph/v2/checkout' } },
      async get() { return null },
      async find() { return [] },
    }, async () => true, true)
    const order = await checkout.start(successor, device, { uid: pending, code: code('D') })
    const payment = await checkout.reconcile(order, {
      id: paymentId, requestReferenceNumber: order.id, status: 'PAYMENT_SUCCESS', isPaid: true, amount: '500.00', currency: 'PHP',
    })
    expect(payment.status).toBe('SUCCEEDED')
    const added = (await store.read([credential(pending)])).get(credential(pending))!.data
    expect(added).toMatchObject({ kind: 'DRIVER', scopedAccount: true, registrationId: registration })
    expect(added.certificate).toBe(await mac(secret, `CERT|${device}|${added.accountId}|${added.serial}|${added.secret}`))
    await expect(service.retireOnline(successor, device, null, registration)).rejects.toThrow('SUCCESSOR_REQUIRED')
    await expect(service.retireOnline(successor, device, other, registration)).resolves.toEqual({ released: false })
    const reassigned = await store.read([owner, credential(other), credential(successor)])
    expect(reassigned.get(owner)?.data).toMatchObject({ ownerUserId: other, onlineManaged: true })
    expect(reassigned.has(credential(successor))).toBe(false)
    const final = reassigned.get(credential(other))!.data
    expect(final.certificate).toBe(await mac(secret, `CERT|${device}|${final.accountId}|1|${final.secret}`))
    expect(final.accountId).not.toBe(retained.accountId)
  }, 40_000)

  it('lets the first eligible driver register a released camera without a code', async () => {
    const device = 'AA7BCCDDEEFF'
    const { store, service, owner, marker, access, credential } = await fixture(device, false)
    await expect(service.claimOnline(successor, device)).rejects.toThrow('DEVICE_NOT_AVAILABLE')
    expect(await service.retireOnline(former, device, null, '')).toEqual({ released: true })
    expect(await service.retireOnline(former, device, null, '')).toEqual({ released: true })
    const state = await store.read([owner, marker, access(pending), credential(former)])
    expect(state.has(owner)).toBe(false)
    expect(state.has(credential(former))).toBe(false)
    expect(state.get(marker)?.data).toMatchObject({ claimed: true, released: true, onlineRelease: true })
    expect(state.get(access(pending))?.data.status).toBe('CANCELLED')
    await expect(service.claimOnline('missing-driver-profile', device)).rejects.toThrow('DRIVER_REQUIRED')
    await expect(service.claimOnline(former, device)).rejects.toThrow('FORMER_PRIMARY_DRIVER')
    const outcomes = await Promise.allSettled([service.claimOnline(successor, device), service.claimOnline(other, device)])
    expect(outcomes.filter((claim) => claim.status === 'fulfilled')).toHaveLength(1)
    const final = await store.read([owner, marker])
    expect(final.get(marker)?.data).toMatchObject({ claimed: true, released: false, onlineRelease: false })
    expect([successor, other]).toContain(final.get(owner)?.data.ownerUserId)
    const winner = String(final.get(owner)?.data.ownerUserId)
    await expect(service.claimOnline(winner, device)).resolves.toEqual({})
    await expect(service.claimOnline(winner === successor ? other : successor, device)).rejects.toThrow('DEVICE_NOT_AVAILABLE')
    const registration = String(final.get(owner)?.data.registrationId)
    await expect(service.retireOnline(winner, device, null, registration)).resolves.toEqual({ released: true })
    await expect(service.claimOnline(winner, device)).rejects.toThrow('FORMER_PRIMARY_DRIVER')
    await expect(service.claimOnline(former, device)).rejects.toThrow('FORMER_PRIMARY_DRIVER')
    await expect(service.claimOnline(pending, device)).resolves.toEqual({})

    const paymentId = '892282f0-0f5f-4e2b-9e03-beaaa598b629'
    const checkout = new DeviceCheckoutService(store, {
      async create() { return { paymentId, url: 'https://payments-web-sandbox.maya.ph/v2/checkout' } },
      async get() { return null },
      async find() { return [] },
    }, async () => true, true)
    const order = await checkout.start(pending, device, { uid: former, code: code('A') })
    const payment = await checkout.reconcile(order, {
      id: paymentId, requestReferenceNumber: order.id, status: 'PAYMENT_SUCCESS', isPaid: true, amount: '500.00', currency: 'PHP',
    })
    expect(payment.status).toBe('SUCCEEDED')
    expect((await store.read([access(former)])).get(access(former))?.data).toMatchObject({ status: 'ACTIVE', ownerUserId: pending })
  }, 40_000)

  it('requires an eligible successor, retries safely, and preserves other active grants with fresh keys', async () => {
    const device = 'AA4BCCDDEEFF'
    const { store, service, owner, marker, access, credential, receipts } = await fixture(device, true)
    await expect(service.prepare(other, device, successor)).rejects.toThrow('PRIMARY_DRIVER_REQUIRED')
    await expect(service.prepare(former, device, null)).rejects.toThrow('SUCCESSOR_REQUIRED')
    await expect(service.prepare(former, device, pending)).rejects.toThrow('SUCCESSOR_UNAVAILABLE')
    const { id, permit } = await service.prepare(former, device, successor)
    expect(permit).toBe(await mac(secret, `RETIRE|${device}|${id}`))
    expect(await service.prepare(former, device, successor)).toEqual({ id, permit })
    await expect(service.prepare(former, device, other)).rejects.toThrow('RETIREMENT_CHANGED')
    await expect(service.complete(former, device, id, secret)).rejects.toThrow('RETIREMENT_CHANGED')
    const signature = await mac(secret, `RETIRED|${device}|${id}`)
    const results = await Promise.all([
      service.complete(former, device, id, signature),
      service.complete(successor, device, id, signature),
    ])
    expect(results[1]).toMatchObject({ status: 'ASSIGNED', isOwner: true })
    await expect(service.complete(former, device, id, signature)).resolves.toEqual({ status: 'ASSIGNED', isOwner: false, retired: true })
    await expect(service.complete(other, device, id, signature)).resolves.toEqual({ status: 'ASSIGNED', isOwner: false, retired: false })
    const state = await store.read([owner, marker, access(successor), access(other), access(pending), credential(former), credential(successor), credential(other), receipts])
    expect(state.get(owner)?.data).toMatchObject({ ownerUserId: successor, retirementId: null, registrationId: id })
    expect(state.get(marker)?.data.released).toBe(false)
    expect(state.has(credential(former))).toBe(false)
    expect(state.get(access(pending))?.data.status).toBe('CANCELLED')
    expect(state.get(access(successor))?.data.status).toBe('REMOVED')
    expect(state.get(access(other))?.data).toMatchObject({ ownerUserId: successor, status: 'ACTIVE', revision: 4 })
    const root = state.get(credential(successor))!.data
    expect(root.secret).not.toBe(secret)
    const claimKey = await mac(secret, `RECLAIM|${device}|${id}`)
    expect(root.certificate).toBe(await mac(claimKey, `CLAIM|${device}|${id}|${root.accountId}|${root.secret}`))
    const driver = state.get(credential(other))!.data
    expect(driver.certificate).toBe(await mac(String(root.secret), `CERT|${device}|${driver.accountId}|3|${driver.secret}`))
    expect(state.get(receipts)?.data.reference).toBe('previous-payment')
    await expect(service.claim(other, device, id, signature)).rejects.toThrow('DEVICE_ALREADY_ASSIGNED')
  }, 40_000)

  it('releases a camera with only pending invitations and permits only one new registration', async () => {
    const device = 'AA5BCCDDEEFF'
    const { store, service, owner, marker, access, credential, receipts } = await fixture(device, false)
    const paymentId = '892282f0-0f5f-4e2b-9e03-beaaa598b629'
    const checkout = new DeviceCheckoutService(store, {
      async create() { return { paymentId, url: 'https://payments-web-sandbox.maya.ph/v2/checkout' } },
      async get() { return null },
      async find() { return [] },
    }, async () => true, true)
    const order = await checkout.start(former, device, { uid: successor, code: code('B') })
    const { id } = await service.prepare(former, device, null)
    await expect(checkout.start(former, device, { uid: other, code: code('C') })).rejects.toThrow('RETIREMENT_IN_PROGRESS')
    const signature = await mac(secret, `RETIRED|${device}|${id}`)
    expect(await service.complete(former, device, id, signature)).toMatchObject({ status: 'RELEASED', retired: true })
    const released = await store.read([owner, marker, access(pending), credential(former), receipts])
    expect(released.has(owner)).toBe(false)
    expect(released.get(marker)?.data).toMatchObject({ claimed: true, released: true })
    expect(released.get(access(pending))?.data.status).toBe('CANCELLED')
    expect(released.has(credential(former))).toBe(false)
    expect(released.has(receipts)).toBe(true)
    await expect(service.claim(former, device, id, signature)).rejects.toThrow('FORMER_PRIMARY_DRIVER')
    const claims = await Promise.allSettled([service.claim(successor, device, id, signature), service.claim(other, device, id, signature)])
    expect(claims.filter((claim) => claim.status === 'fulfilled')).toHaveLength(1)
    // Exercise the same-owner edge case even if the concurrent claim picked the other driver.
    const claimedOwner = (await store.read([owner])).get(owner)!
    if (claimedOwner.data.ownerUserId !== former) {
      await store.transaction([owner], async (docs) => ({
        result: undefined,
        writes: [{ path: owner, data: { ownerUserId: former }, previous: docs.get(owner), patch: true }],
      }))
    }
    const result = await checkout.reconcile(order, {
      id: paymentId, requestReferenceNumber: order.id, status: 'PAYMENT_SUCCESS', isPaid: true, amount: '500.00', currency: 'PHP',
    })
    expect(result.status).toBe('NEEDS_ATTENTION')
    expect((await store.read([access(successor)])).has(access(successor))).toBe(false)
  }, 40_000)
})
