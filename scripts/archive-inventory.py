#!/usr/bin/env python3
"""Read-only inventory or private JSONL backup for the two CLIP collections."""
import argparse
from datetime import datetime, timedelta, timezone
import json
import os
from pathlib import Path
import re
import subprocess
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

COLLECTIONS = ("clipEvents", "clipInvitations")


def documents(url, headers, params):
    page = None
    while True:
        query = {**params, "pageSize": 100}
        if page:
            query["pageToken"] = page
        with urlopen(Request(f"{url}?{urlencode(query)}", headers=headers), timeout=30) as response:
            result = json.load(response)
        yield from result.get("documents", [])
        page = result.get("nextPageToken")
        if not page:
            return


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", required=True)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--backup", action="store_true", help="Include full private Firestore fields")
    parser.add_argument("--emulator", action="store_true", help="Use local Firestore on port 8080")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-z][a-z0-9-]{4,29}", args.project):
        parser.error("Use a Firebase project ID")
    if args.emulator and not args.project.startswith(("demo-", "cliperoo-rules-test")):
        parser.error("Use a local test project ID with --emulator")
    if args.emulator:
        origin = "http://127.0.0.1:8080"
        token = "owner"
        read_params = {}
    else:
        origin = "https://firestore.googleapis.com"
        token = subprocess.run(["gcloud", "auth", "print-access-token"], check=True,
                               stdout=subprocess.PIPE, text=True).stdout.strip()
        read_time = (datetime.now(timezone.utc) - timedelta(seconds=2)).isoformat().replace("+00:00", "Z")
        read_params = {"readTime": read_time}
    root = f"{origin}/v1/projects/{args.project}/databases/(default)/documents"
    headers = {"Authorization": f"Bearer {token}"}
    counts = dict.fromkeys(COLLECTIONS, 0)
    fd = os.open(args.output, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as output:
            json.dump({"project": args.project, "readTime": read_params.get("readTime"),
                       "backup": args.backup, "emulator": args.emulator}, output)
            output.write("\n")
            for collection in COLLECTIONS:
                params = dict(read_params)
                if not args.backup:
                    params["mask.fieldPaths"] = "status" if collection == "clipInvitations" else "createdAt"
                for record in documents(f"{root}/{collection}", headers, params):
                    json.dump(record, output, separators=(",", ":"))
                    output.write("\n")
                    counts[collection] += 1
    except BaseException:
        args.output.unlink()
        raise
    print(json.dumps({"project": args.project, "collections": counts, "file": str(args.output)}))


if __name__ == "__main__":
    try:
        main()
    except HTTPError as error:
        raise SystemExit(f"Firestore inventory failed with HTTP {error.code}")
    except (OSError, URLError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"Firestore inventory failed: {error}")
