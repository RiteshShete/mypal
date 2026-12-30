import { parseShared, type Shared } from '../rules/share.ts';
import type { Db } from './db.ts';
import { retime, setDone } from './tasks.ts';

/** What happened outside the app: in a widget, on a notification or in the share menu. Written by Swift and Kotlin, one file each. */
export type Tap = { at: number } & (
  | { type: 'done'; id: string; done: boolean }
  | { type: 'snooze'; id: string; until: number }
  | ({ type: 'share' } & Shared)
  | { type: 'open'; link: string }
);

/** Puts one tap into the database. [name] is its file's, so a file that is read twice still adds one item. */
export function applyTap(db: Db, tap: Tap, name: string) {
  if (tap.type === 'done') setDone(db, tap.id, tap.done, tap.at);
  if (tap.type === 'snooze') retime(db, tap.id, tap.until);
  if (tap.type === 'share') {
    const item = parseShared(tap);
    if (item) db.runSync(`INSERT OR IGNORE INTO resources (id, originalShareText, canonicalUrl, title, contentType, processingStatus, createdAt, updatedAt, isArchived, isDismissed, enrichmentStatus)
      VALUES (?, ?, ?, ?, ?, 'pending', ?, ?, 0, 0, ?)`, [name, item.text, item.url, item.title, item.type, tap.at, tap.at, item.url ? 'pending' : 'skipped']);
  }
}
