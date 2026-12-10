#!/usr/bin/env bash
# aifei-audit demo: HTTP on 18160, loopback only (config: app-config.txt)
# Page: http://localhost:18160/
# Builds offline (-o): the dependency set must already be in the local Maven repo
set -euo pipefail
cd "$(dirname "$0")"

echo "[1/3] Build demo and classpath..."
if ! mvn -q -o -f pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt; then
    echo "Build failed, please check Maven environment"
    exit 1
fi

CP="$(cat target/cp.txt)"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *) SEP=':' ;;
esac

echo "[2/3] Starting demo, HTTP 18160, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost:18160/"
echo
exec java -Ddemo.config=app-config.txt -Dundertow.port=18160 -Dundertow.host=127.0.0.1 -cp "target/classes${SEP}${CP}" cn.hg.aifei.audit.demo.DemoApp
