@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\seed-demo-data.ps1"
if errorlevel 1 (
  echo.
  echo Seed failed. See the messages above.
  pause
)
