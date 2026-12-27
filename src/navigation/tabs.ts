import { CalendarDays, LibraryBig, ListChecks, UserRound } from 'lucide-react-native';

/** The four homes. Which feature lives where: docs/UX_AUDIT_AND_NEW_STRUCTURE.md, section 5. */
export const tabs = {
  Today: { icon: CalendarDays, empty: 'Your top 3, your day and your check-in will be here.' },
  Plan: { icon: ListChecks, empty: 'Your tasks and events will be here.' },
  Library: { icon: LibraryBig, empty: 'Everything you save, your learning and your email will be here.' },
  You: { icon: UserRound, empty: 'Your weekly review, mood, workouts, routines and settings will be here.' },
};

export type TabName = keyof typeof tabs;
export const tabNames = Object.keys(tabs) as TabName[];
