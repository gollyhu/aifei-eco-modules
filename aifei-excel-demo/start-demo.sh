#!/usr/bin/env bash
# aifei-excel demo: HTTP on 18150 (library-module SDK demo, no Plugin, no config keys)
# Page: http://localhost:18150/   root path redirects to /excel/demo/page
# Requires aifei-excel:1.0.0-SNAPSHOT in the local Maven repo:
#   cd ../aifei-excel && mvn -q -DskipTests clean install
set -euo pipefail
cd "$(dirname "$0")"

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed. Ensure aifei-excel:1.0.0-SNAPSHOT is installed: cd ../aifei-excel && mvn -q -DskipTests clean install"
    exit 1
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Starting demo, HTTP 18150, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost:18150/"
echo
exec java -Dundertow.port=18150 -Dundertow.host=0.0.0.0 -cp "target/classes${SEP}${CP}" cn.hg.aifei.excel.demo.DemoApp
