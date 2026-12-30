import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { dark, light } from './tokens.ts';

const luminance = (hex: string) => {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(hex.slice(i, i + 2), 16) / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const ratio = (a: string, b: string) => (Math.max(luminance(a), luminance(b)) + 0.05) / (Math.min(luminance(a), luminance(b)) + 0.05);

for (const [name, c] of [['light', light], ['dark', dark]] as const) {
  test(`${name}: text meets WCAG AA`, () => {
    const pairs: [string, string, string][] = [
      ['onPrimary', c.onPrimary, c.primary],
      ['onInk', c.onInk, c.ink],
      ...[c.background, c.surface].flatMap((bg) =>
        [c.textPrimary, c.textSecondary, c.textTertiary, c.primary, c.success, c.warning, c.error, c.ink, c.primaryTint.fg].map((fg): [string, string, string] => ['text', fg, bg])),
      ...[c.primaryTint, c.tertiaryTint, c.successTint, c.warningTint, c.errorTint, c.streak, ...Object.values(c.categories)].map((t): [string, string, string] => ['tint', t.fg, t.bg]),
      ...c.moods.map((m): [string, string, string] => ['mood face', c.onMood, m]),
    ];
    for (const [what, fg, bg] of pairs) assert.ok(ratio(fg, bg) >= 4.5, `${what} ${fg} on ${bg}: ${ratio(fg, bg).toFixed(2)}`);
  });

  test(`${name}: outlined controls are visible (WCAG 1.4.11)`, () => {
    for (const bg of [c.background, c.surface]) assert.ok(ratio(c.control, bg) >= 3, `${c.control} on ${bg}`);
  });
}

test('the Android widget has the same colours', () => {
  const kotlin = readFileSync(new URL('../../modules/phone/android/src/main/java/com/example/myapplication/widgets/TodayWidget.kt', import.meta.url), 'utf8');
  const tones = [...kotlin.matchAll(/^ {4}(\w+)\(0xFF(\w{6}), 0xFF(\w{6})\)/gm)];
  assert.equal(tones.length, 10);
  for (const [, name, day, night] of tones) assert.deepEqual([`#${day}`, `#${night}`], [light[name as 'surface'], dark[name as 'surface']], name);
});
