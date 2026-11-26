# StatusPulse

Lightweight Android app that listens for local task/process status events and displays live progress notifications in the Android shade.

## Quick Usage

Once StatusPulse is running on your phone (default port `8765`):

```bash
# Start or update a running task
curl -s -X POST http://127.0.0.1:8765/event \
  -H "Content-Type: application/json" \
  -d '{"id":"build","title":"Gradle Build","status":"running","step":"Compiling...","progress":45}'

# Mark completed
curl -s -X POST http://127.0.0.1:8765/event \
  -H "Content-Type: application/json" \
  -d '{"id":"build","title":"Gradle Build","status":"success","step":"APK ready"}'
```

Or use the helper script in `scripts/status-notify.sh`.
