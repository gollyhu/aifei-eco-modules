#!/usr/bin/env bash
# aifei-sms demo: HTTP on 18180 (mock send, no outbound network, no real SMS)
# Page: http://localhost:18180/sms/demo/page
# Requires aifei-sms:1.0.0-SNAPSHOT in the local Maven repo:
#   cd ../aifei-sms && mvn -q -DskipTests clean install
set -euo pipefail
cd "$(dirname "$0")"

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed. Ensure aifei-sms:1.0.0-SNAPSHOT is installed: cd ../aifei-sms && mvn -q -DskipTests clean install"
    exit 1
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Starting demo, HTTP 18180, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost:18180/sms/demo/page"
echo
exec java -Dundertow.port=18180 -Dundertow.host=0.0.0.0 -cp "target/classes${SEP}src/main/resources${SEP}${CP}" cn.hg.aifei.sms.demo.DemoApp
