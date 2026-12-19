# myPal: Life Rhythm advice, widgets and notifications: implementation report

Date: 19 Dec 2026 · Branch: `main` (uncommitted on top of `e36d51b`)

## 1. Life Rhythm advice (on-device)

| Requirement | How it is met | Where |
|---|---|---|
| Uses task, session, rating, mood/energy, workout and experiment history | `adviceInput()` reads all of them from Room; ratings and experiments come in through `learnedPatterns()` | `rhythm/Advice.kt:160`, `rhythm/Learned.kt` |
| Suggestions | Better time for a routine or block, workout time, often put-off activities, overloaded day, task overload, rest on request | `rhythm/Advice.kt` (`timeAdvice`, `workoutTimeAdvice`, `putOffAdvice`, `overloadAdvice`, `taskLoadAdvice`, `restAdvice`) |
| Evidence only, with a reason | Each `Advice` has `why` (the numbers in words) and `basis` (how many records); nothing is suggested below the evidence thresholds | `Advice.kt:42` |
| Accept, reject, dismiss | Accept, "Not for me" (never again), "Not now" (hidden until tomorrow); answers tune the finding behind the suggestion | `RhythmScreen.kt:151-190`, `answerAdvice` |
| No automatic changes | `applyChange` runs only from the Accept button | `Advice.kt:185` |
| Local-first, nothing transmitted | No network code in `rhythm/` or `insights/`; data stays in Room and Prefs | |
| Existing on-device model | The chat assistant gets rhythm findings and ratings as context notes, with a prompt that forbids invented numbers | `ai/ChatService.kt:43` |
| No new model | Rules and statistics only; no training | |

Also added: a weekly review screen (`WeeklyReviewScreen.kt`, `insights/`), opened from the Rhythm screen.

**Limit:** the suggestions themselves come from rules, not from the language model. The model only explains findings in chat. This was chosen to keep every suggestion evidence-backed and testable.

## 2. Widgets and notifications

| Requirement | Status | Where |
|---|---|---|
| Today, Mood, Quick Capture, Workout widgets | Registered and implemented | `widgets/Widgets.kt`, `AndroidManifest.xml` |
| Task completion and quick actions | Tick a task, log a mood, start/finish/skip a workout | `widgets/WidgetActions.kt` |
| Voice entry | Opens the app's voice activity through an `OpenRequest` | `WidgetActions.kt`, `MainActivity.kt` |
| Refresh after notification actions | `refreshWidgets()` is called from notification, reminder, task, workout and Rhythm writes | `reminders/Notifications.kt:342`, `todo/Todo.kt`, `workout/Workout.kt:175`, `rhythm/Rhythm.kt` |
| No unnecessary background refresh | Widgets update on data changes; the clock worker only runs while widgets are placed | `WidgetClockWorker` |
| Restart, time and timezone changes | `ReminderReceiver` handles BOOT_COMPLETED, TIME_SET and TIMEZONE_CHANGED | Manifest |

## 3. Regression testing

Environment: emulator `Medium_Phone_API_37.0` (Android 17), debug build.

| Area | Test | Result |
|---|---|---|
| Unit tests (tasks, workouts, mood, rhythm, advice, weekly review, widgets data, voice, reminders) | `gradlew testDebugUnitTest` | Pass |
| Data persistence and migrations | `connectedDebugAndroidTest`: MigrationTest 8, RhythmDaoTest 6, ExampleInstrumentedTest 1 | 15/15 pass |
| App launch | `am start -W` | OK, 2.6 s cold start |
| Timezone change | Asia/Calcutta → Asia/Tokyo → back | No crash |
| Clock change | +2 h, then back | No crash |
| Permissions | Notification permission revoked, then app relaunched | No crash; permission restored after |
| Battery restrictions | Standby bucket `restricted` + background running denied, then timezone change | No crash; settings restored after |
| Device restart | Reboot; database files intact; boot receiver ran; app opens to Today | OK |
| Crash log | `logcat -b crash` after every step | Empty |

**Regressions found: none.**

### Widgets and notifications on the home screen

| Test | Result |
|---|---|
| Widget picker lists all four with previews | OK |
| Today, Mood, Workout and Quick capture placed on the home screen | All render, matching the app's design |
| Dark mode | All four switch colours correctly |
| Today: + opens New task; a new task due today appears in the widget (0/1) | OK |
| Today: tick the task in the widget | Struck through, ring 1/1 |
| Mood: tap a face | Changes to "Checked in" with Edit and History |
| Workout: Start, then cancel | Timer runs; cancel returns to Start |
| Task reminder fires after a clock jump (tomorrow 9:01) | Notification within 10 s |
| **Complete** on the notification | Today widget ticks the task (1/1) |
| Clock moves to the next day | Greeting, date, mood state and workout week all follow |
| Quick capture: Tap to speak | Opens the voice screen; refusing the microphone shows "type instead", no crash |

Test data (one task, one mood check-in) and the widgets were removed afterwards, and the clock was restored.

## 4. Fixes after code review

| # | Fix | Where |
|---|---|---|
| 1 | A suggestion could move today's plan to a time already past; now it never does and offers the next eligible plan | `rhythm/Advice.kt` (test `aPlanIsNeverMovedIntoThePast`) |
| 2 | "Not now" opened across midnight was counted as a rejection | `rhythm/Advice.kt` |
| 3 | The "put off" rule was written twice; now one `putOff()` | `rhythm/Rhythm.kt`, used by `Advice.kt` and `WeeklyReview.kt` |
| 4 | Stored answers grew forever; dated answers older than 30 days and hidden insights older than 8 weeks are now pruned | `profile/Prefs.kt` (test `PrefsTest`) |
| 5 | Shared `SimpleDateFormat` was not thread-safe | `insights/WeeklyReview.kt` |

Unit tests after the fixes: 240, all passing.

## 5. Not verified

- **Widget resizing** to sizes other than the default.
- **A physical device.** OEM battery managers (Xiaomi, Samsung and others) behave differently from the emulator.
- **Suggestions with months of real data.** They are covered by unit tests only.
