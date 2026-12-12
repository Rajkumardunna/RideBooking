@echo off
rem Production build only (tsc type check + vite build); output in ..\builds\reports\<name>-build.log
cd /d %~dp0
set LOG=..\builds\reports\%~1-build.log
echo START %DATE% %TIME% > %LOG%
call npm run build >> %LOG% 2>&1
echo BUILD_EXIT %ERRORLEVEL% >> %LOG%
echo END %DATE% %TIME% >> %LOG%
