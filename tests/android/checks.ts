/**
 * Uses myPal on an Android emulator as a person would, with the app closed whenever that is the hard case.
 * Every step leaves a picture, so a failed run shows where it stopped. The iPhone's version is tests/iphone/Checks.swift.
 * Needs adb, and 1.0.0 and the new app signed with the same key. The five parts (update, buttons, lock, restart, ai) don't need
 * each other, and each wants an emulator without myPal, so GitHub runs them at the same time on five:
 * OLD_APK=old.apk NEW_APK=new.apk PICTURES=shots node --test --test-name-pattern=^update tests/android/checks.ts
 */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdirSync, writeFileSync } from 'node:fs';
import { afterEach, test } from 'node:test';
import { setTimeout as sleep } from 'node:timers/promises';

const APP = 'com.riteshshete.mypal';
const { OLD_APK, NEW_APK, MODEL, PICTURES } = process.env as Record<string, string>;
mkdirSync(PICTURES, { recursive: true });

/** Tries again when the emulator drops the connection, which it does most around a restart. */
function adb(...args: string[]): Buffer {
  for (let tries = 1; ; tries++) {
    try {
      return execFileSync('adb', args, { maxBuffer: 1e8, timeout: 120_000 });
    } catch (e) {
      const { status, stderr } = e as { status: number | null; stderr: Buffer };
      if (tries === 5 || !(status === 255 || /closed|offline|no devices/.test(String(stderr)))) throw e;
      execFileSync('sleep', ['3']);
    }
  }
}
const shell = (command: string) => adb('shell', command).toString();
const picture = (name: string) => writeFileSync(`${PICTURES}/${name}.png`, adb('exec-out', 'screencap -p'));

afterEach(() => assert.doesNotMatch(adb('logcat', '-d', '-b', 'events', 'am_crash:I', 'am_anr:I', '*:S').toString(), /mypal/, 'myPal crashed or froze'));

test('update from 1.0.0 keeps the tasks, the reminders and the placed widget', async () => {
  adb('install', '-g', OLD_APK); // -g allows notifications
  await addOldTask('Buy milk', 'Today', false);
  await addOldTask('Call Sam', 'Tomorrow', true);
  await addWidget();
  await find(/Buy milk/);
  picture('1-widget-in-1.0.0');

  adb('install', '-r', NEW_APK);
  await openChecks();
  await find(/^Buy milk: open$/);
  await find(/^Call Sam: open, reminder at /);
  picture('2-tasks-after-update');
  assert.match(shell('dumpsys alarm'), /ReminderAlarmReceiver/, 'the reminder is not planned');
  home();
  await find(/^Buy milk, .*Tap to mark done$/);
  picture('3-widget-after-update');
  shell('cmd uimode night yes');
  await sleep(3000);
  picture('4-widget-dark');
  shell('cmd uimode night no');
});

test('update, then a tick in the widget while myPal is closed finishes the task', async () => {
  await closeApp();
  await tap(/^Buy milk, .*Tap to mark done$/);
  await find(/^Buy milk, done/);
  picture('5-widget-ticked');
  notOpened();
  await openChecks();
  await find(/^Buy milk: done/);
  picture('6-ticked-task-done');
});

test('buttons Snooze and Complete work while myPal is closed', async () => {
  adb('install', '-g', NEW_APK);
  shell(`appops set ${APP} SCHEDULE_EXACT_ALARM allow`);
  await remind();
  await closeApp();
  await press(/^Snooze/, '7-reminder');
  await closeApp();
  await press(/^Complete$/, '8-reminder-after-snooze');
  notOpened();
  await openChecks();
  await find(/^Check \d+: done/);
  picture('9-reminder-task-done');
});

test('lock: a locked phone shows what a reminder says only if the user chose that in 1.0.0, and Complete works there', async () => {
  adb('install', '-g', NEW_APK);
  shell(`appops set ${APP} SCHEDULE_EXACT_ALARM allow`);
  shell('locksettings set-pin 1234; settings put secure lock_screen_allow_private_notifications 0');
  const reminderWhileLocked = async (shows: RegExp, name: string) => {
    await remind();
    await closeApp();
    shell('input keyevent SLEEP');
    await reminderComes();
    shell('input keyevent WAKEUP');
    await find(shows);
    picture(name);
    locked();
  };
  const locked = () => assert.match(shell('dumpsys trust'), /deviceLocked=1/, 'the phone is not locked');

  root();
  const folder = `/data/data/${APP}/shared_prefs`;
  shell(`mkdir -p ${folder}; echo '<map><boolean name="lock_details" value="true" /></map>' > ${folder}/settings.xml; chown -R $(stat -c %u:%g /data/data/${APP}) ${folder}; restorecon -R ${folder}`);
  await reminderWhileLocked(/^Check 1$/, '12-lock-screen-details');
  if (!screen().some((i) => i.text === 'Complete')) await tap(/^Expand$/);
  await tap(/^Complete$/);
  await sleep(2000);
  locked();

  shell('wm dismiss-keyguard; sleep 1; input text 1234; input keyevent ENTER; sleep 2');
  await openChecks();
  await find(/^Check 1: done/);
  shell(`am force-stop ${APP}; rm ${folder}/settings.xml`); // back to the default
  await reminderWhileLocked(/^Task reminder$/, '13-lock-screen');
  assert.ok(!screen().some((i) => /^Check \d/.test(i.text)), 'the locked phone shows what the reminder says');
});

test('restart of the phone: a reminder and the widget come back', async () => {
  adb('install', '-g', NEW_APK);
  await openChecks(); // fills the widget
  await addWidget();
  await remind();
  // Android itself, without the emulator's hardware, which didn't come back from "adb reboot". It loses every alarm and app just the same.
  root();
  adb('shell', 'stop; setprop sys.boot_completed 0; start; until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done');
  await reminderComes();
  shell('wm dismiss-keyguard');
  home();
  await find(/^Check \d+, .*Tap to mark done$/, 60);
  picture('10-after-restart');
});

test('ai: the engine on the phone answers', async () => {
  adb('install', '-g', NEW_APK);
  root();
  const files = `/data/data/${APP}/files`, model = `${files}/models/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm`;
  shell(`mkdir -p ${files}/models`);
  adb('push', MODEL, model); // a small free one, because Gemma's licence rules out a public copy
  shell(`truncate -s 584417280 ${model}; chown -R $(stat -c %u:%g /data/data/${APP}) ${files}; restorecon -R ${files}`); // Gemma's size, which myPal checks
  await openChecks();
  await tap(/^Ask the AI a question$/);
  await find(/Paris.*\(\d+ s\)$/, 120);
  picture('11-ai-answer');
});

// ---- steps

async function addOldTask(title: string, due: string, reminder: boolean) {
  await open(`-n ${APP}/com.example.myapplication.MainActivity --es open addtask`, /^Task$/);
  await tap(/^Task$/);
  shell(`input text '${title.replaceAll(' ', '%s')}'`);
  if (shell('dumpsys input_method').includes('mInputShown=true')) shell('input keyevent BACK'); // the keyboard covers the rest
  await tap(RegExp(`^${due}$`));
  if (reminder) shell(`input tap 960 ${(await find(/^Remind me when due$/)).y}`); // the switch at the end of that line
  await sleep(1000);
  picture(`0-${due}`);
  await tap(/^Save$/);
  await sleep(2000);
}

async function addWidget() {
  home();
  for (let tries = 0; tries < 3 && !screen().some((i) => i.text === 'Widgets'); tries++) {
    await sleep(2000); // a press while the Home Screen still slides in does nothing
    shell('input swipe 540 1100 540 1100 1500'); // a long press
    await sleep(1000);
  }
  await tap(/^Widgets$/);
  await tap(/^Search/);
  shell('input text myPal');
  picture('0-widget-search');
  await tap(/Today|^\d+ widgets$/); // the line under the app's name: its widgets, or how many
  await tap(/^Today widget/);
  await tap(/^Add/);
  home();
}

const openChecks = () => open(`-a android.intent.action.VIEW -d mypal://checks ${APP}`, /^Remind me in 1 minute$/);

/** Looks for the screen itself, because "am start -W" sometimes waits for ever. */
async function open(intent: string, screen: RegExp) {
  shell(`am start ${intent}`);
  await find(screen, 60);
}

async function remind() {
  await openChecks();
  await tap(/^Remind me in 1 minute$/);
  await find(/^Close myPal now/);
}

async function press(button: RegExp, name: string) {
  await reminderComes();
  shell('cmd statusbar expand-notifications');
  await find(button);
  picture(name);
  await tap(button);
  await sleep(2000);
  shell('cmd statusbar collapse');
}

async function reminderComes() {
  for (const end = Date.now() + 120_000; !/NotificationRecord.*mypal/.test(shell('dumpsys notification')); await sleep(2000)) {
    if (Date.now() > end) fail('no reminder came');
  }
}

/** As when Android needs the memory. A force stop would also remove the alarms, which no user does by accident. */
async function closeApp() {
  home();
  for (const end = Date.now() + 60_000; shell(`am kill ${APP}; pidof ${APP} || true`).trim(); await sleep(1000)) {
    if (Date.now() > end) fail('myPal is still running');
  }
}

/** Only an emulator allows this. */
function root() {
  adb('root');
  adb('wait-for-device');
}

const notOpened = () => assert.doesNotMatch(shell('dumpsys activity activities | grep ResumedActivity'), /mypal/, 'this must not open myPal');
const home = () => { shell('input keyevent HOME'); };

// ---- the screen

interface Item { text: string; x: number; y: number }

function screen(): Item[] {
  const xml = adb('exec-out', 'uiautomator dump /dev/tty').toString(); // empty while something moves
  return [...xml.matchAll(/ text="([^"]*)"[^>]* content-desc="([^"]*)"[^>]* bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/g)].map(([, text, label, left, top, right, bottom]) =>
    ({ text: text || label, x: (+left + +right) >> 1, y: (+top + +bottom) >> 1 }));
}

async function find(what: RegExp, seconds = 25): Promise<Item> {
  for (const end = Date.now() + seconds * 1000; ; await sleep(500)) {
    const items = screen(), item = items.find((i) => what.test(i.text));
    if (item) return item;
    if (Date.now() > end) fail(`not found: ${what}\n${items.map((i) => i.text).filter(Boolean).join('\n')}`);
  }
}

async function tap(what: RegExp) {
  const { x, y } = await find(what);
  shell(`input tap ${x} ${y}`);
}

function fail(why: string): never {
  picture('failed');
  const log = adb('logcat', '-d', '-b', 'all', 'AndroidRuntime:E', 'DEBUG:F', 'ActivityManager:E', '*:S').toString();
  assert.fail(`${why}\n---- crashes and freezes\n${log.slice(0, 8000)}`);
}
