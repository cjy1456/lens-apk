@echo off
rem Window stays open no matter what: uses cmd /k
cd /d "%~dp0"
start "Lens installer" cmd /k powershell -NoProfile -ExecutionPolicy Bypass -File setup-and-install.ps1 -GrantOverlay
