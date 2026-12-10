#!/usr/bin/env bash
# aifei-email demo: HTTP on 18190 (mock send, no outbound network)
# Page: http://localhost:18190/email/demo/page
# Requires aifei-email:1.0.0-SNAPSHOT in the local Maven repo:
#   cd ../aifei-email && mvn -q -DskipTests clean install
set -euo pipefail
cd "$(dirname "$0")"

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed. Ensure aifei-email:1.0.0-SNAPSHOT is installed: cd ../aifei-email && mvn -q -DskipTests clean install"
    exit 1
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Starting demo, HTTP 18190, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost:18190/email/demo/page"
echo
exec java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dundertow.port=18190 -Dundertow.host=0.0.0.0 -cp "target/classes${SEP}src/main/resources${SEP}${CP}" cn.hg.aifei.email.demo.DemoApp
