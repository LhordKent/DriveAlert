const preferenceCache = 'drivealert-browser-push'
const preferenceKey = '/drivealert-browser-push-preference'

interface Enrollment {
  uid: string
  installationId: string
}

export async function readEnrollment(): Promise<Enrollment | undefined> {
  const response = await caches.match(preferenceKey, { cacheName: preferenceCache })
  return response?.json()
}

export async function writeEnrollment(enrollment: Enrollment) {
  const cache = await caches.open(preferenceCache)
  await cache.put(preferenceKey, Response.json(enrollment))
}

export async function clearEnrollment() {
  await caches.delete(preferenceCache)
}

export function isPushDestination(path: unknown): path is string {
  return typeof path === 'string' && (path === '/requests' || /^\/drivers\/[A-Za-z0-9_-]{1,128}$/.test(path))
}

export async function showBrowserPush(registration: ServiceWorkerRegistration, data?: Record<string, string>) {
  if (!data?.recipientUid || !data.deliveryId) return
  const request = data.kind === 'TRUSTED_CONTACT_REQUEST'
  if (!request && (data.kind !== undefined || !/^[A-Za-z0-9_-]{1,128}$/.test(data.driverUid ?? ''))) return
  if ((await readEnrollment())?.uid !== data.recipientUid) return

  await registration.showNotification(request ? 'New Trusted Contact request' : 'DriveAlert Stage 3 update', {
    body: request ? 'Open DriveAlert to review the connection request.' : 'Open DriveAlert to review a shared driver alert.',
    icon: '/drivealert-logo.png',
    tag: data.deliveryId,
    silent: data.audible !== 'true',
    data: { path: request ? '/requests' : '/drivers/' + data.driverUid },
  })
}
