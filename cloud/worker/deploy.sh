#!/usr/bin/env bash
set -euo pipefail
[ -n "$CLOUDFLARE_API_TOKEN" ] || { echo "Missing CLOUDFLARE_API_TOKEN"; exit 2; }
[ -n "$CLOUDFLARE_ACCOUNT_ID" ] || { echo "Missing CLOUDFLARE_ACCOUNT_ID"; exit 2; }
[ -n "$JARVIS_BOOTSTRAP_INVITE" ] || { echo "Missing JARVIS_BOOTSTRAP_INVITE"; exit 2; }
cd "$(dirname "$0")"
npx wrangler d1 list --json > /tmp/jarvis-d1-list.json
DB_ID="$(node -e 'const fs=require("fs");const x=JSON.parse(fs.readFileSync("/tmp/jarvis-d1-list.json","utf8"));const d=x.find(v=>v.name==="jarvis-brain-v2-20261129");if(d)process.stdout.write(d.uuid||d.id||"")')"
if [ -z "$DB_ID" ]; then
  npx wrangler d1 create jarvis-brain-v2-20261129 --json > /tmp/jarvis-d1-create.json
  DB_ID="$(node -e 'const fs=require("fs");const x=JSON.parse(fs.readFileSync("/tmp/jarvis-d1-create.json","utf8"));process.stdout.write(x.uuid||x.database_id||x.id||"")')"
fi
test -n "$DB_ID"
npx wrangler r2 bucket list --json > /tmp/jarvis-r2-list.json
if ! node -e 'const fs=require("fs");const x=JSON.parse(fs.readFileSync("/tmp/jarvis-r2-list.json","utf8"));process.exit(x.some(v=>v.name==="jarvis-projects-v2-20261129")?0:1)'; then
  npx wrangler r2 bucket create jarvis-projects-v2-20261129
fi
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
curl --fail --silent --show-error "$WORKER_URL/health"
echo
curl --fail --silent --show-error -X POST "$WORKER_URL/internal/smoke-test" -H "content-type: application/json" -H "x-jarvis-ingest-token: $JARVIS_INGEST_TOKEN" --data '{}'
echo
