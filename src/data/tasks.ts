import { reminderAt, type Task } from '../rules/tasks.ts';
import type { Db } from './db.ts';

/** A row of the table reminders. */
export type Reminder = {
  id: string; resourceId: string | null; taskId: string | null; kind: string; title: string; offsetMinutes: number | null;
  fireAt: number; enabled: number; firedAt: number | null; createdAt: number;
};

export const allTasks = (db: Db) => db.getAllSync<Task>('SELECT * FROM todos');
export const waitingReminders = (db: Db) => db.getAllSync<Reminder>('SELECT * FROM reminders WHERE enabled = 1 AND firedAt IS NULL ORDER BY fireAt');

/** A task's reminder has a fixed id, so a task can never have two. */
export const reminderId = (task: string) => `todo:${task}`;

/** Does nothing if the task already is that way, so the same tap may arrive twice. */
export function setDone(db: Db, id: string, done: boolean, at: number) {
  const task = db.getFirstSync<Task>('SELECT * FROM todos WHERE id = ?', [id]);
  if (!task || (task.completedAt !== null) === done) return;
  db.runSync('UPDATE todos SET completedAt = ?, updatedAt = ? WHERE id = ?', [done ? at : null, at, id]);
  // the reminder of a finished task is kept, so taking the tick back brings it back if its time is still ahead
  const remind = reminderAt(task);
  if (!done && remind !== null && remind > at) retime(db, reminderId(id), remind);
}

export const retime = (db: Db, reminder: string, at: number) => db.runSync('UPDATE reminders SET fireAt = ?, firedAt = NULL, enabled = 1 WHERE id = ?', [at, reminder]);
