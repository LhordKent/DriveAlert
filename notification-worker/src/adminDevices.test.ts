import { describe, expect, it, vi } from 'vitest'
import { adminDevicesRequest } from './adminDevices'
import type { Env } from './types'

const env = { FIREBASE_PROJECT_ID: 'admin-devices-project' } as Env
const id = '123456789ABC'
const admin = async () => ({ uid: 'admin', isAdmin: true })
const firestoreRoot = `projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents`
function document(path: string, data: Record<string, string>) {
  return { name: firestoreRoot + '/' + path, fields: Object.fromEntries(Object.entries(data)
    .map(([field, stringValue]) => [field, { stringValue }])) }
}
function request(path = '', method = 'GET', origin = 'https://drivealert.web.app') {
  return new Request('https://worker.example.com/v1/admin/devices' + path, { method, headers: { origin } })
}
const ownership = document('deviceOwnership/' + id, { deviceId: id, displayName: 'North unit', ownerUserId: 'owner' })
const owner = document('users/owner', { firstName: 'Rosa', lastName: 'Reyes', suffix: 'Jr.' })

describe('read-only admin device API', () => {
  it('denies missing claims, invalid sessions, unknown origins, and writes before reading Firestore', async () => {
    const read = vi.fn()
    const signedIn = async () => ({ uid: 'ordinary-user' })
    expect((await adminDevicesRequest(request(), env, signedIn, read)).status).toBe(403)
    expect((await adminDevicesRequest(request('/' + id), env, signedIn, read)).status).toBe(403)
    expect((await adminDevicesRequest(request(), env, undefined, read)).status).toBe(401)
    expect((await adminDevicesRequest(request('', 'GET', 'https://other.example.com'), env, admin, read)).status).toBe(403)
    expect((await adminDevicesRequest(request('', 'POST'), env, admin, read)).status).toBe(405)
    expect((await adminDevicesRequest(request('/unknown'), env, admin, read)).status).toBe(400)
    expect(read).not.toHaveBeenCalled()
  })

  it('lists only device and owner labels, with a next-page token and no caching', async () => {
    const read = vi.fn()
      .mockImplementationOnce(async (url: string) => {
        const params = new URL(url).searchParams
        expect(params.get('pageToken')).toBe('saved-page')
        expect(params.getAll('mask.fieldPaths')).toEqual(['deviceId', 'ownerUserId', 'displayName'])
        return Response.json({ documents: [ownership], nextPageToken: 'next-page' })
      })
      .mockResolvedValueOnce(Response.json([{ found: owner }]))
    const response = await adminDevicesRequest(request('?pageToken=saved-page'), env, admin, read)
    expect(response.status).toBe(200)
    expect(response.headers.get('cache-control')).toBe('no-store')
    expect(response.headers.get('access-control-allow-origin')).toBe('https://drivealert.web.app')
    expect(await response.json()).toEqual({
      devices: [{ id, name: 'North unit', mainDriver: 'Rosa Reyes Jr.' }],
      nextPageToken: 'next-page',
    })
  })

  it('lists active and pending additional drivers for the selected device only', async () => {
    const member = (uid: string, status: string, ownerUid = 'owner') => ({ document: document(
      'deviceDriverAccess/' + id + '__' + uid,
      { deviceId: id, ownerUserId: ownerUid, driverUserId: uid, driverDisplayName: 'Invitation name',
        status, targetConnectionCode: 'private-code', billingMode: 'SIMULATED' },
    ) })
    const read = vi.fn()
      .mockResolvedValueOnce(Response.json(ownership))
      .mockResolvedValueOnce(Response.json([member('added', 'ACTIVE'), member('pending', 'PENDING'), member('removed', 'REMOVED'),
        member('unrelated', 'ACTIVE', 'other-owner'), member('owner', 'ACTIVE'), { readTime: '2026-11-28T00:00:00Z' }]))
      .mockResolvedValueOnce(Response.json([{ found: owner }, { found: document('users/added', { firstName: 'Alex', lastName: 'Cruz' }) }]))
    const response = await adminDevicesRequest(request('/' + id), env, admin, read)
    expect(response.status).toBe(200)
    expect(await response.json()).toEqual({
      device: { id, name: 'North unit', mainDriver: 'Rosa Reyes Jr.' },
      drivers: [{ name: 'Alex Cruz', status: 'ACTIVE' }, { name: 'Invitation name', status: 'PENDING' }],
    })
    expect(JSON.parse(read.mock.calls[2][1].body)).toEqual({
      documents: ['owner', 'added', 'pending'].map((uid) => firestoreRoot + '/users/' + uid),
      mask: { fieldPaths: ['firstName', 'middleName', 'lastName', 'suffix'] },
    })
  })

  it('requires admin authorization for the device payment history and exposes only paginated receipts', async () => {
    const path = '/' + id + '/sandbox-payments'
    const reference = '892282f0-0f5f-4e2b-9e83-beaaa598b629'
    const read = vi.fn()
    expect((await adminDevicesRequest(request(path), env, async () => ({ uid: 'driver' }), read)).status).toBe(403)
    expect(read).not.toHaveBeenCalled()
    read.mockResolvedValueOnce(Response.json(ownership)).mockImplementationOnce(async (url: string, init: RequestInit) => {
      expect(new URL(url).pathname).toContain('/deviceOwnership/' + id + ':runQuery')
      expect(JSON.parse(String(init.body)).structuredQuery).toMatchObject({
        startAt: { before: false, values: [{ integerValue: '1795910400001' },
          { referenceValue: firestoreRoot + '/deviceOwnership/' + id + '/sandboxPayments/' + reference }] },
        orderBy: [{ field: { fieldPath: 'confirmedAtMs' }, direction: 'DESCENDING' },
          { field: { fieldPath: '__name__' }, direction: 'DESCENDING' }],
        limit: 21,
      })
      return Response.json([{ document: { name: firestoreRoot + '/deviceOwnership/' + id + '/sandboxPayments/' + reference, fields: {
        reference: { stringValue: reference }, driverName: { stringValue: 'Extra driver' },
        currency: { stringValue: 'PHP' }, amountCentavos: { integerValue: '50000' },
        confirmedAtMs: { integerValue: '1795910400000' }, needsAttention: { booleanValue: true },
        secret: { stringValue: 'must not be returned' },
      } } }])
    })
    const response = await adminDevicesRequest(request(path + '?pageToken=1795910400001.' + reference), env, admin, read)
    expect(response.status).toBe(200)
    expect(await response.json()).toEqual({
      payments: [{ reference, driverName: 'Extra driver', currency: 'PHP', amountCentavos: 50_000,
        confirmedAtMs: 1795910400000, needsAttention: true }],
      nextPageToken: null,
    })
  })

  it('reports a missing device before requesting memberships', async () => {
    const read = vi.fn().mockResolvedValue(new Response(null, { status: 404 }))
    const response = await adminDevicesRequest(request('/' + id), env, admin, read)
    expect(response.status).toBe(404)
    expect(read).toHaveBeenCalledTimes(1)
  })
})

const emulator = process.env.FIRESTORE_EMULATOR_HOST
describe.skipIf(!emulator)('admin reads against the Firestore emulator', () => {
  it('uses supported projections, name lookups, and device-scoped membership queries', async () => {
    const read = (url: string, init?: RequestInit) => fetch(url.replace('https://firestore.googleapis.com', 'http://' + emulator), {
      ...init, headers: { ...init?.headers, Authorization: 'Bearer owner' },
    })
    const fixtures = [
      ownership, owner,
      document('deviceDriverAccess/' + id + '__added',
        { deviceId: id, ownerUserId: 'owner', driverUserId: 'added', driverDisplayName: 'Extra Driver', status: 'ACTIVE' }),
    ]
    try {
      for (const { name, fields } of fixtures) {
        const response = await read('https://firestore.googleapis.com/v1/' + name, {
          method: 'PATCH', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ fields }),
        })
        expect(response.ok).toBe(true)
      }
      const list = await adminDevicesRequest(request(), env, admin, read)
      expect(list.status).toBe(200)
      expect(await list.json()).toMatchObject({ devices: [{ id, mainDriver: 'Rosa Reyes Jr.' }] })
      const detail = await adminDevicesRequest(request('/' + id), env, admin, read)
      expect(detail.status).toBe(200)
      expect(await detail.json()).toMatchObject({ drivers: [{ name: 'Extra Driver', status: 'ACTIVE' }] })
    } finally {
      await Promise.all(fixtures.map(({ name }) => read('https://firestore.googleapis.com/v1/' + name, { method: 'DELETE' })))
    }
  })
})
