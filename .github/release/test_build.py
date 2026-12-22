# SPDX-FileCopyrightText: 2026 Marcin Zalewski
# SPDX-License-Identifier: GPL-3.0-or-later


import unittest

import inspect_build as build


def xml(permission="READ_CALENDAR", extra=""):
    return f"""
        <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                  package="io.github.marcinz.timetogo" android:versionName="0.1.4"
                  android:versionCode="5">
            <uses-permission android:name="android.permission.{permission}"/>
            {extra}
            <application android:debuggable="false"/>
        </manifest>"""


class BuildTest(unittest.TestCase):
    def test_release_identity(self):
        version, code, _ = build.manifest(xml())
        self.assertEqual((version, code), ("0.1.4", 5))

    def test_private_offline_release(self):
        for manifest in [
            xml("WRITE_CALENDAR"), xml("POST_NOTIFICATIONS"),
            xml().replace("false", "true"),
            xml().replace("timetogo", "timetogo.debug"),
            xml(extra='<uses-permission android:name="android.permission.INTERNET"/>'),
            xml(extra='<uses-permission-sdk-23 android:name="android.permission.ACCESS_FINE_LOCATION"/>'),
        ]:
            with self.subTest(manifest=manifest), self.assertRaises(RuntimeError):
                build.manifest(manifest)

    def test_only_the_top_version_is_used(self):
        text = "# Changes\n\n## 0.1.4 · version code 5 · Alpha\n\n- New\n\n## 0.1.3 · version code 4\n- Old"
        self.assertEqual(build.release_notes(text, "0.1.4", 5), "- New")
        for version, code in [("0.1.3", 4), ("0.1.4", 50)]:
            with self.assertRaises(RuntimeError):
                build.release_notes(text, version, code)

    def test_no_blank_or_oversized_notes(self):
        for notes in ["  ", "x" * 501]:
            with self.assertRaises(RuntimeError):
                build.release_notes(f"## 0.1.4 · version code 5\n\n{notes}", "0.1.4", 5)
