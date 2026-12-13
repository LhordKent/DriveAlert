import { readFileSync } from 'node:fs'
import { DatabaseSync } from 'node:sqlite'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Env } from './types'
import { d1 } from '../tests/d1'

const { lookupConnections } = vi.hoisted(() => ({ lookupConnections: vi.fn() }))
vi.mock('./auth', () => ({
  verifyFirebaseToken: async (authorization: string | null) => ({ uid: authorization?.slice('Bearer '.length) ?? '' }),
}))
vi.mock('./firestore', () => ({
  readStageRecord: async (_env: Env, driverUid: string, recordId: string) => ({
    id: recordId, driverUid, type: 'STAGE_3_TRANSITION',
    periodStartedAtMs: recordId === 'newer' ? 20_000 : 10_000, uploadedAtMs: 21_000,
  }),
  approvedConnections: lookupConnections,
}))
const sendFcm = vi.fn()
vi.mock('./fcm', async (importOriginal) => ({ ...(await importOriginal<typeof import('./fcm')>()), sendFcm: (...args: unknown[]) => sendFcm(...args) }))

const { default: worker } = await import('./index')

let db: DatabaseSync
let env: Env
const request = (uid: string, method: string, path: string, body?: unknown) => worker.fetch(new Request(`https://worker.test${path}`, {
  method,
  headers: { authorization: `Bearer ${uid}`, 'content-type': 'application/json' },
  body: body === undefined ? undefined : JSON.stringify(body),
}), env)
const dispatch = (group = 'group-1', recordIds = ['record-1']) => request('driver', 'POST', '/v1/stage3-notifications',
  { dispatchGroupId: group, batchId: group + ':0', chunkIndex: 0, chunkCount: 1, recordIds })

const register = (token = 'token-1') => request('contact', 'PUT', '/v1/devices',
  { installationId: 'install-1', fcmToken: token })

function holdProvider() {
  let finish: (result: string) => void = () => {}
  const response = new Promise<string>((resolve) => { finish = resolve })
  sendFcm.mockReturnValueOnce(response)
  return finish
}

beforeEach(() => {
  db = new DatabaseSync(':memory:')
  db.exec('PRAGMA foreign_keys = ON')
  db.exec(readFileSync(new URL('../migrations/0001_initial.sql', import.meta.url), 'utf8'))
  db.exec(readFileSync(new URL('../migrations/0004_notification_delivery_leases.sql', import.meta.url), 'utf8'))
  db.exec(readFileSync(new URL('../migrations/0005_trusted_contact_request_push.sql', import.meta.url), 'utf8'))
  env = { DB: d1(db), FIREBASE_PROJECT_ID: 'test', FIREBASE_CLIENT_EMAIL: '', FIREBASE_PRIVATE_KEY: '' }
  sendFcm.mockReset()
  lookupConnections.mockResolvedValue([{ trustedUid: 'contact', driverName: 'Driver', approvedAtMs: 0 }])
})

it('registers an approved-origin browser for Stage 3 delivery and removes only the owner’s registration', async () => {
  const origin = 'https://drivealert.web.app'
  const browserRequest = (method: string, path: string, options?: RequestInit) => worker.fetch(new Request('https://worker.test' + path, {
    method,
    ...options,
    headers: { origin, ...options?.headers },
  }), env)
  const preflight = await browserRequest('OPTIONS', '/v1/devices')
  expect(preflight.status).toBe(204)
  expect(preflight.headers.get('access-control-allow-origin')).toBe(origin)
  expect(preflight.headers.get('access-control-allow-methods')).toBe('PUT')
  const rejected = await browserRequest('OPTIONS', '/v1/devices', { headers: { origin: 'https://other.example' } })
  expect(rejected.status).toBe(403)
  expect(rejected.headers.get('access-control-allow-origin')).toBeNull()

  const registered = await browserRequest('PUT', '/v1/devices', {
    headers: { authorization: 'Bearer contact', 'content-type': 'application/json' },
    body: JSON.stringify({ installationId: 'web:1', fcmToken: 'browser-token', supportsRequestPush: true }),
  })
  expect(registered.status).toBe(200)
  expect(registered.headers.get('access-control-allow-origin')).toBe(origin)
  expect(db.prepare("SELECT request_push_since FROM installations WHERE installation_id = 'web:1'").get())
    .toEqual({ request_push_since: expect.any(Number) })
  const deletePath = '/v1/devices/web%3A1'
  const deletePreflight = await browserRequest('OPTIONS', deletePath)
  expect(deletePreflight.headers.get('access-control-allow-methods')).toBe('DELETE')
  await browserRequest('DELETE', deletePath, { headers: { authorization: 'Bearer other' } })
  sendFcm.mockResolvedValue('SENT')
  expect((await dispatch()).status).toBe(200)
  expect(sendFcm).toHaveBeenCalledWith(env, 'browser-token', 'driver', 'contact', expect.anything(), expect.any(String))

  await browserRequest('DELETE', deletePath, { headers: { authorization: 'Bearer contact' } })
  expect((await dispatch('after-disable')).status).toBe(200)
  expect(sendFcm).toHaveBeenCalledTimes(1)
})

describe('stage 3 delivery retries', () => {
  it('stores concurrent copies of a fresh chunk once and rejects different contents', async () => {
    await register()
    sendFcm.mockResolvedValue('SENT')
    const responses = await Promise.all([dispatch(), dispatch()])
    expect(responses.every(({ status }) => status === 200 || status === 202)).toBe(true)
    expect(responses.some(({ status }) => status === 200)).toBe(true)
    expect(db.prepare('SELECT COUNT(*) AS count FROM dispatch_chunks').get()).toEqual({ count: 1 })
    expect(sendFcm).toHaveBeenCalledTimes(1)
    const different = await dispatch('group-1', ['newer'])
    expect(different.status).toBe(409)
    expect(await different.json()).toEqual({ status: 'CHUNK_CONFLICT' })
  })

  it.each(['first submission', 'pending retry'])('allows only one provider call during overlapping %s', async (kind) => {
    await register()
    if (kind === 'pending retry') {
      sendFcm.mockResolvedValueOnce('RETRY')
      expect((await dispatch()).status).toBe(202)
      sendFcm.mockClear()
    }
    sendFcm.mockResolvedValue('SENT')
    const finish = holdProvider()
    const first = dispatch()
    try {
      await vi.waitFor(() => expect(sendFcm).toHaveBeenCalledTimes(1))
      const concurrent = await dispatch()
      expect(concurrent.status).toBe(202)
      expect(sendFcm).toHaveBeenCalledTimes(1)
    } finally {
      finish('SENT')
      await first
    }
    expect((await first).status).toBe(200)
    expect((await dispatch()).status).toBe(200)
    expect(sendFcm).toHaveBeenCalledTimes(1)
  })

  it('uses the same provider delivery ID when a send has no confirmed outcome', async () => {
    await register()
    sendFcm.mockRejectedValueOnce(new Error('connection lost')).mockResolvedValue('SENT')
    expect((await dispatch()).status).toBe(202)
    expect((await dispatch()).status).toBe(200)
    expect((await dispatch('group-2')).status).toBe(200)
    const ids = sendFcm.mock.calls.map((args) => args[5])
    expect(ids[0]).toMatch(/^[0-9a-f]{64}$/)
    expect(ids[1]).toBe(ids[0])
    expect(ids[2]).not.toBe(ids[0])
  })

  it('retries after an abandoned delivery claim expires', async () => {
    await register()
    sendFcm.mockResolvedValueOnce('RETRY').mockResolvedValue('SENT')
    expect((await dispatch()).status).toBe(202)
    db.prepare("UPDATE device_deliveries SET lease_id='abandoned', lease_until=?").run(Date.now() + 60_000)
    expect((await dispatch()).status).toBe(202)
    expect(sendFcm).toHaveBeenCalledTimes(1)
    db.prepare('UPDATE device_deliveries SET lease_until=0').run()
    expect((await dispatch()).status).toBe(200)
    expect(sendFcm).toHaveBeenCalledTimes(2)
  })

  it('closes an old delivery after reapproval and still sends newer alerts', async () => {
    await register()
    sendFcm.mockResolvedValueOnce('RETRY').mockResolvedValue('SENT')
    expect((await dispatch()).status).toBe(202)
    lookupConnections.mockResolvedValue([{ trustedUid: 'contact', driverName: 'Driver', approvedAtMs: 15_000 }])
    expect((await dispatch()).status).toBe(200)
    expect(sendFcm).toHaveBeenCalledTimes(1)
    expect((await dispatch('newer-group', ['newer'])).status).toBe(200)
    expect(sendFcm).toHaveBeenCalledTimes(2)
  })

  it('only sends the eligible portion of a batch after reapproval', async () => {
    await register()
    sendFcm.mockResolvedValueOnce('RETRY').mockResolvedValue('SENT')
    const mixed = () => dispatch('mixed-group', ['record-1', 'newer'])
    expect((await mixed()).status).toBe(202)
    lookupConnections.mockResolvedValue([{ trustedUid: 'contact', driverName: 'Driver', approvedAtMs: 15_000 }])
    expect((await mixed()).status).toBe(200)
    expect(sendFcm.mock.calls[0][4].title).toBe('Delayed DriveAlert records received')
    expect(sendFcm.mock.calls[1][4].title).toBe('DriveAlert Stage 3 warning')
  })

  it('keeps a replacement registration when the old token is rejected', async () => {
    await register()
    const finish = holdProvider()
    const first = dispatch()
    try {
      await vi.waitFor(() => expect(sendFcm).toHaveBeenCalledTimes(1))
      await register('token-2')
    } finally {
      finish('INVALID')
    }
    expect((await first).status).toBe(202)
    sendFcm.mockResolvedValue('SENT')
    expect((await dispatch()).status).toBe(200)
    expect(sendFcm.mock.calls[1][1]).toBe('token-2')
  })
})

describe('stage 3 dispatch with removed installations', () => {
  it('finishes a group whose pending installation was signed out', async () => {
    await request('contact', 'PUT', '/v1/devices', { installationId: 'install-1', fcmToken: 'token-1' })
    sendFcm.mockResolvedValueOnce('RETRY')
    expect((await dispatch()).status).toBe(202)

    await request('contact', 'DELETE', '/v1/devices/install-1')
    const retry = await dispatch()

    expect(retry.status).toBe(200)
    expect(sendFcm).toHaveBeenCalledTimes(1)
    expect(db.prepare("SELECT status,last_error FROM device_deliveries").get())
      .toEqual({ status: 'TERMINAL', last_error: 'INSTALLATION_REMOVED' })
  })

  it('never sends a pending delivery to another account that re-registered the installation', async () => {
    await request('contact', 'PUT', '/v1/devices', { installationId: 'install-1', fcmToken: 'token-1' })
    sendFcm.mockResolvedValueOnce('RETRY')
    expect((await dispatch()).status).toBe(202)

    await request('someone-else', 'PUT', '/v1/devices', { installationId: 'install-1', fcmToken: 'token-2' })
    const retry = await dispatch()

    expect(retry.status).toBe(200)
    expect(sendFcm).toHaveBeenCalledTimes(1)
  })

  it('still retries and then delivers to an installation that remains registered', async () => {
    await request('contact', 'PUT', '/v1/devices', { installationId: 'install-1', fcmToken: 'token-1' })
    sendFcm.mockResolvedValueOnce('RETRY').mockResolvedValueOnce('SENT')

    expect((await dispatch()).status).toBe(202)
    const retry = await dispatch()

    expect(retry.status).toBe(200)
    expect(await retry.json()).toEqual({ status: 'DELIVERED' })
    expect(sendFcm).toHaveBeenCalledTimes(2)
  })
})
