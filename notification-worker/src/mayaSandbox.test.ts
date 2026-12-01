import { afterEach, describe, expect, it, vi } from 'vitest'
import { matchesMayaPayment, mayaSandbox, sandboxCheckoutUrl } from './mayaSandbox'

const order = '1d465507-c580-4551-a0bc-8db0ca4768ba'
const id = '892282f0-0f5f-4e2b-9e83-beaaa598b629'
const url = 'https://payments-web-sandbox.maya.ph/v2/checkout?id=' + id

afterEach(() => vi.unstubAllGlobals())

describe('Maya Sandbox API', () => {
  it('creates a ₱500 hosted test checkout with a synthetic buyer and a fixed DriveAlert return URL', async () => {
    const send = vi.fn().mockResolvedValue(Response.json({ checkoutId: id, redirectUrl: url }))
    vi.stubGlobal('fetch', send)
    const maya = mayaSandbox('public-fixture', 'secret-fixture', 'https://drivealert.web.app')
    expect(await maya.create(order)).toEqual({ paymentId: id, url })
    const [endpoint, request] = send.mock.calls[0]
    expect(endpoint).toBe('https://pg-sandbox.paymaya.com/checkout/v1/checkouts')
    expect(request).toMatchObject({ method: 'POST', redirect: 'manual' })
    const body = JSON.parse(request.body)
    const back = 'https://drivealert.web.app/sandbox-payment/return?order=' + order
    expect(body).toMatchObject({
      totalAmount: { value: 500, currency: 'PHP' },
      buyer: { firstName: 'Sandbox', lastName: 'Driver', contact: { email: 'checkout@example.test' } },
      requestReferenceNumber: order,
      redirectUrl: { success: back, failure: back, cancel: back },
    })
  })

  it('only opens Maya sandbox hosts and requires matching verified payment identifiers and totals', () => {
    expect(sandboxCheckoutUrl(url)).toBe(url)
    expect(sandboxCheckoutUrl('https://payments.maya.ph/v2/checkout')).toBeNull()
    expect(sandboxCheckoutUrl('https://payments-web-sandbox.maya.ph.other.example/v2')).toBeNull()
    expect(sandboxCheckoutUrl('https://test@payments-web-sandbox.maya.ph/v2')).toBeNull()
    expect(matchesMayaPayment({ id, requestReferenceNumber: order, amount: '500', currency: 'PHP' }, order, id)).toBe(true)
    expect(matchesMayaPayment({ id, requestReferenceNumber: order, amount: '500e0', currency: 'PHP' }, order, id)).toBe(false)
  })
})
