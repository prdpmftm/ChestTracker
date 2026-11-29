#!/usr/bin/env python3
"""Create the Modrinth project, set its icon and upload the 2.9.0 version.

Usage:
    MODRINTH_TOKEN=mrp_xxx python3 modrinth/upload.py

The token is read from the environment and never written to disk.
"""
import json
import os
import sys
from pathlib import Path

import requests

API = "https://api.modrinth.com/v2"
ROOT = Path(__file__).resolve().parent.parent
JAR = ROOT / "build/libs/chesttracker-2.9.0+1.21.11.jar"
ICON = ROOT / "modrinth/icon-512.png"
DESCRIPTION = ROOT / "modrinth/description.md"
CHANGELOG = ROOT / "modrinth/changelog-2.9.0.md"

token = os.environ.get("MODRINTH_TOKEN", "").strip()
if not token:
    sys.exit("MODRINTH_TOKEN is not set")
if not JAR.exists():
    sys.exit(f"missing jar: {JAR}")

headers = {"Authorization": token, "User-Agent": "chesttracker-mgmt-dept/2.9.0"}

project = {
    "slug": "chest-tracker-mgmtdept",
    "title": "Chest Tracker (Mgmt_Dept port)",
    "description": "Client-side storage management with server-side search limits and nearby container sync.",
    "categories": ["storage", "utility"],
    "client_side": "required",
    "server_side": "optional",
    "body": DESCRIPTION.read_text(encoding="utf-8"),
    "issues_url": "https://github.com/prdpmftm/ChestTracker/issues",
    "source_url": "https://github.com/prdpmftm/ChestTracker",
    "license_id": "LGPL-3.0-only",
    "license_url": "https://github.com/prdpmftm/ChestTracker/blob/master/LICENSE",
    "project_type": "mod",
    # deprecated in the docs but still required by the API
    "initial_versions": [],
    "is_draft": True,
}

with ICON.open("rb") as fh:
    r = requests.post(
        f"{API}/project",
        headers=headers,
        data={"data": json.dumps(project)},
        files={"icon": ("icon.png", fh, "image/png")},
        timeout=120,
    )
print("create project:", r.status_code)
print(r.text[:800])
if r.status_code >= 400:
    # draft projects cannot be fetched publicly; reuse the id created earlier
    project_id = os.environ.get("MODRINTH_PROJECT_ID", "L3LRH06A")
    print("reusing existing project:", project_id)
else:
    project_id = r.json()["id"]
print("project id:", project_id)

# icon
with ICON.open("rb") as fh:
    r = requests.patch(
        f"{API}/project/{project_id}/icon",
        headers=headers,
        files={"icon": ("icon.png", fh, "image/png")},
        params={"ext": "png"},
        timeout=120,
    )
print("upload icon:", r.status_code, r.text[:300])

version = {
    "name": "2.9.0",
    "version_number": "2.9.0+1.21.11",
    "changelog": CHANGELOG.read_text(encoding="utf-8"),
    "game_versions": ["1.21.11"],
    "loaders": ["fabric"],
    "featured": True,
    "release_channel": "release",
    "status": "listed",
    "project_id": project_id,
    "file_parts": ["file"],
    "primary_file": "file",
    "dependencies": [
        {"project_id": "P7dR8mSH", "dependency_type": "required"},  # Fabric API
        {"project_id": "1eAoo2KR", "dependency_type": "required"},  # YACL
    ],
}

with JAR.open("rb") as fh:
    r = requests.post(
        f"{API}/version",
        headers=headers,
        data={"data": json.dumps(version)},
        files={"file": (JAR.name, fh, "application/java-archive")},
        timeout=300,
    )

print("upload version:", r.status_code)
print(r.text[:800])
if r.status_code < 400:
    print("done:", "https://modrinth.com/mod/chest-tracker-mgmtdept")
