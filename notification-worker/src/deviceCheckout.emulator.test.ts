import { describe, expect, it } from 'vitest'
import { firestoreCheckoutStore, type CheckoutDocument } from './checkoutStore'
import { DeviceCheckoutService } from './deviceCheckoutService'
import { adminDevicesRequest } from './adminDevices'
import type { Env } from './types'

const emulator = process.env.FIRESTORE_EMULATOR_HOST
describe.skipIf(!emulator)('sandbox checkout using atomic Firestore writes', () => {
  it('activates and exposes a receipt after background reconciliation', async () => {
    const project = 'drivealert-lhordkent'
    const env = { FIREBASE_PROJECT_ID: project } as Env
    const device = 'AA3BCCDDEEFF'
    const ownerCode = 'DA' + 'Y'.repeat(26)
    const driverCode = 'DA' + 'Z'.repeat(26)
    const send: typeof fetch = (input, init) => fetch(String(input).replace('https://firestore.googleapis.com', 'http://' + emulator), init)
    const store = firestoreCheckoutStore(env, send, async () => 'owner')
    const fixtures: Record<string, CheckoutDocument['data']> = {
      ['deviceOwnership/' + device]: { deviceId: device, ownerUserId: 'checkout-owner', displayName: 'Test camera' },
      'users/checkout-owner': { accountStatus: 'ACTIVE', userRole: 'DRIVER', connectionCode: ownerCode },
      'users/checkout-driver': { accountStatus: 'ACTIVE', userRole: 'DRIVER', connectionCode: driverCode },
      ['connectionCodes/' + ownerCode]: { ownerUserId: 'checkout-owner', active: true, displayName: 'Owner' },
      ['connectionCodes/' + driverCode]: { ownerUserId: 'checkout-driver', active: true, displayName: 'Driver' },
      ['deviceCredentials/' + device + '__checkout-owner']: { kind: 'OWNER', ownerUserId: 'checkout-owner', secret: 'AB'.repeat(32) },
    }
    await store.transaction(Object.keys(fixtures), async (read) => ({
      result: undefined,
      writes: Object.entries(fixtures).map(([path, data]) => ({ path, data, previous: read.get(path) })),
    }))
    const paymentId = '892282f0-0f5f-4e2b-9e83-beaaa598b629'
    let reference = ''
    let now = Date.now()
    const service = new DeviceCheckoutService(store, {
      async create(id) {
        reference = id
        return { paymentId, url: 'https://payments-web-sandbox.paymaya.com/checkout/test' }
      },
      async get() {
        return { id: paymentId, requestReferenceNumber: reference, paymentStatus: 'PAYMENT_SUCCESS', totalAmount: { value: 500, currency: 'PHP' } }
      },
      async find() { return [] },
    }, async () => true, true, () => now)
    const order = await service.start('checkout-owner', device, { uid: 'checkout-driver', code: driverCode })
    const access = 'deviceDriverAccess/' + device + '__checkout-driver'
    const credential = 'deviceCredentials/' + device + '__checkout-driver'
    const receipt = 'deviceOwnership/' + device + '/sandboxPayments/' + order.id
    expect((await store.read([access, credential, receipt])).size).toBe(0)
    now += 25_000
    await service.due()
    expect((await service.get(order.id))?.status).toBe('SUCCEEDED')
    const state = await store.read([access, credential, receipt])
    expect(state.get(access)?.data).toMatchObject({ status: 'ACTIVE', revision: 2, billingMode: 'MAYA_SANDBOX' })
    expect(state.get(access)?.data.requestedAt).toEqual(state.get(access)?.data.acceptedAt)
    expect(state.get(credential)?.data.serial).toBe(1)
    expect(state.get(receipt)?.data).toMatchObject({ amountCentavos: 50_000, reference: order.id, needsAttention: false })
    expect((await service.ownerOrders('checkout-owner', device))[0].id).toBe(order.id)
    const admin = (page = '') => adminDevicesRequest(
      new Request('https://worker.test/v1/admin/devices/' + device + '/sandbox-payments' + page),
      env, async () => ({ uid: 'admin', isAdmin: true }),
      (url, init) => send(url, { ...init, headers: { ...init?.headers, authorization: 'Bearer owner' } }),
    )
    const fixturesByDate = Object.fromEntries(Array.from({ length: 20 }, (_, index) => {
      const reference = `11111111-1111-4111-8111-${String(index).padStart(12, '0')}`
      return ['deviceOwnership/' + device + '/sandboxPayments/' + reference, {
        reference, driverName: 'Older test driver', amountCentavos: 50_000, currency: 'PHP',
        confirmedAtMs: 10, needsAttention: false,
      }]
    }))
    await store.transaction(Object.keys(fixturesByDate), async (read) => ({
      result: undefined,
      writes: Object.entries(fixturesByDate).map(([path, data]) => ({ path, data, previous: read.get(path) })),
    }))
    const first = await admin()
    expect(first.status).toBe(200)
    const page = await first.json<{ payments: Array<{ reference: string }>; nextPageToken: string }>()
    expect(page.payments).toHaveLength(20)
    expect(page.payments[0].reference).toBe(order.id)
    const second = await admin('?pageToken=' + page.nextPageToken)
    expect(second.status).toBe(200)
    const last = await second.json<{ payments: Array<{ reference: string }>; nextPageToken: null }>()
    expect(last.payments.map(({ reference }) => reference)).toEqual(['11111111-1111-4111-8111-000000000000'])
    expect(last.nextPageToken).toBeNull()
  }, 20_000)
})
