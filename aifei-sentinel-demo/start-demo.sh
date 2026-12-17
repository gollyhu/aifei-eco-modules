#!/usr/bin/env bash
# aifei-sentinel demo (local mode): port from $1, else DEMO_PORT, else 80
# Config: app-config.txt; rules are hot-reloaded from ./sentinel-rules.json
# An occupied port aborts with exit code 1; the port is never switched silently.
set -euo pipefail
cd "$(dirname "$0")"

PORT="${1:-${DEMO_PORT:-80}}"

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
    echo "        DEMO_PORT=18080 ./start-demo.sh"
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
    echo "        DEMO_PORT=18080 ./start-demo.sh"
    echo "        This script never switches ports silently."
    exit 1
fi

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed, please check Maven environment"
    exit 1
fi

# First run: copy the rule template to the working dir, so write-back has a target file
if [ ! -f sentinel-rules.json ]; then
    cp src/main/resources/sentinel-rules.json sentinel-rules.json
    echo "Copied rule template to ./sentinel-rules.json"
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Mode: local (config: app-config.txt), start on port ${PORT}, press Ctrl+C to stop..."
echo "[3/3] Main page: http://localhost:${PORT}/   state: /sentinel/demo/state"
echo
exec java -Ddemo.config=app-config.txt -Dundertow.port="${PORT}" -Dundertow.host=0.0.0.0 -cp "target/classes${SEP}${CP}" cn.hg.aifei.sentinel.demo.DemoApp
