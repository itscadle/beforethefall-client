@echo off
cd /d "%~dp0"
java -jar publisher.jar
if errorlevel 1 echo Client publication stopped.
pause