#!/usr/bin/env python3
"""Real authenticated PCM smoke test against the deployed JARVIS Worker WebSocket."""
import base64, json, os, shutil, subprocess, tempfile, time, urllib.error, urllib.request
import websocket

BASE = os.environ.get("JARVIS_WORKER_URL", "https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev").rstrip("/")
TOKEN = os.environ.get("JARVIS_BENCH_BEARER", "")
if not TOKEN:
    raise SystemExit("AUTH NOT VERIFIED: JARVIS_BENCH_BEARER is missing; token was not printed.")
for binary in ("espeak-ng", "ffmpeg"):
    if not shutil.which(binary):
        raise SystemExit(f"Required audio test utility missing: {binary}")

with tempfile.TemporaryDirectory(prefix="jarvis-live-pcm-") as tmp:
    wav_path, pcm_path = os.path.join(tmp, "spoken-input.wav"), os.path.join(tmp, "spoken-input.pcm")
    subprocess.run(["espeak-ng", "-v", "en-us", "-s", "145", "-w", wav_path,
                    "Hello Jarvis. Please reply with a short Tamil audio response."],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav_path,
                    "-ar", "16000", "-ac", "1", "-f", "s16le", pcm_path], check=True)
    pcm = open(pcm_path, "rb").read()
if len(pcm) < 640 or len(pcm) % 2:
    raise SystemExit("PCM generation failed validation.")

diag_request = urllib.request.Request(
    BASE + "/v1/voice/gemini/diag",
    headers={"Authorization": f"Bearer {TOKEN}", "Accept": "application/json", "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"},
    method="GET",
)
try:
    with urllib.request.urlopen(diag_request, timeout=50) as response:
        diagnostics = json.loads(response.read().decode("utf-8"))
except urllib.error.HTTPError as exc:
    try:
        detail = json.loads(exc.read().decode("utf-8"))
    except Exception:
        detail = {"error": "diagnostics_http_error"}
    print(json.dumps({"test": "authenticated_gemini_live_diagnostics", "http_status": exc.code, **detail}, indent=2))
    raise SystemExit(f"Authenticated /diag request failed with HTTP {exc.code}; response body contains only redacted stage/reason metadata.")
print(json.dumps({"test": "authenticated_gemini_live_diagnostics", **diagnostics}, indent=2))
ws_url = BASE.replace("https://", "wss://", 1).replace("http://", "ws://", 1) + "/v1/voice/gemini/live"
ws = websocket.create_connection(ws_url, header=[f"Authorization: Bearer {TOKEN}", "User-Agent: Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"],
                                 timeout=20, enable_multithread=True, suppress_origin=True)
started = time.monotonic()
ready_ms = first_audio_ms = None
sent_chunks = audio_chunks = audio_bytes = 0
turn_complete = False
try:
    while time.monotonic() - started < 25:
        try:
            message = json.loads(ws.recv())
        except websocket.WebSocketTimeoutException:
            continue
        kind = message.get("type")
        if kind == "ready":
            ready_ms = round((time.monotonic() - started) * 1000)
            break
        if kind in ("fallback", "error"):
            raise RuntimeError(f"Worker setup failed: {message.get('reason') or message.get('code') or kind}")
    if ready_ms is None:
        raise TimeoutError("Worker did not send ready within 25 seconds.")

    # 640 bytes = 20 ms of 16 kHz, mono, signed 16-bit PCM.
    for offset in range(0, len(pcm), 640):
        chunk = pcm[offset:offset + 640]
        if len(chunk) % 2:
            chunk = chunk[:-1]
        if not chunk:
            continue
        ws.send(json.dumps({"type": "audio_chunk", "sample_rate_hz": 16000,
                            "encoding": "pcm_s16le",
                            "data": base64.b64encode(chunk).decode("ascii")},
                           separators=(",", ":")))
        sent_chunks += 1
        time.sleep(0.020)
    ws.send(json.dumps({"type": "audio_end"}))

    wait_started = time.monotonic()
    text_probe_sent = False
    reply_trigger = "pcm"
    while time.monotonic() - wait_started < 35:
        elapsed = time.monotonic() - wait_started
        # If the audio-only turn produces no output, independently probe the same
        # AUDIO response channel with a typed Live turn; report this distinction.
        if not text_probe_sent and audio_chunks == 0 and elapsed >= 8:
            ws.send(json.dumps({"type": "text", "text": "Please say a short hello aloud."},
                               separators=(",", ":")))
            text_probe_sent = True
            reply_trigger = "text_probe"
        try:
            message = json.loads(ws.recv())
        except websocket.WebSocketTimeoutException:
            continue
        kind = message.get("type")
        if kind == "audio_chunk":
            data = message.get("data", "")
            if data:
                audio_bytes += len(base64.b64decode(data))
                audio_chunks += 1
                if first_audio_ms is None:
                    first_audio_ms = round((time.monotonic() - started) * 1000)
        elif kind == "turn_complete":
            turn_complete = True
            if audio_chunks > 0:
                break
        elif kind in ("fallback", "error"):
            raise RuntimeError(f"Worker/Gemini audio error: {message.get('reason') or message.get('code') or kind}")

    print(json.dumps({
        "test": "real_deployed_worker_websocket_pcm16k", "mock": False,
        "ready_ms": ready_ms, "input_sample_rate_hz": 16000,
        "input_encoding": "pcm_s16le", "input_bytes": len(pcm),
        "pcm_chunks_sent": sent_chunks, "audio_reply_received": audio_chunks > 0,
        "audio_reply_chunks": audio_chunks, "audio_reply_bytes": audio_bytes,
        "reply_trigger": reply_trigger, "text_probe_sent": text_probe_sent,
        "first_audio_ms_from_connect": first_audio_ms, "turn_complete": turn_complete
    }, indent=2))
    if audio_chunks == 0:
        raise SystemExit("REAL PCM TEST FAILED: neither PCM nor typed Live probe produced Gemini audio.")
finally:
    try:
        ws.close()
    except Exception:
        pass
