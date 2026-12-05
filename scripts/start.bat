@echo off
setlocal
rem ============================================================
rem HaswellCore - startup script (Windows).
rem Run it from the server folder. Edit the variables below.
rem GravitLauncher (ServerWrapper) mode: see docs/gravitlauncher.ru.md -
rem authlib jar first, then ServerWrapper.jar, then the server jar.
rem ============================================================

rem Choose the numerically newest current jar. An explicit SERVER_JAR environment
rem variable wins; the legacy pre-v20 name is checked only if no current jar exists.
if not defined SERVER_JAR (
    for /f "usebackq delims=" %%f in (`powershell -NoProfile -NonInteractive -Command "$files = Get-ChildItem -File -Filter 'HaswellCore-1.7.10-v*.jar' -ErrorAction SilentlyContinue; $best = $null; $bestVersion = -1; foreach ($file in $files) { $n = [int]($file.BaseName -replace '.*-v',''); if ($n -gt $bestVersion) { $best = $file; $bestVersion = $n } }; if ($best) { $best.Name }"`) do set "SERVER_JAR=%%f"
)
if not defined SERVER_JAR (
    for /f "usebackq delims=" %%f in (`powershell -NoProfile -NonInteractive -Command "$files = Get-ChildItem -File -Filter 'HaswellCore-1.7.10-server-v*.jar' -ErrorAction SilentlyContinue; $best = $null; $bestVersion = -1; foreach ($file in $files) { $n = [int]($file.BaseName -replace '.*-v',''); if ($n -gt $bestVersion) { $best = $file; $bestVersion = $n } }; if ($best) { $best.Name }"`) do set "SERVER_JAR=%%f"
)
if not defined SERVER_JAR (
    echo No HaswellCore-1.7.10-v*.jar found in "%CD%" 1>&2
    exit /b 1
)
if not exist "%SERVER_JAR%" (
    echo Server jar not found: "%SERVER_JAR%" 1>&2
    exit /b 1
)
echo Starting %SERVER_JAR%

rem Heap and GC profile, see docs/performance.md.
set "JAVA_OPTS=-Xms2G -Xmx2G -XX:MaxMetaspaceSize=256m -XX:+UseG1GC -XX:MaxGCPauseMillis=200"

rem Uncomment to switch console messages and HaswellCore.yml comments to Russian.
rem The pre-rename flag -Dhaswell.language=ru still works.
rem set "LANG_OPTS=-Dhaswellcore.language=ru"

rem GravitLauncher mode: uncomment the two lines below and comment the last one.
rem set "WRAPPER_CP=authlib-5.4.5.jar;ServerWrapper.jar;%SERVER_JAR%"
rem java %JAVA_OPTS% %LANG_OPTS% -cp "%WRAPPER_CP%" pro.gravit.launcher.server.ServerWrapper nogui
rem goto :eof

java %JAVA_OPTS% %LANG_OPTS% -jar "%SERVER_JAR%" nogui
exit /b %errorlevel%
