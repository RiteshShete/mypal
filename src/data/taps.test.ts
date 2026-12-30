import assert from 'node:assert/strict';
import { test } from 'node:test';
import { planReminders } from '../reminders/plan.ts';
import { todayMoments } from '../widgets/today.ts';
import { migrate } from './schema.ts';
import { applyTap } from './taps.ts';
import { allTasks, waitingReminders } from './tasks.ts';
import { testDb } from './testDb.ts';

process.env.TZ = 'Asia/Kolkata';
const at = (d: number, h = 0, m = 0) => new Date(2026, 11, d, h, m).getTime();
const now = at(15, 14);

/** Rent is due today at 17:00 with high priority, Call today without a time, Later in five days. Rent and Later have reminders. */
function home() {
  const db = testDb();
  migrate(db);
  const add = (id: string, due: number, hasTime: number, priority = 0) => db.runSync('INSERT INTO todos VALUES (?, ?, NULL, ?, ?, ?, NULL, 0, 1, 1)', [id, id, due, hasTime, priority]);
  add('Rent', at(15, 17), 1, 3); add('Call', at(15), 0); add('Later', at(20), 0);
  for (const [id, fireAt] of [['Later', at(20, 9)], ['Rent', at(15, 17)]] as const) db.runSync("INSERT INTO reminders VALUES (?, NULL, ?, 'todo', ?, NULL, ?, 1, NULL, 1)", [`todo:${id}`, id, id, fireAt]);
  const plan = (when = now) => planReminders(waitingReminders(db), allTasks(db), when, 60);
  const widget = (when = now) => todayMoments(allTasks(db), when);
  return { db, plan, widget };
}

test('reminders are planned soonest first, with their final words', () => {
  const [rent, later] = home().plan();
  assert.equal(rent.id, 'todo:Rent');
  assert.match(rent.body, /^Due: Today · 5:00\sPM · high priority$/i);
  assert.deepEqual(rent.buttons.map((b) => b.title), ['Complete', 'Snooze 1 hour']);
  assert.deepEqual([later.at, later.body], [at(20, 9), 'Due: Today']); // as it reads on that day
});

test('Complete outside the app: done, no reminder, and taken back with the reminder', () => {
  const { db, plan } = home();
  applyTap(db, { type: 'done', id: 'Rent', done: true, at: now }, 'a');
  applyTap(db, { type: 'done', id: 'Rent', done: true, at: now + 5 }, 'a'); // the same file read twice
  assert.equal(allTasks(db).find((t) => t.id === 'Rent')!.completedAt, now);
  assert.deepEqual(plan().map((r) => r.id), ['todo:Later']);
  applyTap(db, { type: 'done', id: 'Rent', done: false, at: now + 60_000 }, 'b');
  assert.deepEqual(plan().map((r) => r.id), ['todo:Rent', 'todo:Later']);
});

test('Snooze moves the reminder and nothing else', () => {
  const { db, plan } = home();
  applyTap(db, { type: 'snooze', id: 'todo:Rent', until: at(15, 18), at: at(15, 17) }, 'a');
  assert.equal(plan(at(15, 17))[0].at, at(15, 18));
  assert.equal(allTasks(db).find((t) => t.id === 'Rent')!.dueAt, at(15, 17));
});

test('a shared item is saved once, however often its file is read', () => {
  const { db } = home();
  for (let i = 0; i < 2; i++) applyTap(db, { type: 'share', texts: [], links: ['https://example.com/'], said: ['Example'], at: now }, 'a.json');
  applyTap(db, { type: 'share', texts: [' '], links: [], said: [], at: now }, 'b.json');
  assert.deepEqual(db.getAllSync('SELECT title, canonicalUrl, enrichmentStatus FROM resources').map((r) => ({ ...(r as object) })), [{ title: 'Example', canonicalUrl: 'https://example.com/', enrichmentStatus: 'pending' }]);
});

test('the widget changes by itself: overdue at 17:00, a new day at midnight', () => {
  const moments = home().widget();
  const seen = (when: number) => moments.find((m) => m.at <= when && when < m.until)!;
  assert.deepEqual(seen(now).tasks.map((t) => t.id), ['Call', 'Rent']); // without a time it counts from the start of the day
  assert.deepEqual(seen(at(15, 17, 1)).tasks.map((t) => [t.id, t.meta]), [['Rent', 'Overdue'], ['Call', 'Today']]);
  assert.deepEqual(seen(at(16, 8)).tasks.map((t) => [t.id, t.meta]), [['Call', 'Overdue'], ['Rent', 'Overdue']]);
  assert.deepEqual([seen(at(20, 8)).total, seen(at(20, 8)).hello, seen(at(20, 8)).day], [3, 'Good morning', '2026-12-20']);
  assert.equal(seen(at(22, 0)), undefined); // planned for a week, then the widget asks to open myPal
  assert.ok(seen(at(21, 23, 59)));
});

test('a ticked task keeps its place for two minutes, then only counts', () => {
  const { db, widget } = home();
  applyTap(db, { type: 'done', id: 'Call', done: true, at: now }, 'a');
  const [first] = widget(now + 60_000);
  assert.deepEqual([first.tasks.map((t) => [t.id, t.tickedOn]), first.done, first.total], [[['Call', '2026-12-15'], ['Rent', undefined]], 0, 2]);
  const [later] = widget(now + 121_000);
  assert.deepEqual([later.tasks.map((t) => t.id), later.done, later.total], [['Rent'], 1, 2]);
});
