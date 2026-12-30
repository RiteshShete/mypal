import { atHour, dayLabel, dayStart, greeting, isoDay, timeLabel } from '../rules/dates.ts';
import { forToday, isDueToday, isOverdue, type Task } from '../rules/tasks.ts';

/** What the Today widget shows from [at] to [until]. Same fields in Swift (Moment.swift) and Kotlin (Moment.kt). */
export type Moment = {
  at: number; until: number; day: string; hello: string; date: string; done: number; total: number;
  tasks: { id: string; title: string; meta: string; late: boolean; tickedAt?: number; tickedOn?: string }[];
};

const DAYS = 7; // shortcut: after a week without opening myPal the widget only asks to open it
const ROWS = 8; // more than the three that fit, so the next one can take the place of a ticked one
const TICK_STAYS = 2 * 60_000; // a ticked task stays in its place this long, so a wrong tap can be undone

/** Everything the widget will show in the coming days, so it changes at midnight or at noon without myPal running. */
export function todayMoments(tasks: Task[], now: number): Moment[] {
  const end = dayStart(now, DAYS);
  const changes = new Set([now]);
  for (let d = 0; d < DAYS; d++) for (const hour of [0, 5, 12, 17]) changes.add(atHour(dayStart(now, d), hour)); // a new day, and each greeting
  for (const t of tasks) if (t.dueHasTime && t.completedAt === null) changes.add(t.dueAt! + 1); // becomes overdue
  const times = [...changes].filter((at) => at >= now && at < end).sort((a, b) => a - b).slice(0, 60);
  return times.map((at, i) => ({ at, until: times[i + 1] ?? end, ...show(tasks, at, now) }));
}

function show(tasks: Task[], at: number, now: number): Omit<Moment, 'at' | 'until'> {
  const day = isoDay(at);
  const ticked = new Map(tasks.filter((t) => t.completedAt !== null && now - t.completedAt < TICK_STAYS).map((t) => [t.id, t.completedAt!]));
  const list = forToday(tasks.map((t) => (ticked.has(t.id) ? { ...t, completedAt: null } : t)), at);
  const done = tasks.filter((t) => t.completedAt !== null && !ticked.has(t.id) && isoDay(t.completedAt) === day).length;
  return {
    day, hello: greeting(at), date: dayLabel(at), done, total: done + list.length,
    tasks: list.slice(0, ROWS).map((t) => {
      const late = isOverdue(t, at), tickedAt = ticked.get(t.id);
      return {
        id: t.id, title: t.title, late, meta: late ? 'Overdue' : t.dueHasTime && isDueToday(t, at) ? timeLabel(t.dueAt!) : 'Today',
        ...(tickedAt && { tickedAt, tickedOn: isoDay(tickedAt) }),
      };
    }),
  };
}
