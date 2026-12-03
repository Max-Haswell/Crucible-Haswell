@echo off
setlocal
rem ============================================================
rem HaswellCore - startup script (Windows).
rem Run it from the server folder. Edit the variables below.
rem GravitLauncher (ServerWrapper) mode: see docs/gravitlauncher.ru.md -
rem authlib jar first, then ServerWrapper.jar, then the server jar.
rem ============================================================

rem Current release jar name; update after upgrading.
set "SERVER_JAR=HaswellCore-1.7.10-server-v18.jar"

rem Heap and GC profile, see docs/performance.md.
set "JAVA_OPTS=-Xms2G -Xmx2G -XX:MaxMetaspaceSize=256m -XX:+UseG1GC -XX:MaxGCPauseMillis=200"

rem Uncomment to switch console messages and HaswellCore.yml comments to Russian.
rem The pre-rename flag -Dhaswell.language=ru still works.
rem set "LANG_OPTS=-Dhaswellcore.language=ru"

rem GravitLauncher mode: uncomment the two lines below and comment the last one.
rem set "WRAPPER_CP=authlib-5.4.5.jar;ServerWrapper.jar;%SERVER_JAR%"
rem java %JAVA_OPTS% %LANG_OPTS% -cp %WRAPPER_CP% pro.gravit.launcher.server.ServerWrapper nogui
rem goto :eof

java %JAVA_OPTS% %LANG_OPTS% -jar %SERVER_JAR% nogui
endlocal