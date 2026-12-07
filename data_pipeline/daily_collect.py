#!/usr/bin/env python3
"""Daily, metadata-only discovery. Writes an approval queue; never trains or ingests."""
import datetime as dt
import hashlib
import json
import re
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CONFIG = ROOT / "data_pipeline" / "daily_sources.json"
STAGING = ROOT / "data_pipeline" / "staging"
REPORTS = ROOT / "data_pipeline" / "reports"

# Deliberately conservative. Unknown, NC, ND, custom and missing licences are rejected.
ALLOWED = {
    "mit", "apache-2.0", "bsd-2-clause", "bsd-3-clause",
    "cc0-1.0", "cc-by-4.0", "cc-by-sa-4.0",
    "isc", "unlicense", "mpl-2.0"
}
EMAIL = re.compile(r"\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b", re.I)
PHONE = re.compile(r"(?<!\d)(?:\+?\d[\d .()\-]{8,}\d)(?!\d)")
HANDLE = re.compile(r"(?<!\w)@[A-Za-z0-9_]{2,}")
SECRET = re.compile(r"(?i)(?:api[_-]?key|access[_-]?token|secret|password)\s*[:=]\s*\S+")
MAX_TEXT = 1200
UA = "JARVIS-Daily-Open-Data-Discovery/1.0 (metadata-only; no downloads)"


def request_json(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=20) as response:
        return json.loads(response.read(2_000_000).decode("utf-8"))


def safe_description(value):
    text = re.sub(r"<[^>]*>", " ", str(value or ""))
    text = re.sub(r"\s+", " ", text).strip()
    if len(text) > MAX_TEXT:
        text = text[:MAX_TEXT]
    if EMAIL.search(text) or PHONE.search(text) or HANDLE.search(text) or SECRET.search(text):
        return None
    return text


def license_id(value):
    if isinstance(value, dict):
        value = value.get("spdx_id") or value.get("key") or value.get("name")
    if not isinstance(value, str):
        return ""
    value = value.strip().lower()
    aliases = {"bsd 3-clause": "bsd-3-clause", "bsd 2-clause": "bsd-2-clause",
               "cc by 4.0": "cc-by-4.0", "cc by-sa 4.0": "cc-by-sa-4.0",
               "cc0": "cc0-1.0", "cc0: public domain": "cc0-1.0",
               "apache license 2.0": "apache-2.0"}
    return aliases.get(value, value)


def add(records, stats, *, provider, item_id, title, description, url, license_value, topic):
    stats["discovered"] += 1
    lic = license_id(license_value)
    if lic not in ALLOWED:
        stats["rejected_license"] += 1
        return
    desc = safe_description(description)
    clean_title = safe_description(title)
    if desc is None or clean_title is None:
        stats["rejected_privacy"] += 1
        return
    if (not clean_title or len(clean_title) < 3
            or not re.search(r"[A-Za-z0-9\u0b80-\u0bff]", clean_title)
            or any(marker in (clean_title + " " + desc).lower()
                   for marker in ("lorem ipsum", "click here to download", "casino spam"))
            or (len(desc.split()) >= 12 and len(set(desc.lower().split())) <= 3)):
        stats["rejected_quality"] += 1
        return
    canonical = (provider + ":" + str(item_id)).lower()
    digest = hashlib.sha256(canonical.encode()).hexdigest()
    if digest in seen:
        stats["duplicates"] += 1
        return
    seen.add(digest)
    records.append({
        "id": digest,
        "provider": provider,
        "source_id": str(item_id),
        "title": clean_title,
        "description": desc,
        "url": url,
        "license": lic,
        "topic": topic,
        "status": "pending_kingston_approval",
        "approved": False,
        "collected_at": dt.datetime.now(dt.timezone.utc).isoformat()
    })
    stats["accepted"] += 1


def collect_hf(kind, specs, records, stats):
    endpoint = "datasets" if kind == "dataset" else "models"
    for spec in specs:
        query = urllib.parse.urlencode({"search": spec["query"], "limit": 12, "full": "true"})
        try:
            rows = request_json(f"https://huggingface.co/api/{endpoint}?{query}")
            for item in rows if isinstance(rows, list) else []:
                card = item.get("cardData") or {}
                add(records, stats, provider="Hugging Face " + kind,
                    item_id=item.get("id", ""), title=item.get("id", ""),
                    description=card.get("description", "") or item.get("pipeline_tag", ""),
                    url="https://huggingface.co/" + item.get("id", ""),
                    license_value=card.get("license"), topic=spec["topic"])
        except Exception as exc:
            stats["errors"].append({"source": "Hugging Face " + kind, "query": spec["query"],
                                    "error": type(exc).__name__})
        time.sleep(0.35)


def collect_github(specs, records, stats):
    for spec in specs:
        query = urllib.parse.urlencode({"q": spec["query"] + " in:name,description,readme",
                                        "sort": "stars", "order": "desc", "per_page": 20})
        try:
            payload = request_json("https://api.github.com/search/repositories?" + query)
            for item in payload.get("items", []):
                lic = (item.get("license") or {}).get("spdx_id")
                add(records, stats, provider="GitHub repository",
                    item_id=item.get("full_name", ""), title=item.get("full_name", ""),
                    description=item.get("description", ""),
                    url=item.get("html_url", ""), license_value=lic, topic=spec["topic"])
        except urllib.error.HTTPError as exc:
            stats["errors"].append({"source": "GitHub", "query": spec["query"],
                                    "error": "HTTP " + str(exc.code)})
        except Exception as exc:
            stats["errors"].append({"source": "GitHub", "query": spec["query"],
                                    "error": type(exc).__name__})
        time.sleep(1.0)


def collect_kaggle(specs, records, stats):
    # Kaggle's supported API requires account credentials. Never request/store credentials.
    # A no-auth public endpoint may change or reject requests; probe once, then record status.
    for spec in specs:
        query = urllib.parse.urlencode({"search": spec["query"], "pageSize": 10})
        try:
            payload = request_json("https://www.kaggle.com/api/v1/datasets/list?" + query)
            for item in payload if isinstance(payload, list) else []:
                lic = item.get("licenseName") or item.get("license")
                ref = item.get("ref", "")
                add(records, stats, provider="Kaggle dataset",
                    item_id=ref, title=item.get("title", ""),
                    description=item.get("subtitle", ""),
                    url="https://www.kaggle.com/datasets/" + ref,
                    license_value=lic, topic=spec["topic"])
        except urllib.error.HTTPError as exc:
            stats["errors"].append({"source": "Kaggle", "query": spec["query"],
                                    "error": "public metadata endpoint HTTP " + str(exc.code)})
        except Exception as exc:
            stats["errors"].append({"source": "Kaggle", "query": spec["query"],
                                    "error": type(exc).__name__})


def main():
    global seen
    config = json.loads(CONFIG.read_text(encoding="utf-8"))
    date = dt.datetime.now(dt.timezone.utc).date().isoformat()
    STAGING.mkdir(parents=True, exist_ok=True)
    REPORTS.mkdir(parents=True, exist_ok=True)
    records = []
    stats = {"discovered": 0, "accepted": 0, "rejected_license": 0,
             "rejected_privacy": 0, "rejected_quality": 0, "duplicates": 0, "errors": []}
    seen = set()
    collect_hf("dataset", config["huggingface_datasets"], records, stats)
    collect_hf("model", config["huggingface_models"], records, stats)
    collect_github(config["github_repository_searches"], records, stats)
    collect_kaggle(config["kaggle_queries"], records, stats)

    stage_file = STAGING / (date + ".jsonl")
    with stage_file.open("w", encoding="utf-8") as out:
        for record in records:
            out.write(json.dumps(record, ensure_ascii=False) + "\n")
    report = {
        "date_utc": date,
        "summary": {k: v for k, v in stats.items() if k != "errors"},
        "accepted_by_provider": dict(Counter(x["provider"] for x in records)),
        "accepted_by_topic": dict(Counter(x["topic"] for x in records)),
        "errors": stats["errors"],
        "staging_file": stage_file.name,
        "staging_records": len(records),
        "brain_ingest": False,
        "training": False,
        "raw_audio_video_code_downloads": False,
        "approval_required": True,
        "license_allowlist": sorted(ALLOWED)
    }
    (REPORTS / (date + ".json")).write_text(json.dumps(report, ensure_ascii=False, indent=2),
                                             encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
