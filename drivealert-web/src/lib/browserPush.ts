import type { User } from 'firebase/auth'
import { auth } from '../firebase/client'
import { usingEmulators } from '../firebase/config'
import { clearEnrollment, readEnrollment, showBrowserPush, writeEnrollment } from '../firebase/browserPushDelivery'
import workerUrl from '../firebase/browserPush.worker?worker&url'
import { notificationWorkerOrigin } from './notificationWorker'

const vapidKey = import.meta.env.VITE_FIREBASE_WEB_PUSH_VAPID_KEY
export const browserPushConfigured = !!vapidKey && !usingEmulators
export const browserPushChanged = 'drivealert-browser-push-changed'

export function browserPushSupported() {
  return window.isSecureContext && 'Notification' in window && 'PushManager' in window &&
    'serviceWorker' in navigator && 'caches' in window && 'indexedDB' in window
}

let pending = Promise.resolve<unknown>(undefined)
function withEnrollmentLock<T>(action: () => Promise<T>): Promise<T> {
  if (navigator.locks) return navigator.locks.request('drivealert-browser-push', action)
  const result = pending.then(action)
  pending = result.catch(() => {})
  return result
}

async function updateDevice(user: User, method: 'PUT' | 'DELETE', installationId: string, fcmToken?: string) {
  const path = method === 'DELETE' ? '/v1/devices/' + encodeURIComponent(installationId) : '/v1/devices'
  const idToken = await user.getIdToken()
  const response = await fetch(notificationWorkerOrigin + path, {
    method,
    headers: { authorization: 'Bearer ' + idToken, ...(fcmToken && { 'content-type': 'application/json' }) },
    body: fcmToken ? JSON.stringify({ installationId, fcmToken, supportsRequestPush: true }) : undefined,
    signal: AbortSignal.timeout(10_000),
  })
  if (!response.ok) throw new Error('Browser registration failed')
}

async function getActiveRegistration() {
  const registration = await navigator.serviceWorker.register(workerUrl, { type: 'module' })
  const script = new URL(workerUrl, window.location.href).href
  if (registration.active?.scriptURL === script && registration.active.state === 'activated') return registration
  const worker = [registration.installing, registration.waiting, registration.active].find((worker) => worker?.scriptURL === script)
  if (!worker) throw new Error('Browser notification service unavailable')

  await new Promise<void>((resolve, reject) => {
    const finish = (ready: boolean) => {
      window.clearTimeout(timer)
      worker.removeEventListener('statechange', check)
      if (ready) resolve()
      else reject(new Error('Browser notification service failed to start'))
    }
    const check = () => {
      if (worker.state === 'activated') finish(true)
      if (worker.state === 'redundant') finish(false)
    }
    const timer = window.setTimeout(() => finish(false), 10_000)
    worker.addEventListener('statechange', check)
    check()
  })
  return registration
}

async function registerBrowser(user: User, enable: boolean) {
  return withEnrollmentLock(async () => {
    const enrollment = await readEnrollment()
    if ((!enable && enrollment?.uid !== user.uid) || auth.currentUser !== user || Notification.permission !== 'granted') return false
    const { getMessaging, getToken, isSupported } = await import('firebase/messaging')
    if (!await isSupported()) throw new Error('Browser push unsupported')
    const registration = await getActiveRegistration()
    const token = await getToken(getMessaging(auth.app), { vapidKey, serviceWorkerRegistration: registration })
    if (!token || auth.currentUser !== user) return false
    const installationId = enrollment?.uid === user.uid ? enrollment.installationId : 'web:' + crypto.randomUUID()
    await updateDevice(user, 'PUT', installationId, token)
    if (auth.currentUser !== user) return false
    await writeEnrollment({ uid: user.uid, installationId })
    if (enable) window.dispatchEvent(new Event(browserPushChanged))
    return true
  })
}

export async function enableBrowserPush(user: User) {
  // Call in the click handler before awaiting setup so the browser sees the user's gesture.
  const permission = Notification.permission === 'default' ? await Notification.requestPermission() : Notification.permission
  return permission === 'granted' && registerBrowser(user, true)
}

export async function isBrowserPushEnabled(uid: string) {
  return 'caches' in window && (await readEnrollment())?.uid === uid
}

export async function disableBrowserPush(user: User) {
  if (!('caches' in window)) return
  await withEnrollmentLock(async () => {
    const enrollment = await readEnrollment()
    if (enrollment?.uid !== user.uid) return
    await clearEnrollment()
    window.dispatchEvent(new Event(browserPushChanged))
    await Promise.allSettled([
      updateDevice(user, 'DELETE', enrollment.installationId),
      (async () => {
        const registration = await navigator.serviceWorker.getRegistration(workerUrl)
        const subscription = await registration?.pushManager.getSubscription()
        await subscription?.unsubscribe()
        const notifications = await registration?.getNotifications()
        notifications?.forEach((notification) => notification.close())
      })(),
    ])
  })
}

export function startBrowserPush(user: User) {
  if (!browserPushConfigured || !browserPushSupported()) return
  let stopped = false
  let unsubscribe: (() => void) | undefined
  const refresh = () => { void registerBrowser(user, false).catch(() => {}) }
  refresh()
  window.addEventListener('online', refresh)
  void (async () => {
    const { getMessaging, isSupported, onMessage } = await import('firebase/messaging')
    if (!await isSupported() || stopped) return
    unsubscribe = onMessage(getMessaging(auth.app), async ({ data }) => {
      if (auth.currentUser !== user || Notification.permission !== 'granted') return
      const registration = await navigator.serviceWorker.getRegistration(workerUrl)
      if (registration) await showBrowserPush(registration, data)
    })
  })().catch(() => {})
  return () => {
    stopped = true
    unsubscribe?.()
    window.removeEventListener('online', refresh)
  }
}
