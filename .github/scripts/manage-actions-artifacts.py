#!/usr/bin/env python3
"""Keep GitHub Actions artifact storage below the repository's 0.5 GB allowance."""
from __future__ import annotations
import json
import os
import subprocess
import sys

THRESHOLD = int(0.4 * 1024**3)
PROTECTED_RUN_IDS = {46819107203, 46912708683}
PROTECTED_ARTIFACT_NAMES = {"JARVIS-voice-approval-samples"}
CURRENT_RUN_ID = int(os.environ.get("GITHUB_RUN_ID", "0"))
REPO = os.environ["GITHUB_REPOSITORY"]
BRANCH = os.environ["GITHUB_REF_NAME"]
MODE = sys.argv[1]
DRY_RUN = "--dry-run" in sys.argv[2:]

def gh(*args: str) -> str:
    return subprocess.run(["gh", *args], check=True, text=True, capture_output=True).stdout

def list_artifacts() -> list[dict]:
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/actions/artifacts?per_page=100"))
    return [item for page in pages for item in page.get("artifacts", [])]

def workflow_runs() -> list[dict]:
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/actions/workflows/ci-android.yml/runs?branch={BRANCH}&per_page=100"))
    return [run for page in pages for run in page.get("workflow_runs", [])]

def branch_artifacts(items: list[dict], run_ids: set[int]) -> list[dict]:
    return [item for item in items if (item.get("workflow_run") or {}).get("head_branch") == BRANCH and int((item.get("workflow_run") or {}).get("id", 0)) in run_ids]

def delete(item: dict) -> None:
    action = "WOULD_DELETE" if DRY_RUN else "DELETED"
    if not DRY_RUN:
        gh("api", "--method", "DELETE", f"repos/{REPO}/actions/artifacts/{item['id']}")
    print(f"{action} id={item['id']} name={item['name']} run={item['workflow_run']['id']} bytes={item['size_in_bytes']}", flush=True)

def storage_guard() -> None:
    items = list_artifacts()
    total = sum(int(x["size_in_bytes"]) for x in items)
    print(f"ARTIFACT_STORAGE_BEFORE count={len(items)} bytes={total} GiB={total / 1024**3:.6f}", flush=True)
    if total <= THRESHOLD:
        print("ARTIFACT_STORAGE_GUARD no deletion needed (<= 0.4 GiB)")
        return
    run_ids = {int(run["id"]) for run in workflow_runs()}
    candidates = sorted((x for x in branch_artifacts(items, run_ids) if x.get("name") not in PROTECTED_ARTIFACT_NAMES and int((x.get("workflow_run") or {}).get("id", 0)) not in PROTECTED_RUN_IDS and int((x.get("workflow_run") or {}).get("id", 0)) != CURRENT_RUN_ID), key=lambda x: (x.get("created_at", ""), int(x["id"])))
    for item in candidates:
        if total <= THRESHOLD:
            break
        delete(item)
        total -= int(item["size_in_bytes"])
    after = list_artifacts()
    actual_total = sum(int(x["size_in_bytes"]) for x in after)
    print(f"ARTIFACT_STORAGE_AFTER count={len(after)} bytes={actual_total} GiB={actual_total / 1024**3:.6f}", flush=True)
    if actual_total > THRESHOLD:
        raise SystemExit("Artifact storage remains above 0.4 GiB after pruning this workflow branch; stopping before build uploads to avoid quota failure.")

def keep_newest_run() -> None:
    runs = workflow_runs()
    if not runs:
        raise SystemExit(f"No ci-android.yml run found for branch {BRANCH}; refusing artifact deletion")
    newest_id = CURRENT_RUN_ID or int(runs[0]["id"])
    run_ids = {int(run["id"]) for run in runs}
    items = branch_artifacts(list_artifacts(), run_ids)
    total_before = sum(int(x["size_in_bytes"]) for x in items)
    print(f"KEEP_NEWEST_RUN branch={BRANCH} newest_run={newest_id} branch_artifacts={len(items)} bytes={total_before}", flush=True)
    for item in sorted(items, key=lambda x: (x.get("created_at", ""), int(x["id"]))):
        item_run_id = int(item["workflow_run"]["id"])
        if item.get("name") in PROTECTED_ARTIFACT_NAMES:
            print(f"PRESERVED_PROTECTED_ARTIFACT_NAME id={item['id']} name={item['name']} run={item_run_id} bytes={item['size_in_bytes']}", flush=True)
            continue
        if item_run_id == newest_id:
            continue
        if item_run_id in PROTECTED_RUN_IDS:
            print(f"PRESERVED_PROTECTED_ARTIFACT id={item['id']} name={item['name']} run={item_run_id} bytes={item['size_in_bytes']}", flush=True)
            continue
        if item_run_id == CURRENT_RUN_ID:
            print(f"PRESERVED_CURRENT_RUN_ARTIFACT id={item['id']} name={item['name']} run={item_run_id} bytes={item['size_in_bytes']}", flush=True)
            continue
        delete(item)
    if DRY_RUN:
        remaining = [x for x in items if int(x["workflow_run"]["id"]) == newest_id]
    else:
        remaining = [x for x in branch_artifacts(list_artifacts(), run_ids) if int(x["workflow_run"]["id"]) == newest_id]
    print(f"KEEP_NEWEST_RUN_AFTER run={newest_id} artifacts={len(remaining)} bytes={sum(int(x['size_in_bytes']) for x in remaining)}", flush=True)

if MODE == "guard":
    storage_guard()
elif MODE == "keep-newest":
    keep_newest_run()
else:
    raise SystemExit("usage: manage-actions-artifacts.py guard|keep-newest")
