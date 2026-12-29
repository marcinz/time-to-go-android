# Time to Go

[![detekt](https://github.com/marcinz/time-to-go-android/actions/workflows/detekt.yml/badge.svg?branch=main)](https://github.com/marcinz/time-to-go-android/actions/workflows/detekt.yml)

A departure alarm for selected events on Android 10 or newer. The phone rings at a fixed lead time. A connected Pixel Watch can show a brief notification with **Snooze** and **Stop**. The app can run offline and reads the calendars already synced to Android.

<p>
  <a href="https://github.com/marcinz/time-to-go-android/releases"><img src="docs/download-apk.svg" align="middle" height="44" alt="Download APK from GitHub Releases"></a>
  <a href="#google-play-closed-test"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" align="middle" height="66" alt="Get it on Google Play — signup and installation steps"></a>
  <a href="#google-play-closed-test"><img src="docs/join-alpha.svg" align="middle" height="44" alt="Join the alpha test — Volunteer on Google Play"></a>
</p>

To install from **Google Play**, [join the closed test first](#google-play-closed-test). You can also [install the GitHub APK](#github-apk) without signing up.

[Install or update](#install-or-update) · [Verify a download](#verify-a-download) · [Direct APK download for 0.1.5](https://github.com/marcinz/time-to-go-android/releases/download/v0.1.5/Time-to-Go-0.1.5.apk)

## Why I built this

I built Time to Go with GPT-6.3 Astra because I needed it. I had an appointment right there on my calendar and still managed to forget to leave.

The obvious solution was to set an alarm. Anyway, I now maintain an Android app.

I know there are alternatives on Google Play. I wanted something minimal that does exactly what I need and doesn’t even have permission to access the internet. My calendar app handles the syncing. This one handles the yelling.

I’m sharing the source in case your calendar also thinks a polite little notification is enough. Test it on your phone before relying on it. Keep a backup alarm for anything you really can’t miss.

<p>
  <img src="docs/schedule.png" width="270" alt="The schedule shows a noon departure for a 12:30 guitar class.">
  <img src="docs/departure.png" width="270" alt="Set a 30-minute alarm for one date or the entire series, or skip this date.">
</p>

[Watch the 30-second alarm demo](https://raw.githubusercontent.com/marcinz/time-to-go-android/main/docs/alarm-demo.mp4) (MP4 with sound). See how to set an alarm for an airport shuttle, return to the home screen and stop the alarm when it rings.

*The screenshots and video use fictional events on an Android emulator.*

## Install or update

### Google Play closed test

Anyone can volunteer. Use the **same Google account** for all three steps. If you’re already a tester, skip to step 3.

1. Open [Time to Go Android Testers](https://groups.google.com/g/time-to-go-android-testers) and choose **Join group**. Already a member? Continue to step 2.
2. On the [Google Play test page](https://play.google.com/apps/testing/io.github.marcinz.timetogo), tap **Become a tester** if prompted. Check that the page confirms you’re enrolled, even if you already have the app.
3. Open [Time to Go in the Play Store](https://play.google.com/store/apps/details?id=io.github.marcinz.timetogo) and tap **Install**, **Update** or **Open**. There’s no need to reinstall.

**“Item not found” or “App not available”?** Google Play can hide the listing until you join the test. If someone sent you a store link, start at step 1. If you’ve already joined, tap your profile picture in the Play Store, select the account you used for steps 1 and 2, then reopen the link in step 3.

**Can’t open the group?** Send a blank email to <time-to-go-android-testers+subscribe@googlegroups.com> from your Play account and follow Google’s confirmation instructions. Then return to step 2.

If you can, stay enrolled for at least 14 days and try something you’d actually use. **Settings → Test alarm in 15 seconds** is a good place to start. Feedback is optional. Even “I tried Snooze and it worked” helps. You can leave private feedback on Google Play. Please leave out personal calendar details.

### GitHub APK

On [GitHub Releases](https://github.com/marcinz/time-to-go-android/releases), open **Assets** under the newest release and download the file ending in `.apk`. Pre-releases are for testing. The source archives are for building the app yourself.

On Android, open the APK. If prompted, allow installs from the app you used to open it. You can turn that permission off afterward. To keep your existing rules and choices, choose **Update**. If Android refuses the update, leave the old installation in place. Uninstalling erases your settings.

The release package is `io.github.marcinz.timetogo`. Its signing certificate has this SHA-256 fingerprint.

```text
5cd65d2cf28c348f6f93db51fd3ef43122cdf383fb38e75630c3d424bdd9bfe1
```

Time to Go never checks for updates itself. Check [GitHub Releases](https://github.com/marcinz/time-to-go-android/releases) for newer APKs. If you joined the Play test, Google Play can handle updates for you.

### Verify a download

For a GitHub Actions build, download the APK and `SHA256SUMS` into one directory. On Linux, use Android Build Tools and the [GitHub CLI](https://cli.github.com/) to check the file, the Android signer and the GitHub build record. Replace `0.1.5` with the release version.

```sh
version=0.1.5
apk="Time-to-Go-$version.apk"
sha256sum --check SHA256SUMS
apksigner verify --verbose --print-certs "$apk"
gh attestation verify "$apk" --repo marcinz/time-to-go-android \
  --signer-workflow marcinz/time-to-go-android/.github/workflows/release.yml \
  --source-ref "refs/tags/v$version" --deny-self-hosted-runners
```

Compare the certificate SHA-256 digest with the fingerprint above. The [attestation](https://github.com/marcinz/time-to-go-android/attestations) ties those exact APK bytes to a workflow run and a source commit. You can review the workflow at that commit and [compare a clean rebuild](docs/releases.md).

## Set up

1. Open **Settings** in Time to Go. Allow **Notifications** and **Alarms & reminders**. If the **Time to leave** notification category is off, turn it on too.
2. Tap **Test alarm in 15 seconds**. Lock the phone and check that the sound and controls work. You can do this before allowing calendar access.
3. Allow read-only calendar access and enable the calendars you want. Keep your normal calendar reminders enabled.
4. On **Schedule**, select a date and enter the number of minutes before the event. For a recurring event you can choose **This date** or **Entire series**. Check the time and source on the schedule. **Alarms only** filters the list.

**Seeing “Won’t ring” or “Paused”?** Your choice is saved. In 0.1.4 or later, tap **Won’t ring** and follow the prompts. On older versions, use step 1. Return to **Schedule** and check the next departure time. You don’t need to set the alarm again.

**Full-screen alarms** controls whether the alarm can take over the lock screen. Check **Alarm volume** and quiet modes if you can’t hear it.

An event at 12:30 PM with a 30-minute lead rings at noon. An optional **Get ready** notification 10 minutes earlier appears at 11:50 AM. Dismissing that reminder leaves the noon alarm in place. No travel time or live traffic is calculated.

## Choose what rings

| Priority | Choice | How it works |
| --- | --- | --- |
| 1 | This date | Set an alarm, skip the date, or clear the choice to inherit the next setting. |
| 2 | Entire series | Set one lead time for every linked occurrence, or turn the series off. A date override still wins. |
| 3 | Calendar tag | Enable **Read #alarm tags** on a trusted calendar. Put one line such as `#alarm30` in the event description from any device. |
| 4 | Automatic rules | Choose calendars, a phrase in a title, location or either, and a lead time. Preview the matches. The earliest matching rule wins. |
| 5 | No match | Time to Go stays silent. Existing Calendar notifications work as before. |

- Try a title rule for `Guitar class`. Preview the matches, including makeup lessons. A location rule can miss events with no location.
- Rules apply to your own events and accepted invitations from any organizer. Changing an invitation to Maybe or unanswered removes its automatic rule match. Declined, canceled and all-day events are excluded.
- Tags accept 0–1440 minutes. Zero rings at the start. Tags must be on their own line. Conflicting, malformed, public, guest and unverified tags are ignored. Check the reason in the event editor. The app only accepts tags on an enabled owner calendar for events you organize without guests. People with access to descriptions can read the tags. People with editing rights can change them.
- Phone choices and rules stay local. Use these for shared lessons and invitations. Switching a calendar off removes its active alarms and disables tag reading. Stored choices and rules can apply again when the calendar is re-enabled.
- If the departure time has passed and the event is still ahead, a newly enabled alarm can ring immediately. An acknowledged occurrence stays quiet on refresh. **Set alarm again** explicitly rearms it.

## Ringing and the watch

The phone uses the system alarm sound and alarm volume. In **Settings**, choose the snooze interval, optional advance reminder and repeated phone vibration. Snooze is available when a second ring fits before the event. Unanswered alarms stop after ten minutes. Use **Stop** to end the current ring. Swiping a notification away leaves playback running.

Allow Time to Go notifications in the Pixel Watch app. Expand the watch notification to use **Snooze** or **Stop**. A brief vibration is expected. The watch has no separate schedule, repeating ring or required app. The phone handles the alarm even if the watch disconnects. Google Clock's [alarm sync](https://support.google.com/googlepixelwatch/answer/16765734?hl=en) is a separate feature. See [Wear OS notification behavior](https://developer.android.com/training/wearables/notifications).

### Spoken announcements (0.1.5 and later)

Speech is off by default. In **Settings → Sound and display → Spoken announcements**, turn on **Speak when alarms ring**. Choose **Generic** for “It’s time to leave,” **Event name**, **Name and time** for the event’s start time, or **Custom message** for your own words. **Preview voice** uses the phone’s alarm volume. Tap **Save**.

To speak only for guitar class, choose **Ring only** as the default. Edit the class rule or series, tap **Announcement → Custom message**, and enter “Bring the guitar!” Tap **Done**, then save the rule or alarm. Would you say it in a crowded elevator? Your phone will, even while locked.

The choice that sets the alarm time also sets the announcement. **Use default** follows your speech settings. Calendar tags only set the time. The phone starts ringing first and softens the ring while speaking. Speech plays once unless you choose **Repeat every 30 seconds**. **Snooze** and **Stop** also end the current announcement. The advance reminder never speaks.

Time to Go requests an installed offline voice from Android’s speech engine. If you don’t have one, check the text-to-speech settings on your phone. The alarm can still ring without speech, including before the first unlock after a restart.

## Calendar changes

Time to Go reads the next 45 days of timed events. It refreshes on opening, when Android reports calendar changes, periodically, and before a scheduled alert. **Refresh** checks the phone's calendar. A remote edit must reach the phone first. When in doubt, sync your calendar app before refreshing here.

A linked move keeps a private date choice and uses the new start. A cancellation removes the reminder, alarm and snooze after sync. A separate replacement needs a matching rule or new selection. A missing match for an upcoming private choice produces a warning. Review choices after re-adding a calendar or replacing a series.

Android can delay background changes. When a read fails temporarily, the last saved schedule can still ring. Check app warnings. A powered-off phone cannot ring. After force-stopping, reopen the app. After restarting, unlock the phone as soon as convenient to recheck the calendar. Until then the phone uses saved times and generic alarm controls.

## Optional ChatGPT review

Choose **Settings → Calendar tags & ChatGPT → Copy review prompt**. Paste it into ChatGPT with the appropriate personal Google Calendar connected. The copied prompt contains no event details. Review the proposed dates, times, tags and recurrence scope. Approve only the individual edits you want. If write access or privacy is uncertain, use a phone choice instead. Check each effective time in Time to Go after sync.

ChatGPT handles this separate, on-request review. The Android app contains no AI credentials, makes no API calls and never edits the calendar. There is no unattended review.

## Privacy and updates

Read the [Time to Go privacy policy](app/src/main/res/raw/privacy.md) here or offline in **Settings → Calendars → Privacy policy**.

The app requests no internet, location, contacts or calendar-write permission. There are no ad or analytics SDKs. Event titles and locations are used in memory and can appear in private notifications according to your device settings. The lock-screen public notification is generic. The operating system can forward notifications to connected devices.

Rules, preferences, custom messages and selected identifiers are in local storage excluded from backup. When you preview or enable speech, your phone’s text-to-speech engine receives the words to speak. Before first unlock, only opaque alarm identifiers, timing, delivery status, snooze interval and vibration preference are available. Uninstalling or clearing app data removes choices. To keep them, install a newer APK with the same application ID and signer over the current installation.

## Build and test

Use JDK 17 or 21, Android SDK Platform 37.0, Build Tools 36.0.0 and the checked-in Gradle wrapper. Set `ANDROID_HOME` or use an ignored `local.properties`. The app targets Android 17 and runs on Android 10 and up.

```sh
./gradlew testDebugUnitTest testReleaseUnitTest lintDebug lintRelease
./gradlew assembleDebug assembleDebugAndroidTest assembleRelease bundleRelease
tools/check-kotlin.sh
```

[detekt](https://detekt.dev/) checks the app and test sources without compiling Android. The script downloads a pinned CLI from Maven Central, verifies its SHA-256 checksum before each run and caches it locally. It needs Bash, Java, curl and either `sha256sum` or `shasum`. The [configuration](detekt.yml) keeps the default checks and allows the standard capitalized names for Compose functions.

The [GitHub check](.github/workflows/detekt.yml) runs `tools/check-kotlin.sh` on pushes and pull requests to `main` in the public upstream repository. It uses a standard Ubuntu runner with read-only access to the code. It does not build an APK or use signing secrets.

The debug app uses a separate package. The release build produces an optimized unsigned APK and Android App Bundle. Keep signing keys and passwords out of source control.

The [release workflow](.github/workflows/release.yml) checks that the APK and bundle contain the same app bytecode. After maintainer approval, it signs both, saves a closed Alpha draft on Google Play and publishes a GitHub pre-release after an emulator upgrade test and APK attestation. Play rollout is manual. See [release checks](docs/releases.md).

Use only a disposable emulator for the instrumented suite. It creates a temporary local calendar with fictional events using test-only shell privileges and exercises real notifications and alarm playback. See [verification notes](docs/verification.md).

## Reporting problems

Include your Android version, what you expected, what happened and whether the app showed an access warning. Use a made-up event to reproduce a problem. Please keep calendar data, email addresses, device identifiers and signing keys out of public issues and screenshots.

## License

Copyright © 2026 Marcin Zalewski

Time to Go is free software. You can redistribute it and modify it under the [GNU General Public License](LICENSE) as published by the Free Software Foundation, either version 3 or, at your option, any later version (`GPL-3.0-or-later`). This applies to the original code, tests, artwork and documentation in this repository. Time to Go comes with no warranty, including any implied warranty of merchantability or fitness for a particular purpose.

The Gradle Wrapper files (`gradlew`, `gradlew.bat` and `gradle/wrapper/`) retain their upstream [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0). Third-party dependencies retain their respective licenses.

Google Play and the Google Play logo are trademarks of Google LLC.
