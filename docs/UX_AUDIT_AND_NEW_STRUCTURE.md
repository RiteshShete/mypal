# myPal: UX audit and new structure

Date: 27 Dec 2026 · Audited: the Kotlin app on `gmail-connection` (same code as `main`) · Status: approved on 27 Dec 2026

This is the design blueprint for the React Native app. The build plan is in [REACT_NATIVE_MIGRATION.md](REACT_NATIVE_MIGRATION.md).

## 1. Result

**The app needs restructuring.** The features are good and most of them work well once found. The problem is where they are.

| Problem | Example |
|---|---|
| **Features with no home** | Events, Email, Workouts, Mood, Routines and Weekly review have no tab. Workouts is behind a settings row called "Workout reminders" |
| **One feature in several places** | There are two event lists and two different pages for the same event |
| **Today tries to show everything** | Up to 12 sections. The same task can appear three times |
| **One word, several meanings** | "Learning" and "Plan" each mean three or four things |
| **Work gets lost** | Rotating the phone returns you to Today. Swiping a sheet away discards what you typed |

**The fix:** four tabs that give every feature one home (Today, Plan, Library, You), and one assistant button instead of a microphone plus an Ask tab. No database change is needed.

The restructuring happens in the React Native app. Moving the Kotlin screens first would mean building them twice.

## 2. How the app is built today

```mermaid
flowchart TD
  subgraph Outside["While the app is closed"]
    Share["Share screen"]
    Widgets["4 widgets"]
    Notif["Notification buttons"]
    Alarms["Alarms and background jobs"]
  end
  subgraph App["While the app is open"]
    Root["AppRoot: 19 state variables decide which screen shows"]
    Screens["Screens: about 6,900 lines"]
  end
  Rules["Rules: about 4,600 lines"]
  DB[("app.db: 20 tables")]
  Prefs[("Preferences")]
  AI["On-device AI, optional"]
  Gmail["Gmail, read-only"]
  Root --> Screens
  Screens --> Rules
  Screens -- "17 files skip the rules" --> DB
  Widgets --> DB
  Share --> DB
  Notif --> Rules
  Alarms --> Rules
  Rules --> DB
  Rules --> Prefs
  Rules --> AI
  Rules --> Gmail
```

| Strength | Weakness |
|---|---|
| Everything stays on the phone | No real navigation system, which causes most of the "lost my place" problems |
| Works without the AI model | 17 screen files read and write the database directly |
| Rules are well tested (272 tests) | About 50 rules are written inside screens, so some exist twice and disagree |
| Reminders, widgets and sharing work while the app is closed | The reminder design depends on Android and can't work on iPhone |

## 3. Where things are today

```mermaid
flowchart LR
  Bar(["Bottom bar"]) --> Today & Inbox & Tasks & Ask
  Mic(["Mic button"]) --> Voice["Voice commands"]
  Today --> Rhythm["Insights, routines and your week"] --> Weekly["Weekly review"]
  Today --> Bell["Reminders"]
  Today -- "scheduled days only" --> Workouts
  Today --> Mood["Mood history"]
  Today --> EventB["Event page A"]
  Inbox --> Chip["Events chip"] --> EventsList["Events screen"] --> EventB
  Chip --> EventA["Event page B"]
  Tasks --> Todo["To-do"] & Learning
  Avatar(["Avatar"]) --> Settings["Profile and settings"]
  Settings --> Gmail["Gmail: jobs, bills, travel, interview prep"]
  Settings --> WR["Workout reminders"] --> Workouts
  Settings --> NotifS["Notifications"] --> Mood
  NotifS --> Bell
  NotifS --> Centre["Notification centre"]
  Widget(["Widget only"]) --> SaveLink["Save a link"]
```

## 4. Findings

**Seen** means reproduced in the running app. **Code** means found by reading the code.

### High: lost work, wrong information or dead ends
| # | Problem | Rule broken | Checked |
|---|---|---|---|
| 1 | Rotating the phone on Inbox, Tasks or Ask returns to Today | Keep the user's place | Seen |
| 2 | Back on Inbox, Tasks or Ask closes the app instead of going to Today | User control | Seen |
| 3 | Swiping a sheet away discards everything typed, with no warning. Worst case: the evening reflection, with four text fields | Error prevention | Code |
| 4 | Switching tabs clears the Inbox search, the open item and a half-typed question | Keep the user's place | Code |
| 5 | The Tasks card on Today says "0 of 3" and "Nothing due today" together | Show the true status | Seen |
| 6 | Without the AI model, saved items say "Analysing" forever, "Analyse now" does nothing, and Ask still shows the model's name | Show the true status | Seen, except "Analyse now" (Code) |
| 7 | Search looks only in the current filter. An event searched under Learning gives "No saved item matches that" | Show the true status | Code |
| 8 | "Not interested" on an event and "Mark handled" on an email act at once, with no undo | Undo | Code |
| 9 | Learning tasks, workouts, check-ins, time blocks, activities and reminders are deleted with no confirmation or undo | Undo | Code |
| 10 | Editing a logged workout erases its rating | Protect data | Code |
| 11 | Skipping a block promises "You can bring it back from the day's timeline". Nothing in the app can | Keep promises | Code |
| 12 | Correcting an event's date always sets a time (9:00 AM unless changed) and removes the end time | Protect data | Code |
| 13 | Task checkboxes and several switches have no name for screen readers | Accessibility (WCAG 4.1.2) | Code |
| 14 | An event follow-up notification opens the learning list, not the event | Match expectations | Code |
| 15 | Saving a link is impossible inside the app. Only the widget can | Core task must be findable | Seen |

### Medium: slower, confusing or inconsistent
| # | Problem | Checked |
|---|---|---|
| 16 | The same task shows in Top 3, in "Your day", and in "Up next" if it has a reminder | Seen in the first two |
| 17 | Task, learning and email notifications open a list, not the item | Code |
| 18 | The microphone understands commands and Ask understands questions. Neither passes to the other | Code |
| 19 | Email sits inside settings, and Back from it goes to settings even if you came from Today | Code |
| 20 | "Reminders" can be edited but has no history. "Notification centre" has history but can't be edited | Code |
| 21 | The "Workout reminders" switch appears in three places. Turning it off also hides the workout from Today | Code |
| 22 | Workouts has no Start button and doesn't show a running workout. Only the widget, notification and time blocks can start one | Code |
| 23 | Workout suggestions come from three places using different rules | Code |
| 24 | Evening check-in and "Reflect on the day" edit the same record with different questions | Code |
| 25 | With another day selected, Today still shows today's tasks, workout and picks | Code |
| 26 | Date pickers ignore the current value, and "Next" does nothing until a date is chosen | Code |
| 27 | Status labels look and sound like buttons but do nothing | Code |
| 28 | "Nothing saved yet" shows briefly while saved items load | Seen |
| 29 | Changing week is swipe-only, and multi-select is long-press only | Code |
| 30 | The empty Learning screen says to tap a "plan icon" that doesn't exist | Code |
| 31 | "Rescan for events" and "Fill missing details (AI)" are maintenance tools in an everyday list | Seen |

### Low
- To-do / Learning tabs are 40 dp high. Android recommends at least 48 dp.
- Selected sources in Ask are hard to tell apart from unselected ones (grey on white).
- Long reflections are cut at 1,000 characters without a message.

## 5. The new structure

### Principles
1. **Every feature has one home.** Other screens may link to it, but never copy it.
2. **Tabs hold content. Settings hold only settings.**
3. **Today shows what to do now**, each thing once.
4. **One word, one meaning.**
5. **myPal suggests, you decide.** Nothing changes until you agree. This already works and stays.

### New map
```mermaid
flowchart LR
  Bar(["Bottom bar"]) --> Today & Plan & Library & You
  Btn(["Assistant button, on every tab"]) --> Assistant["Assistant: speak or type, commands and questions"]
  Today --> Top3["Top 3"] & Day["Your day"] & Check["Check-in"] & ForYou["For you"]
  Plan --> PT["Tasks"] & PE["Events"]
  Library --> LS["Saved"] & LL["Learning"] & LE["Email"]
  You --> YW["Weekly review"] & YM["Mood"] & YO["Workouts"] & YR["Routines"] & YI["Interests"]
  You --> Gear["Settings"]
  Bell(["Bell, on Today and Plan"]) --> Rem["Reminders: coming up, history, fix problems"]
```

| Tab | The question it answers |
|---|---|
| **Today** | What should I do now? |
| **Plan** | What is coming, and when? |
| **Library** | What came in, and what am I learning from it? |
| **You** | How am I doing, and what should change? |
| **Assistant** | Can you do this for me, or tell me? |

**Why not five tabs plus a button?** Six targets across a small phone makes each one narrow, and Ask and the microphone are both "the assistant" to a user.

### Every feature and its place

**Today**
| Feature | Now | New place | Change |
|---|---|---|---|
| Top 3 | Below the check-in, suggestion and email cards | First section | Overdue and due-today tasks beyond three show as one line: "2 more due today" |
| Your day: time blocks, activities, timer | Below Top 3 and Up next | Second section | Also shows timed tasks, events, workouts and reminders, once each. Tapping one opens that item |
| Check-in | Large card near the top | One row, third | Shrinks to a single line once done |
| Suggestions, email alerts, learning picks, event picks | Five separate sections | "For you", last | At most one suggestion or alert, then the number of picks you chose |
| Week strip | Swipe only | Same place | Adds arrows and a "Today" button. Another day shows only that day |
| Tasks card, Up next, Workout, Your events, handled list | Separate sections | Removed | Their content is in the sections above or in its own tab |

**Plan**
| Feature | Now | New place | Change |
|---|---|---|---|
| To-dos | Tasks › To-do | Plan › Tasks | Reminder shown on each row |
| Events list | Inbox chip, plus a separate Events screen | Plan › Events | One list: Saved, Upcoming, Past |
| Event page | Two different pages | One page | Has everything from both, in groups: details, your status, reminders, preparation, reflection |
| Add an event by hand | Not possible | Plan › Events › New event | New |
| Reminders and Notification centre | Bell, Up next, and two places in settings | Bell › Reminders | One screen. Problems such as "Notifications are off" show at the top |

**Library**
| Feature | Now | New place | Change |
|---|---|---|---|
| Saved items and search | Inbox | Library › Saved | Search covers everything except Trash |
| Share from another app | Share menu | Same | No change |
| Save a link | Widget only | Library › Save a link, assistant, widget | Now possible in the app |
| Learning plan | Tasks › Learning | Library › Learning | Each item links to what it came from. Deleting can be undone |
| Email: jobs, meetings, bills, travel, subscriptions | Settings › Gmail | Library › Email | Handled items can be undone and seen again |
| Interview prep | Settings › Gmail | The job's page in Library › Email | Also linked from Your day before the interview |
| Trash | Inbox chip | Library menu | No change to the rules |
| Rescan, fill missing details | Inbox › Events | Runs by itself after saving; manual versions in Settings › On-device AI | Less clutter |

**You**
| Feature | Now | New place | Change |
|---|---|---|---|
| Name and goal | Settings › Profile | Top of You | Tap to edit |
| Weekly review, this week, earlier weeks, learned patterns | Two screens behind a text link | You › Weekly review | One screen, one weekly note |
| Suggestions | Today, Life Rhythm and Workouts, with separate rules | You › Weekly review; the top one also on Today | One list, one set of rules |
| Mood history | Today link, Settings › Notifications | You › Mood | Can add a missed check-in |
| Evening check-in and "Reflect on the day" | Two forms, one record | One evening check-in | Mood and energy first, written questions optional |
| Workouts | Settings › Workout reminders | You › Workouts | Adds Start and shows a running workout. A finished workout is logged once, everywhere |
| Routines | Fifth section of Life Rhythm | You › Routines | No change to how they work |
| Experiments | Life Rhythm | Inside the routine they change | Easier to understand in context |
| Interests | Settings | You › Interests | No change |

**Assistant**
| Feature | Now | New place | Change |
|---|---|---|---|
| Voice commands | Mic button | Assistant button | Still listens straight away, still asks before changing anything |
| Ask | Tab | Same button | Speak or type. If it isn't clear, it offers "Ask this" or "Add as a task" |
| Answer sources | Opens the web link | Opens the saved item | Email is offered only when Gmail is connected |

**Settings** (gear on You)
| Setting | Now | Change |
|---|---|---|
| Appearance | Own page | Chosen directly in the list |
| Notifications, check-in times, quiet hours, lock screen | One page, about 25 controls | Grouped into When, What and How. One switch per type, no duplicates |
| Suggestions on Today; home city | Two pages | One "Suggestions" group |
| Gmail | Mixed with email content | Connect, sync and disconnect only |
| On-device AI | Last page | Own page with import progress. Linked from the assistant when the model is missing |
| Benchmark | Developer tools | Removed |

**Outside the app**
| Feature | Change |
|---|---|
| Today widget | Tapping the card opens Today, not Tasks |
| Quick capture, Mood and Workout widgets | Same design. "Ask" and "Speak" open the assistant |
| Notifications | Each opens its exact item. Same button words everywhere: Complete, Snooze, Reschedule |

## 6. Journeys, before and after

Taps from opening the app, not counting typing. The new numbers come from the design, and will be checked in the built app.

| Goal | Now | New | New path |
|---|---|---|---|
| Save a link in the app | Impossible | 4 | Library › Save a link › Paste › Save |
| Add a task | 4 | 3 | Plan › New task › Save |
| Add a task by voice | 3 | 3 | Assistant › Continue › Add task |
| Ask a question by voice | Impossible | 2 | Assistant › Ask this |
| Ask a typed question | 3 | 3 | Assistant › field › Send |
| See all events | 3 | 2 | Plan › Events |
| Find a saved event by search | 4 | 3 | Library › search › result |
| Log a workout on a rest day | 4 | 3 | You › Workouts › Done |
| Open the weekly review | 2, after two long scrolls | 2, no scrolling | You › Weekly review |
| See job emails | 2, through settings | 2 | Library › Email |
| Find out why a reminder didn't come | 3, plus a long scroll | 1 | Bell |
| See mood history | 1 | **2** | You › Mood |
| Open a settings page | 2 | **3** | You › gear › page |

The last two get one tap longer. That is the cost of removing settings and history links from everyday screens.

### Main loop: from saving to improving
```mermaid
flowchart LR
  A["Share or save"] --> B["Library: saved at once"]
  B --> C["Understood later: topic, date, summary"]
  C --> D{"What is it?"}
  D -- "Something to learn" --> E["Today: For you"]
  D -- "An event" --> F["Plan: Events"]
  E -- "You choose: Plan to learn" --> G["Library: Learning"]
  F -- "You choose: Save or Register" --> H["Your day, with reminders"]
  G --> H
  H --> I["Done, with a short reflection"]
  I --> J["You: Weekly review"]
  J -- "Better suggestions" --> E
```

### Assistant
```mermaid
flowchart LR
  A["Tap the button"] --> B["Listening, or type"]
  B --> C{"What was said?"}
  C -- "A command" --> D["Shows what it will do"] --> E["You confirm"] --> F["Done, with Undo"]
  C -- "A question" --> G["Answer, with sources you can open"]
  C -- "Not clear" --> H["Ask this, or Add as a task"]
```

### Reminder
```mermaid
flowchart LR
  A["Task, event, workout or check-in"] --> B["Planned in advance: quiet hours, level and status applied"]
  B --> C["Phone shows it"]
  C -- "Tap" --> D["That exact item"]
  C -- "Complete or Snooze" --> E["Saved without opening the app"]
  C --> F["Bell: history"]
```

## 7. One word, one meaning

| Use | For | Instead of |
|---|---|---|
| **Library** | Everything saved | Inbox, learning inbox, your library, saved items |
| **Learning** | Items you planned to learn | The Inbox filter for all non-events, the settings page name |
| **Task** | Something to do | To-do |
| **Block** | Time set aside in Your day | Plan time, plan it |
| **Check-in** | Mood and energy, morning or evening | Reflect on the day |
| **Reflect** | Looking back on something learned or attended | Three different forms |
| **Snooze** | Remind me again later | Remind later |
| **Complete** | Finish a task | Completed, Done |
| **Pin to Today** | Keep an event on Today | Add to Today, which sometimes created a task |
| **Assistant** | Speaking or typing to myPal | Ask, Talk to the assistant |

## 8. Rules for every screen

1. **Place:** tabs keep their scroll, search and drafts. Back goes to where you came from, then to Today, then closes the app.
2. **Typing:** closing a form with unsaved text asks first, or keeps a draft.
3. **Undo:** every delete, dismiss, complete and "handled" can be undone. Only permanent deletion asks for confirmation.
4. **States:** every list has loading, empty, error and "not set up yet" versions, and the empty one offers the next step.
5. **Buttons:** only things you can tap look like buttons. One main action per screen, in the same position on every form.
6. **Targets:** at least 48 dp on Android and 44 pt on iPhone. Every gesture also has a visible button.
7. **Accessibility:** every control has a name, colour is never the only signal, and layouts survive large text.
8. **Dates:** pickers start at the current value. A date without a time stays without one.
9. **Both phones:** every screen has a visible way back, since iPhone has no back button.

## 9. Keep as it is

- Save first, understand later. A failed save keeps the text.
- Every suggestion says why, and nothing changes without agreement.
- Voice: editable text, a preview, a confirmation, then undo.
- One-tap workout logging and the two-choice check-in.
- Honest wording: "Not in the announcement", "Nothing is registered for you", "Nothing certain yet".
- Trash with a day countdown.
- Email plans you can preview, tick and undo. Interview notes that save themselves.
- Quiet hours and check-ins that can't conflict.
- Mood answers never shown on the home screen.
- The current look: colours, fonts, mood faces, cards and icons.

## 10. Not checked

- Dark mode, large text, screen readers and landscape layout in the running app.
- Email screens with real data. They were reviewed in code only.
- A real phone. The running app was checked on an emulator with sample data and no AI model.
- Real users. These findings come from the code, the running app and common UX rules, not from user tests.
