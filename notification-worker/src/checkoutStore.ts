import { checkoutAccessToken } from './auth'
import type { Env } from './types'

type Scalar = string | number | boolean | null
type Fields = Record<string, Scalar>
export type CheckoutDocument = { path: string; version: string; data: Fields }
export type CheckoutWrite = { path: string; data: Fields; previous: CheckoutDocument | undefined }
export type CheckoutFilter = [field: string, op: 'EQUAL' | 'LESS_THAN_OR_EQUAL', value: Scalar]

type Value = { stringValue?: string; integerValue?: string; booleanValue?: boolean; timestampValue?: string; nullValue?: null }
type FirestoreRow = { name: string; updateTime: string; fields?: Record<string, Value> }

function encode(value: Scalar): Value {
  if (typeof value === 'string') return { stringValue: value }
  if (typeof value === 'number') return { integerValue: String(value) }
  if (typeof value === 'boolean') return { booleanValue: value }
  return { nullValue: null }
}

function decode(row: FirestoreRow): CheckoutDocument {
  return {
    path: row.name.split('/documents/')[1],
    version: row.updateTime,
    data: Object.fromEntries(Object.entries(row.fields ?? {}).map(([key, value]) => [
      key, value.stringValue ?? value.booleanValue ?? value.timestampValue ?? (value.integerValue == null ? null : Number(value.integerValue)),
    ])),
  }
}

export interface CheckoutStore {
  read(paths: string[]): Promise<Map<string, CheckoutDocument>>
  query(collection: string, filters: CheckoutFilter[], order: string, limit: number): Promise<CheckoutDocument[]>
  transaction<T>(paths: string[], prepare: (documents: Map<string, CheckoutDocument>) => Promise<{ result: T; writes: CheckoutWrite[] }>): Promise<T>
}

export function firestoreCheckoutStore(
  env: Env,
  send = fetch,
  authorize = checkoutAccessToken,
): CheckoutStore {
  const root = `projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents`
  const base = 'https://firestore.googleapis.com/v1/' + root

  async function call(suffix: string, payload: object): Promise<Response> {
    const token = await authorize(env)
    return send(base + suffix, {
      method: 'POST',
      headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
      body: JSON.stringify(payload),
      signal: AbortSignal.timeout(6000),
    })
  }

  async function read(paths: string[], transaction?: string) {
    const response = await call(':batchGet', {
      documents: paths.map((path) => root + '/' + path),
      ...(transaction ? { transaction } : {}),
    })
    if (!response.ok) throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
    const rows = await response.json<Array<{ found?: FirestoreRow }>>()
    return new Map(rows.flatMap(({ found }) => found ? [[found.name.split('/documents/')[1], decode(found)]] : []))
  }

  return {
    read,
    async query(collection, filters, order, limit) {
      const conditions = filters.map(([fieldPath, op, value]) => ({ fieldFilter: { field: { fieldPath }, op, value: encode(value) } }))
      const response = await call(':runQuery', { structuredQuery: {
        from: [{ collectionId: collection }],
        where: conditions.length === 1 ? conditions[0] : { compositeFilter: { op: 'AND', filters: conditions } },
        orderBy: [{ field: { fieldPath: order }, direction: order === 'nextCheckAt' ? 'ASCENDING' : 'DESCENDING' }],
        limit,
      } })
      if (!response.ok) throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
      const rows = await response.json<Array<{ document?: FirestoreRow }>>()
      return rows.flatMap(({ document }) => document ? [decode(document)] : [])
    },
    async transaction(paths, prepare) {
      for (let attempt = 0; attempt < 4; attempt++) {
        const begin = await call(':beginTransaction', { options: { readWrite: {} } })
        if (!begin.ok) throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
        const { transaction } = await begin.json<{ transaction: string }>()
        let committed = false
        try {
          const documents = await read(paths, transaction)
          const { result, writes } = await prepare(documents)
          if (writes.length === 0) return result
          const response = await call(':commit', {
            transaction,
            writes: writes.map(({ path, previous, data }) => {
              const timestampFields = ['createdAt', 'requestedAt', 'acceptedAt'].filter((field) => data[field] === 'SERVER_TIMESTAMP')
              return {
                update: {
                  name: root + '/' + path,
                  fields: Object.fromEntries(Object.entries(data).filter(([field]) => !timestampFields.includes(field))
                    .map(([field, value]) => [field, encode(value)])),
                },
                currentDocument: previous ? { updateTime: previous.version } : { exists: false },
                updateTransforms: timestampFields.map((fieldPath) => ({ fieldPath, setToServerValue: 'REQUEST_TIME' })),
              }
            }),
          })
          if (response.ok) {
            committed = true
            return result
          }
          const failure = await response.json<{ error?: { status?: string } }>().catch(() => null)
          if (!['ABORTED', 'FAILED_PRECONDITION', 'ALREADY_EXISTS'].includes(failure?.error?.status ?? '')) {
            throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
          }
        } finally {
          if (!committed) await call(':rollback', { transaction }).catch(() => undefined)
        }
      }
      throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
    },
  }
}
