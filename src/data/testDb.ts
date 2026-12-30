import { readFileSync } from 'node:fs';
import { DatabaseSync, type SQLInputValue } from 'node:sqlite';
import type { Db } from './db.ts';

/** The app's database functions on Node's own SQLite, so queries and updates are tested without a phone. */
export function testDb(): Db {
  const file = new DatabaseSync(':memory:');
  file.exec('PRAGMA foreign_keys = ON');
  return {
    execSync: (sql) => file.exec(sql),
    runSync: (sql, params) => file.prepare(sql).run(...(params as SQLInputValue[])),
    getAllSync: <T>(sql: string, params: unknown[] = []) => file.prepare(sql).all(...(params as SQLInputValue[])) as T[],
    getFirstSync: <T>(sql: string, params: unknown[] = []) => (file.prepare(sql).get(...(params as SQLInputValue[])) as T | undefined) ?? null,
    withTransactionSync: (work) => {
      file.exec('BEGIN');
      try {
        work();
        file.exec('COMMIT');
      } catch (e) {
        file.exec('ROLLBACK');
        throw e;
      }
    },
  };
}

/** A database exactly as the Kotlin app creates it, from the structure that Room saved for each version. */
export function kotlinDb(version: number): Db {
  const saved = JSON.parse(readFileSync(`kotlin/app/schemas/com.example.myapplication.data.AppDatabase/${version}.json`, 'utf8')).database;
  const db = testDb();
  for (const table of saved.entities)
    for (const { createSql } of [table, ...(table.indices ?? [])]) db.execSync(createSql.replaceAll('${TABLE_NAME}', table.tableName));
  for (const sql of saved.setupQueries) db.execSync(sql);
  db.execSync(`PRAGMA user_version = ${version}`);
  return db;
}
