import { readFileSync } from 'node:fs'
import { DatabaseSync } from 'node:sqlite'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { d1 } from '../tests/d1'
import type { Env } from './types'
import { pushTrustedContactRequests } from './trustedContactRequestPush'

const { googleFetch, sendFcm } = vi.hoisted(() => ({ googleFetch: vi.fn(), sendFcm: vi.fn() }))
vi.mock('./firestore', async (original) => ({ ...(await original<typeof import('./firestore')>()), googleFetch }))
vi.mock('./fcm', () => ({ sendFcm }))

const now = Date.parse('2026-12-10T12:00:00Z')
const requestedAt = now - 1000
let db: DatabaseSync
let env: Env

function invitation({ status = 'PENDING', sender = 'driver', recipient = 'contact', at = requestedAt } = {}) {
  return { document: {
    name: 'documents/trustedContactConnections/driver__' + recipient,
    fields: {
      driverUserId: { stringValue: 'driver' }, trustedContactUserId: { stringValue: recipient },
      requestedByUserId: { stringValue: sender }, status: { stringValue: status },
      requestedAt: { timestampValue: new Date(at).toISOString() },
    },
  } }
}

function recent(...rows: ReturnType<typeof invitation>[]) {
  googleFetch.mockImplementation(async () => Response.json(rows))
}

beforeEach(() => {
  db = new DatabaseSync(':memory:')
  for (const migration of ['0001_initial.sql', '0005_trusted_contact_request_push.sql']) {
    db.exec(readFileSync(new URL('../migrations/' + migration, import.meta.url), 'utf8'))
  }
  const put = db.prepare('INSERT INTO installations VALUES (?,?,?,?,?)')
  put.run('web:contact', 'contact', 'browser-token', now, now - 2000)
  put.run('web:late', 'contact', 'late-token', now, now)
  put.run('web:previous', 'contact', 'old-web-token', now, null)
  put.run('android', 'contact', 'android-token', now, null)
  put.run('web:other', 'other', 'other-token', now, now - 2000)
  env = { DB: d1(db), FIREBASE_PROJECT_ID: 'test', FIREBASE_CLIENT_EMAIL: '', FIREBASE_PRIVATE_KEY: '' }
  vi.spyOn(Date, 'now').mockReturnValue(now)
  sendFcm.mockReset().mockResolvedValue('SENT')
  googleFetch.mockReset()
})

afterEach(() => {
  vi.restoreAllMocks()
  db.close()
})

it('sends each new pending Driver invitation only once to the intended current browser', async () => {
  recent(invitation(), invitation({ status: 'APPROVED', recipient: 'other' }),
    invitation({ sender: 'other', recipient: 'other' }), invitation({ at: now - 86400_000 }))
  await Promise.all([pushTrustedContactRequests(env), pushTrustedContactRequests(env)])
  await pushTrustedContactRequests(env)
  expect(sendFcm).toHaveBeenCalledTimes(1)
  expect(sendFcm).toHaveBeenCalledWith(env, 'browser-token', null, 'contact',
    expect.objectContaining({ title: 'New Trusted Contact request' }), expect.any(String))
})

it('retries transient failures and treats a resend as a new request', async () => {
  recent(invitation())
  sendFcm.mockResolvedValueOnce('RETRY')
  await pushTrustedContactRequests(env)
  await pushTrustedContactRequests(env)
  expect(sendFcm).toHaveBeenCalledTimes(1)

  vi.mocked(Date.now).mockReturnValue(now + 120_000)
  await pushTrustedContactRequests(env)
  expect(sendFcm).toHaveBeenCalledTimes(2)
  expect(sendFcm.mock.calls[1][5]).toBe(sendFcm.mock.calls[0][5])

  recent(invitation({ at: now - 500 }))
  await pushTrustedContactRequests(env)
  expect(sendFcm).toHaveBeenCalledTimes(3)
  expect(sendFcm.mock.calls[2][5]).not.toBe(sendFcm.mock.calls[1][5])
})
