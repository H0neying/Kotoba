@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\windows.ps1" -Task Build
set "KOTOBA_EXIT=%ERRORLEVEL%"
echo.
pause
exit /b %KOTOBA_EXIT%
