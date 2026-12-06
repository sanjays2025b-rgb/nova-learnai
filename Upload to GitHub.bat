@echo off
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0upload-github.ps1" %*
if errorlevel 1 pause
