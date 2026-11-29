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
printf '%s' "$JARVIS_BOOTSTRAP_INVITE" | npx wrangler secret put JARVIS_BOOTSTRAP_INVITE --config wrangler.ci.toml
[ -n "$JARVIS_INGEST_TOKEN" ] || { echo "Missing JARVIS_INGEST_TOKEN"; exit 2; }
printf '%s' "$JARVIS_INGEST_TOKEN" | npx wrangler secret put JARVIS_INGEST_TOKEN --config wrangler.ci.toml
npx wrangler deploy --config wrangler.ci.toml | tee /tmp/jarvis-deploy-output.txt
WORKER_URL="$(grep -Eo 'https://[A-Za-z0-9.-]+\.workers\.dev' /tmp/jarvis-deploy-output.txt | tail -1)"
[ -n "$WORKER_URL" ] || { echo "Worker deployed but Wrangler did not report a workers.dev URL"; exit 3; }
echo "JARVIS_CLOUD_BRAIN_URL=$WORKER_URL"
echo "JARVIS_CLOUD_BRAIN_URL=$WORKER_URL" >> "$GITHUB_STEP_SUMMARY"
# Allow the workers.dev route to propagate before checking it; retry transient edge 404s.
sleep 5
curl --fail --silent --show-error --retry 5 --retry-all-errors --retry-delay 2 "$WORKER_URL/health"
echo
SMOKE_RESPONSE="$(curl --silent --show-error --retry 2 --retry-all-errors --retry-delay 2 -X POST "$WORKER_URL/internal/smoke-test" -H "content-type: application/json" -H "x-jarvis-ingest-token: $JARVIS_INGEST_TOKEN" --data '{}' -w '\nHTTP_STATUS=%{http_code}')"
printf '%s\n' "$SMOKE_RESPONSE"
SMOKE_STATUS="$(printf '%s\n' "$SMOKE_RESPONSE" | tail -1 | cut -d= -f2)"
case "$SMOKE_STATUS" in 2*) ;; *) echo "Cloud model smoke test failed with HTTP $SMOKE_STATUS"; exit 22 ;; esac
