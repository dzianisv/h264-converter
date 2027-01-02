#!/usr/bin/env python3
"""Check whether a version code is already on a Google Play track.

Used by .github/workflows/publish-play-store.yml before the internal-track
upload: Play rejects re-uploading an AAB whose version code already exists
on another track ("Version code N has already been used"), so a re-run
after a failed promote dies at the upload step and never reaches the
promote step. This check makes the publish idempotent: the upload is
skipped when the version code is already on the internal track and the
run goes straight to promoting it.

Usage (service-account JSON via env, never via argv):
  PLAY_STORE_SERVICE_ACCOUNT_JSON='...' python3 tools/check_version_on_track.py \
    --package dev.dzianisv.convert264 --track internal --version-code 37

Exit 0 and prints already_uploaded=true|false (and writes it to
$GITHUB_OUTPUT when set, for the workflow's upload-step condition).
Exit 2 when the secret is missing or invalid, exit 1 on an API error —
fail closed, never assume "not uploaded" and re-upload blindly.
"""

import argparse
import os
import sys
from pathlib import Path

# tools/ is sys.path[0] when run as `python3 tools/check_version_on_track.py`;
# keep the lookup explicit so the import works from any cwd.
sys.path.insert(0, str(Path(__file__).resolve().parent))

from promote_play_release import load_service_account


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package", required=True, help="e.g. dev.dzianisv.convert264")
    parser.add_argument("--track", required=True, help="e.g. internal")
    parser.add_argument("--version-code", required=True, help="e.g. 37")
    args = parser.parse_args()

    # Load the secret first: a missing/invalid secret must fail here
    # with the clear exit-2 message, before any google import is used.
    credentials = load_service_account()

    from googleapiclient.discovery import build

    service = build("androidpublisher", "v3", credentials=credentials)
    edits = service.edits()
    edit = edits.insert(body={}, packageName=args.package).execute()
    edit_id = edit["id"]
    try:
        track = edits.tracks().get(
            editId=edit_id, packageName=args.package, track=args.track
        ).execute()
    finally:
        # A failed read must not linger: a stale open edit blocks later edits.
        try:
            edits.delete(editId=edit_id, packageName=args.package).execute()
        except Exception:
            pass

    releases = track.get("releases", [])
    wanted = str(args.version_code)
    found = any(
        wanted in [str(v) for v in r.get("versionCodes", [])] for r in releases
    )
    value = "true" if found else "false"
    print(
        f"version code {wanted} on track {args.track!r}: already_uploaded={value} "
        f"(releases: {len(releases)})"
    )
    output = os.environ.get("GITHUB_OUTPUT")
    if output:
        with open(output, "a", encoding="utf-8") as f:
            f.write(f"already_uploaded={value}\n")
    else:
        print(f"already_uploaded={value}")


if __name__ == "__main__":
    main()
