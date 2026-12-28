# Verification

## 0.1.5 spoken announcements

These checks ran on disposable Android 16 and 17 emulators on December 28, 2026. They used fictional events and no personal accounts.

- An Android 16 debug update from 0.1.4 kept the selected calendar, a rule, a series choice and all five scheduled tickets. Speech stayed off. A second check used the optimized APK and the previous public APK, both re-signed with a disposable test key. The tagged alarm, permissions, lock-screen playback and **Stop** survived the upgrade.
- In airplane mode with Wi-Fi off, the Android 16 Google speech engine completed the preview and spoke a rule’s custom reminder on the lock screen. Android started the ringtone first, reduced that player by about 15 dB during speech and restored it. The two speech tracks started 29.96 seconds apart. A separate calendar tag beat the rule and selected the default name and time. **Snooze** stopped both players mid-announcement.
- Android 17 had no speech service. Preview explained that an offline voice was unavailable. With speech enabled the test alarm still played and stopped normally. The voice selection checks reject network-only voices and ones requiring installation.
- The settings, date, series and rule choices survived reopening. Neither the spoken text nor speech preferences appeared in the device-protected alarm file. The APK and bundle have matching code and the same permissions as 0.1.4.
- All 42 JVM tests passed for each build variant. All 15 instrumented tests passed on both Android versions. Android lint and detekt reported no issues. The audio checks used Android playback state and mixer levels. They do not establish how the mix sounds on a physical phone, Bluetooth device or watch.

## 0.1.4 permission setup

These checks ran on disposable Android 16 and 17 emulators on December 23, 2026. They used fictional events.

- On Android 17, a 0.1.3 debug build showed “Paused” after saving a departure without notification or exact alarm access. An in-place update preserved the choice and displayed the missing step. Denying notifications twice, deferring setup and returning through Android settings all kept the choice. Restoring both permissions scheduled the original time. Blocking only **Time to leave** opened that category directly when prompted.
- On Android 16, **Finish later** kept an enabled rule. Tapping **Won’t ring** on a matching event resumed setup. Returning from **Alarms & reminders** restored the next departure and the expected system trigger. The warning and event row were also checked in dark mode with 150% text on a narrow screen.
- All 26 JVM tests passed in both variants. All 11 instrumented tests passed on each emulator with full-screen access both allowed and denied. The new regression test simulates each missing permission separately and checks cancellation and recovery through Android’s alarm manager. Run the suite without a UI inspector connected.
- Android lint, detekt and the 13 release script tests passed. The optimized APK and bundle had identical DEX code and the same permission set. A local rehearsal with disposable keys updated 0.1.2 in place, kept the tagged alarm and permissions, and verified lock-screen playback and **Stop**.

## Development build after 0.1.1

The following checks ran on December 21, 2026 (Pacific time). The app targets API 37. The changes were tested on emulators. The signed 0.1.1 build and the physical device results below are separate.

- All 23 JVM tests passed for both debug and release. New cases cover the grace period for zero-minute alarms, edits to preparation timing and competing phone choices with conflicting tags.
- All 10 Android tests passed on Android 16 and Android 17, once with full-screen alarm access allowed and once with it denied on each emulator. These tests exercise the same notification actions a connected watch sends. They also check that a public event or an overlong malformed tag cannot trigger an alarm through its description.
- Android lint found no issues in either variant. The standalone detekt check covered production and test Kotlin. The debug app, test APK and optimized unsigned release built successfully.
- The release manifest contains no internet, location, contacts or calendar-write permission.

## Verification of 0.1.1

Private release, version code 2. Tests completed December 21, 2026, Pacific time. Fixtures in this repository are fictional.

### What ran

- **Local tests.** 20 JVM tests passed. Coverage includes phone overrides, accepted invitations, tag validation, overlapping rules, skips, unmatched replacements, linked moves, late changes, daylight saving time, simultaneous appointments, preparation reminders, snooze tokens and stale actions.
- **Android tests.** Eight instrumented tests passed on an Android 16 emulator. They use the Android Calendar Provider, alarm manager, notification actions, permission list, and on-device stores. A simulated calendar sync moved one instance, canceled it, and left its siblings in place. Canceling a preparation notification left the original departure armed. A subsequent move replaced the alarm and reminder. A cancellation removed both.
- **Notification fallback.** With full-screen access denied, notification actions were still available. Canceling the dismissible card left alarm playback active. Snooze stopped the current ring. Its old actions could not affect the new ring. After a UI inspection process retained the automation connection, an isolated rerun passed.
- **Signed update.** Clean installation succeeded. An in-place update from 0.1.0 preserved a previously selected calendar, its tag preference, a private series choice, a skipped occurrence, a matching rule for another event, permissions and the exact next trigger.
- **Background changes.** Inserting, moving and deleting an event with the app in the background changed the next system alarm each time. The checks used a local synthetic calendar. Remote sync latency remains outside app control.
- **Direct Boot.** A real provider event on an encrypted Android 16 emulator was armed before reboot. After reboot the profile remained locked. Android restored the departure, the app requested alarm audio 17 ms after the target and the generic lock screen showed Stop without the event name or location. After Stop, unlock and refresh, there was one start and the next scheduled event remained intact.
- **Settings.** The signed build showed setup prompts for revoked notification, exact alarm and calendar permissions. Restoring each one rebuilt the same trigger. A force stop removed it and reopening the app restored it. A quiet mode displayed a warning. Large text at 150% was inspected in dark mode.
- **Physical devices.** On a Pixel running Android 17 with 0.1.0, phone Stop, watch Stop, and watch Snooze worked. A snoozed alarm requested playback again five minutes later and was stopped. The connected Pixel Watch gave a brief notification vibration. The signed 0.1.1 update preserved the user-created next alarm and permissions. Audible physical tests were performed before the update.
- **Privacy.** The release APK passed signature and zip alignment verification. It is non-debuggable. The manifest has no internet, location, contacts or calendar-write permission. No production event logging or analytics was added. The local test suite validates the generic boot records.
- **Build.** Gradle produced debug and optimized release variants. Android lint reported zero errors and five update notices for pinned tools or libraries.

### Locked release trials

These four consecutive trials used the 15-second test alarm in the signed 0.1.1 release on Android 16. The offset is the first audio focus request minus Android's registered wall-clock target, measured on the same emulator. Each trial also showed active alarm playback, an actionable lock screen, one start, silence after Stop and restoration of the next calendar alarm. The threshold was 0–10 seconds. These measurements do not predict audible latency on a physical phone.

| Trial | State | Offset |
| --- | --- | --- |
| 1 | Locked and online | +12 ms |
| 2 | Locked and offline | +14 ms |
| 3 | Locked and offline, deep idle requested but Android stayed inactive | +12 ms |
| 4 | Locked, offline and confirmed light idle | +11 ms |

## Repeat the automated checks

Use a disposable Android 13+ emulator without personal accounts or other imminent alarms. Close any UI inspection session first. Android allows one test automation connection at a time. The release build does not contain the test runner or its calendar-writing privileges.

```sh
tools/check-kotlin.sh
./gradlew testDebugUnitTest testReleaseUnitTest lintDebug lintRelease
tools/verify-emulator.sh emulator-5554
```

Replace the example serial with the one printed by `adb devices` for that emulator. The script refuses physical devices. It installs debug packages, grants test permissions and runs the suite. Sound and vibration may start during the test.

For strict speech checks, put the emulator in airplane mode with Wi-Fi off and run the speech tests after installation. Use `SPOKEN` for an emulator with a working offline voice or `NO_VOICE` for one without a speech service.

```sh
adb -s emulator-5554 shell am instrument -w -e expectSpeech SPOKEN \
    -e class io.github.marcinz.timetogo.SpokenAlarmTest \
    io.github.marcinz.timetogo.debug.test/androidx.test.runner.AndroidJUnitRunner
```

For timing tests, use the signed release. Tap **Test alarm**, note the system's registered trigger, leave the app, then lock the screen. Check the actual alarm audio start, status and number of starts. Stop playback, check silence and verify the next scheduled event again. Use a disposable emulator for network, permission and reboot cases.

## Coverage limits

The test does not establish reliability while powered off, after a force stop without relaunch, or for edits that have yet to sync. Deep idle was not reached in the short alarm trial. Full TalkBack navigation, a physical watch disconnect/reconnect, swiping a preparation reminder on the physical watch, and physical quiet-mode behavior remain unverified. Existing calendar reminders should stay enabled.

The calendar review prompt is a user-controlled handoff. It sends no data automatically. No live calendar write, real invitation change or cloud tag approval was performed during these tests. Testing used synthetic provider events for tag behavior.

## Release identity

- Application ID `io.github.marcinz.timetogo`
- Local APK SHA-256 `11ade8a5b0b1bbf0628d0dd62fe87c9d255311d143ebb27acd5a3dbb1d29a237`
- Signer certificate SHA-256 `5cd65d2cf28c348f6f93db51fd3ef43122cdf383fb38e75630c3d424bdd9bfe1`

Keep the private signing identity outside Git. For a correction, increment the version code, build and sign with the same identity, verify the result, and install over the current app. A clean reinstall loses local settings.
