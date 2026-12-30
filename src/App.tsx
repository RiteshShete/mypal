import { StatusBar } from 'expo-status-bar';
import { useEffect, useState } from 'react';
import { AppState } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { db } from './data/db.ts';
import { Navigation } from './navigation/Navigation.tsx';
import { phone } from './phone.ts';
import { refresh } from './refresh.ts';
import { ProblemScreen } from './screens/ProblemScreen.tsx';

/** Before the first screen, so myPal never starts as if there were no data. */
function openData() {
  try {
    db();
    return null;
  } catch (e) {
    return String(e);
  }
}

export default function App() {
  const [problem] = useState(openData);
  useEffect(() => {
    if (problem) return;
    const go = () => { refresh().catch(console.error); };
    go();
    const tap = phone.addListener('tap', go); // a notification button or widget, while myPal is running
    const front = AppState.addEventListener('change', (state) => { if (state === 'active') go(); });
    return () => { tap.remove(); front.remove(); };
  }, [problem]);
  return (
    <SafeAreaProvider>
      <StatusBar style="auto" />
      {problem ? <ProblemScreen problem={problem} /> : <Navigation />}
    </SafeAreaProvider>
  );
}
