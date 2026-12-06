@echo off
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0publish-server.ps1" %*
if errorlevel 1 pause
