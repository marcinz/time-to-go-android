# SPDX-FileCopyrightText: 2026 Marcin Zalewski
# SPDX-License-Identifier: GPL-3.0-or-later

"""Stage one Alpha draft, or probe permissions without uploading or committing."""

import hashlib
import json
import os
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

APP = "io.github.marcinz.timetogo"
BASE = "https://androidpublisher.googleapis.com"
EDITS = f"/androidpublisher/v3/applications/{APP}/edits"
PROBE = "v0.0.0-check"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def request(method, path, body=None):
    data = None
    headers = {"Authorization": "Bearer " + os.environ["PLAY_TOKEN"]}
    if isinstance(body, bytes):
        data = body
        headers["Content-Type"] = "application/octet-stream"
    elif body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(BASE + path, data=data, method=method, headers=headers)
    try:
        with urllib.request.build_opener(NoRedirect).open(req, timeout=180) as response:
            return json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as exc:
        # Don't emit headers, tokens or arbitrary server text as workflow commands.
        try:
            code = json.loads(exc.read()).get("error", {}).get("status", "")
        except (ValueError, AttributeError):
            code = ""
        safe = code if isinstance(code, str) and re.fullmatch("[A-Z_]+", code) else ""
        raise RuntimeError(f"Play API {method} {path.split('?')[0]} failed: HTTP {exc.code} {safe}") from None


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


def completed(track):
    check(track.get("track") == "alpha", "Unexpected Play track")
    releases = track.get("releases", [])
    check(all(item.get("status") == "completed" for item in releases),
          "An Alpha draft or unfinished rollout exists. Resolve it in Play Console first.")
    return releases


def draft(api, edit, track, tag, code, bundle, notes):
    existing = completed(track)
    previous = [int(v) for item in existing for v in item["versionCodes"]]
    check(code > max([4, *previous]), "The Play version code must increase")
    result = api("POST", "/upload" + edit + "/bundles?uploadType=media", bundle)
    check(result.get("versionCode") == code, "Google returned a different version code")
    check(result.get("sha256") == hashlib.sha256(bundle).hexdigest(), "Bundle digest mismatch")
    candidate = {
        "name": f"{code} ({tag[1:]})",
        "versionCodes": [str(code)],
        "status": "draft",
        "releaseNotes": [{"language": "en-US", "text": notes}],
    }
    # Retain active releases. Reject any unexpected response before committing.
    expected = {"track": "alpha", "releases": [*existing, candidate]}
    response = api("PUT", edit + "/tracks/alpha", expected)
    check(response.get("track") == "alpha", "Unexpected update target")
    releases = response.get("releases", [])
    pending = [r for r in releases if r.get("status") == "draft"]
    check(len(pending) == 1 and pending[0].get("versionCodes") == [str(code)],
          "Google did not stage this bundle as a draft")
    active = completed({"track": "alpha", "releases": [r for r in releases if r not in pending]})
    check(sorted(int(v) for r in active for v in r["versionCodes"]) == sorted(previous),
          "The set of active versions would change")
    api("POST", edit + ":validate")
    # The API default can cancel another review. Never fall back to that default.
    api("POST", edit + ":commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW")


def run(api, tag, code=None, bundle=None, notes=None):
    if tag != PROBE:
        check(re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", tag), "Expected a version tag")
        check(type(code) is int and code > 4 and bundle, "Invalid release inputs")
        check(notes and len(notes.encode("utf-16-le")) <= 1000, "Check the Play notes length")
    edit_id = api("POST", EDITS, {})["id"]
    check(re.fullmatch("[A-Za-z0-9_-]+", edit_id), "Invalid Play edit ID")
    edit = EDITS + "/" + edit_id
    committed = False
    try:
        track = api("GET", edit + "/tracks/alpha")
        check(track.get("track") == "alpha", "Unable to read the Alpha track")
        if tag == PROBE:
            print("Connected to the Time to Go Alpha track. No upload or track change.")
            return
        draft(api, edit, track, tag, code, bundle, notes)
        committed = True
        print(f"Saved Alpha draft {code} ({tag[1:]}). Review and rollout remain manual.")
    finally:
        if not committed:
            failed = sys.exc_info()[0] is not None
            try:
                api("DELETE", edit)
                print("Discarded the temporary Play edit.")
            except Exception:
                if not failed:
                    raise
                print("Could not confirm edit cleanup. Check the Alpha track before retrying.",
                      file=sys.stderr)


if __name__ == "__main__":
    ref = os.environ["GITHUB_REF_NAME"]
    check(os.environ["GITHUB_EVENT_NAME"] == "push" and os.environ["GITHUB_REF_TYPE"] == "tag",
          "Only pushed tags may connect to Play")
    if ref == PROBE:
        run(request, ref)
    else:
        run(request, ref, int(os.environ["VERSION_CODE"]), Path("signed.aab").read_bytes(),
            Path("input/notes.txt").read_text(encoding="utf-8").strip())
