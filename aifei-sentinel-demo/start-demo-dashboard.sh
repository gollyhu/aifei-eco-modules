#!/usr/bin/env bash
# aifei-sentinel demo (dashboard mode): port from $1, else DEMO_PORT, else 80
# Config: app-config-dashboard.txt; rules are pushed by the dashboard on port 8858.
# The dashboard is not started here: run ./start-dashboard.sh first.
# An occupied port aborts with exit code 1; the port is never switched silently.
set -euo pipefail
cd "$(dirname "$0")"

PORT="${1:-${DEMO_PORT:-80}}"
DASHBOARD_PORT=8858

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

listening_pids() {
    local port="$1"
    if command -v lsof >/dev/null 2>&1; then
        lsof -nP -iTCP:"${port}" -sTCP:LISTEN -t 2>/dev/null || true
    elif command -v ss >/dev/null 2>&1; then
        ss -ltnp 2>/dev/null | awk -v p=":${port}" '$4 ~ p"$" {print $NF}' | sed -n 's/.*pid=\([0-9]*\).*/\1/p' | sort -u || true
    fi
}

if [ "${PORT}" -lt 1024 ] && [ "$(id -u)" -ne 0 ]; then
    echo "[ERROR] Port ${PORT} is a privileged port and this user is not root."
    echo "        Run with sudo, or use a free port above 1024:"
    echo "        DEMO_PORT=18080 ./start-demo-dashboard.sh"
    exit 1
fi

if port_listening "${PORT}"; then
    PIDS="$(listening_pids "${PORT}")"
    echo "[ERROR] Port ${PORT} is already in use."
    echo "        Listening process(es):"
    if [ -n "${PIDS}" ]; then
        for pid in ${PIDS}; do
            echo "            kill ${pid}"
        done
    else
        echo "            unknown (re-run as root for pid details)"
    fi
    echo
    echo "        Free the port with one of the commands above, or pick a free port, e.g.:"
    echo "        DEMO_PORT=18080 ./start-demo-dashboard.sh"
    echo "        This script never switches ports silently."
    exit 1
fi

echo "[0/3] Ensure the Sentinel dashboard on port ${DASHBOARD_PORT}..."
if port_listening "${DASHBOARD_PORT}"; then
    echo "      Dashboard already running: http://localhost:${DASHBOARD_PORT}"
else
    echo "      [WARN] Dashboard is not running on port ${DASHBOARD_PORT}."
    echo "      Start it first in another terminal: ./start-dashboard.sh"
    echo "      Continuing without the dashboard: rules cannot be pushed from it."
fi
echo

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed, please check Maven environment"
    exit 1
fi

# First run: copy the rule template to the working dir, so SDK write-back has a target file
if [ ! -f sentinel-rules.json ]; then
    cp src/main/resources/sentinel-rules.json sentinel-rules.json
    echo "Copied rule template to ./sentinel-rules.json"
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Mode: dashboard (config: app-config-dashboard.txt), start on port ${PORT}, press Ctrl+C to stop..."
echo "[3/3] Main page: http://localhost:${PORT}/   state: /sentinel/demo/state   dashboard: http://localhost:${DASHBOARD_PORT}"
echo
exec java -Ddemo.config=app-config-dashboard.txt -Dundertow.port="${PORT}" -Dundertow.host=0.0.0.0 -cp "target/classes${SEP}${CP}" cn.hg.aifei.sentinel.demo.DemoApp
