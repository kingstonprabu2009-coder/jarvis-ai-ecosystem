#!/usr/bin/env python3
"""Read-only five-run Gemini Live benchmark. Bearer is read from env and never printed."""
import json
import os
import sys
import urllib.error
import urllib.request

BASE = os.environ.get("JARVIS_WORKER_URL", "https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev").rstrip("/")
TOKEN = os.environ.get("JARVIS_BENCH_BEARER", "")
if not TOKEN:
    print("AUTH NOT VERIFIED: set JARVIS_BENCH_BEARER in the environment; token was not printed.")
    sys.exit(2)
if not os.environ.get("JARVIS_ASR_FINAL_MS") or not os.environ.get("JARVIS_BRAIN_FIRST_TOKEN_MS"):
    print("MEASUREMENTS REQUIRED: set measured JARVIS_ASR_FINAL_MS and JARVIS_BRAIN_FIRST_TOKEN_MS; zero placeholders are not accepted.")
    sys.exit(2)
payload = {
    "runs": 5,
    "prompt": "வணக்கம். இன்று எப்படி இருக்கிறீர்கள்?",
    "asr_final_ms": int(os.environ.get("JARVIS_ASR_FINAL_MS", "0")),
    "brain_first_token_ms": int(os.environ.get("JARVIS_BRAIN_FIRST_TOKEN_MS", "0")),
}
request = urllib.request.Request(
    BASE + "/internal/gemini-live-bench",
    data=json.dumps(payload).encode(),
    headers={"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json", "User-Agent": "JARVIS-CI-Gemini-Live-Bench/1.0"},
    method="POST",
)
try:
    with urllib.request.urlopen(request, timeout=180) as response:
        result = json.loads(response.read().decode())
        print(json.dumps(result, ensure_ascii=False, indent=2))
        sys.exit(0 if result.get("status") == "ok" and result.get("gate_passed") else 1)
except urllib.error.HTTPError as error:
    print("HTTP", error.code, error.read(1000).decode(errors="replace"))
    sys.exit(1)
except Exception as error:
    print("Benchmark failed:", type(error).__name__, str(error)[:180])
    sys.exit(1)
