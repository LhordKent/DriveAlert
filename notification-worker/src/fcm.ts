import { serviceAccessToken } from './auth'
import type { Env, StageRecord } from './types'

export interface NotificationContent {
  title: string
  body: string
  audible: boolean
  priority: 'HIGH' | 'NORMAL'
}

const manilaDay = new Intl.DateTimeFormat('en-US', { timeZone: 'Asia/Manila', year: 'numeric', month: 'short', day: 'numeric' })
const manilaDate = new Intl.DateTimeFormat('en-US', { timeZone: 'Asia/Manila', month: 'short', day: 'numeric' })
const manilaTime = new Intl.DateTimeFormat('en-US', { timeZone: 'Asia/Manila', hour: 'numeric', minute: '2-digit' })
// Bound both the OAuth request and the push request within the delivery lease.
const FCM_TIMEOUT_MS = 10_000

export function contentFor(driverName: string, records: StageRecord[]): NotificationContent {
  const delayed = records.some((record) => record.uploadedAtMs - record.periodStartedAtMs > 5 * 60_000)
  if (records.length > 1 || delayed) {
    const times = records.map((record) => record.periodStartedAtMs)
    const first = Math.min(...times)
    const last = Math.max(...times)
    const separateDays = manilaDay.format(first) !== manilaDay.format(last)
    const firstLabel = separateDays ? `${manilaDate.format(first)}, ${manilaTime.format(first)}` : manilaTime.format(first)
    const lastLabel = separateDays ? `${manilaDate.format(last)}, ${manilaTime.format(last)}` : manilaTime.format(last)
    const when = firstLabel === lastLabel ? firstLabel : `${firstLabel}–${lastLabel}`
    const updates = records.length === 1 ? '1 Stage 3 update' : `${records.length} Stage 3 updates`
    return {
      title: 'Delayed DriveAlert records received',
      body: `${updates} from ${driverName}. Recorded at ${when} Manila time and synced after connectivity returned.`,
      audible: true,
      priority: 'HIGH',
    }
  }
  if (records[0].type === 'STAGE_3_TRANSITION') return {
    title: 'DriveAlert Stage 3 warning',
    body: `${driverName} reached DriveAlert’s highest warning stage after repeated or persistent warning signs.`,
    audible: true,
    priority: 'HIGH',
  }
  return {
    title: 'Warning activity continued',
    body: `DriveAlert recorded continued qualifying warning activity for ${driverName}.`,
    audible: false,
    priority: 'NORMAL',
  }
}

export async function sendFcm(
  env: Env, token: string, driverUid: string | null, recipientUid: string, content: NotificationContent, deliveryId: string,
): Promise<'SENT' | 'INVALID' | 'RETRY'> {
  const signal = AbortSignal.timeout(FCM_TIMEOUT_MS)
  const accessToken = await serviceAccessToken(env, signal)
  const response = await fetch(`https://fcm.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/messages:send`, {
    method: 'POST',
    signal,
    headers: { authorization: `Bearer ${accessToken}`, 'content-type': 'application/json' },
    body: JSON.stringify({ message: {
      token,
      data: {
        ...(driverUid === null ? { kind: 'TRUSTED_CONTACT_REQUEST' } : { driverUid }),
        recipientUid,
        deliveryId,
        title: content.title,
        body: content.body,
        audible: String(content.audible),
      },
      ...(driverUid === null ? { webpush: { headers: { TTL: '900' } } } : { android: { priority: content.priority } }),
    } }),
  })
  if (response.ok) return 'SENT'
  const body = await response.text()
  if (response.status === 404 || body.includes('UNREGISTERED') || body.includes('INVALID_ARGUMENT')) return 'INVALID'
  return 'RETRY'
}
