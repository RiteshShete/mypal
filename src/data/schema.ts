/**
 * The structure of app.db. It is the Kotlin app's, unchanged: an update keeps all data, and until the release a Kotlin build
 * must still be able to open the file (docs/REACT_NATIVE_MIGRATION.md, section 6). schema.test.ts compares the two.
 */
import type { Db } from './db.ts';

const VERSION = 23;
const OLDEST = 19; // 1.0.0, the first public release

/** The Kotlin app refuses to open a file whose hash isn't the one of its own version. */
const ROOM = `
CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT);
INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '77411b44b2d0c63c825a6aded32706f5');
PRAGMA user_version = ${VERSION};`;

/** STEPS[19] takes a version 19 file to 20, and so on. */
const STEPS: Record<number, string> = {
  19: `
CREATE TABLE IF NOT EXISTS email_account (address TEXT NOT NULL, secret TEXT NOT NULL, uidValidity INTEGER NOT NULL, lastUid INTEGER NOT NULL, lastSyncAt INTEGER NOT NULL, lastError TEXT, PRIMARY KEY(address));
CREATE TABLE IF NOT EXISTS emails (messageId TEXT NOT NULL, uid INTEGER NOT NULL, sender TEXT NOT NULL, subject TEXT NOT NULL, receivedAt INTEGER NOT NULL, PRIMARY KEY(messageId));`,
  // emails are read again from Gmail, so nothing of the user's is lost
  20: `
DROP TABLE emails;
CREATE TABLE IF NOT EXISTS emails (messageId TEXT NOT NULL, uid INTEGER NOT NULL, sender TEXT NOT NULL, subject TEXT NOT NULL, receivedAt INTEGER NOT NULL, kind TEXT NOT NULL, dueAt INTEGER,
  dueHasTime INTEGER NOT NULL DEFAULT 0, endAt INTEGER, sure INTEGER NOT NULL DEFAULT 1, evidence TEXT, link TEXT, handled INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(messageId));
UPDATE email_account SET uidValidity = 0;`,
  21: `
ALTER TABLE emails ADD COLUMN place TEXT;
ALTER TABLE emails ADD COLUMN amount TEXT;
CREATE TABLE IF NOT EXISTS interview_notes (company TEXT NOT NULL, text TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(company));
UPDATE email_account SET uidValidity = 0;`,
  22: `
ALTER TABLE emails ADD COLUMN status TEXT;
ALTER TABLE emails ADD COLUMN company TEXT;
ALTER TABLE emails ADD COLUMN moved INTEGER NOT NULL DEFAULT 0;
UPDATE email_account SET uidValidity = 0;`,
};

/** Creates or updates the tables. All or nothing: if a step fails, the file stays as it was. */
export function migrate(db: Db) {
  const from = db.getFirstSync<{ user_version: number }>('PRAGMA user_version')!.user_version;
  if (from === VERSION) return;
  if (from !== 0 && !(from in STEPS)) throw new Error(`This data has version ${from}. This myPal can read versions ${OLDEST} to ${VERSION}.`);
  db.withTransactionSync(() => {
    if (from === 0) db.execSync(TABLES);
    else for (let v = from; v < VERSION; v++) db.execSync(STEPS[v]);
    db.execSync(ROOM);
  });
}

/** Version 23 for a new install. */
const TABLES = `
CREATE TABLE IF NOT EXISTS resources (
  id TEXT NOT NULL, originalShareText TEXT NOT NULL, canonicalUrl TEXT, title TEXT, contentType TEXT NOT NULL, sourceApp TEXT, processingStatus TEXT NOT NULL,
  createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, isArchived INTEGER NOT NULL, isDismissed INTEGER NOT NULL, description TEXT, publisher TEXT, thumbnailUrl TEXT,
  enrichmentStatus TEXT NOT NULL DEFAULT 'skipped', enrichmentAttempts INTEGER NOT NULL DEFAULT 0, aiSummary TEXT, topicsJson TEXT, keyPointsJson TEXT,
  analysisBasis TEXT, analysisAttempts INTEGER NOT NULL DEFAULT 0, feedback TEXT, snoozedUntil INTEGER, deletedAt INTEGER, PRIMARY KEY(id));
CREATE TABLE IF NOT EXISTS interests (
  topic TEXT NOT NULL, weight REAL NOT NULL, evidenceCount INTEGER NOT NULL, positiveFeedbackCount INTEGER NOT NULL, negativeFeedbackCount INTEGER NOT NULL,
  lastUpdatedAt INTEGER NOT NULL, isUserPinned INTEGER NOT NULL, isUserMuted INTEGER NOT NULL, PRIMARY KEY(topic));
CREATE TABLE IF NOT EXISTS chat_messages (
  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, role TEXT NOT NULL, text TEXT NOT NULL, sourcesJson TEXT, createdAt INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS learning_tasks (
  id TEXT NOT NULL, resourceId TEXT, title TEXT NOT NULL, resourceUrl TEXT, status TEXT NOT NULL, consumed INTEGER NOT NULL, understood INTEGER NOT NULL,
  applied INTEGER NOT NULL, takeaway TEXT, applyNote TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, completedAt INTEGER, PRIMARY KEY(id));
CREATE TABLE IF NOT EXISTS events (
  resourceId TEXT NOT NULL, kind TEXT NOT NULL, name TEXT, description TEXT, organiser TEXT, speakersJson TEXT, startDate TEXT, endDate TEXT, startTime TEXT,
  endTime TEXT, timeZone TEXT, venue TEXT, city TEXT, format TEXT, registrationUrl TEXT, registrationDeadline TEXT, ticketPrice TEXT, audience TEXT, sourceUrl TEXT,
  confidence TEXT NOT NULL, missingJson TEXT NOT NULL, statusFlag TEXT, detectedAt INTEGER NOT NULL, userSet INTEGER NOT NULL DEFAULT 0, attendance TEXT,
  reflLearned TEXT, reflTakeaways TEXT, reflApply TEXT, reflNext TEXT, reflectedAt INTEGER, focusDay TEXT, focusWeek TEXT, PRIMARY KEY(resourceId),
  FOREIGN KEY(resourceId) REFERENCES resources(id) ON DELETE CASCADE);
CREATE TABLE IF NOT EXISTS reminders (
  id TEXT NOT NULL, resourceId TEXT, taskId TEXT, kind TEXT NOT NULL, title TEXT NOT NULL, offsetMinutes INTEGER, fireAt INTEGER NOT NULL, enabled INTEGER NOT NULL,
  firedAt INTEGER, createdAt INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(resourceId) REFERENCES resources(id) ON DELETE CASCADE);
CREATE INDEX IF NOT EXISTS index_reminders_resourceId ON reminders (resourceId);
CREATE TABLE IF NOT EXISTS todos (
  id TEXT NOT NULL, title TEXT NOT NULL, notes TEXT, dueAt INTEGER, dueHasTime INTEGER NOT NULL, priority INTEGER NOT NULL, completedAt INTEGER, onToday INTEGER NOT NULL,
  createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id));
CREATE TABLE IF NOT EXISTS workout_slots (
  dayOfWeek INTEGER NOT NULL, minutes INTEGER NOT NULL, PRIMARY KEY(dayOfWeek));
CREATE TABLE IF NOT EXISTS workout_sessions (
  id TEXT NOT NULL, date TEXT NOT NULL, status TEXT NOT NULL, type TEXT, durationMin INTEGER, timeMinutes INTEGER, notes TEXT, loggedAt INTEGER NOT NULL, focus INTEGER,
  clarity INTEGER, fulfilment INTEGER, ratingNote TEXT, enjoyment INTEGER, energyAfter INTEGER, PRIMARY KEY(id));
CREATE INDEX IF NOT EXISTS index_workout_sessions_date ON workout_sessions (date);
CREATE TABLE IF NOT EXISTS mood_entries (
  date TEXT NOT NULL, slot TEXT NOT NULL, mood INTEGER NOT NULL, energy INTEGER NOT NULL, note TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL,
  PRIMARY KEY(date, slot));
CREATE TABLE IF NOT EXISTS reminder_log (
  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, reminderId TEXT NOT NULL, kind TEXT NOT NULL, title TEXT NOT NULL, state TEXT NOT NULL, dueAt INTEGER NOT NULL,
  at INTEGER NOT NULL, detail TEXT);
CREATE INDEX IF NOT EXISTS index_reminder_log_reminderId ON reminder_log (reminderId);
CREATE INDEX IF NOT EXISTS index_reminder_log_at ON reminder_log (at);
CREATE TABLE IF NOT EXISTS time_blocks (
  id TEXT NOT NULL, date TEXT NOT NULL, startMin INTEGER NOT NULL, endMin INTEGER NOT NULL, title TEXT NOT NULL, category TEXT NOT NULL, linkType TEXT, linkId TEXT,
  linkTitle TEXT, routineId TEXT, notes TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, skipped INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(id),
  FOREIGN KEY(routineId) REFERENCES routines(id) ON DELETE SET NULL);
CREATE INDEX IF NOT EXISTS index_time_blocks_date ON time_blocks (date);
CREATE INDEX IF NOT EXISTS index_time_blocks_routineId ON time_blocks (routineId);
CREATE TABLE IF NOT EXISTS activity_sessions (
  id TEXT NOT NULL, blockId TEXT, startAt INTEGER NOT NULL, endAt INTEGER, pausedAt INTEGER, pausedMs INTEGER NOT NULL DEFAULT 0, title TEXT NOT NULL,
  category TEXT NOT NULL, linkType TEXT, linkId TEXT, linkTitle TEXT, outcome TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL,
  pauses TEXT NOT NULL DEFAULT '', focus INTEGER, clarity INTEGER, fulfilment INTEGER, ratingNote TEXT, enjoyment INTEGER, energyAfter INTEGER, PRIMARY KEY(id),
  FOREIGN KEY(blockId) REFERENCES time_blocks(id) ON DELETE SET NULL);
CREATE INDEX IF NOT EXISTS index_activity_sessions_blockId ON activity_sessions (blockId);
CREATE INDEX IF NOT EXISTS index_activity_sessions_startAt ON activity_sessions (startAt);
CREATE TABLE IF NOT EXISTS daily_reflections (
  date TEXT NOT NULL, wentWell TEXT, drained TEXT, tomorrow TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(date));
CREATE TABLE IF NOT EXISTS routines (
  id TEXT NOT NULL, title TEXT NOT NULL, category TEXT NOT NULL, startMin INTEGER NOT NULL, endMin INTEGER NOT NULL, daysMask INTEGER NOT NULL, linkType TEXT,
  linkId TEXT, linkTitle TEXT, active INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id));
CREATE TABLE IF NOT EXISTS routine_experiments (
  id TEXT NOT NULL, routineId TEXT, routineTitle TEXT NOT NULL, change TEXT NOT NULL, startDate TEXT NOT NULL, endDate TEXT, status TEXT NOT NULL, resultNote TEXT,
  createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(routineId) REFERENCES routines(id) ON DELETE SET NULL);
CREATE INDEX IF NOT EXISTS index_routine_experiments_routineId ON routine_experiments (routineId);
CREATE TABLE IF NOT EXISTS weekly_insights (
  weekStart TEXT NOT NULL, summary TEXT NOT NULL, generatedAt INTEGER NOT NULL, userNote TEXT, PRIMARY KEY(weekStart));
CREATE TABLE IF NOT EXISTS email_account (
  address TEXT NOT NULL, secret TEXT NOT NULL, uidValidity INTEGER NOT NULL, lastUid INTEGER NOT NULL, lastSyncAt INTEGER NOT NULL, lastError TEXT, PRIMARY KEY(address));
CREATE TABLE IF NOT EXISTS emails (
  messageId TEXT NOT NULL, uid INTEGER NOT NULL, sender TEXT NOT NULL, subject TEXT NOT NULL, receivedAt INTEGER NOT NULL, kind TEXT NOT NULL, dueAt INTEGER,
  dueHasTime INTEGER NOT NULL DEFAULT 0, endAt INTEGER, sure INTEGER NOT NULL DEFAULT 1, evidence TEXT, link TEXT, handled INTEGER NOT NULL DEFAULT 0, place TEXT,
  amount TEXT, status TEXT, company TEXT, moved INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(messageId));
CREATE TABLE IF NOT EXISTS interview_notes (
  company TEXT NOT NULL, text TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(company));`;
