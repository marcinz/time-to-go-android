# Changes

## 0.1.5 · version code 6 · closed Alpha candidate

- Optional spoken announcements are off by default. In Settings → Sound and display, preview a general reminder, an event name with or without its start time, or your own message.
- Choose what to say for one date, a series or a rule. The alarm rings first, softens during speech and can repeat the message every 30 seconds.
- Uses an installed offline voice. Without one, the alarm still rings. No new permissions.

## 0.1.4 · version code 5 · closed Alpha

- If an alarm can’t ring because a permission is off, the schedule now shows what to turn on. Tap “Won’t ring” on an event to finish setup.
- When you save an alarm or enable a rule, Time to Go walks you through any missing permissions. You can finish later without losing your choices.
- Settings separates required permissions from sound and lock-screen options. No new permissions.

## 0.1.3 · version code 4 · closed Alpha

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
