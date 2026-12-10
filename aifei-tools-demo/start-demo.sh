#!/usr/bin/env bash
# aifei-tools demo: HTTP on 18200, loopback only, zero external service (config: app-config.txt)
# cache.type=caffeine, demo.mmdb.path empty -> bundled test mmdb
# Page: http://localhost:18200/
# Requires aifei-tools and aifei-cache in the local Maven repo:
#   cd ../aifei-tools && mvn -q -DskipTests install
#   cd ../aifei-cache && mvn -q -DskipTests install
set -euo pipefail
cd "$(dirname "$0")"

echo "[1/3] Build demo and classpath..."
if ! mvn -q -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed: please run \"mvn -DskipTests install\" in aifei-tools and aifei-cache first"
    exit 1
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Starting demo, HTTP 18200, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost:18200/"
echo
exec java -Dundertow.port=18200 -Dundertow.host=127.0.0.1 -cp "target/classes${SEP}${CP}" cn.hg.aifei.tools.demo.DemoApp
