import { openDatabaseSync, type SQLiteDatabase } from 'expo-sqlite';
import { phone } from '../phone.ts';
import { migrate } from './schema.ts';

/** What rules and queries need of a database. Tests use Node's own (testDb.ts). */
export type Db = {
  execSync(sql: string): void;
  runSync(sql: string, params: (string | number | null)[]): unknown;
  getAllSync<T>(sql: string, params?: (string | number | null)[]): T[];
  getFirstSync<T>(sql: string, params?: (string | number | null)[]): T | null;
  withTransactionSync(work: () => void): void;
};

let open: SQLiteDatabase | undefined;

/** The one connection to app.db. Nothing in Kotlin or Swift may open it: two copies of SQLite can corrupt a file. */
export function db(): Db {
  if (!open) {
    const file = openDatabaseSync('app.db', undefined, phone.databaseFolder);
    file.execSync('PRAGMA foreign_keys = ON'); // off by default, and needed on every connection
    migrate(file as Db);
    open = file;
  }
  return open as Db;
}
