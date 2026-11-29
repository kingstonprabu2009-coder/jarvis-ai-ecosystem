#!/usr/bin/env bash
set -euo pipefail
[ -n "$CLOUDFLARE_API_TOKEN" ] || { echo "Missing CLOUDFLARE_API_TOKEN"; exit 2; }
[ -n "$CLOUDFLARE_ACCOUNT_ID" ] || { echo "Missing CLOUDFLARE_ACCOUNT_ID"; exit 2; }
[ -n "$JARVIS_BOOTSTRAP_INVITE" ] || { echo "Missing JARVIS_BOOTSTRAP_INVITE"; exit 2; }
cd "$(dirname "$0")"
D1_NAME="jarvis-brain-v2-20261129"
D1_LIST="$(npx wrangler d1 list)"
DB_ID="$(printf '%s\n' "$D1_LIST" | grep -F "$D1_NAME" | grep -Eo '[0-9a-fA-F-]{36}' | head -1 || true)"
if [ -z "$DB_ID" ]; then
  D1_CREATE="$(npx wrangler d1 create "$D1_NAME")"
  DB_ID="$(printf '%s\n' "$D1_CREATE" | grep -Eo '[0-9a-fA-F-]{36}' | tail -1)"
fi
test -n "$DB_ID" || { echo "Could not obtain the JARVIS D1 database UUID from Wrangler output"; exit 3; }
# R2 is not activated on this Cloudflare account yet. Deploy the brain without the optional project-storage binding.
sed "s/CREATE_WITH_WRANGLER_AND_REPLACE/$DB_ID/" wrangler.toml > wrangler.ci.toml
npx wrangler d1 migrations apply jarvis-brain-v2-20261129 --remote --config wrangler.ci.toml
npx wrangler d1 migrations list jarvis-brain-v2-20261129 --remote --config wrangler.ci.toml
TABLES="$(npx wrangler d1 execute jarvis-brain-v2-20261129 --remote --command "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('users','invites','sessions','memories','knowledge','actions','daily_ai_usage') ORDER BY name;" --config wrangler.ci.toml)"
printf '%s\n' "$TABLES"
for table in users invites sessions memories knowledge actions daily_ai_usage; do printf '%s' "$TABLES" | grep -q "$table" || { echo "Missing D1 table: $table"; exit 5; }; done
printf '%s' "$JARVIS_BOOTSTRAP_INVITE" | npx wrangler secret put JARVIS_BOOTSTRAP_INVITE --config wrangler.ci.toml
[ -n "$JARVIS_INGEST_TOKEN" ] || { echo "Missing JARVIS_INGEST_TOKEN"; exit 2; }
printf '%s' "$JARVIS_INGEST_TOKEN" | npx wrangler secret put JARVIS_INGEST_TOKEN --config wrangler.ci.toml
if [ -n "${ELEVENLABS_API_KEY:-}" ]; then
  set +x
  printf '%s' "$ELEVENLABS_API_KEY" | npx wrangler secret put ELEVENLABS_API_KEY --config wrangler.ci.toml
  echo "Worker secret configured: ELEVENLABS_API_KEY (value hidden)"
else
  echo "ElevenLabs Worker proxy disabled: ELEVENLABS_API_KEY secret is not configured."
fi
SECRET_NAMES="$(npx wrangler secret list --config wrangler.ci.toml)"
for required in JARVIS_BOOTSTRAP_INVITE JARVIS_INGEST_TOKEN; do
  printf '%s' "$SECRET_NAMES" | grep -q "$required" || { echo "Missing required Worker secret: $required"; exit 4; }
  echo "Worker secret configured: $required (value hidden)"
done
if [ -n "${ELEVENLABS_API_KEY:-}" ]; then
  printf '%s' "$SECRET_NAMES" | grep -q ELEVENLABS_API_KEY || { echo "ElevenLabs Worker secret was not registered"; exit 4; }
fi
npx wrangler deploy --config wrangler.ci.toml | tee /tmp/jarvis-deploy-output.txt
WORKER_URL="$(grep -Eo 'https://[A-Za-z0-9.-]+\.workers\.dev' /tmp/jarvis-deploy-output.txt | tail -1)"
[ -n "$WORKER_URL" ] || { echo "Worker deployed but Wrangler did not report a workers.dev URL"; exit 3; }
echo "JARVIS_CLOUD_BRAIN_URL=$WORKER_URL"
echo "JARVIS_CLOUD_BRAIN_URL=$WORKER_URL" >> "$GITHUB_STEP_SUMMARY"
# Allow the workers.dev route to propagate before checking it; retry transient edge 404s.
sleep 5
curl --fail --silent --show-error --retry 5 --retry-all-errors --retry-delay 2 "$WORKER_URL/health"
echo
echo "=== Real Worker authentication endpoint self-test (temporary account only) ==="
npx wrangler tail jarvis-cloud-brain-v2-20261129 --format pretty > /tmp/jarvis-worker-tail.log 2>&1 &
TAIL_PID=$!
sleep 3
AUTH_TEST="$(curl --silent --show-error -X POST "$WORKER_URL/internal/auth-self-test" -H "x-jarvis-ingest-token: $JARVIS_INGEST_TOKEN" -H "content-type: application/json" --data '{}' -w '\nHTTP_STATUS=%{http_code}')"
printf '%s\n' "$AUTH_TEST"
kill "$TAIL_PID" 2>/dev/null || true
wait "$TAIL_PID" 2>/dev/null || true
if [ -f /tmp/jarvis-worker-tail.log ]; then
  grep -E '\[auth\.register\]|\[worker\.request\]' /tmp/jarvis-worker-tail.log | sed -E 's/Bearer [^ ]+/Bearer [redacted]/g; s/(token|secret|password)[=: ]+[^ ]+/\1=[redacted]/Ig' | head -20 || true
fi
AUTH_STATUS="$(printf '%s\n' "$AUTH_TEST" | tail -1 | cut -d= -f2)"
case "$AUTH_STATUS" in 2*) ;; *) echo "Live authentication self-test failed with HTTP $AUTH_STATUS"; exit 24 ;; esac
SMOKE_RESPONSE="$(curl --silent --show-error --retry 2 --retry-all-errors --retry-delay 2 -X POST "$WORKER_URL/internal/smoke-test" -H "content-type: application/json" -H "x-jarvis-ingest-token: $JARVIS_INGEST_TOKEN" --data '{}' -w '\nHTTP_STATUS=%{http_code}')"
printf '%s\n' "$SMOKE_RESPONSE"
SMOKE_STATUS="$(printf '%s\n' "$SMOKE_RESPONSE" | tail -1 | cut -d= -f2)"
case "$SMOKE_STATUS" in 2*) ;; *) echo "Cloud model smoke test failed with HTTP $SMOKE_STATUS"; exit 22 ;; esac

echo "=== JARVIS Tamil/Tanglish/Edit-plan live quality probes ==="
probe() {
  local label="$1" payload="$2"
  echo "--- $label ---"
  local result status
  result="$(curl --silent --show-error --retry 1 --retry-all-errors --retry-delay 2 -X POST "$WORKER_URL/internal/quality-probe" -H "content-type: application/json" -H "x-jarvis-ingest-token: $JARVIS_INGEST_TOKEN" --data-binary "$payload" -w '\nHTTP_STATUS=%{http_code} TOTAL_SECONDS=%{time_total}')"
  printf '%s\n' "$result"
  status="$(printf '%s\n' "$result" | tail -1 | sed -n 's/.*HTTP_STATUS=\([0-9][0-9][0-9]\).*/\1/p')"
  case "$status" in 2*) ;; *) echo "Quality probe $label failed with HTTP $status"; exit 23 ;; esac
}
probe "Tamil script" '{"prompt":"வணக்கம் ஜார்விஸ். நீ என்ன செய்ய முடியும் என்பதை இரண்டு சுருக்கமான வாக்கியங்களில் இயல்பான தமிழில் விளக்கு. உன்னை மொழி மாதிரி என்று சொல்லாதே."}'
probe "Tanglish" '{"prompt":"Vanakkam JARVIS, nee enakku enna help panna mudiyum? Rendu sentence-la natural Tanglish-la mattum sollu. English translation add panna koodathu."}'
probe "Tamil script SEA-LION" '{"prompt":"வணக்கம் ஜார்விஸ். நீ என்ன செய்ய முடியும் என்பதை இரண்டு சுருக்கமான வாக்கியங்களில் இயல்பான தமிழில் விளக்கு. உன்னை மொழி மாதிரி என்று சொல்லாதே.","model":"@cf/aisingapore/gemma-sea-lion-v4-27b-it"}'
probe "Tanglish Gemma 4" '{"prompt":"Vanakkam JARVIS, nee enakku enna help panna mudiyum? Rendu sentence-la natural Tanglish-la mattum sollu. English translation add panna koodathu.","model":"@cf/google/gemma-4-26b-a4b-it"}'
probe "Tanglish SEA-LION" '{"prompt":"Vanakkam JARVIS, nee enakku enna help panna mudiyum? Rendu sentence-la natural Tanglish-la mattum sollu. English translation add panna koodathu.","model":"@cf/aisingapore/gemma-sea-lion-v4-27b-it"}'
probe "Edit-plan JSON Gemma 4" '{"prompt":"Return valid JSON only, with no Markdown fences, for a 15-second 9:16 reel from one source video. Include exactly 3 video clips; an opening title overlay lasting 1 second with text REEL; a smooth zoom effect only on the middle clip; and a fade-out on the final 2 seconds. Schema: {\"duration_seconds\":number,\"aspect_ratio\":string,\"tracks\":[{\"type\":string,\"clips\":[{\"start\":number,\"end\":number,\"effects\":[{\"type\":string,\"start\":number,\"end\":number}]}]}],\"overlays\":[{\"type\":string,\"text\":string,\"start\":number,\"end\":number}],\"validation\":{\"valid\":boolean}}. All timestamps must fit within 15 seconds." ,"model":"@cf/google/gemma-4-26b-a4b-it"}'
probe "Edit-plan JSON" '{"prompt":"Return valid JSON only for a 15-second 9:16 reel from one source video. Include exactly 3 cuts, a 1-second opening title, a smooth zoom on the middle cut, and a 2-second ending fade. Use schema: {\"duration_seconds\":number,\"aspect_ratio\":string,\"tracks\":[{\"type\":string,\"clips\":[{\"start\":number,\"end\":number,\"effects\":[{\"type\":string,\"start\":number,\"end\":number}]}]}],\"validation\":{\"valid\":boolean}}. Values must be consistent and all times in seconds."}'
