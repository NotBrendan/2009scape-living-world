@echo off
rem Starts the server with every recommended switch on (deployment\recommended-flags.txt)
rem plus the tuned values that were used with that set on a world of about 100 bots.
rem
rem Run it from the server folder (the one with server.jar and the compiled overlay\ folder):
rem   C:\path\to\repo\deployment\start-server.bat
rem Options:
rem   --plain      start with no switches (the older, simpler bots)
rem   --no-tuned   recommended switches only, without the tuned number values
rem Extra JVM options can go in JAVA_OPTS (default -Xmx2g), for example: set JAVA_OPTS=-Xmx3g
setlocal EnableDelayedExpansion

set "FLAGS_FILE=%~dp0recommended-flags.txt"
set "PLAIN=0"
set "TUNED=1"
for %%A in (%*) do (
  if /I "%%~A"=="--plain" (set "PLAIN=1") else if /I "%%~A"=="--no-tuned" (set "TUNED=0") else (
    echo unknown option: %%~A ^(use --plain or --no-tuned^)
    exit /b 2
  )
)

if not exist server.jar (echo server.jar not found: run this from the server folder & exit /b 1)
if not exist overlay\ (echo overlay\ not found: compile the add-ons first ^(INSTALL.md step 2^) & exit /b 1)
if not defined JAVA_OPTS set "JAVA_OPTS=-Xmx2g"

set "ARGS="
set /a COUNT=0
if "%PLAIN%"=="0" (
  for /f "usebackq eol=# tokens=1" %%L in ("%FLAGS_FILE%") do (
    set "ARGS=!ARGS! -D%%L=true"
    set /a COUNT+=1
  )
  if "%TUNED%"=="1" set "ARGS=!ARGS! -Dbots.magic.superheat.ceilX=1.6 -Dclerk.bandDayRounds=24 -Dclerk.bandDiv=1 -Dclerk.roundCap=60000 -Dcoinwatch.ref=250000 -Dquest.p92Fix.cap=2"
  echo Starting with !COUNT! recommended switches on ^(--plain to start without them^).
) else (
  echo Starting with no switches ^(older, simpler bots^).
)

java %JAVA_OPTS% !ARGS! -cp "overlay;server.jar" core.Server
