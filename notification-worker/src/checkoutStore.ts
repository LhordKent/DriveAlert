import { checkoutAccessToken } from './auth'
import type { Env } from './types'

type Scalar = string | number | boolean | null
type Fields = Record<string, Scalar>
export type CheckoutDocument = { path: string; version: string; data: Fields }
export type CheckoutWrite = { path: string; data: Fields; previous: CheckoutDocument | undefined; patch?: boolean; remove?: boolean }
export type CheckoutFilter = [field: string, op: 'EQUAL' | 'LESS_THAN_OR_EQUAL', value: Scalar]
type TransactionQuery = { collection: string; filter: CheckoutFilter; related?: (row: CheckoutDocument) => string[] }

type Value = { stringValue?: string; integerValue?: string; booleanValue?: boolean; timestampValue?: string; nullValue?: null }
type FirestoreRow = { name: string; updateTime: string; fields?: Record<string, Value> }

class TransactionConflict extends Error {}

async function requireStorageResponse(response: Response, inTransaction = false) {
  if (response.ok) return
  if (inTransaction) {
    const failure = await response.json<{ error?: { status?: string } }>().catch(() => null)
    if (['ABORTED', 'FAILED_PRECONDITION', 'ALREADY_EXISTS'].includes(failure?.error?.status ?? '')) {
      throw new TransactionConflict()
    }
  }
  throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
}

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
  transaction<T>(paths: string[], prepare: (documents: Map<string, CheckoutDocument>) => Promise<{ result: T; writes: CheckoutWrite[] }>, selection?: TransactionQuery): Promise<T>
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
    await requireStorageResponse(response, Boolean(transaction))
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
    async transaction(paths, prepare, selection) {
      for (let attempt = 0; attempt < 4; attempt++) {
        const begin = await call(':beginTransaction', { options: { readWrite: {} } })
        if (!begin.ok) throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
        const { transaction } = await begin.json<{ transaction: string }>()
        let committed = false
        try {
          const documents = await read(paths, transaction)
          if (selection) {
            const [fieldPath, op, value] = selection.filter
            const response = await call(':runQuery', { transaction, structuredQuery: {
              from: [{ collectionId: selection.collection }],
              where: { fieldFilter: { field: { fieldPath }, op, value: encode(value) } },
            } })
            await requireStorageResponse(response, true)
            const related = new Set<string>()
            for (const { document } of await response.json<Array<{ document?: FirestoreRow }>>()) {
              if (document) {
                const row = decode(document)
                documents.set(row.path, row)
                for (const path of selection.related?.(row) ?? []) {
                  if (!paths.includes(path)) related.add(path)
                }
              }
            }
            if (related.size > 0) {
              for (const [path, row] of await read([...related], transaction)) documents.set(path, row)
            }
          }
          const { result, writes } = await prepare(documents)
          if (writes.length === 0) return result
          const response = await call(':commit', {
            transaction,
            writes: writes.map(({ path, previous, data, patch, remove }) => {
              const name = root + '/' + path
              const currentDocument = previous ? { updateTime: previous.version } : { exists: false }
              if (remove) return { delete: name, currentDocument }
              const timestampFields = ['createdAt', 'requestedAt', 'acceptedAt', 'endedAt'].filter((field) => data[field] === 'SERVER_TIMESTAMP')
              const fields = Object.fromEntries(Object.entries(data).filter(([field]) => !timestampFields.includes(field))
                .map(([field, value]) => [field, encode(value)]))
              return {
                update: { name, fields },
                ...(patch ? { updateMask: { fieldPaths: Object.keys(fields) } } : {}),
                currentDocument,
                updateTransforms: timestampFields.map((fieldPath) => ({ fieldPath, setToServerValue: 'REQUEST_TIME' })),
              }
            }),
          })
          await requireStorageResponse(response, true)
          committed = true
          return result
        } catch (error) {
          if (!(error instanceof TransactionConflict) && !(error instanceof Error && error.name === 'TimeoutError')) throw error
        } finally {
          if (!committed) await call(':rollback', { transaction }).catch(() => undefined)
        }
        // Concurrent claimants can otherwise reacquire the same locks in step.
        if (attempt < 3) await new Promise((resolve) => setTimeout(resolve, 50 + Math.random() * 200 * (attempt + 1)))
      }
      throw new Error('CHECKOUT_STORAGE_UNAVAILABLE')
    },
  }
}
