/// <reference lib="webworker" />
import { initializeApp } from 'firebase/app'
import { getMessaging, onBackgroundMessage } from 'firebase/messaging/sw'
import { firebaseConfig } from './config'
import { isPushDestination, readEnrollment, showBrowserPush } from './browserPushDelivery'

const worker = globalThis as unknown as ServiceWorkerGlobalScope

worker.addEventListener('install', (event) => event.waitUntil(worker.skipWaiting()))

worker.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const path = event.notification.data?.path
  if (!isPushDestination(path)) return

  event.waitUntil((async () => {
    if (!await readEnrollment()) return
    const url = new URL(path, worker.location.origin).href
    const clients = await worker.clients.matchAll({ type: 'window', includeUncontrolled: true })
    const existing = clients.find((client) => client.url === url)
    if (existing) await existing.focus()
    else await worker.clients.openWindow(url)
  })())
})

const messaging = getMessaging(initializeApp(firebaseConfig))
onBackgroundMessage(messaging, ({ data }) => showBrowserPush(worker.registration, data))
