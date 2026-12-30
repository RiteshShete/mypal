import { atHour, dayLabel, dayStart, timeLabel } from './dates.ts';

/** A row of the table todos. SQLite has no true and false, so yes is 1. */
export type Task = {
  id: string; title: string; notes: string | null; dueAt: number | null; dueHasTime: number; priority: number;
  completedAt: number | null; onToday: number; createdAt: number; updatedAt: number;
};

export const HIGH = 3;
const REMINDER_HOUR = 9; // a due date without a time reminds at 09:00, like events

/** With a time, once that has passed; with only a date, from the next day on. */
export const isOverdue = (t: Task, now: number) => t.dueAt !== null && t.completedAt === null && t.dueAt < (t.dueHasTime ? now : dayStart(now));

export const isDueToday = (t: Task, now: number) => t.dueAt !== null && dayStart(t.dueAt) === dayStart(now);

/** When the task's reminder is due, or null without a due date. */
export const reminderAt = (t: Task) => (t.dueAt === null || t.dueHasTime ? t.dueAt : atHour(t.dueAt, REMINDER_HOUR));

const section = (t: Task, now: number) => (isOverdue(t, now) ? 0 : t.dueAt === null ? 3 : isDueToday(t, now) ? 1 : 2);

/** Overdue first, then today, upcoming, undated; within each by due time, then highest priority, then oldest. */
export const pendingSorted = (all: Task[], now: number) =>
  all.filter((t) => t.completedAt === null).sort((a, b) =>
    section(a, now) - section(b, now) || (a.dueAt ?? 0) - (b.dueAt ?? 0) || b.priority - a.priority || a.createdAt - b.createdAt);

/** What Today shows: overdue, due today, and anything pinned to it. */
export const forToday = (all: Task[], now: number) => pendingSorted(all, now).filter((t) => t.onToday || isOverdue(t, now) || isDueToday(t, now));

/** "Today · 5:00 PM", as seen at [now]. */
export function dueLabel(t: Task, now: number) {
  if (t.dueAt === null) return null;
  const due = dayStart(t.dueAt);
  const day = due === dayStart(now) ? 'Today' : due === dayStart(now, 1) ? 'Tomorrow' : dayLabel(due);
  return t.dueHasTime ? `${day} · ${timeLabel(t.dueAt)}` : day;
}
