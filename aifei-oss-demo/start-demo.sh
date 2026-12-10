#!/usr/bin/env bash
# aifei-oss demo: HTTP on 80, local storage backend (no cloud SDK required)
# Page: http://localhost/
# Port 80 is privileged: run as root (sudo) or change PORT below.
set -euo pipefail
cd "$(dirname "$0")"

PORT=80

if [ "${PORT}" -lt 1024 ] && [ "$(id -u)" -ne 0 ]; then
    echo "[ERROR] Port ${PORT} is a privileged port and this user is not root."
    echo "        Run with sudo, or change PORT in this script to a free port above 1024."
    exit 1
fi

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed, please check Maven environment and run \"mvn install\" in aifei-oss first"
    exit 1
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Starting demo, HTTP ${PORT}, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost/"
echo
exec java -Ddemo.config=app-config.txt -Dundertow.port="${PORT}" -Dundertow.host=0.0.0.0 -cp "target/classes${SEP}${CP}" cn.hg.aifei.oss.demo.DemoApp
