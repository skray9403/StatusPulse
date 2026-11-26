#!/usr/bin/env bash
set -euo pipefail

PORT="${STATUSPULSE_PORT:-8765}"
CMD="${1:-}"
ID="${2:-default}"
TITLE="${3:-$ID}"
STEP="${4:-}"
PROGRESS="${5:-}"

case "$CMD" in
  start|running)
    STATUS="running"
    ;;
  done|success|ok)
    STATUS="success"
    ;;
  error|fail|failed)
    STATUS="error"
    ;;
  *)
    echo "Usage: $0 <start|done|error> <id> [title] [step] [progress]" >&2
    exit 1
    ;;
esac

if [ -n "$PROGRESS" ]; then
  PAYLOAD=$(printf '{"id":"%s","title":"%s","status":"%s","step":"%s","progress":%s}' "$ID" "$TITLE" "$STATUS" "$STEP" "$PROGRESS")
else
  PAYLOAD=$(printf '{"id":"%s","title":"%s","status":"%s","step":"%s"}' "$ID" "$TITLE" "$STATUS" "$STEP")
fi

curl -fsS -X POST "http://127.0.0.1:${PORT}/event" \
  -H "Content-Type: application/json" \
  -d "$PAYLOAD"
echo
