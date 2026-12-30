import { Directory, File } from 'expo-file-system';
import { useSyncExternalStore } from 'react';
import { Linking } from 'react-native';
import { db, type Db } from './data/db.ts';
import { applyTap, type Tap } from './data/taps.ts';
import { allTasks, waitingReminders } from './data/tasks.ts';
import { phone } from './phone.ts';
import { planReminders } from './reminders/plan.ts';
import { todayMoments } from './widgets/today.ts';

/** shortcut: only the Checks screen changes it; the user's own choice comes with Settings, step 6 of the build plan */
export const snooze = { minutes: 60 };

let last: Promise<void> = Promise.resolve();
let version = 0;
const watchers = new Set<() => void>();
const watch = (redraw: () => void) => {
  watchers.add(redraw);
  return () => { watchers.delete(redraw); };
};

/** Reads from the database, and again after every refresh. */
export function useData<T>(read: (db: Db) => T): T {
  useSyncExternalStore(watch, () => version);
  return read(db());
}

/**
 * Files what happened outside myPal, redraws the screens, plans the reminders and fills the widget.
 * Call it after every change. One at a time, so an older plan never replaces a newer one.
 */
export const refresh = () => (last = last.catch(() => {}).then(async () => {
  applyTaps();
  version++;
  for (const redraw of watchers) redraw();
  const tasks = allTasks(db()), now = Date.now();
  await phone.plan(JSON.stringify(planReminders(waitingReminders(db()), tasks, now, snooze.minutes)));
  await phone.showToday(JSON.stringify(todayMoments(tasks, now)));
}));

/** A file is deleted only once its tap is in the database, so stopping halfway loses nothing. */
function applyTaps() {
  const folder = new Directory(phone.sharedFolder, 'taps');
  if (!folder.exists) return;
  const files = folder.list().filter((f): f is File => f instanceof File && f.name.endsWith('.json')).sort((a, b) => (a.name < b.name ? -1 : 1));
  for (const file of files) {
    const tap = read(file);
    if (tap) applyTap(db(), tap, file.name);
    file.delete();
    if (tap?.type === 'open') void Linking.openURL(tap.link);
  }
}

/** null for a damaged file, which would otherwise hold up every later one. */
function read(file: File): Tap | null {
  try {
    return JSON.parse(file.textSync());
  } catch {
    return null;
  }
}
