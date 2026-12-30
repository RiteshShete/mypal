import { useState } from 'react';
import { ScrollView, StyleSheet } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Button } from '../components/Button.tsx';
import { Text } from '../components/Text.tsx';
import { db } from '../data/db.ts';
import { allTasks, reminderId, waitingReminders } from '../data/tasks.ts';
import { ai, askForReminders } from '../phone.ts';
import { refresh, snooze, useData } from '../refresh.ts';
import { timeLabel } from '../rules/dates.ts';
import { spacing } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';

const MINE = 'check-'; // only what this screen made is ever deleted by it

/** Tries reminders, the widget and sharing on a real phone. Goes away with step 4, when tasks have their own screens. */
export function ChecksScreen() {
  const c = useColors();
  const insets = useSafeAreaInsets();
  const [message, setMessage] = useState('');
  const tasks = useData(allTasks);
  const reminders = useData(waitingReminders);
  const saved = useData((d) => d.getAllSync<{ id: string; originalShareText: string }>('SELECT id, originalShareText FROM resources ORDER BY createdAt DESC LIMIT 5'));
  const run = (work: () => Promise<string>) => () => { work().then(setMessage, (e) => setMessage(String(e))); };

  const remind = async () => {
    if (!(await askForReminders())) return 'Reminders are off for myPal in the phone’s settings';
    const now = Date.now(), due = now + 60_000, id = MINE + now, title = `Check ${tasks.length + 1}`;
    db().withTransactionSync(() => {
      db().runSync('INSERT INTO todos VALUES (?, ?, NULL, ?, 1, 0, NULL, 1, ?, ?)', [id, title, due, now, now]);
      db().runSync("INSERT INTO reminders VALUES (?, NULL, ?, 'todo', ?, NULL, ?, 1, NULL, ?)", [reminderId(id), id, title, due, now]);
    });
    snooze.minutes = 1;
    await refresh();
    return 'Close myPal now. The reminder comes in one minute, and Snooze brings it back after one more.';
  };
  const clean = async () => {
    db().runSync('DELETE FROM reminders WHERE taskId LIKE ?', [`${MINE}%`]);
    db().runSync('DELETE FROM todos WHERE id LIKE ?', [`${MINE}%`]);
    await refresh();
    return 'The check tasks are deleted';
  };

  const ask = async () => {
    setMessage('Thinking…');
    const start = Date.now(), answer = await ai!.ask('Answer in one short sentence.', 'What is the capital of France?');
    return `${answer.trim()} (${Math.round((Date.now() - start) / 1000)} s)`;
  };

  return (
    <ScrollView style={{ backgroundColor: c.background }} contentContainerStyle={[styles.screen, { paddingBottom: insets.bottom + spacing.lg }]}>
      <Text color={c.textSecondary}>For testing until tasks have their own screens. Add the Today widget to your home screen, and share something into myPal from another app.</Text>
      <Button title="Remind me in 1 minute" onPress={run(remind)} />
      <Button title="Delete the check tasks" onPress={run(clean)} />
      {ai && <Button title="Ask the AI a question" onPress={run(ask)} />}
      {message !== '' && <Text accessibilityLiveRegion="polite">{message}</Text>}
      <Text variant="title" accessibilityRole="header">Tasks</Text>
      {tasks.length === 0 && <Text color={c.textSecondary}>None</Text>}
      {tasks.map((t) => {
        const next = reminders.find((r) => r.taskId === t.id);
        return <Text key={t.id}>{`${t.title}: ${t.completedAt ? 'done' : 'open'}${next ? `, reminder at ${timeLabel(next.fireAt)}` : ''}`}</Text>;
      })}
      <Text variant="title" accessibilityRole="header">Saved</Text>
      {saved.length === 0 && <Text color={c.textSecondary}>None</Text>}
      {saved.map((r) => <Text key={r.id} numberOfLines={2}>{r.originalShareText}</Text>)}
    </ScrollView>
  );
}

const styles = StyleSheet.create({ screen: { padding: spacing.lg, gap: spacing.md } });
