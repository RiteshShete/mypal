import assert from 'node:assert/strict';
import { test } from 'node:test';
import type { Db } from './db.ts';
import { migrate } from './schema.ts';
import { kotlinDb, testDb } from './testDb.ts';

/** Every table's columns, keys and indexes, as SQLite itself describes them. */
const structure = (db: Db) => {
  const tables = db.getAllSync<{ name: string }>("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name").map((t) => t.name);
  return Object.fromEntries(tables.map((t) => {
    const indexes = db.getAllSync<{ name: string; unique: number }>(`PRAGMA index_list(${t})`).map((i) => [i.name, i.unique, db.getAllSync(`PRAGMA index_info(${i.name})`)]);
    return [t, { columns: db.getAllSync(`PRAGMA table_info(${t})`), links: db.getAllSync(`PRAGMA foreign_key_list(${t})`), indexes }];
  }));
};
const state = (db: Db) => ({ tables: structure(db), room: db.getAllSync('SELECT * FROM room_master_table'), version: db.getFirstSync('PRAGMA user_version') });

test('a new install has the same tables as the Kotlin app', () => {
  const db = testDb();
  migrate(db);
  assert.deepEqual(state(db), state(kotlinDb(23)));
});

for (const version of [19, 20, 21, 22, 23]) {
  test(`version ${version} becomes 23 and keeps the user's data`, () => {
    const db = kotlinDb(version);
    db.execSync(`
      INSERT INTO todos VALUES ('t', 'Pay rent', 'by card', 1766000000000, 1, 3, NULL, 0, 1, 2);
      INSERT INTO resources (id, originalShareText, contentType, processingStatus, createdAt, updatedAt, isArchived, isDismissed) VALUES ('r', 'https://a.b', 'article', 'complete', 1, 2, 0, 0);
      INSERT INTO reminders VALUES ('todo:t', NULL, 't', 'todo', 'Pay rent', NULL, 1766000000000, 1, NULL, 1);`);
    if (version > 19) db.execSync("INSERT INTO email_account VALUES ('a@b.c', 'secret', 7, 5, 1, NULL)");
    const before = ['todos', 'resources', 'reminders'].map((t) => db.getAllSync(`SELECT * FROM ${t}`));
    migrate(db);
    assert.deepEqual(state(db), state(kotlinDb(23)));
    assert.deepEqual(['todos', 'resources', 'reminders'].map((t) => db.getAllSync(`SELECT * FROM ${t}`)), before);
    // the account stays connected; its email is read again, because older versions stored less of it
    if (version > 19) assert.deepEqual({ ...db.getFirstSync('SELECT address, uidValidity FROM email_account')! }, { address: 'a@b.c', uidValidity: version === 23 ? 7 : 0 });
  });
}

test('a file from an unknown version is left alone', () => {
  for (const version of [18, 24]) {
    const db = testDb();
    db.execSync(`CREATE TABLE todos (id TEXT); PRAGMA user_version = ${version}`);
    assert.throws(() => migrate(db), new RegExp(`version ${version}`));
    assert.deepEqual(Object.keys(structure(db)), ['todos']);
  }
});

test('a failed update changes nothing', () => {
  const db = kotlinDb(20);
  db.execSync('ALTER TABLE emails RENAME TO other'); // makes the step from 20 fail
  const before = state(db);
  assert.throws(() => migrate(db));
  assert.deepEqual(state(db), before);
});
