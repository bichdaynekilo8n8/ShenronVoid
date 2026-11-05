@echo off
setlocal
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0FIX_GRADLE_JAVA21.ps1" %*
set "FIX_RESULT=%ERRORLEVEL%"
echo.
pause
exit /b %FIX_RESULT%
