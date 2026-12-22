@echo off
cd /d "%~dp0"

(java -version 2>&1) | findstr /r /c:"version .2[5-9]" /c:"version .[3-9][0-9]" >nul
if errorlevel 1 (
    echo SonaLink needs Java 25 or newer: https://adoptium.net
    pause
    exit /b 1
)

java --sun-misc-unsafe-memory-access=allow -jar SonaLink.jar %*
pause
