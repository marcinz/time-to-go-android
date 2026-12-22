# SPDX-FileCopyrightText: 2026 Marcin Zalewski
# SPDX-License-Identifier: GPL-3.0-or-later


"""Check both release artifacts before the owner is asked to sign anything."""

import hashlib
import os
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

from play import APP, PROBE, check

ANDROID = "{http://schemas.android.com/apk/res/android}"
APK = Path("app/build/outputs/apk/release/app-release-unsigned.apk")
AAB = Path("app/build/outputs/bundle/release/app-release.aab")
ALLOWED = {f"android.permission.{name}" for name in (
    "READ_CALENDAR", "SCHEDULE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT", "POST_NOTIFICATIONS",
    "RECEIVE_BOOT_COMPLETED", "WAKE_LOCK", "FOREGROUND_SERVICE",
    "FOREGROUND_SERVICE_MEDIA_PLAYBACK", "VIBRATE",
)} | {APP + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}


def manifest(xml):
    root = ET.fromstring(xml)
    check(root.get("package") == APP, "Unexpected Android package")
    check(root.find("application").get(ANDROID + "debuggable", "false") == "false",
          "Debuggable release")
    permissions = {item.get(ANDROID + "name") for item in root
                   if item.tag.startswith("uses-permission")}
    check("android.permission.READ_CALENDAR" in permissions and permissions <= ALLOWED,
          "Review the release permission changes")
    version = root.attrib[ANDROID + "versionName"]
    check(re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version), "Invalid version name")
    return version, int(root.attrib[ANDROID + "versionCode"]), permissions


def bytecode(path, sha, info_prefix="", dex_prefix=""):
    with zipfile.ZipFile(path) as archive:
        info = archive.read(info_prefix + "META-INF/version-control-info.textproto").decode()
        check(f'revision: "{sha}"' in info, "Wrong source revision")
        return {name.removeprefix(dex_prefix): hashlib.sha256(archive.read(name)).digest()
                for name in archive.namelist() if name.startswith(dex_prefix) and name.endswith(".dex")}


def release_notes(changelog, version, code):
    parts = re.split(r"^## ", changelog, flags=re.MULTILINE)
    check(len(parts) > 1, "Missing changelog heading")
    heading, _, body = parts[1].partition("\n")
    check(heading.split(" · ")[:2] == [version, f"version code {code}"],
          "Start the changelog with this version name and code")
    notes = body.strip()
    check(notes and len(notes.encode("utf-16-le")) <= 1000, "Use 1–500 characters for Play notes")
    return notes


def main():
    sha = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    check(sha == os.environ["GITHUB_SHA"], "Unexpected checkout")
    temp = Path(os.environ["RUNNER_TEMP"])
    identity = manifest((temp / "apk.xml").read_bytes())
    check(identity == manifest((temp / "aab.xml").read_bytes()), "APK and bundle manifests differ")
    version, code, _ = identity
    tag = os.environ["GITHUB_REF_NAME"]
    if tag == PROBE:
        purpose = "Check both certificates and read Alpha. No signing, upload or publication."
    elif os.environ["GITHUB_REF"] == "refs/heads/main":
        purpose = "Rehearse the upgrade with disposable keys. No release credentials or publication."
    else:
        check(tag == f"v{version}" and code > 4, "Use the matching tag and a new version code")
        purpose = "Approval signs both files, saves a Play Alpha draft and publishes a tested GitHub pre-release."
    dex = bytecode(APK, sha)
    check(dex and dex == bytecode(AAB, sha, "base/root/", "base/dex/"), "Different app bytecode")
    notes = release_notes(Path("CHANGELOG.md").read_text(encoding="utf-8"), version, code)

    out = Path("out")
    out.mkdir()
    shutil.copyfile(APK, out / "unsigned.apk")
    shutil.copyfile(AAB, out / "unsigned.aab")
    (out / "notes.txt").write_text(notes + "\n", encoding="utf-8")
    with open(os.environ["GITHUB_OUTPUT"], "a") as outputs, \
            open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
        print(f"code={code}", file=outputs)
        print(f"## Time to Go {version} ({code}) · {tag}\n\n{purpose}\n\nSource: `{sha}`\n", file=summary)
        for key, filename in [("apk", "unsigned.apk"), ("aab", "unsigned.aab"), ("notes", "notes.txt")]:
            digest = hashlib.sha256((out / filename).read_bytes()).hexdigest()
            print(f"{key}={digest}", file=outputs)
            print(f"- {filename} SHA-256 `{digest}`", file=summary)
        print("\n### Release notes\n\n" + notes, file=summary)


if __name__ == "__main__":
    main()
