#!/usr/bin/env python3
"""Read-only GitHub Actions artifact inventory. This script never deletes artifacts."""
from __future__ import annotations
import json
import os
import subprocess
import sys

PROTECTED_RUN_IDS = {46819107203, 46912708683, 47039525967, 47048137359}
REPO = os.environ["GITHUB_REPOSITORY"]
BRANCH = os.environ.get("GITHUB_REF_NAME", "")
MODE = sys.argv[1]

def gh(*args: str) -> str:
    return subprocess.run(["gh", *args], check=True, text=True, capture_output=True).stdout

def list_artifacts() -> list[dict]:
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/actions/artifacts?per_page=100"))
    return [item for page in pages for item in page.get("artifacts", [])]

def report() -> None:
    items = list_artifacts()
    total = sum(int(x.get("size_in_bytes", 0)) for x in items)
    print(f"ARTIFACT_STORAGE_READ_ONLY count={len(items)} bytes={total} GiB={total / 1024**3:.6f}")
    for item in items:
        run_id = int((item.get("workflow_run") or {}).get("id", 0))
        print(f"ARTIFACT id={item.get('id')} name={item.get('name')} run={run_id} bytes={item.get('size_in_bytes')} protected={str(run_id in PROTECTED_RUN_IDS).lower()}")
    print("ARTIFACT_POLICY no deletion, no retention pruning; preserve all artifacts")

if MODE not in {"guard", "keep-newest"}:
    raise SystemExit("usage: manage-actions-artifacts.py guard|keep-newest")
report()
