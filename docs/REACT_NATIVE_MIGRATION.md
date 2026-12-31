# myPal in React Native: build plan

Date: 27 Dec 2026 · Based on `main` at `b6e49a5` · Status: steps 1 and 2 are built and work on the Android emulator and the iPhone simulator. They still need their first run on your Mac and on a real iPhone

**Goal:** rebuild myPal in React Native. The Android app is built and tested on this Windows PC. The same code goes to GitHub, and you build the iPhone app from it in Xcode on your Mac.

The screens follow the new structure in [UX_AUDIT_AND_NEW_STRUCTURE.md](UX_AUDIT_AND_NEW_STRUCTURE.md), not the current Kotlin layout.

## 1. Decisions in this plan

| Decision | Choice | Why |
|---|---|---|
| Framework | React Native with Expo, in TypeScript | Expo creates the Xcode project from settings, which matters because the code is written on Windows |
| First release | Android | The iPhone app follows from the same code |
| iPhone code | Compiled on every push from the start | Problems show up on GitHub, not on your Mac weeks later |
| Repository | The same one, on a `react-native` branch | `main` stays releasable until the new app is ready |
| Kotlin app | Moved to `kotlin/` on that branch, deleted at release | Needed to compare results. Git history keeps it |
| Existing users | The new app updates the current one, with all data kept | Version 1.0.0 is public |
| New features | Paused, except those in the new structure | Otherwise each one is built twice |

## 2. From this PC to Xcode

```mermaid
flowchart LR
  PC["Windows PC: write code"] -- "push" --> GH["GitHub"]
  GH --> CI1["Android: tests, build, and a robot that uses the app on an emulator"]
  GH --> CI2["iPhone: build, and a robot that uses the app in a simulator"]
  GH -- "pull" --> Mac["Your Mac: create the Xcode project, open it, run"]
  Mac --> Phone["Your iPhone"]
```

**There is no `ios` folder in the repository, on purpose.** Expo creates it on the Mac from `app.json` and our own modules. Windows can't create it. This also means nobody has to repair a hand-edited Xcode project.

Full instructions are in [IPHONE_BUILD.md](IPHONE_BUILD.md). In short, on your Mac:
```
git clone -b react-native https://github.com/RiteshShete/mypal.git
cd mypal
npm ci
npm run ios
```
That opens myPal in a simulator. For your own iPhone, open `ios/myPal.xcworkspace`, choose your Apple account under Signing, choose your iPhone, and press Run. After later pulls, run the last two commands again.

| You need | Detail |
|---|---|
| Xcode | 26.3 or later. Expo SDK 58 asks for 26.4, which many Intel Macs can't have, so `scripts/older-xcode.mjs` corrects the one line of Expo's code that 26.3 refuses |
| Node.js | 22.18 or later |
| CocoaPods | Needed to install the iPhone libraries |
| iPhone | iOS 16.4 or later; iOS 17 or later to test widget buttons |
| Apple account | A free one is enough to test on your own iPhone, but the app expires after 7 days and must be installed again. TestFlight and the App Store need the paid Developer Program |

**GitHub checks are free** for this repository because it is public. GitHub's macOS 26 runner has Xcode 26.6 installed. The check builds for the simulator, so it needs no Apple account.

## 3. The first iPhone version

Sharing, widgets and Gmail are part of it. Only on-device AI waits.

| Feature | On iPhone | Built in |
|---|---|---|
| All screens, tasks, events, workouts, mood, routines, weekly review | Same code as Android | Steps 4 to 7 |
| Reminders with Complete and Snooze | Planned by the same code; our own Swift shows them and handles the buttons, also while myPal is closed | Steps 2 and 3 |
| Voice commands | Same code as Android | Step 8 |
| **Share into myPal** | Our own Swift share screen | Step 5 |
| **Gmail** | Our own Swift connection, with mail reading in shared TypeScript | Step 8 |
| **Widgets** | Our own SwiftUI versions | Step 9 |
| On-device AI | Later. It needs the 584 MB model, and Google calls its Swift version an early preview | After release |

**How they are tested:** GitHub's Mac compiles the Swift code on every push and opens the app in a simulator. Your Mac and iPhone are still needed for what a simulator can't show: background sync, real sharing from other apps, and daily use of the widgets. The test lists are in [IPHONE_BUILD.md](IPHONE_BUILD.md).

Until a feature is ready, it is hidden on iPhone, not shown broken.

## 4. System design

```mermaid
flowchart TD
  subgraph Shared["Shared TypeScript: Android and iPhone"]
    Nav["Navigation: 4 tabs, links to every item"] --> Screens
    Screens --> Rules["Rules, no phone or database code"]
    Screens --> Data["Data: the only code that opens app.db"]
    Data --> Rules
    Planner["Reminder planner"] --> Rules
    Snapshot["Widget snapshot"]
  end
  Data --> DB[("app.db")]
  Data -- "after every change" --> Planner & Snapshot
  subgraph Native["Phone code: Kotlin on Android, Swift on iPhone. Works while the app is closed"]
    Sched["Reminders and their buttons"]
    W["4 widgets"]
    Sh["Share screen"]
    G["Gmail connection and encryption"]
    AI["AI engine, Android only for now"]
  end
  Planner --> Sched
  Snapshot --> W
  Sched & W -- "taps, in a queue" --> Data
  Sh -- "shared items, in a queue" --> Data
  G -- "messages" --> Data
  AI -- "answers" --> Data
```

### Rules that keep it safe
1. **Only TypeScript opens `app.db`.** Android's built-in SQLite and the one inside `expo-sqlite` are separate copies. SQLite warns that two copies using one file in the same app can corrupt it. So Kotlin and Swift receive input and return results, and never touch the database.
2. **A tap outside the app is a small file.** A reminder button, a widget or the share screen shows its result at once and leaves one file. TypeScript puts it into the database when myPal next runs, and only then deletes the file, so nothing is lost if either side stops halfway.
3. **Screens never contain rules.** The audit found about 50 rules inside screens, and some of the copies disagree.
4. **Every item has a link**, such as `mypal://task/123`. Notifications, widgets and the assistant all use it, so each opens the exact item.
5. **No screen depends on a phone-specific module.** If a module is missing, the feature is hidden.

### Folders
```
mypal/
  app.json, package.json, package-lock.json, tsconfig.json
  src/
    rules/        tasks, events, workouts, mood, rhythm, email, voice, search, dates
    data/         schema, migrations, queries
    reminders/    planner
    widgets/      snapshot
    screens/      today, plan, library, you, assistant, settings
    components/   buttons, chips, cards, sheets, mood faces, rings
    navigation/  theme/
  modules/        our Kotlin and Swift code
    phone/        reminders, widgets, share. The iPhone share screen and widgets are in ios/targets
    ai/           Android only
    gmail/        from step 8
  tests/iphone/   a robot that uses the app in GitHub's iPhone simulator
  kotlin/         the current app, until release
```
`android/` and `ios/` are generated, so neither is stored in Git.

### Libraries
| Need | Choice | Note |
|---|---|---|
| Navigation | React Navigation | Handles tabs, back and links |
| Database | `expo-sqlite` | Can open `app.db` where it already is |
| Notifications | Our own Kotlin and Swift | When iPhone starts the closed app for a pressed button, React Native doesn't start at all, so no library that answers in TypeScript can handle it |
| Voice | `expo-speech-recognition` | On-device on both phones |
| Widgets, share, Gmail, AI on Android | Our existing Kotlin | Already works, and keeps the current look |
| Share and widgets on iPhone | Our Swift, added to the Xcode project by `@bacons/apple-targets` | Lets the Swift files live outside the generated `ios` folder |
| Gmail on iPhone | Our Swift connection | `react-native-tcp-socket` is ruled out: its Android version (6.4.5) doesn't check the mail server's name, so a password could reach an impostor |
| Icons, drawings | `lucide-react-native`, `react-native-svg` | Same icons as now |

Keeping our own AI code also keeps support for Android 7. The ready-made AI package would raise the minimum to Android 8.

## 5. Reminders

Today, an alarm wakes the app and the app then decides whether to show the reminder. iPhone doesn't allow that, so both phones get one new design:

1. The planner works out coming reminders in advance, with final text and time, after applying quiet hours, levels and event status.
2. It gives the soonest ones to the phone, staying under iPhone's limit of 64.
3. It plans again after every change, after a restart, after an update, and when the app opens.

Complete and Snooze work without React Native. Kotlin or Swift acts at once and leaves a file for the database, as described in section 4.

Android users will notice two small losses: the daily summary is written in advance, so it can be slightly out of date, and the history can't always tell "on time" from "late".

## 6. Updating the current app

| Must stay the same | Otherwise |
|---|---|
| App ID `com.riteshshete.mypal` and the release signing key | It installs as a second app, or the update is refused |
| `versionCode` higher than 1 | The update is refused |
| `app.db` in its current folder | All data is lost |
| Widget class names | Widgets disappear from the home screen |
| `MainActivity` launcher name | Some launchers drop the icon |
| Notification channel IDs | Sound choices reset |
| Keystore alias `gmail` | Gmail must be connected again |

- **Database:** 1.0.0 has version 19 and the current code has 23, so four migrations are carried over. The new structure needs no database change.
- **Way back:** the format stays at version 23 until release. If the new app has a serious problem, a Kotlin build with a higher `versionCode` can be installed over it and read the same data.
- **Preferences:** copied into the database once, on first start. The originals stay in place.
- **Your phone:** tested only by updating the existing app, after a backup, and never as a second app. Everything before that happens on the emulator.

## 7. Build order

| Step | What gets built | Done when |
|---|---|---|
| **1. Foundation** | Project, four empty tabs, theme, fonts, GitHub checks for both phones | It runs on the Android emulator, GitHub builds the iPhone version, and **you have opened it in Xcode** |
| **2. Risk check** | Open a copy of a 1.0.0 database, one planned reminder with buttons, one widget with a tap, and the AI engine. Added on the way: an early version of sharing and the Today widget on iPhone, and reminders and widgets on the lock screen | All four work on Android after the app is closed. The reminder, sharing and the widget also work on iPhone |
| **3. Rules and data** | Rules, queries, migrations, reminder planner | TypeScript gives the same answers as Kotlin on saved samples, and the 272 tests are carried over |
| **4. Plan** | Tasks, Events, one event page, Reminders | Findings 8, 12 to 14, 17, 20 and 26 are fixed |
| **5. Library** | Saved, search, Learning, Save a link, Trash, sharing on both phones | Findings 6, 7, 15, 28, 30 and 31 are fixed |
| **6. You and Settings** | Workouts, Mood, Routines, Weekly review, Interests, Settings | Findings 10, 11 and 21 to 24 are fixed |
| **7. Today** | Top 3, Your day, check-in, For you | Findings 5, 16 and 25 are fixed |
| **8. Assistant, AI and Email** | Voice, Ask and summaries (Android), Gmail on both phones | Findings 18 and 19 are fixed |
| **9. Widgets and notifications** | 4 widgets on both phones, all notification types | Each works after the app is closed and after a restart |
| **10. Release** | Update from 1.0.0 with real data, accessibility, dark mode, large text | Nothing is lost in the update |

Findings 1 to 4, 9, 27 and 29 are general rules, so every step has to meet them. Finding numbers refer to section 4 of the audit.

**After every step:** the code is pushed, all tests pass, and GitHub's robots have used the app on an Android emulator and an iPhone simulator. You can pull and look at any point.

**Step 2 is the checkpoint.** If one of the four fails, the plan changes before most of the work is done.

### Result of step 2 on Android
All on an emulator with Android 16, in the release build:
- **Data:** the update from 1.0.0 keeps tasks, their reminders and the widget on the home screen. The reminders are only planned again once myPal has been opened; step 3 changes that.
- **Reminder:** Snooze and Complete work while myPal is closed, and a planned reminder survives a restart.
- **Widget:** a tick works while myPal is closed, and the task is done when it opens.
- **AI engine:** it answers a question. This was a small free model; Google's own hasn't been tried in the new app yet.

- **Lock screen:** a phone locked with a PIN shows only "Task reminder", or the whole reminder if the user chose that in 1.0.0. Complete then works without unlocking.

### Result of step 2 on iPhone
All in a simulator of an iPhone 17 Pro, in the release build. Nothing has run on a real iPhone yet:
- **Reminder:** Snooze and Complete work while myPal is closed and don't open it. The task is done when myPal opens.
- **Sharing:** a page shared from Safari while myPal is closed is there when it opens.
- **Widget:** it can be added from the gallery, and is readable in light, dark and tinted. A tick works while myPal is closed, stops the reminder, and the task is done when myPal opens.

### Found in step 2, for later steps
- **Step 3:** plan the reminders again right after the update from 1.0.0, because the new app ignores the alarms the Kotlin app had set. Keep a reminder that came due while the phone was off, even if the user opens myPal before Android has reported the restart. Remove a task's notification when the task is completed inside myPal. Add quiet hours, the other kinds of reminders and time-zone changes.
- **Step 4:** a tapped reminder opens its own task instead of the Plan tab. The temporary Checks screen goes away.
- **Step 5:** sharing on Android.
- **Step 6:** the user's own snooze time, the permission for exact alarms, myPal's own light or dark choice for widgets, the **Details on the lock screen** switch (on iPhone a row that opens iPhone's own setting; Android already follows what was chosen in 1.0.0), and an answer on the export for people who move to a new iPhone.
- **Step 9:** Today in the other sizes and with its **+** button, and Quick capture, Mood and Workout on both phones.
- **Step 10:** a smaller Android app. Expo's automatic removal of unused code (R8) is off, as in the Kotlin app, because it broke the start, and removed code that ticking in the widget and the AI engine need. It can go back on once Glance and LiteRT-LM have rules for it and all three are tested on a phone.

### Tests
- **Comparing with Kotlin:** the Kotlin rules run on sample inputs and save their answers to files. TypeScript must match them. Dates and time zones are where a rewrite most easily goes wrong.
- **Intended differences** are listed, because the audit found bugs that shouldn't be copied, such as the lost workout rating.
- **Main journeys** from section 6 of the audit are run on the emulator, and the taps are counted.

## 8. Before starting on this PC

| Item | Now | Needed |
|---|---|---|
| Free disk space | 36 GB, but it was between 7 and 12 GB earlier the same day | About 25 GB (my estimate). React Native needs Android's native build tools (a 745 MB download before unpacking), its own packages, and large build folders |
| Memory | 16 GB. Building Android and running the emulator together used it all | GitHub builds the app and tests it on an emulator. The AI engine is tested there with a small free model, because the licence of Google's model rules out a public copy |
| Long file paths | Off in Windows | Turning it on needs administrator rights. React Native's Android build can fail on long paths, so I also plan to work in a short folder, `C:\mypal` |
| Node.js, Java, Android SDK | Installed | Nothing |

## 9. Versions

| | Current app | React Native |
|---|---|---|
| Expo and React Native | None | Expo SDK 58 (RN 0.88). SDK 59 is in beta and due in early January 2027. Use it if it is stable on the day we start |
| Kotlin, Gradle, Android plugin | 2.4.0, 9.6.0, 9.5.3 | The versions Expo supplies, which are older |
| Oldest Android | 7 | 7 |
| Oldest iPhone | None | iOS 16.4 |

**Checked in step 2:** our widget library and AI engine both build with Expo's Kotlin 2.2. The AI engine was made with Kotlin 2.4, so its module skips the compiler's version check (`modules/ai/android/build.gradle`). That can go once Expo moves to Kotlin 2.4.

## 10. Risks

| Risk | Likelihood | Response |
|---|---|---|
| Date and time-zone bugs | High | Compare with saved Kotlin answers |
| Disk fills up during builds | Medium | Check free space before each step |
| Widgets or notification buttons slower than today | Medium | Measured in step 2 |
| Kotlin version mismatch | Medium | Checked in step 2 |
| `@bacons/apple-targets`, which adds our share screen and widgets to the Xcode project, falls behind Expo | Medium | It was made for SDK 55 and works with 58. It only lists our files in the project, so another tool could do the same |
| Someone moves to a new iPhone and finds myPal empty | Medium | The data is kept out of iCloud and computer backups on purpose. Decide in step 6 whether Settings gets an export |
| iPhone build breaks unnoticed | Low | GitHub builds it on every push |
| Swift code works in the simulator but not on a real iPhone | Medium | You test sharing, Gmail and widgets on your iPhone after steps 5, 8 and 9 |
| Existing users lose data | Low, but serious | Update tested with real 1.0.0 data in steps 2 and 10; way back kept open |

**Privacy stays the same:** no analytics, crash reporting, push services or over-the-air updates. The database is excluded from iCloud backup, as it already is on Android.

## 11. Later, for the App Store

- A paid Apple Developer account, a privacy policy, screenshots, and a check that the name "myPal" is available.
- Phones don't share data with each other. Doing that needs a server or cloud storage, which would change the privacy promise.

## Sources

Checked on 27 Dec 2026.

- Expo: [generated projects](https://docs.expo.dev/workflow/continuous-native-generation/), [no iPhone project from Windows (source)](https://github.com/expo/expo/blob/sdk-58/packages/%40expo/cli/src/prebuild/resolveOptions.ts), [SDK 58](https://expo.dev/changelog/sdk-58), [SDK 59 beta](https://expo.dev/changelog/sdk-59-beta), [SQLite](https://docs.expo.dev/versions/v58.0.0/sdk/sqlite/)
- React Native: [0.88 versions](https://github.com/facebook/react-native/blob/0.88-stable/packages/react-native/gradle/libs.versions.toml)
- SQLite: [how two copies can corrupt a file](https://www.sqlite.org/howtocorrupt.html)
- GitHub: [free runners for public repositories](https://docs.github.com/en/actions/reference/runners/github-hosted-runners), [macOS 26 runner contents](https://github.com/actions/runner-images/blob/main/images/macos/macos-26-arm64-Readme.md)
- Apple: [what a free account can do](https://developer.apple.com/support/compare-memberships/), [64-notification limit (Apple engineer, developer forum)](https://developer.apple.com/forums/thread/811171)
- iPhone parts: [apple-targets](https://github.com/EvanBacon/expo-apple-targets), [react-native-tcp-socket](https://github.com/Rapsssito/react-native-tcp-socket)
- Packages: [react-native-notify-kit](https://github.com/marcocrupi/react-native-notify-kit), [expo-speech-recognition](https://github.com/jamsch/expo-speech-recognition), [react-native-litert-lm](https://github.com/hung-yueh/react-native-litert-lm)
