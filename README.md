# myPal

[![Android CI](https://github.com/RiteshShete/mypal/actions/workflows/android.yml/badge.svg)](https://github.com/RiteshShete/mypal/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/RiteshShete/mypal)](https://github.com/RiteshShete/mypal/releases/latest)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84)

A personal assistant for Android that keeps your day, tasks, habits and learning in one place, and runs its AI **on the phone**. Your tasks, moods and activity history are stored locally and are never sent to an external AI service.

> **This branch rebuilds myPal in React Native, for Android and iPhone.** The new app is at the top level, and the released Kotlin app is in `kotlin/`. Everything below describes the Kotlin app until the new one replaces it.
>
> - [New structure](docs/UX_AUDIT_AND_NEW_STRUCTURE.md): where each feature goes, and why
> - [Build plan](docs/REACT_NATIVE_MIGRATION.md): steps, design and risks
> - [Building for iPhone](docs/IPHONE_BUILD.md): from this repository to Xcode
>
> To run the new app on Android: `npm ci`, then `npx expo prebuild -p android`, then `npm run android`. On Windows, use a short folder such as `C:\mypal`.

## Download and install

1. Download **`mypal-1.0.0.apk`** from the [latest release](https://github.com/RiteshShete/mypal/releases/latest) on your phone.
2. Open it. If Android asks, allow your browser or file manager to **install unknown apps**.
3. Open myPal. Everything works straight away except the AI features (summaries and Ask), which need the model below.

### Add the AI model (optional, 584 MB)

The model is Google's **Gemma 3 1B**, which runs entirely on the phone. Its licence requires each user to accept it, so myPal can't ship it inside the app.

1. Open the [model page on Hugging Face](https://huggingface.co/litert-community/Gemma3-1B-IT), sign in (a free account), and accept the Gemma licence.
2. Download **`Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm`** from the *Files* tab: [direct link](https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm?download=true) (works once you've accepted the licence).
3. In myPal, go to **Profile → App settings → Import model file** and pick the downloaded file. The app checks the file's size and checksum before using it.
4. When it says **Ready**, you can delete the downloaded copy to free space.

A phone with 4 GB of RAM or more is recommended for the AI features.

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
- The app uses the internet only to fetch link previews for items you share or save and, if you connect it, to read your Gmail inbox directly from Google.
- **Gmail (optional, Profile → Gmail)** connects with a Google app password over IMAP. myPal opens the inbox read-only. It reads the subjects of about the last 6 months and, for mail of the last 60 days that could be useful, the text (at most 400 emails a sync), all on the phone and never attachments. It sorts them with a small model trained on invented examples (`kotlin/app/src/main/resources/mail/training.tsv`) and with what you move by hand; neither leaves the phone. It keeps only the useful emails' sender, subject, date, the sentence a date came from, a place, a price, a video call link and, for jobs, the company and outcome, never the full text. Answers in Ask that come from email are encrypted too; your questions are not. These and the app password are encrypted with a key held by the phone. Tasks, plans, interview notes, saved items and alerts made from an email are stored like any other, unencrypted. Disconnecting deletes the stored email details, Ask's answers from email, alerts and the app password, but not what you added. An app password itself allows full mail access, so remove it in your Google account when you stop using it. Tapping Directions or Check the route sends the place to your Maps app or browser.

## Tech stack
- Kotlin 2.4, Jetpack Compose (Material 3)
- Room (database), WorkManager (background work), Glance (widgets)
- LiteRT-LM 0.20.1 (on-device model)
- jsoup (link previews), JavaMail for Android (Gmail over IMAP)
- minSdk 24, targetSdk 37, Java 11

## Building from source

### Requirements
- A recent Android Studio (JDK 17 or newer), with Android SDK 37 installed.
- An Android phone or emulator running Android 7.0 (API 24) or later.
- For the AI features: about 600 MB free on the phone. A real device with 4 GB+ RAM is recommended; an emulator works, but slowly.

### Build and run
```bash
git clone https://github.com/RiteshShete/mypal.git
cd mypal/kotlin
./gradlew installDebug        # Windows: gradlew.bat installDebug
```
Or open the `kotlin` folder in Android Studio and press **Run**. The app ID is `com.riteshshete.mypal`.

To add the model to a development build, use **Import model file** as above, or push it with adb:
```bash
adb push Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm /data/local/tmp/
adb shell run-as com.riteshshete.mypal mkdir -p files/models
adb shell run-as com.riteshshete.mypal cp /data/local/tmp/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm files/models/
adb shell rm /data/local/tmp/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm
```

### Release builds
`./gradlew assembleRelease` signs the APK only when these are set in your **user** Gradle properties (`~/.gradle/gradle.properties`), never in the repo:
```properties
MYPAL_KEYSTORE=/path/to/release.jks
MYPAL_KEYSTORE_PASSWORD=...
MYPAL_KEY_ALIAS=...
MYPAL_KEY_PASSWORD=...
```
Without them, the release build is produced unsigned.

### Permissions the app asks for
| Permission | Why |
|---|---|
| Notifications | Reminders and check-ins |
| Alarms & reminders (exact alarms) | Reminders at the exact minute; optional |
| Microphone | Voice entry; optional, and you can type instead |
| Start at boot | Re-arm reminders after a restart |

## Tests
Run these in `kotlin/`.
```bash
./gradlew testDebugUnitTest            # unit tests (rules, scheduling, widgets data, voice parsing, insights)
./gradlew connectedDebugAndroidTest    # database migrations and DAO tests; needs a device or emulator
```
GitHub Actions runs the unit tests and a debug build on every push to `main` and on every pull request.

## Project layout
```
kotlin/app/src/main/java/com/example/myapplication/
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
kotlin/app/schemas/  exported Room database schemas (used by migration tests)
docs/           design notes, reports, benchmark, font licences
.github/        CI workflow, issue and pull-request templates
```

## Documentation
- [CHANGELOG](CHANGELOG.md): what changed in each release
- [CONTRIBUTING](CONTRIBUTING.md): how to report issues and work on the code
- [SECURITY](SECURITY.md): how to report a security problem privately
- [Product context and research](docs/PRODUCT_CONTEXT_AND_RESEARCH.md)
- [Original implementation plan](docs/ANDROID_AI_LEARNING_ASSISTANT_IMPLEMENTATION_PLAN.md)
- [Implementation and regression test report](docs/IMPLEMENTATION_REPORT.md)
- [On-device model benchmark](docs/DEVICE_MODEL_BENCHMARK.md)
- [Font licences](docs/FONT_LICENSES.md)

## Licence
Copyright © 2026 Ritesh Shete. All rights reserved.

The source is public for reference. No licence is granted to copy, modify or redistribute it. The Gemma model is not part of this repository; it is governed by Google's [Gemma Terms of Use](https://ai.google.dev/gemma/terms).
