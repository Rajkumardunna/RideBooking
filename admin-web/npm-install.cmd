@echo off
rem Installs packages and writes a log (used by the build scripts on this PC).
rem Install scripts are skipped first, then esbuild's own check is run separately so its error is visible.
cd /d %~dp0
call npm install --no-audit --no-fund --ignore-scripts > ..\builds\reports\%~1-npm.log 2>&1
echo INSTALL_EXIT %ERRORLEVEL% >> ..\builds\reports\%~1-npm.log
echo === esbuild check === >> ..\builds\reports\%~1-npm.log
node node_modules\esbuild\install.js >> ..\builds\reports\%~1-npm.log 2>&1
echo ESBUILD_EXIT %ERRORLEVEL% >> ..\builds\reports\%~1-npm.log
node_modules\.bin\esbuild --version >> ..\builds\reports\%~1-npm.log 2>&1
echo EXIT %ERRORLEVEL% >> ..\builds\reports\%~1-npm.log
