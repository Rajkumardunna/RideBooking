@echo off
rem Runs the unit tests and the production build; output goes to ..\builds\reports\<name>-checks.log
rem Usage: run-checks.cmd admin
cd /d %~dp0
set LOG=..\builds\reports\%~1-checks.log
echo START %DATE% %TIME% > %LOG%
echo === npm test === >> %LOG%
call npm test >> %LOG% 2>&1
echo TEST_EXIT %ERRORLEVEL% >> %LOG%
echo === npm run build === >> %LOG%
call npm run build >> %LOG% 2>&1
echo BUILD_EXIT %ERRORLEVEL% >> %LOG%
echo END %DATE% %TIME% >> %LOG%
