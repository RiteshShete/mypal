import { reminderId, type Reminder } from '../data/tasks.ts';
import { dueLabel, HIGH, type Task } from '../rules/tasks.ts';

/** A reminder with its final words, as the phone will show it. Same fields in Swift (Planned.swift) and Kotlin (Planned.kt). */
export type Planned = {
  id: string; title: string; body: string; link: string; task: string | null; at: number;
  buttons: { id: 'done' | 'snooze'; title: string }[]; snoozeMinutes: number;
};

const MOST = 60; // iPhone keeps at most 64

export const snoozeText = (minutes: number) => (minutes % 60 ? `${minutes} min` : minutes === 60 ? '1 hour' : `${minutes / 60} hours`);

/**
 * The soonest reminders still to come.
 * shortcut: only tasks, no quiet hours, and always the same snooze; the rest comes with steps 3 and 6 of the build plan.
 */
export function planReminders(reminders: Reminder[], tasks: Task[], now: number, snoozeMinutes = 60): Planned[] {
  const open = new Map(tasks.filter((t) => t.completedAt === null).map((t) => [reminderId(t.id), t]));
  return reminders.filter((r) => open.has(r.id) && r.fireAt > now).slice(0, MOST).map((r) => {
    const task = open.get(r.id)!;
    return {
      id: r.id, title: r.title, link: 'mypal://plan', task: task.id, at: r.fireAt, snoozeMinutes,
      body: [task.dueAt === null ? 'This task is due' : `Due: ${dueLabel(task, r.fireAt)}`, ...(task.priority === HIGH ? ['high priority'] : [])].join(' · '),
      buttons: [{ id: 'done', title: 'Complete' }, { id: 'snooze', title: `Snooze ${snoozeText(snoozeMinutes)}` }],
    };
  });
}
