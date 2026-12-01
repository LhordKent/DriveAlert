import type { DatabaseSync } from 'node:sqlite'

export function d1(db: DatabaseSync): D1Database {
  const statement = (sql: string, args: unknown[] = []) => ({
    bind: (...next: unknown[]) => statement(sql, next),
    first: async () => db.prepare(sql).get(...args) ?? null,
    all: async () => ({ results: db.prepare(sql).all(...args) }),
    run: () => db.prepare(sql).run(...args),
  })
  return {
    prepare: (sql: string) => statement(sql),
    batch: async (statements: Array<{ run: () => unknown }>) => {
      db.exec('BEGIN')
      try {
        for (const item of statements) item.run()
        db.exec('COMMIT')
      } catch (error) {
        db.exec('ROLLBACK')
        throw error
      }
      return []
    },
  } as unknown as D1Database
}
