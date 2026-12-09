#!/usr/bin/env python3
"""Read-only fifteen-run Gemini Live benchmark. Bearer is read from env and never printed."""
import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path

BASE = os.environ.get("JARVIS_WORKER_URL", "https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev").rstrip("/")
TOKEN = os.environ.get("JARVIS_BENCH_BEARER", "")
if not TOKEN:
    print("AUTH NOT VERIFIED: set JARVIS_BENCH_BEARER in the environment; token was not printed.")
    sys.exit(2)
DIAGNOSTICS_ONLY = os.environ.get("JARVIS_GEMINI_DIAGNOSTICS_ONLY") == "1"
if not DIAGNOSTICS_ONLY and not os.environ.get("JARVIS_ASR_FINAL_MS"):
    print("MEASUREMENTS REQUIRED: set measured JARVIS_ASR_FINAL_MS; zero placeholders are not accepted.")
    sys.exit(2)
payload = {
    "runs": 1 if DIAGNOSTICS_ONLY else 15,
    "prompt": "வணக்கம். இன்று எப்படி இருக்கிறீர்கள்?",
    "diagnostics_only": DIAGNOSTICS_ONLY,
    "slow_primary_test_mode": False,
}
if not DIAGNOSTICS_ONLY:
    payload["asr_final_ms"] = int(os.environ["JARVIS_ASR_FINAL_MS"])

def post_json(path: str, body: dict, timeout: int = 60):
    request = urllib.request.Request(
        BASE + path,
        data=json.dumps(body).encode(),
        headers={"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json", "User-Agent": "JARVIS-CI-Gemini-Live-Bench/1.0"},
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return json.loads(response.read().decode())

def distribution(values):
    values = sorted(values)
    if not values:
        return None
    n = len(values)
    median = values[n // 2] if n % 2 else round((values[n // 2 - 1] + values[n // 2]) / 2)
    return {"average": round(sum(values) / n), "median": median, "p90": values[max(0, (9 * n + 9) // 10 - 1)], "worst": values[-1]}

request = urllib.request.Request(
    BASE + "/internal/gemini-live-bench",
    data=json.dumps(payload).encode(),
    headers={"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json", "User-Agent": "JARVIS-CI-Gemini-Live-Bench/1.0"},
    method="POST",
)
try:
    with urllib.request.urlopen(request, timeout=360) as response:
        result = json.loads(response.read().decode())
        glm_samples = []
        if not DIAGNOSTICS_ONLY:
            for run in range(1, 16):
                try:
                    sample = post_json("/internal/glm-only-first-token", {"prompt": payload["prompt"]})
                    glm_samples.append({"run": run, **sample})
                except Exception as error:
                    glm_samples.append({"run": run, "status": "error", "error": type(error).__name__ + ": " + str(error)[:140], "first_token_ms": None})
            glm_values = [x["first_token_ms"] for x in glm_samples if isinstance(x.get("first_token_ms"), (int, float))]
            result["glm_only_runs"] = len(glm_values)
            result["glm_only_samples"] = glm_samples
            result.setdefault("stage_distribution_ms", {})["glm_only_first_token"] = distribution(glm_values)
            result["glm_only_status"] = "ok" if len(glm_values) == 15 else "partial"
            Path("gemini-live-bench.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(json.dumps(result, ensure_ascii=False, indent=2))
        if not DIAGNOSTICS_ONLY:
            print(f"BENCH_RUNS={result.get('runs')} FALLBACK_FIRED={result.get('fallback_fired_count')} GATE_MEDIAN_MS={result.get('gate_median_ms')} GATE_P90_MS={result.get('gate_p90_ms')}")
        passed = result.get("status") == "ok" and (
            DIAGNOSTICS_ONLY or (
                result.get("runs") == 15
                and result.get("gate_passed") is True
                and isinstance(result.get("gate_median_ms"), (int, float))
                and result["gate_median_ms"] <= 2000
                and isinstance(result.get("gate_p90_ms"), (int, float))
                and result["gate_p90_ms"] <= 2500
                and result.get("glm_only_runs") == 15
            )
        )
        sys.exit(0 if passed else 1)
except urllib.error.HTTPError as error:
    print("HTTP", error.code, error.read(1000).decode(errors="replace"))
    sys.exit(1)
except Exception as error:
    print("Benchmark failed:", type(error).__name__, str(error)[:180])
    sys.exit(1)
