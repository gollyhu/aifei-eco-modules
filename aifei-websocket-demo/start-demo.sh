#!/usr/bin/env bash
# aifei-websocket demo: HTTP on 18090, WebSocket server on 18091 (config: app-config.txt)
# Client connects to ws://127.0.0.1:18091/ws
# Page: http://localhost:18090/
set -euo pipefail
cd "$(dirname "$0")"

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed, please check Maven environment"
    exit 1
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Starting demo, HTTP 18090, WebSocket server 18091, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost:18090/"
echo
exec java -Ddemo.config=app-config.txt -Dundertow.port=18090 -Dundertow.host=0.0.0.0 -cp "target/classes${SEP}${CP}" cn.hg.aifei.websocket.demo.DemoApp
