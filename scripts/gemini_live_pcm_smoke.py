#!/usr/bin/env python3
"""Authenticated ephemeral-token smoke test: phone-style direct Gemini WebSocket, no Worker media proxy."""
import base64, json, os, shutil, subprocess, tempfile, time, urllib.error, urllib.parse, urllib.request
import websocket

BASE = os.environ.get("JARVIS_WORKER_URL", "https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev").rstrip("/")
TOKEN = os.environ.get("JARVIS_BENCH_BEARER", "")
if not TOKEN:
    raise SystemExit("AUTH NOT VERIFIED: JARVIS_BENCH_BEARER is missing; token was not printed.")
for binary in ("espeak-ng", "ffmpeg"):
    if not shutil.which(binary):
        raise SystemExit(f"Required audio test utility missing: {binary}")
headers = {"Authorization": f"Bearer {TOKEN}", "Accept": "application/json",
           "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"}

def request_json(url, method="GET", data=None):
    request = urllib.request.Request(url, data=data, headers={**headers, "Content-Type": "application/json"}, method=method)
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status, json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        try: body = json.loads(exc.read().decode("utf-8"))
        except Exception: body = {"error": "http_error"}
        return exc.code, body

status, diagnostics = request_json(BASE + "/v1/voice/gemini/diag")
print(json.dumps({"test": "authenticated_gemini_live_diagnostics", "http_status": status, **diagnostics}, indent=2))
if status != 200 or not diagnostics.get("gemini_api_key_present"):
    raise SystemExit("Authenticated Gemini diagnostics failed or Worker key is unavailable.")

status, token_data = request_json(BASE + "/v1/voice/gemini/token", "POST", b"{}")
if status != 200 or not isinstance(token_data.get("token"), str) or not isinstance(token_data.get("setup"), dict):
    print(json.dumps({"test": "ephemeral_token_mint", "http_status": status,
                      "stage": token_data.get("stage"), "reason": token_data.get("reason")}, indent=2))
    raise SystemExit("Direct Gemini ephemeral token mint failed; token value was not printed.")
print(json.dumps({"test": "ephemeral_token_mint", "status": "passed", "transport": token_data.get("transport"),
                  "setup_provided_by_worker": True, "permanent_key_returned": False}, indent=2))

with tempfile.TemporaryDirectory(prefix="jarvis-live-direct-") as tmp:
    wav_path, pcm_path = os.path.join(tmp, "spoken-input.wav"), os.path.join(tmp, "spoken-input.pcm")
    subprocess.run(["espeak-ng", "-v", "en-us", "-s", "145", "-w", wav_path,
                    "Hello Jarvis. Please reply with a short Tamil audio response."],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav_path,
                    "-ar", "16000", "-ac", "1", "-f", "s16le", pcm_path], check=True)
    pcm = open(pcm_path, "rb").read()
# Match Android's manual-VAD protocol: activityStart, PCM frames, then activityEnd.
if len(pcm) < 640 or len(pcm) % 2:
    raise SystemExit("PCM generation failed validation.")

access_token = urllib.parse.quote(token_data["token"], safe="")
ws_url = ("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta."
          "GenerativeService.BidiGenerateContentConstrained?access_token=" + access_token)
connect_started = time.monotonic()
ws = websocket.create_connection(ws_url, timeout=20, enable_multithread=True, suppress_origin=True,
                                  header=[f"User-Agent: {headers['User-Agent']}"])
ws_connect_ms = round((time.monotonic() - connect_started) * 1000)
setup_started = time.monotonic()
setup_ms = first_audio_from_connect_ms = mic_end_to_first_audio_ms = None
sent_chunks = audio_chunks = audio_bytes = 0
turn_complete = False
text_probe_sent = False
reply_trigger = "pcm"
try:
    ws.send(json.dumps(token_data["setup"], separators=(",", ":")))
    while time.monotonic() - connect_started < 25:
        try: message = json.loads(ws.recv())
        except websocket.WebSocketTimeoutException: continue
        if "setupComplete" in message:
            setup_ms = round((time.monotonic() - setup_started) * 1000)
            break
        if "error" in message:
            raise RuntimeError("Gemini rejected direct setup: " + str(message["error"].get("status", "setup_error")))
    if setup_ms is None:
        raise TimeoutError("Direct Gemini setupComplete not received within 25 seconds.")

    ws.send(json.dumps({"realtimeInput": {"activityStart": {}}}, separators=(",", ":")))
    for offset in range(0, len(pcm), 640):
        chunk = pcm[offset:offset + 640]
        if len(chunk) % 2: chunk = chunk[:-1]
        if not chunk: continue
        ws.send(json.dumps({"realtimeInput": {"audio": {"mimeType": "audio/pcm;rate=16000",
                    "data": base64.b64encode(chunk).decode("ascii")}}}, separators=(",", ":")))
        sent_chunks += 1
        time.sleep(0.020)
    ws.send(json.dumps({"realtimeInput": {"activityEnd": {}}}, separators=(",", ":")))
    mic_end = time.monotonic()

    wait_started = time.monotonic()
    while time.monotonic() - wait_started < 35:
        elapsed = time.monotonic() - wait_started
        if not text_probe_sent and audio_chunks == 0 and elapsed >= 8:
            ws.send(json.dumps({"clientContent": {"turns": [{"role": "user", "parts": [{"text": "Please say a short hello aloud."}]}], "turnComplete": True}}, separators=(",", ":")))
            text_probe_sent = True
            reply_trigger = "text_probe"
        try: message = json.loads(ws.recv())
        except websocket.WebSocketTimeoutException: continue
        content = message.get("serverContent", {})
        turn = content.get("modelTurn", {})
        for part in turn.get("parts", []):
            audio = part.get("inlineData", part.get("inline_data", {}))
            data = audio.get("data", "") if isinstance(audio, dict) else ""
            if data:
                decoded = base64.b64decode(data)
                audio_bytes += len(decoded)
                audio_chunks += 1
                if first_audio_from_connect_ms is None:
                    first_audio_from_connect_ms = round((time.monotonic() - connect_started) * 1000)
                    mic_end_to_first_audio_ms = round((time.monotonic() - mic_end) * 1000)
        if content.get("turnComplete"):
            turn_complete = True
            if audio_chunks: break
        if "error" in message:
            raise RuntimeError("Gemini direct audio error: " + str(message["error"].get("status", "server_error")))

    result = {"test": "direct_gemini_live_pcm16k", "mock": False, "transport": "phone_to_gemini_direct",
              "worker_media_proxy_used": False, "token_mint_ms": token_data.get("token_mint_ms"),
              "websocket_connect_ms": ws_connect_ms, "setup_ms": setup_ms, "input_sample_rate_hz": 16000,
              "input_bytes": len(pcm), "pcm_chunks_sent": sent_chunks, "audio_reply_received": audio_chunks > 0,
              "audio_reply_chunks": audio_chunks, "audio_reply_bytes": audio_bytes,
              "reply_trigger": reply_trigger, "text_probe_sent": text_probe_sent,
              "server_vad": False, "manual_activity_signals_sent": True,
              "audio_stream_end_sent": False,
              "first_audio_ms_from_connect": first_audio_from_connect_ms,
              "mic_end_to_first_audio_ms": mic_end_to_first_audio_ms, "turn_complete": turn_complete}
    print(json.dumps(result, indent=2))
    if audio_chunks == 0:
        raise SystemExit("DIRECT PCM TEST FAILED: neither PCM nor typed Live probe produced Gemini audio.")
    if reply_trigger != "pcm":
        raise SystemExit("DIRECT PCM TEST FAILED: only the typed diagnostic probe produced audio; the streamed PCM turn did not.")
finally:
    try: ws.close()
    except Exception: pass
