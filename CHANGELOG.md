# Changelog

## Unreleased

### Added
- **Gmail connection** (Profile → Gmail): read-only inbox sync with an app password, by hand or about every 6 hours.
- **Email insights** (Profile → Gmail): about 6 months of email sorted into a job application tracker, meetings, events, replies, bills, subscriptions, travel and learning, by priority. Dates come from the subject, the email text or its calendar invitation; doubtful ones are marked.
- **Plan it**: proposes reminders, preparation time and follow-ups around an email, fitted around your day; saved only after you approve, with undo.
- **Email on Today, alerts and weekly review**: the most pressing email on Today, one alert per urgent email, and the week's email in the review.
- **Ask about your email**: interviews, bills, meetings, subscriptions and more, by company or by day. Dates, counts and prices come from the stored details, not from the AI model.
- **Interview prep notes**: role, time, place and your emails with the company, questions to practise and your own notes.
- **Travel time**: a plan for an in-person appointment includes the way there and reminds you earlier; the route opens in Maps.
- **Subscription total**: about what you pay a month, from the prices in your emails.

- **Smarter email sorting**: a small on-device model, trained on 1,165 labelled examples, sorts mail by sender, subject and text. It tells a rejection, interview, test or offer from the text of a vaguely titled email, names the company behind Naukri, Internshala or LinkedIn mail, and is scored by tests on emails it has not seen.
- **Learns from Move**: new mail like one you moved, from the same sender, goes to the same place; "not useful" hides mail like it, but never definite job news.
- **Email filed by the older rules is sorted again** on the next sync; anything you moved stays where you put it.
- **Better event detection**: shared invitations are recognised without the word "event" or a known kind, including loose dates and Hinglish, from 420 labelled examples and scored by a test. Items you saved earlier are checked again once.

### Changed
- **Clearer buttons**: four levels used the same way everywhere (filled, tinted, outlined, indigo text), icons on card actions, visible edges on outlined buttons and chips, arrows on rows that open something, and red for deleting. Rarely used email actions moved into a menu.

### Fixed
- The greeting said "Good morning" right after midnight; morning now starts at 5.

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
