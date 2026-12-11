@echo off
cd /d "%~dp0"
>
 echo ==== diagnose %DATE% %TIME% ==== > diagnose.txt
 echo cwd=%CD% >> diagnose.txt
 echo. >> diagnose.txt
 echo [dir] >> diagnose.txt
 dir /b >> diagnose.txt 2>&1
 echo. >> diagnose.txt
 echo [where powershell] >> diagnose.txt
 where powershell >> diagnose.txt 2>&1
 echo. >> diagnose.txt
 echo [powershell version] >> diagnose.txt
 powershell -NoProfile -Command "$PSVersionTable.PSVersion.ToString()" >> diagnose.txt 2>&1
 echo. >> diagnose.txt
 echo [execution policy] >> diagnose.txt
 powershell -NoProfile -Command "Get-ExecutionPolicy -List" >> diagnose.txt 2>&1
 echo. >> diagnose.txt
 echo [tools] >> diagnose.txt
 where java >> diagnose.txt 2>&1
 where adb >> diagnose.txt 2>&1
 where git >> diagnose.txt 2>&1
 type diagnose.txt
 echo.
echo Press a key to close.
pause >nul
