@echo off
setlocal
cd /d "%~dp0"
if "%~1"=="" (
  echo Usage: PUBLISH-UPDATE.cmd GitHubAccount/Repository
  pause
  exit /b 1
)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\publish.ps1" -Repository "%~1"
set "KOTOBA_EXIT=%ERRORLEVEL%"
pause
exit /b %KOTOBA_EXIT%
