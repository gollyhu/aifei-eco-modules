#!/usr/bin/env bash
# Sentinel dashboard: port must match sentinel.dashboard.server in app-config-dashboard.txt (127.0.0.1:8858)
set -euo pipefail
cd "$(dirname "$0")"

JAR=sentinel-dashboard-1.8.10.jar
PORT=8858

if [ ! -f "${JAR}" ]; then
    echo "Dashboard jar not found: ${JAR}"
    echo "Put sentinel-dashboard-*.jar next to this script, or update JAR above."
    exit 1
fi

port_listening() {
    local port="$1"
    if command -v lsof >/dev/null 2>&1; then
        lsof -nP -iTCP:"${port}" -sTCP:LISTEN -t >/dev/null 2>&1
        return $?
    fi
    if command -v ss >/dev/null 2>&1; then
        ss -ltn 2>/dev/null | awk -v p=":${port}" '$4 ~ p"$" {found=1} END {exit(found ? 0 : 1)}'
        return $?
    fi
    return 1
}

if port_listening "${PORT}"; then
    echo "Dashboard already running on port ${PORT}: http://localhost:${PORT}"
    exit 0
fi

echo "Starting Sentinel dashboard on port ${PORT} (account: sentinel / sentinel)"
echo "Open http://localhost:${PORT} , press Ctrl+C to stop..."
echo

exec java -Dserver.port="${PORT}" -jar "${JAR}"
