#!/usr/bin/env python3
"""Check whether a versionCode is already on a Google Play track.

Why this exists: the Play API rejects uploading an AAB whose version
code already exists on another track ("Version code N has already been
used"). A publish run that uploaded to internal and then failed later
(e.g. v0.4.11 run 53220365040: upload OK, promote failed on 596-char
release notes) leaves the version code on the track, so every re-run
died at the upload step and the Promote step was unreachable. The
publish workflow runs this check before uploading and skips the upload
when the code is already present; the promote step then moves the
existing internal release to production.

Usage (service-account JSON via env, never via argv):
  PLAY_STORE_SERVICE_ACCOUNT_JSON='...' python3 tools/check_play_version.py \
    --package dev.dzianisv.convert264 --version-code 37

Prints exactly one line on stdout: already_uploaded=true|false.
Human diagnostics go to stderr. Exit 0 on a successful query (either
answer); exit 2 on a service-account error. A Play API error is uncaught
and exits 1 with a traceback — either way the check fails closed. The check is
read-only apart from opening (and deleting) an edit, which the
tracks.get call requires.
"""

import argparse
import json
import os
import sys

SCOPES = ["https://www.googleapis.com/auth/androidpublisher"]


def load_service_account():
    raw = os.environ.get("PLAY_STORE_SERVICE_ACCOUNT_JSON", "")
    if not raw.strip():
        print("PLAY_STORE_SERVICE_ACCOUNT_JSON is not set", file=sys.stderr)
        sys.exit(2)
    try:
        info = json.loads(raw)
    except json.JSONDecodeError as exc:
        print(f"PLAY_STORE_SERVICE_ACCOUNT_JSON is not valid JSON: {exc}", file=sys.stderr)
        sys.exit(2)
    from google.oauth2 import service_account

    return service_account.Credentials.from_service_account_info(info, scopes=SCOPES)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package", required=True, help="e.g. dev.dzianisv.convert264")
    parser.add_argument("--version-code", required=True, help="e.g. 37")
    parser.add_argument("--tracks", default="internal,production",
                        help="comma-separated tracks to check (default: internal,production)")
    args = parser.parse_args()
    wanted = str(args.version_code)
    tracks = [t.strip() for t in args.tracks.split(",") if t.strip()]

    # Load the credential first: with no SA in env this exits 2 with a
    # clear message before any googleapiclient import is attempted.
    credentials = load_service_account()
    from googleapiclient.discovery import build

    service = build("androidpublisher", "v3", credentials=credentials)
    edits = service.edits()
    edit = edits.insert(body={}, packageName=args.package).execute()
    edit_id = edit["id"]
    try:
        found_on = []
        for track in tracks:
            result = edits.tracks().get(
                editId=edit_id, packageName=args.package, track=track
            ).execute()
            for release in result.get("releases", []):
                codes = [str(v) for v in release.get("versionCodes", [])]
                if wanted in codes:
                    found_on.append(track)
                    print(
                        f"version code {wanted} already on track {track!r} "
                        f"(release status={release.get('status', '')!r})",
                        file=sys.stderr,
                    )
    finally:
        # A failed edit must not linger: a stale open edit blocks later edits.
        try:
            edits.delete(editId=edit_id, packageName=args.package).execute()
        except Exception:
            pass

    print(f"already_uploaded={'true' if found_on else 'false'}")


if __name__ == "__main__":
    main()
