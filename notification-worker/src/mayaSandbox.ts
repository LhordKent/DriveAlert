const origin = 'https://pg-sandbox.paymaya.com'
export const sandboxAmount = 50_000
export const checkoutIdPattern = /^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/i
export const checkoutReturnPath = '/sandbox-payment/return'

export interface MayaPayment {
  id?: unknown
  paymentStatus?: unknown
  status?: unknown
  isPaid?: unknown
  requestReferenceNumber?: unknown
  amount?: unknown
  currency?: unknown
  totalAmount?: { value?: unknown; currency?: unknown } | null
  updatedAt?: unknown
  redirectUrl?: unknown
}
type HostedCheckout = { paymentId: string; url: string }
export interface MayaSandbox {
  create(reference: string): Promise<HostedCheckout>
  get(paymentId: string): Promise<MayaPayment | null>
  find(reference: string): Promise<MayaPayment[]>
}

export function sandboxCheckoutUrl(value: unknown): string | null {
  if (typeof value !== 'string') return null
  try {
    const url = new URL(value)
    const isSandboxHost = url.origin === 'https://payments-web-sandbox.maya.ph' ||
      url.origin === 'https://payments-web-sandbox.paymaya.com'
    return isSandboxHost && !url.username && !url.password ? url.href : null
  } catch {
    return null
  }
}

export function matchesMayaPayment(payment: MayaPayment, reference: string, paymentId: string | null): payment is MayaPayment & { id: string } {
  const amount = payment.amount ?? payment.totalAmount?.value
  const currency = payment.currency ?? payment.totalAmount?.currency
  return typeof payment.id === 'string' && checkoutIdPattern.test(payment.id) &&
    (paymentId === null || payment.id === paymentId) && payment.requestReferenceNumber === reference &&
    currency === 'PHP' && (typeof amount === 'number' || (typeof amount === 'string' && /^\d+(\.\d{1,2})?$/.test(amount))) &&
    Number(amount) * 100 === sandboxAmount
}

export class MayaCreationRejected extends Error {}

export function mayaSandbox(publicKey: string, secretKey: string, returnOrigin: string): MayaSandbox {
  const back = new URL(checkoutReturnPath, returnOrigin)
  async function request(path: string, key: string, method = 'GET', body?: object): Promise<Response> {
    return fetch(origin + path, {
      method,
      headers: { authorization: 'Basic ' + btoa(key + ':'), 'content-type': 'application/json' },
      body: body ? JSON.stringify(body) : undefined,
      signal: AbortSignal.timeout(10000),
      redirect: 'manual',
    })
  }
  return {
    async create(reference) {
      const returnUrl = new URL(back)
      returnUrl.searchParams.set('order', reference)
      const response = await request('/checkout/v1/checkouts', publicKey, 'POST', {
        requestReferenceNumber: reference,
        buyer: { firstName: 'Sandbox', lastName: 'Driver', contact: { email: 'checkout@example.test' } },
        totalAmount: { value: sandboxAmount / 100, currency: 'PHP' },
        items: [{ name: 'Additional driver access', quantity: 1,
          amount: { value: sandboxAmount / 100 }, totalAmount: { value: sandboxAmount / 100 } }],
        redirectUrl: { success: returnUrl.href, failure: returnUrl.href, cancel: returnUrl.href },
      })
      if ([400, 401, 403, 422, 429].includes(response.status)) throw new MayaCreationRejected()
      if (!response.ok) throw new Error('MAYA_UNAVAILABLE HTTP ' + response.status)
      const { checkoutId, redirectUrl } = await response.json<{ checkoutId?: string; redirectUrl?: string }>()
      const url = sandboxCheckoutUrl(redirectUrl)
      if (!checkoutId || !checkoutIdPattern.test(checkoutId) || !url) throw new Error('INVALID_MAYA_CHECKOUT')
      return { paymentId: checkoutId, url }
    },
    async get(paymentId) {
      const response = await request('/payments/v1/payments/' + encodeURIComponent(paymentId), secretKey)
      if (response.status === 404) return null
      if (!response.ok) throw new Error('MAYA_UNAVAILABLE HTTP ' + response.status)
      return response.json<MayaPayment>()
    },
    async find(reference) {
      const response = await request('/payments/v1/payment-rrns/' + encodeURIComponent(reference), secretKey)
      if (response.status === 404) return []
      if (!response.ok) throw new Error('MAYA_UNAVAILABLE HTTP ' + response.status)
      const payments = await response.json<MayaPayment[]>()
      if (!Array.isArray(payments)) throw new Error('INVALID_MAYA_PAYMENT_LIST')
      return payments
    },
  }
}
