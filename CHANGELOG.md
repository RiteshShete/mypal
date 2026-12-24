# Changelog

## Unreleased

### Added
- **Gmail connection** (Profile → Gmail): read-only inbox sync with an app password, by hand or about every 6 hours.

## 1.0.0 (19 Dec 2026)

First public release.

### Added
- **Today**: greeting, week number, Top 3 tasks, Up next with reasons, undo for finished tasks.
- **Tasks and learning** lists with priorities, due times and reminders.
- **Inbox**: share links and text into myPal; on-device summaries and tags.
- **Events** with registration deadlines and follow-ups.
- **Reminders**: per-kind notification channels, action buttons, quiet hours, notification levels; survives restarts, clock and time-zone changes.
- **Workouts**: schedule, timer and log.
- **Mood and energy** check-ins.
- **Life Rhythm**: time blocks, recorded sessions, experience ratings, routines, routine experiments, daily reflection.
- **Life Rhythm suggestions**: evidence-backed, explained, accept / not now / not for me; never applied automatically.
- **Weekly review** with the records behind each insight.
- **Ask**: chat with the on-device model about your own data.
- **Voice commands**, recognised on the phone.
- **Home-screen widgets**: Today, Mood, Workout, Quick capture; light and dark.
- **Import model file** in Profile → App settings, with size and checksum checks.

### Fixed
- Release builds crashed on start because of a partial code-shrinking setting; shrinking is now off for release.
- A suggestion could move today's plan to a time that had already passed.
- "Not now" on a suggestion could count as a rejection after midnight.
