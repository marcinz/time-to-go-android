#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Marcin Zalewski
# SPDX-License-Identifier: GPL-3.0-or-later

# Use only on a disposable Android 13+ emulator with an empty test calendar.
set -euo pipefail
cd "$(dirname "$0")/.."
serial=${1:-}
if [[ ! "$serial" =~ ^emulator-[0-9]+$ ]]; then
    echo "Pass the serial of one disposable Android emulator." >&2
    exit 2
fi
function emulator_adb() {
    adb -s "$serial" "$@"
}
if [[ "$(emulator_adb shell getprop ro.kernel.qemu | tr -d '\r')" != "1" ]]; then
    echo "Cannot verify emulator. Stopping." >&2
    exit 2
fi
api=$(emulator_adb shell getprop ro.build.version.sdk | tr -d '\r')
if [[ ! "$api" =~ ^[0-9]+$ ]] || (( api < 33 )); then
    echo "The test script expects Android 13 or newer." >&2
    exit 2
fi

./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest
package=io.github.marcinz.timetogo.debug
emulator_adb install -r app/build/outputs/apk/debug/app-debug.apk
emulator_adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
emulator_adb shell pm grant "$package" android.permission.POST_NOTIFICATIONS
emulator_adb shell pm grant "$package" android.permission.READ_CALENDAR
emulator_adb shell cmd appops set "$package" SCHEDULE_EXACT_ALARM allow

# adb can exit successfully when instrumentation reports a failed assertion.
result=$(emulator_adb shell am instrument -w "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')
printf '%s\n' "$result"
grep -Eq '^OK \([1-9][0-9]* tests?\)' <<< "$result"
