# myPal

A personal assistant for Android that keeps your day, tasks, habits and learning in one place, and runs its AI **on the phone**. Your tasks, moods and activity history are stored locally and are never sent to an external AI service.

## Features

### Today
- Greeting, date and week number, with a week strip.
- **Top 3** tasks and **Up next**, with a short reason for each pick.
- Tick tasks off, with undo.
- Mood check-in and today's Life Rhythm plan on the same screen.

### Tasks and learning
- To-dos with priority, due date and time, notes and an optional reminder.
- A separate **Learning** list for things you want to read, watch or study.

### Inbox and sharing
- Share a link or text from any app into myPal.
- Saved items are summarised and tagged by the on-device model in the background, and can be searched.

### Events
- Events with registration deadlines and follow-ups, and reminders for each.

### Reminders and notifications
- Separate channels for tasks, events, workouts, check-ins and learning.
- Action buttons in the notification: **Complete**, **Snooze**, **Start** and **More**.
- Notification levels (All, Balanced, Essential) and quiet hours.
- Exact alarms when the user allows them (*Alarms & reminders*); otherwise reminders arrive at about the right time.
- Survives restarts, clock changes and time-zone changes. Tasks keep their local time when you travel.

### Workouts
- Planned workout days and time, a timer, and complete / partly done / skip logging.
- A weekly view of what's done.

### Mood and energy
- Morning and evening check-ins (mood and energy, 1–5), with history.

### Life Rhythm
- **Time blocks**: plan the day by category (focus, rest, learning and more), optionally linked to a task.
- **Sessions**: record what you actually did, with pause/resume and an outcome (done, partly done, stopped).
- **Experience ratings**: presence, clarity and fulfilment, 1–5.
- **Routines**, which repeat blocks on chosen days, and **routine experiments** (try a change, see how it went).
- **Daily reflection**: what got done and what's still open.
- **Weekly review**: planned vs actual time, where the time went, how activities felt, mood and energy, routine consistency, and what was put off. Every insight shows the records behind it, and says "not enough yet" when the data is thin.
- **Suggestions**: small changes backed by your own data:
  - a better time for a routine or plan
  - moving workout reminders to when you actually work out
  - a smaller version of something you keep putting off
  - lightening an overloaded day
  - moving a task off a crowded day
  - a rest block (only when you ask for more rest)

  Each suggestion explains why. You can **Accept**, choose **Not now**, or choose **Not for me**. Nothing changes until you accept.

### Ask (on-device assistant)
- Chat about your tasks, plans, rhythm findings and saved items. Answers are generated on the phone.
- The assistant is told to use only the numbers in your data, and never to give medical advice.

### Voice
- Tap the mic and say things like "Add a task to finish my design review by Friday", "Remind me to work out tomorrow morning", "Quiet hours 10pm to 7am" or "What should I focus on today?"
- Speech is recognised on the phone, and nothing is saved until you confirm.

### Home-screen widgets
| Widget | What it does |
|---|---|
| **Today** | Top tasks with tick boxes, progress ring, add button, and the current Life Rhythm "now / next" line |
| **Mood** | Two-tap mood and energy check-in |
| **Workout** | Start, complete or cancel a workout, and the week at a glance |
| **Quick capture** | Tap to speak, add a task, save a link, or ask |

Widgets follow light and dark mode and resize. They update when you act in the app or on a notification, and they don't refresh on a timer.

## Privacy
- All data is stored on the phone, in a Room database and app preferences.
- AI runs on the phone with [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM). Mood, activity and task history are never sent to an external API.
- The app uses the internet only to fetch link previews for items you share or save.

## Tech stack
- Kotlin 2.4, Jetpack Compose (Material 3)
- Room (database), WorkManager (background work), Glance (widgets)
- LiteRT-LM 0.20.1 (on-device model)
- jsoup (link previews)
- minSdk 24, targetSdk 37, Java 11

## Setup

### Requirements
- A recent Android Studio, with Android SDK 37 installed.
- An Android phone or emulator running Android 7.0 (API 24) or later.
- For the AI features: about 600 MB free on the phone. A real device with 4 GB+ RAM is recommended; an emulator works, but slowly.

### Build and run
```bash
git clone <this-repo-url>
cd MyApplication
./gradlew installDebug        # Windows: gradlew.bat installDebug
```
Or open the folder in Android Studio and press **Run**.

### Install the on-device model (optional)
Without the model, everything works except AI summaries and Ask. To enable them:

1. Download `Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm` from the `litert-community/Gemma3-1B-IT` repository on Hugging Face. You need to accept the Gemma licence there first.
2. Copy it into the app's private storage. With a **debug** build installed:
   ```bash
   adb push Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm /data/local/tmp/
   adb shell run-as com.example.myapplication mkdir -p files/models
   adb shell run-as com.example.myapplication cp /data/local/tmp/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm files/models/
   adb shell rm /data/local/tmp/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm
   ```
3. Open **Profile**. The AI section should say "Ready". The app checks the file size (584,417,280 bytes).

### Permissions the app asks for
| Permission | Why |
|---|---|
| Notifications | Reminders and check-ins |
| Alarms & reminders (exact alarms) | Reminders at the exact minute; optional |
| Microphone | Voice entry; optional, and you can type instead |
| Start at boot | Re-arm reminders after a restart |

## Tests
```bash
./gradlew testDebugUnitTest            # unit tests (rules, scheduling, widgets data, voice parsing, insights)
./gradlew connectedDebugAndroidTest    # database migrations and DAO tests; needs a device or emulator
```

## Project layout
```
app/src/main/java/com/example/myapplication/
  ai/           on-device model: chat and analysis of saved items
  background/   WorkManager workers
  dashboard/    Today screen data (Top 3, Up next, week)
  data/         Room entities, DAOs, migrations
  events/       events and their reminders
  insights/     weekly review
  mood/         mood and energy check-ins
  profile/      preferences
  reminders/    scheduling, notifications, notification actions
  rhythm/       Life Rhythm: blocks, sessions, routines, learned patterns, suggestions
  sharing/      share-to-myPal
  todo/         tasks
  voice/        voice command parsing and planning
  widgets/      Glance home-screen widgets
  workout/      workouts
docs/           device benchmark, font licences
```

## Further reading
- `PRODUCT_CONTEXT_AND_RESEARCH.md`: product context
- `ANDROID_AI_LEARNING_ASSISTANT_IMPLEMENTATION_PLAN.md`: original plan
- `IMPLEMENTATION_REPORT.md`: Life Rhythm, widgets and regression test report
- `docs/DEVICE_MODEL_BENCHMARK.md`: on-device model performance
- `docs/FONT_LICENSES.md`: bundled fonts
