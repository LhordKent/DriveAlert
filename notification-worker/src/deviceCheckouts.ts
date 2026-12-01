import { verifyFirebaseToken } from './auth'
import { firestoreCheckoutStore } from './checkoutStore'
import { CheckoutError, codePattern, DeviceCheckoutService, devicePattern, driverPattern, publicOrder } from './deviceCheckoutService'
import { deviceDriverLookup, verifyCheckoutAccounts } from './emailLookup'
import { checkoutIdPattern, mayaSandbox } from './mayaSandbox'
import type { Env } from './types'

export const DEVICE_CHECKOUTS_PATH = '/v1/device-checkouts'
export const MAYA_WEBHOOK_PATH = '/v1/maya-sandbox/webhook'
const webhookIps = new Set(['13.229.160.234', '3.1.199.75'])

function json(status: number, body: object) {
  return Response.json(body, { status, headers: { 'cache-control': 'no-store' } })
}

function dependencies(env: Env) {
  if (!env.MAYA_SANDBOX_PUBLIC_KEY || !env.MAYA_SANDBOX_SECRET_KEY || !env.FIREBASE_CHECKOUT_CLIENT_EMAIL ||
    !env.FIREBASE_CHECKOUT_PRIVATE_KEY) throw new CheckoutError(503, 'SANDBOX_CHECKOUT_UNAVAILABLE')
  const maya = mayaSandbox(env.MAYA_SANDBOX_PUBLIC_KEY, env.MAYA_SANDBOX_SECRET_KEY,
    env.MAYA_SANDBOX_RETURN_ORIGIN || 'https://drivealert.web.app')
  const service = new DeviceCheckoutService(firestoreCheckoutStore(env), maya,
    (uids) => verifyCheckoutAccounts(env, uids), env.MAYA_SANDBOX_CREATE_ENABLED === 'true')
  return { maya, service }
}

export async function deviceCheckoutRequest(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url)
  try {
    if (url.pathname === MAYA_WEBHOOK_PATH) {
      if (request.method !== 'POST') return json(405, { status: 'METHOD_NOT_ALLOWED' })
      if (!webhookIps.has(request.headers.get('CF-Connecting-IP') ?? '')) return json(403, { status: 'FORBIDDEN' })
      const event = await request.json<{ id?: string; requestReferenceNumber?: string }>().catch(() => null)
      if (typeof event?.id !== 'string' || !checkoutIdPattern.test(event.id)) return json(200, { status: 'IGNORED' })
      const { maya, service } = dependencies(env)
      const hint = typeof event.requestReferenceNumber === 'string' && checkoutIdPattern.test(event.requestReferenceNumber)
        ? await service.get(event.requestReferenceNumber) : null
      if (hint && (hint.status !== 'PENDING' && hint.status !== 'VERIFYING')) return json(200, { status: 'OK' })
      const payment = await maya.get(event.id)
      if (!payment || payment.id !== event.id) return json(503, { status: 'MAYA_CONFIRMATION_PENDING' })
      const reference = payment.requestReferenceNumber
      if (typeof reference !== 'string' || !checkoutIdPattern.test(reference) || (hint && hint.id !== reference)) {
        return json(200, { status: 'IGNORED' })
      }
      const order = hint ?? await service.get(reference)
      if (!order || (order.providerId && order.providerId !== event.id)) return json(200, { status: 'IGNORED' })
      await service.reconcile(order, payment)
      return json(200, { status: 'OK' })
    }

    if (!['GET', 'POST'].includes(request.method)) return json(405, { status: 'METHOD_NOT_ALLOWED' })
    const user = await verifyFirebaseToken(request.headers.get('authorization'), env)
      .catch(() => { throw new CheckoutError(401, 'AUTH_REQUIRED') })
    if (!driverPattern.test(user.uid)) throw new CheckoutError(401, 'AUTH_REQUIRED')
    const { service } = dependencies(env)
    if (request.method === 'GET') {
      const orderId = url.searchParams.get('orderId')
      if (orderId !== null) {
        if (!checkoutIdPattern.test(orderId)) throw new CheckoutError(400, 'INVALID_REQUEST')
        const order = await service.get(orderId)
        if (!order || order.ownerUid !== user.uid) throw new CheckoutError(404, 'CHECKOUT_NOT_FOUND')
        return json(200, { order: publicOrder(await service.reconcile(order)) })
      }
      const deviceId = url.searchParams.get('deviceId') ?? ''
      if (!devicePattern.test(deviceId)) throw new CheckoutError(400, 'INVALID_REQUEST')
      return json(200, { orders: (await service.ownerOrders(user.uid, deviceId)).map(publicOrder) })
    }

    const body = await request.json<{ deviceId?: string; connectionCode?: string; matchId?: string }>().catch(() => null)
    if (typeof body?.deviceId !== 'string' || !devicePattern.test(body.deviceId) ||
      (typeof body.connectionCode === 'string') === (typeof body.matchId === 'string')) {
      throw new CheckoutError(400, 'INVALID_REQUEST')
    }
    let target: { uid: string; code: string }
    if (typeof body.matchId === 'string') {
      const match = await deviceDriverLookup(env, user, Date.now(), 'device-resolve', body)
      if (!match.ok) return match
      const resolved = await match.json<{ targetUid: string; connectionCode: string }>()
      target = { uid: resolved.targetUid, code: resolved.connectionCode }
    } else {
      if (!codePattern.test(body.connectionCode ?? '')) throw new CheckoutError(400, 'INVALID_REQUEST')
      target = await service.targetByCode(body.connectionCode!)
    }
    return json(200, { order: publicOrder(await service.start(user.uid, body.deviceId, target)) })
  } catch (error) {
    if (error instanceof CheckoutError) return json(error.status, { status: error.message })
    console.warn('Sandbox checkout request will retry', url.pathname, error instanceof Error ? error.name + ': ' + error.message : 'Error')
    return json(503, { status: 'SANDBOX_CHECKOUT_UNAVAILABLE' })
  }
}

export async function reconcileSandboxPayments(env: Env): Promise<void> {
  if (!env.MAYA_SANDBOX_SECRET_KEY) return
  await dependencies(env).service.due()
}
