#!/usr/bin/env bash
# aifei-id demo (snowflake): HTTP on 18140, loopback only (config: app-config.txt)
# Requires Redis at 127.0.0.1:6379 online; CachePlugin starts before IdPlugin
# id.strategy=snowflake, id.worker.source=cache, cache.type=jedis
# Page: http://localhost:18140/
# Same port as start-demo-segment.sh: the two must not run at the same time.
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

echo "[2/3] Starting demo (snowflake), HTTP 18140, press Ctrl+C to stop..."
echo "[3/3] Verify: http://localhost:18140/"
echo
exec java -Ddemo.config=app-config.txt -Dundertow.port=18140 -Dundertow.host=127.0.0.1 -cp "target/classes${SEP}${CP}" cn.hg.aifei.id.demo.DemoApp
