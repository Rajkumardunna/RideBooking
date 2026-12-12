@echo off
rem Runs tests + build for admin-web, then operator-web (one after the other to save CPU).
call "%~dp0run-checks.cmd" admin
call "%~dp0..\operator-web\run-checks.cmd" operator
