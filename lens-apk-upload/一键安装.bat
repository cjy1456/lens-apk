@echo off
setlocal EnableExtensions
cd /d "%~dp0"

set "LOG=%~dp0install.log"
echo ==== run %DATE% %TIME% ==== > "%LOG%"
echo cwd=%CD% >> "%LOG%"

if not exist "%~dp0setup-and-install.ps1" (
  echo.
  echo [!] setup-and-install.ps1 not found next to this file.
  echo     If you double-clicked inside the ZIP preview, extract the whole
  echo     folder to Desktop first, then run this file again.
  echo.
  echo [!] missing script >> "%LOG%"
  goto done
)

echo.
echo Running installer... (log: install.log)
echo.

where powershell >> "%LOG%" 2>&1
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0setup-and-install.ps1" -GrantOverlay >> "%LOG%" 2>&1
set "RC=%ERRORLEVEL%"
echo powershell exit code = %RC% >> "%LOG%"

type "%LOG%"

echo.
echo ------------------------------------------------------------
echo  finished, exit code = %RC%
echo  full log: %LOG%
echo ------------------------------------------------------------

:done
echo.
echo Press any key to close this window.
pause >nul
endlocal
