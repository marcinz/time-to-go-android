# Changes

## 0.1.3 · version code 4 · in development

- Explains how calendar access keeps alarms up to date in the background before Android asks for permission.
- Adds an offline privacy policy to first-time setup and Settings. No new permissions or network access.

## 0.1.2 · version code 3 · pre-release

- Targets Android 17 while retaining support for Android 10 and newer.
- Handles malformed, excessively long alarm tags and clarifies which choice takes priority. Check the effective time after editing a tag.
- Simplifies calendar refresh and alarm scheduling. Adds tests for zero-minute alarms, preparation reminders and conflicting choices.
- Adds an approval step for release signing and a way to verify the downloaded APK against the GitHub build.

## 0.1.1 · version code 2

- Preserves existing calendars, tag settings, rules, private choices and pending alarms during an in-place update.
- Explains tag visibility on calendars shared with other people and the brief notification on connected watches.
- Moves the test controls above the calendar list and shows the test countdown or snooze time.
- Flags upcoming private choices whose original event link disappeared. A replacement event needs its own match.
- Handles a calendar refresh racing a preparation reminder, avoids duplicate audio-focus release and guards against rearming during service startup.
- Adds a monochrome launcher icon, an emulator test runner and expanded timing, reminder and notification-action tests.

## 0.1.0 · version code 1

- First private phone build with read-only calendar integration, per-date and series settings, tags, automatic rules, optional advance reminders, exact departure alarms, snooze, and watch notification controls.
