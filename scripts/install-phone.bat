@echo off
rem 双击即可安装到已连接的手机。参数会透传给 install-phone.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-phone.ps1" %*
echo.
pause
