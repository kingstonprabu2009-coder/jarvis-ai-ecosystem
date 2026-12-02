#!/usr/bin/env bash
set -uo pipefail
if [[ "${1:-}" == "--" ]]; then shift; fi
if [[ $# -eq 0 ]]; then echo "Usage: retry-dependency-command.sh -- command [args...]" >&2; exit 2; fi
for attempt in 1 2 3; do
  log="$(mktemp)"
  set +e
  "$@" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  set -e
  if [[ $status -eq 0 ]]; then rm -f "$log"; exit 0; fi
  if ! grep -Eqi 'EIDLETIMEOUT|ETIMEDOUT|429|Too Many Requests|Could not (GET|resolve|download|HEAD)|Temporary failure in name resolution|Connection reset|connection reset|ECONNRESET|EAI_AGAIN|ENOTFOUND|socket hang up|Network is unreachable' "$log"; then
    rm -f "$log"
    exit "$status"
  fi
  rm -f "$log"
  if [[ $attempt -lt 3 ]]; then
    echo "Transient dependency-network failure; retry $((attempt + 1))/3 in 60 seconds."
    sleep 60
  fi
done
exit "$status"
