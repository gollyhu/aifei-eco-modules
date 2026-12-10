#!/usr/bin/env bash
# Stop the demo started by start-demo.sh or start-demo-dashboard.sh (default port 80, DEMO_PORT overrides)
set -euo pipefail
cd "$(dirname "$0")"

PORT="${DEMO_PORT:-80}"

PIDS=""
if command -v lsof >/dev/null 2>&1; then
    PIDS="$(lsof -ti "tcp:${PORT}" -sTCP:LISTEN 2>/dev/null || true)"
elif command -v ss >/dev/null 2>&1; then
    PIDS="$(ss -ltnp 2>/dev/null | awk -v p=":${PORT}" '$4 ~ p"$" {print $NF}' | sed -n 's/.*pid=\([0-9]*\).*/\1/p' | sort -u || true)"
elif command -v fuser >/dev/null 2>&1; then
    PIDS="$(fuser -n tcp "${PORT}" 2>/dev/null | tr -s ' ' '\n' | grep -E '^[0-9]+$' || true)"
else
    echo "Cannot find lsof, ss or fuser; install one of them, or find and kill the process manually:"
    echo "  ps -ef | grep cn.hg.aifei.sentinel.demo.DemoApp"
    exit 1
fi

if [ -z "${PIDS}" ]; then
    echo "Demo is not running on port ${PORT}"
    exit 0
fi

echo "Stopping demo on port ${PORT} (PID ${PIDS})..."
kill ${PIDS} 2>/dev/null || true
