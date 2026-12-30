@echo off
cd /d "%~dp0"
setlocal
set "JAVA=java"
"%JAVA%" -jar updater.jar --check-java >nul 2>&1
if errorlevel 1 (
    set "JAVA=%~dp0runtime\bin\java.exe"
    if not exist "%~dp0runtime\bin\java.exe" (
        echo Java 21 is required. Use the portable-runtime package or install Java 21.
        pause
        exit /b 1
    )
)
"%JAVA%" -jar updater.jar update
if errorlevel 1 (
    echo The client was not updated and no verified copy is available.
    pause
    exit /b 1
)
"%JAVA%" -jar client.jar %*
