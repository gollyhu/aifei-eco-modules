#!/usr/bin/env bash
# aifei-i18n demo: HTTP on 18170, host 0.0.0.0 (config: app-config.txt)
# Page: http://localhost:18170/
# Requires aifei-i18n:1.0.0-SNAPSHOT in the local Maven repo:
#   cd ../aifei-i18n && mvn -q -DskipTests clean install
set -euo pipefail
cd "$(dirname "$0")"

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed. Ensure aifei-i18n:1.0.0-SNAPSHOT is installed: cd ../aifei-i18n && mvn -q -DskipTests clean install"
    exit 1
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Starting demo, HTTP 18170, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost:18170/"
echo
exec java -Dundertow.port=18170 -Dundertow.host=0.0.0.0 -Ddemo.config=app-config.txt -cp "target/classes${SEP}${CP}" cn.hg.aifei.i18n.demo.DemoApp
