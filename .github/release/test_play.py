# SPDX-FileCopyrightText: 2026 Marcin Zalewski
# SPDX-License-Identifier: GPL-3.0-or-later


"""The release check must never upload, commit or touch a different track."""

import hashlib
import unittest
from unittest.mock import Mock

import play

TAG = "v0.1.4"
CODE = 5
BUNDLE = b"simulated upload"
NOTES = "One small change."
ACTIVE = {"status": "completed", "versionCodes": ["4"], "name": "4 (0.1.3)"}
TRACK = {"track": "alpha", "releases": [ACTIVE]}
PENDING = {
    "name": "5 (0.1.4)",
    "versionCodes": ["5"],
    "status": "draft",
    "releaseNotes": [{"language": "en-US", "text": NOTES}],
}
UPDATED = {"track": "alpha", "releases": [ACTIVE, PENDING]}
RECEIPT = {"versionCode": CODE, "sha256": hashlib.sha256(BUNDLE).hexdigest()}
ROOT = "/androidpublisher/v3/applications/io.github.marcinz.timetogo/edits"
EDIT = ROOT + "/edit-1"
READ = [("POST", ROOT, {}), ("GET", EDIT + "/tracks/alpha")]
UPLOAD = ("POST", "/upload" + EDIT + "/bundles?uploadType=media", BUNDLE)
UPDATE = ("PUT", EDIT + "/tracks/alpha", UPDATED)
VALIDATE = ("POST", EDIT + ":validate")
COMMIT = ("POST", EDIT + ":commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW")
DISCARD = ("DELETE", EDIT)


class PlayTest(unittest.TestCase):
    def setUp(self):
        self.api = Mock()

    def calls(self):
        return [call.args for call in self.api.call_args_list]

    def release(self):
        play.run(self.api, TAG, CODE, BUNDLE, NOTES)

    def test_probe_only_reads_alpha_and_deletes_the_edit(self):
        self.api.side_effect = [{"id": "edit-1"}, TRACK, {}]
        # Even if artifacts were provided, the probe must ignore them.
        play.run(self.api, "v0.0.0-check", CODE, BUNDLE, NOTES)
        self.assertEqual(self.calls(), [*READ, DISCARD])

    def test_failed_read_also_discards_the_edit(self):
        self.api.side_effect = [{"id": "edit-1"}, RuntimeError("denied"), {}]
        with self.assertRaisesRegex(RuntimeError, "denied"):
            play.run(self.api, play.PROBE)
        self.assertEqual(self.calls(), [*READ, DISCARD])

    def test_failed_probe_cleanup_fails_the_check(self):
        self.api.side_effect = [{"id": "edit-1"}, TRACK, RuntimeError("delete failed")]
        with self.assertRaisesRegex(RuntimeError, "delete failed"):
            play.run(self.api, play.PROBE)
        self.assertEqual(self.calls(), [*READ, DISCARD])

    def test_alpha_only_retains_existing_release_and_commits_draft(self):
        self.api.side_effect = [{"id": "edit-1"}, TRACK, RECEIPT, UPDATED, {}, {}]
        self.release()
        self.assertEqual(self.calls(), [*READ, UPLOAD, UPDATE, VALIDATE, COMMIT])

    def test_invalid_inputs_make_no_api_calls(self):
        for args in [("main", CODE, BUNDLE, NOTES), ("v0.0.0-check2", CODE, BUNDLE, NOTES),
                     (TAG, 4, BUNDLE, NOTES), (TAG, CODE, b"", NOTES),
                     (TAG, CODE, BUNDLE, ""), (TAG, CODE, BUNDLE, "🎸" * 251)]:
            with self.subTest(args=args[:2]), self.assertRaises(RuntimeError):
                play.run(self.api, *args)
        self.api.assert_not_called()

    def test_no_upload_when_the_track_is_busy_or_version_is_stale(self):
        for track in [UPDATED, {**TRACK, "track": "beta"},
                      {"track": "alpha", "releases": [{**ACTIVE, "status": "inProgress"}]},
                      {"track": "alpha", "releases": [{**ACTIVE, "versionCodes": ["5"]}]}]:
            with self.subTest(track=track):
                self.api.reset_mock()
                self.api.side_effect = [{"id": "edit-1"}, track, {}]
                with self.assertRaises(RuntimeError):
                    self.release()
                self.assertEqual(self.calls(), [*READ, DISCARD])

    def test_wrong_upload_response_never_changes_the_track(self):
        for receipt in [{**RECEIPT, "versionCode": 6}, {**RECEIPT, "sha256": "mismatch"}]:
            with self.subTest(receipt=receipt):
                self.api.reset_mock()
                self.api.side_effect = [{"id": "edit-1"}, TRACK, receipt, {}]
                with self.assertRaises(RuntimeError):
                    self.release()
                self.assertEqual(self.calls(), [*READ, UPLOAD, DISCARD])

    def test_unexpected_update_never_commits(self):
        for response in [{**UPDATED, "track": "production"}, TRACK,
                         {"track": "alpha", "releases": [PENDING]},
                         {"track": "alpha", "releases": [ACTIVE, {**PENDING, "status": "completed"}]},
                         {"track": "alpha", "releases": [ACTIVE, {**PENDING, "versionCodes": ["6"]}]}]:
            with self.subTest(response=response):
                self.api.reset_mock()
                self.api.side_effect = [{"id": "edit-1"}, TRACK, RECEIPT, response, {}]
                with self.assertRaises(RuntimeError):
                    self.release()
                self.assertEqual(self.calls(), [*READ, UPLOAD, UPDATE, DISCARD])

    def test_never_retry_validation_or_commit_if_in_review(self):
        for validate_ok in [False, True]:
            with self.subTest(validate_ok=validate_ok):
                self.api.reset_mock()
                self.api.side_effect = [{"id": "edit-1"}, TRACK, RECEIPT, UPDATED,
                                        *([{}] if validate_ok else []), RuntimeError("busy"), {}]
                with self.assertRaisesRegex(RuntimeError, "busy"):
                    self.release()
                self.assertEqual(self.calls(), [*READ, UPLOAD, UPDATE, VALIDATE,
                                                *([COMMIT] if validate_ok else []), DISCARD])
