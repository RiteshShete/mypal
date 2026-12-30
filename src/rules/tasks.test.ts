import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dueLabel, forToday, isOverdue, pendingSorted, reminderAt, type Task } from './tasks.ts';

process.env.TZ = 'Asia/Kolkata';
const at = (d: number, h = 0, m = 0) => new Date(2026, 11, d, h, m).getTime();
const now = at(15, 14);
export const task = (id: string, dueAt: number | null = null, more: Partial<Task> = {}): Task =>
  ({ id, title: id, notes: null, dueAt, dueHasTime: 0, priority: 0, completedAt: null, onToday: 0, createdAt: 1, updatedAt: 1, ...more });

// the same cases as the Kotlin app's TodoTest
test('overdue respects whether a time was set', () => {
  assert.equal(isOverdue(task('a', at(15, 13), { dueHasTime: 1 }), now), true);
  assert.equal(isOverdue(task('b', at(15, 15), { dueHasTime: 1 }), now), false);
  assert.equal(isOverdue(task('c', at(15)), now), false); // date only: due all day
  assert.equal(isOverdue(task('d', at(14)), now), true);
  assert.equal(isOverdue(task('e', at(10), { completedAt: 5 }), now), false);
  assert.equal(isOverdue(task('f'), now), false);
});

test('a date without a time reminds at nine, else at the due time', () => {
  assert.equal(reminderAt(task('a', at(16))), at(16, 9));
  assert.equal(reminderAt(task('b', at(16, 17, 30), { dueHasTime: 1 })), at(16, 17, 30));
  assert.equal(reminderAt(task('c')), null);
});

test('order is overdue, today, upcoming, undated', () => {
  const list = [task('undated'), task('later', at(20)), task('today-low', at(15), { priority: 1 }), task('overdue', at(10)), task('today-high', at(15), { priority: 3, createdAt: 2 })];
  assert.deepEqual(pendingSorted(list, now).map((t) => t.id), ['overdue', 'today-high', 'today-low', 'later', 'undated']);
});

test('today shows overdue, due today and pinned, never completed', () => {
  const list = [task('overdue', at(10)), task('today', at(15)), task('pinned', at(30), { onToday: 1 }), task('later', at(30)), task('done', at(15), { completedAt: 9, onToday: 1 })];
  assert.deepEqual(forToday(list, now).map((t) => t.id), ['overdue', 'today', 'pinned']);
});

test('due labels are relative to the moment they are read', () => {
  assert.equal(dueLabel(task('a', at(16)), now), 'Tomorrow');
  assert.equal(dueLabel(task('a', at(16)), at(16, 9)), 'Today');
  assert.match(dueLabel(task('a', at(15, 17), { dueHasTime: 1 }), now)!, /^Today · 5:00\sPM$/i);
  assert.match(dueLabel(task('a', at(19)), now)!, /^Sat 19 Dec$/);
});
