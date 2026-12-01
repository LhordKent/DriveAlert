import type { User } from 'firebase/auth'
import { z } from 'zod'
import { notificationWorkerOrigin } from '../lib/notificationWorker'
import { PortalError } from '../models/domain'

const device = z.object({
  id: z.string().regex(/^[A-F0-9]{12}$/),
  name: z.string().min(1),
  mainDriver: z.string().min(1),
})
const devicesPage = z.object({ devices: z.array(device), nextPageToken: z.string().nullable() })
const deviceDetails = z.object({
  device,
  drivers: z.array(z.object({ name: z.string().min(1), status: z.enum(['ACTIVE', 'PENDING']) })),
})

const sandboxPayments = z.object({
  payments: z.array(z.object({
    reference: z.string().min(1),
    driverName: z.string().min(1),
    confirmedAtMs: z.number().int(),
    amountCentavos: z.literal(50_000),
    currency: z.literal('PHP'),
    needsAttention: z.boolean(),
  })),
  nextPageToken: z.string().nullable(),
})

async function getAdminData<T>(user: User, path: string, schema: z.ZodType<T>, signal: AbortSignal): Promise<T> {
  const token = await user.getIdToken()
  const response = await fetch(new URL(path, notificationWorkerOrigin), {
    headers: { Authorization: `Bearer ${token}` },
    signal,
    redirect: 'error',
    cache: 'no-store',
  })
  if (response.status === 401 || response.status === 403) {
    throw new PortalError('permission', 'Sign in with an authorized DriveAlert admin account.')
  }
  if (response.status === 404) throw new PortalError('not-found', 'This DriveAlert device could not be found.')
  if (response.status === 400) throw new PortalError('invalid-data', 'This page is unavailable. Return to the device list to continue.')
  if (!response.ok) throw new PortalError('backend', 'Device information is temporarily unavailable.')
  return schema.parse(await response.json())
}

export const adminRepository = {
  list(user: User, pageToken: string, signal: AbortSignal) {
    const query = pageToken ? `?pageToken=${encodeURIComponent(pageToken)}` : ''
    return getAdminData(user, '/v1/admin/devices' + query, devicesPage, signal)
  },
  payments(user: User, id: string, pageToken: string, signal: AbortSignal) {
    const query = pageToken ? '?pageToken=' + encodeURIComponent(pageToken) : ''
    return getAdminData(user, '/v1/admin/devices/' + encodeURIComponent(id) + '/sandbox-payments' + query, sandboxPayments, signal)
  },
  detail(user: User, id: string, signal: AbortSignal) {
    return getAdminData(user, '/v1/admin/devices/' + encodeURIComponent(id), deviceDetails, signal)
  },
}
