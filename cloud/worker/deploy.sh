#!/usr/bin/env bash
set -euo pipefail
[ -n "$CLOUDFLARE_API_TOKEN" ] || { echo "Missing CLOUDFLARE_API_TOKEN"; exit 2; }
[ -n "$CLOUDFLARE_ACCOUNT_ID" ] || { echo "Missing CLOUDFLARE_ACCOUNT_ID"; exit 2; }
if [[ "${READ_ONLY_DEPLOY:-false}" != "true" ]]; then
  [ -n "$JARVIS_BOOTSTRAP_INVITE" ] || { echo "Missing JARVIS_BOOTSTRAP_INVITE"; exit 2; }
fi
cd "$(dirname "$0")"
D1_NAME="jarvis-brain-v2-20261129"
WORKER_NAME="jarvis-cloud-brain-v2-20261129"
# Snapshot the live version before touching the Worker. Abort if rollback safety cannot be established.
DEPLOYMENTS_JSON="$(curl --fail --silent --show-error --max-time 30 \
  -H "Authorization: Bearer $CLOUDFLARE_API_TOKEN" \
  -H "Content-Type: application/json" \
  "https://api.cloudflare.com/client/v4/accounts/$CLOUDFLARE_ACCOUNT_ID/workers/scripts/$WORKER_NAME/deployments")"
PREVIOUS_VERSION_ID="$(printf '%s' "$DEPLOYMENTS_JSON" | node -e 'let s="";process.stdin.on("data",d=>s+=d);process.stdin.on("end",()=>{const j=JSON.parse(s);if(j.success!==true)process.exit(2);const ds=j.result?.deployments||[];const d=ds[0];const vs=d?.versions||[];const v=vs.find(x=>Number(x.percentage)>0)||vs[0];if(!v?.version_id)process.exit(3);process.stdout.write(v.version_id)})')"
test -n "$PREVIOUS_VERSION_ID" || { echo "Could not capture the current Worker version; deployment aborted."; exit 6; }
echo "Pre-deploy Worker version: $PREVIOUS_VERSION_ID"
echo "Pre-deploy Worker version: $PREVIOUS_VERSION_ID" >> "$GITHUB_STEP_SUMMARY"
echo "previous_version_id=$PREVIOUS_VERSION_ID" >> "$GITHUB_OUTPUT"
DEPLOY_ATTEMPTED=0
rollback_on_failure() {
  status=$?
  if [ "$status" -ne 0 ] && [ "$DEPLOY_ATTEMPTED" -eq 1 ]; then
    echo "Post-deploy health/model check failed; restoring the recorded Worker version."
    if npx wrangler rollback "$PREVIOUS_VERSION_ID" --name "$WORKER_NAME" --config wrangler.ci.toml --message "Automatic rollback after deployment health/model check failure" >/tmp/jarvis-worker-rollback.log 2>&1; then
      sleep 5
      if curl --fail --silent --show-error --retry 5 --retry-all-errors --retry-delay 2 "https://$WORKER_NAME.kingstonprabu2009.workers.dev/health" >/tmp/jarvis-rollback-health.json; then
        echo "Automatic rollback completed; previous Worker health is OK."
      else
        echo "Automatic rollback command completed but health verification failed; inspect Cloudflare deployment history."
      fi
    else
      echo "Automatic rollback command failed; inspect Cloudflare deployment history immediately."
    fi
  fi
  exit "$status"
}
trap rollback_on_failure EXIT
if [[ "${READ_ONLY_DEPLOY:-false}" == "true" ]]; then
  # Read-only deploy: inspect existing D1 binding and secret names, but never migrate/write D1.
  D1_LIST="$(npx wrangler d1 list)"
  DB_ID="$(printf '%s\n' "$D1_LIST" | grep -F "$D1_NAME" | grep -Eo '[0-9a-fA-F-]{36}' | head -1 || true)"
  test -n "$DB_ID" || { echo "Existing JARVIS D1 database not found; read-only deploy will not create it."; exit 3; }
  sed "s/CREATE_WITH_WRANGLER_AND_REPLACE/$DB_ID/" wrangler.toml > wrangler.ci.toml
  SECRET_NAMES="$(npx wrangler secret list --config wrangler.ci.toml)"
  for required in JARVIS_BOOTSTRAP_INVITE JARVIS_INGEST_TOKEN GEMINI_API_KEY; do
    printf '%s' "$SECRET_NAMES" | grep -q "$required" || { echo "Missing required Worker secret name: $required"; exit 4; }
    echo "Worker secret configured: $required (value hidden)"
  done
  DEPLOY_ATTEMPTED=1
  npx wrangler deploy --config wrangler.ci.toml | tee /tmp/jarvis-deploy-output.txt
  WORKER_URL="$(grep -Eo 'https://[A-Za-z0-9.-]+\.workers\.dev' /tmp/jarvis-deploy-output.txt | tail -1)"
  [ -n "$WORKER_URL" ] || { echo "Worker deployed but Wrangler did not report a workers.dev URL"; exit 3; }
  echo "JARVIS_CLOUD_BRAIN_URL=$WORKER_URL"
  echo "JARVIS_CLOUD_BRAIN_URL=$WORKER_URL" >> "$GITHUB_STEP_SUMMARY"
  sleep 5
  curl --fail --silent --show-error --retry 5 --retry-all-errors --retry-delay 2 "$WORKER_URL/health"
  echo
  BENCH_STATUS="$(curl --silent --show-error --max-time 30 -o /tmp/jarvis-gemini-live-bench-unauth.json -w '%{http_code}' -X POST "$WORKER_URL/internal/gemini-live-bench" -H 'content-type: application/json' --data '{}')"
  [ "$BENCH_STATUS" = "401" ] || { echo "Read-only Gemini Live benchmark route auth check expected HTTP 401, got $BENCH_STATUS"; exit 24; }
  echo "Read-only Gemini Live benchmark route deployed; unauthenticated request correctly returned HTTP 401."
  echo "Production D1 migrations/writes, /internal/smoke-test, and /internal/quality-probe were skipped."
  exit 0
fi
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
TABLES="$(npx wrangler d1 execute jarvis-brain-v2-20261129 --remote --command "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('users','invites','sessions','memories','knowledge','actions','daily_ai_usage','daily_neuron_usage','crash_reports','admin_audit_log','app_update_manifest') ORDER BY name;" --config wrangler.ci.toml)"
printf '%s\n' "$TABLES"
for table in users invites sessions memories knowledge actions daily_ai_usage daily_neuron_usage crash_reports admin_audit_log app_update_manifest; do printf '%s' "$TABLES" | grep -q "$table" || { echo "Missing D1 table: $table"; exit 5; }; done
[ -n "$JARVIS_INGEST_TOKEN" ] || { echo "Missing JARVIS_INGEST_TOKEN"; exit 2; }
# Versioned Workers reject legacy `wrangler secret put` unless a new latest version
# has already been deployed. Never rotate secrets as a side effect of this deploy;
# require the already-provisioned secret names and keep their values hidden.
SECRET_NAMES="$(npx wrangler secret list --config wrangler.ci.toml)"
for required in JARVIS_BOOTSTRAP_INVITE JARVIS_INGEST_TOKEN; do
  printf '%s' "$SECRET_NAMES" | grep -q "$required" || { echo "Missing required Worker secret: $required"; exit 4; }
  echo "Worker secret configured: $required (value hidden)"
done
DEPLOY_ATTEMPTED=1
npx wrangler deploy --config wrangler.ci.toml | tee /tmp/jarvis-deploy-output.txt
WORKER_URL="$(grep -Eo 'https://[A-Za-z0-9.-]+\.workers\.dev' /tmp/jarvis-deploy-output.txt | tail -1)"
[ -n "$WORKER_URL" ] || { echo "Worker deployed but Wrangler did not report a workers.dev URL"; exit 3; }
echo "JARVIS_CLOUD_BRAIN_URL=$WORKER_URL"
echo "JARVIS_CLOUD_BRAIN_URL=$WORKER_URL" >> "$GITHUB_STEP_SUMMARY"
# Allow the workers.dev route to propagate before checking it; retry transient edge 404s.
sleep 5
curl --fail --silent --show-error --retry 5 --retry-all-errors --retry-delay 2 "$WORKER_URL/health"
echo
echo "Authentication and real chat will be verified by the post-deploy emulator smoke tests; no D1 rows are deleted by this deployment script."
SMOKE_RESPONSE="$(curl --silent --show-error --retry 2 --retry-all-errors --retry-delay 2 -X POST "$WORKER_URL/internal/smoke-test" -H "content-type: application/json" -H "x-jarvis-ingest-token: $JARVIS_INGEST_TOKEN" --data '{}' -w '\nHTTP_STATUS=%{http_code}')"
printf '%s\n' "$SMOKE_RESPONSE"
SMOKE_STATUS="$(printf '%s\n' "$SMOKE_RESPONSE" | tail -1 | cut -d= -f2)"
case "$SMOKE_STATUS" in 2*) ;; *) echo "Cloud model smoke test failed with HTTP $SMOKE_STATUS"; exit 22 ;; esac

echo "=== JARVIS Tamil/Tanglish/Edit-plan live quality probes ==="
probe() {
  local label="$1" payload="$2"
  echo "--- $label ---"
  local result status attempt
  for attempt in 1 2 3; do
    result="$(curl --silent --show-error --max-time 90 -X POST "$WORKER_URL/internal/quality-probe" -H "content-type: application/json" -H "x-jarvis-ingest-token: $JARVIS_INGEST_TOKEN" --data-binary "$payload" -w '\nHTTP_STATUS=%{http_code} TOTAL_SECONDS=%{time_total}')"
    printf '%s\n' "$result"
    status="$(printf '%s\n' "$result" | tail -1 | sed -n 's/.*HTTP_STATUS=\([0-9][0-9][0-9]\).*/\1/p')"
    case "$status" in 2*) return 0 ;; esac
    if [ "$status" = "503" ] && printf '%s' "$result" | grep -q '"error_code":"QUALITY_PROBE_FAILED"' && printf '%s' "$result" | grep -q '"upstream_error":"empty_model_response"' && [ "$attempt" -lt 3 ]; then
      echo "Transient empty model response for $label; retrying safe, read-only quality probe ($attempt/3). No D1 cleanup or data ingestion is performed."
      sleep 3
      continue
    fi
    echo "Quality probe $label failed with HTTP $status"
    exit 23
  done
  echo "Quality probe $label exhausted transient retries"
  exit 23
}
probe "Tamil script" '{"prompt":"வணக்கம் ஜார்விஸ். நீ என்ன செய்ய முடியும் என்பதை இரண்டு சுருக்கமான வாக்கியங்களில் இயல்பான தமிழில் விளக்கு. உன்னை மொழி மாதிரி என்று சொல்லாதே."}'
probe "Tanglish" '{"prompt":"Vanakkam JARVIS, nee enakku enna help panna mudiyum? Rendu sentence-la natural Tanglish-la mattum sollu. English translation add panna koodathu."}'
probe "Tamil script SEA-LION" '{"prompt":"வணக்கம் ஜார்விஸ். நீ என்ன செய்ய முடியும் என்பதை இரண்டு சுருக்கமான வாக்கியங்களில் இயல்பான தமிழில் விளக்கு. உன்னை மொழி மாதிரி என்று சொல்லாதே.","model":"@cf/aisingapore/gemma-sea-lion-v4-27b-it"}'
probe "Tanglish Gemma 4" '{"prompt":"Vanakkam JARVIS, nee enakku enna help panna mudiyum? Rendu sentence-la natural Tanglish-la mattum sollu. English translation add panna koodathu.","model":"@cf/google/gemma-4-26b-a4b-it"}'
probe "Tanglish SEA-LION" '{"prompt":"Vanakkam JARVIS, nee enakku enna help panna mudiyum? Rendu sentence-la natural Tanglish-la mattum sollu. English translation add panna koodathu.","model":"@cf/aisingapore/gemma-sea-lion-v4-27b-it"}'
probe "Edit-plan JSON Gemma 4" '{"prompt":"Return one valid JSON object only, with no Markdown. Use exactly these keys: version, canvas, clips, captions, audio, effects. Set version to 1; canvas to {width:1080,height:1920,fps:30}; clips to [{start:0,end:10}]; captions to true; audio to []; effects to []. Do not add any other keys.","model":"@cf/google/gemma-4-26b-a4b-it"}'
probe "Edit-plan JSON" '{"prompt":"Return valid JSON only for a 15-second 9:16 reel from one source video. Include exactly 3 cuts, a 1-second opening title, a smooth zoom on the middle cut, and a 2-second ending fade. Use schema: {\"duration_seconds\":number,\"aspect_ratio\":string,\"tracks\":[{\"type\":string,\"clips\":[{\"start\":number,\"end\":number,\"effects\":[{\"type\":string,\"start\":number,\"end\":number}]}]}],\"validation\":{\"valid\":boolean}}. Values must be consistent and all times in seconds."}'
