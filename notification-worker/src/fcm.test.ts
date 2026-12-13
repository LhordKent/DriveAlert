import { describe, expect, it, vi } from 'vitest'
import { contentFor, sendFcm } from './fcm'
import type { Env, StageRecord } from './types'

vi.mock('./auth', () => ({ serviceAccessToken: async () => 'test-access' }))

const transition: StageRecord = {
  id: 'record-1',
  driverUid: 'driver-1',
  type: 'STAGE_3_TRANSITION',
  periodStartedAtMs: 1_000_000,
  uploadedAtMs: 1_001_000,
}

describe('notification policy', () => {
  it('gives request pushes a browser-only type and expiry', async () => {
    const fetch = vi.fn<typeof globalThis.fetch>().mockResolvedValue(new Response(null, { status: 200 }))
    vi.stubGlobal('fetch', fetch)
    try {
      const env = { FIREBASE_PROJECT_ID: 'test' } as Env
      await sendFcm(env, 'web-token', null, 'contact', contentFor('Alex', [transition]), 'request-1')
      const { message } = JSON.parse(String(fetch.mock.calls[0][1]?.body))
      expect(message).toMatchObject({
        token: 'web-token',
        data: { kind: 'TRUSTED_CONTACT_REQUEST', recipientUid: 'contact', deliveryId: 'request-1' },
        webpush: { headers: { TTL: '900' } },
      })
      expect(message.data).not.toHaveProperty('driverUid')
      expect(message).not.toHaveProperty('android')
    } finally {
      vi.unstubAllGlobals()
    }
  })

  it('makes a fresh transition audible and high priority', () => {
    expect(contentFor('Alex', [transition])).toMatchObject({ audible: true, priority: 'HIGH' })
  })

  it('keeps a fresh persistence update silent and normal priority', () => {
    expect(contentFor('Alex', [{ ...transition, type: 'STAGE_3_PERSISTENCE' }])).toMatchObject({ audible: false, priority: 'NORMAL' })
  })

  it('collapses a delayed or multi-record group into one audible summary', () => {
    const result = contentFor('Alex', [
      { ...transition, uploadedAtMs: transition.periodStartedAtMs + 6 * 60_000 },
      { ...transition, id: 'record-2', periodStartedAtMs: transition.periodStartedAtMs + 60_000 },
    ])
    expect(result).toMatchObject({ audible: true, priority: 'HIGH' })
    expect(result.body).toContain('2 Stage 3 updates')
  })

  it('labels a delayed event in Manila time', () => {
    const periodStartedAtMs = Date.parse('2026-12-01T02:00:00Z')
    const result = contentFor('Alex', [{ ...transition, periodStartedAtMs, uploadedAtMs: periodStartedAtMs + 360_000 }])
    expect(result.body).toContain('10:00 AM Manila time')
    expect(result.body).not.toContain('2:00 AM')
  })

  it('labels both dates when the summary crosses midnight in Manila', () => {
    const first = Date.parse('2026-12-01T15:59:00Z')
    const last = Date.parse('2026-12-01T16:01:00Z')
    const result = contentFor('Alex', [
      { ...transition, periodStartedAtMs: first, uploadedAtMs: last },
      { ...transition, id: 'record-2', periodStartedAtMs: last, uploadedAtMs: last },
    ])
    expect(result.body).toContain('Dec 1, 11:59 PM–Dec 2, 12:01 AM Manila time')
  })

  it('passes the delivery ID through to Android and keeps the legacy payload fields', async () => {
    const fetch = vi.fn<typeof globalThis.fetch>().mockResolvedValue(new Response(null, { status: 200 }))
    vi.stubGlobal('fetch', fetch)
    try {
      const env = { FIREBASE_PROJECT_ID: 'test' } as Env
      const text = contentFor('Alex', [transition])
      expect(await sendFcm(env, 'installation-token', 'driver', 'contact', text, 'test-delivery')).toBe('SENT')
      const [, request] = fetch.mock.calls[0]
      expect(request?.signal).toBeInstanceOf(AbortSignal)
      expect(JSON.parse(String(request?.body))).toEqual({
        message: {
          token: 'installation-token',
          data: { driverUid: 'driver', recipientUid: 'contact', deliveryId: 'test-delivery',
            title: text.title, body: text.body, audible: 'true' },
          android: { priority: 'HIGH' },
        },
      })
    } finally {
      vi.unstubAllGlobals()
    }
  })
})
