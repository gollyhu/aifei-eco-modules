@echo off
setlocal
cd /d "%~dp0"

rem aifei-tools demo: HTTP on 18200, loopback only, zero external service.
rem Config: app-config.txt (cache.type=caffeine, demo.mmdb.path empty -> bundled test mmdb)
rem Page:    http://localhost:18200/
rem Endpoints: /tools/demo/meta  /tools/demo/ipdb/state  /tools/demo/ipdb/search?ip=81.2.69.142
rem NOTICE: prerequisite modules must be installed first:
rem   cd ..\aifei-tools && mvn -q -DskipTests install
rem   cd ..\aifei-cache && mvn -q -DskipTests install
echo [1/3] Build demo and classpath...
call mvn -q -f .\pom.xml compile dependency:build-classpath -Dmdep.outputFile=target\cp.txt
if errorlevel 1 (
    echo Build failed: please run "mvn -DskipTests install" in aifei-tools and aifei-cache first
    exit /b 1
)

rem set /p reads at most ~1024 chars per line from a file, use for /f to get the full classpath
set "CP="
for /f "usebackq delims=" %%i in ("target\cp.txt") do set "CP=%%i"

echo [2/3] Starting demo, HTTP 18200, press Ctrl+C to stop...
echo [3/3] Verify: http://localhost:18200/
echo.
java -Dundertow.port=18200 -Dundertow.host=127.0.0.1 -cp ".\target\classes;%CP%" cn.hg.aifei.tools.demo.DemoApp
