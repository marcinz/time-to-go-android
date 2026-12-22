# SPDX-FileCopyrightText: 2026 Marcin Zalewski
# SPDX-License-Identifier: GPL-3.0-or-later


"""Exercise the actual update on the fresh, English-language AVD started by upgrade.sh."""

import re
import shlex
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from play import APP, check

ACCOUNT = "test@example.invalid"


def adb(*args):
    return subprocess.check_output(["adb", "-s", "emulator-5588", *args], text=True, timeout=90).strip()


def shell(*args):
    result = adb("shell", shlex.join(map(str, args)))
    check("Exception" not in result and not result.startswith("Error:"), "Android command failed")
    return result


def wait_for(condition, message, timeout=35):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        if condition():
            return
        time.sleep(0.6)
    raise RuntimeError(message)


def tap(label):
    def find():
        path = "/sdcard/upgrade.xml"
        if "dumped to" not in shell("uiautomator", "dump", path):
            return False
        for node in ET.fromstring(shell("cat", path)).iter("node"):
            if node.get("package") == APP and label in node.get("text", "").splitlines():
                left, top, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
                shell("input", "tap", (left + right) // 2, (top + bottom) // 2)
                return True
        return False

    wait_for(find, f"Missing control: {label}")


def appointment():
    def insert(path, **values):
        args = ["content", "insert", "--uri", "content://com.android.calendar/" + path]
        for field, value in values.items():
            kind = "s" if isinstance(value, str) else ("l" if value > 2**31 - 1 else "i")
            args.extend(["--bind", f"{field}:{kind}:{value}"])
        shell(*args)

    insert(f"calendars?caller_is_syncadapter=true&account_name={ACCOUNT}&account_type=LOCAL",
           account_name=ACCOUNT, account_type="LOCAL", name="Upgrade", calendar_displayName="Test calendar",
           calendar_access_level=700, ownerAccount=ACCOUNT, visible=1, sync_events=1, calendar_timezone="UTC")
    result = shell("content", "query", "--uri", "content://com.android.calendar/calendars",
                   "--where", f"account_name='{ACCOUNT}'", "--projection", "_id")
    calendar = int(re.search(r"_id=(\d+)", result).group(1))
    start = (int(shell("date", "+%s")) + 3600) * 1000
    insert("events", calendar_id=calendar, title="Practice", description="#alarm25", organizer=ACCOUNT,
           dtstart=start, dtend=start + 3600000, eventTimezone="UTC", isOrganizer=1, eventStatus=1)
    return start - 25 * 60000


def upgrade(previous, current, code):
    check(shell("getprop", "ro.kernel.qemu") == "1" and adb("emu", "avd", "name").splitlines()[0] == "TimeToGoCI",
          "Disposable emulator required")
    check(not shell("pm", "list", "packages", APP), "Expected an empty emulator")
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    shell("wm", "size", "1080x2400")
    shell("wm", "density", "300")
    shell("settings", "put", "system", "screen_off_timeout", "600000")
    target = appointment()

    def scheduled():
        return any("RTC_WAKEUP" in line and f"origWhen {target}" in line and APP + "}" in line
                   for line in shell("dumpsys", "alarm").splitlines())

    check("Success" in adb("install", previous), "Previous release failed to install")
    for permission in ("READ_CALENDAR", "POST_NOTIFICATIONS"):
        shell("pm", "grant", APP, "android.permission." + permission)
    for permission in ("SCHEDULE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT"):
        shell("cmd", "appops", "set", APP, permission, "allow")
    shell("am", "start", "-W", "-n", APP + "/.MainActivity")
    tap("Settings")
    tap("Test calendar")
    tap("Read #alarm tags")
    wait_for(scheduled, "The old version did not schedule the tagged event")
    shell("input", "keyevent", "KEYCODE_HOME")
    check("Success" in adb("install", "-r", current), "Update failed")
    info = shell("dumpsys", "package", APP)
    check(f"versionCode={code} " in info, "Unexpected installed version")
    for permission in ("READ_CALENDAR", "POST_NOTIFICATIONS"):
        check(f"android.permission.{permission}: granted=true" in info, "A permission was lost")
    wait_for(scheduled, "The update lost the calendar alarm")
    print("Installed over the previous release. The tagged event and permissions survived.", flush=True)
    shell("am", "start", "-W", "-n", APP + "/.MainActivity")
    tap("Settings")
    tap("Test alarm in 15 seconds")
    shell("input", "keyevent", "KEYCODE_SLEEP")

    def playing():
        return any("state:started" in line and "USAGE_ALARM" in line
                   for line in shell("dumpsys", "audio").splitlines())

    wait_for(lambda: ".RingActivity" in shell("dumpsys", "window", "windows") and playing(),
             "Missing lock screen alarm or audio playback", 50)
    tap("Stop")
    wait_for(lambda: not playing() and scheduled(), "Playback or schedule did not recover")
    print("The locked emulator played alarm audio. Stop kept the calendar alarm intact.")


if __name__ == "__main__":
    upgrade(*sys.argv[1:])
