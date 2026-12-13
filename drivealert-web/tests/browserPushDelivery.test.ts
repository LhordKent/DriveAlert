import { afterEach, describe, expect, it, vi } from 'vitest'
import { clearEnrollment, isPushDestination, showBrowserPush, writeEnrollment } from '../src/firebase/browserPushDelivery'

afterEach(() => vi.unstubAllGlobals())

describe('browser push delivery', () => {
  it('shows private Stage 3 updates only for the enrolled contact', async () => {
    const entries = new Map<string, Response>()
    vi.stubGlobal('caches', {
      open: async () => ({ put: async (key: string, value: Response) => { entries.set(key, value) } }),
      match: async (key: string) => entries.get(key)?.clone(),
      delete: async () => { entries.clear() },
    })
    const showNotification = vi.fn()
    const registration = { showNotification } as unknown as ServiceWorkerRegistration
    const data = { recipientUid: 'contact', deliveryId: 'delivery', driverUid: 'driver_1', body: 'Private driver name', audible: 'true' }

    await showBrowserPush(registration, data)
    await writeEnrollment({ uid: 'contact', installationId: 'web:1' })
    await showBrowserPush(registration, { ...data, recipientUid: 'other' })
    await showBrowserPush(registration, { ...data, driverUid: '../admin' })
    expect(showNotification).not.toHaveBeenCalled()

    await showBrowserPush(registration, data)
    expect(showNotification).toHaveBeenCalledWith('DriveAlert Stage 3 update', {
      body: 'Open DriveAlert to review a shared driver alert.',
      icon: '/drivealert-logo.png',
      tag: 'delivery',
      silent: false,
      data: { path: '/drivers/driver_1' },
    })
    await clearEnrollment()
    await showBrowserPush(registration, data)
    expect(showNotification).toHaveBeenCalledTimes(1)
  })

  it('opens Requests for the enrolled contact and rejects unknown kinds and paths', async () => {
    vi.stubGlobal('caches', { match: async () => Response.json({ uid: 'contact' }) })
    const showNotification = vi.fn()
    const registration = { showNotification } as unknown as ServiceWorkerRegistration
    const data = { kind: 'TRUSTED_CONTACT_REQUEST', recipientUid: 'contact', deliveryId: 'request-1', audible: 'true' }
    await showBrowserPush(registration, { ...data, recipientUid: 'other' })
    await showBrowserPush(registration, { ...data, kind: 'unrecognized' })
    expect(showNotification).not.toHaveBeenCalled()
    await showBrowserPush(registration, data)
    expect(showNotification).toHaveBeenCalledWith('New Trusted Contact request', expect.objectContaining({ data: { path: '/requests' } }))
    expect(isPushDestination('/requests')).toBe(true)
    expect(isPushDestination('/requests/../admin')).toBe(false)
  })
})
