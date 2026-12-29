@echo off
rem Doppio clic: firma l ultima versione e la manda ai tester di Google Play.
cd /d "%~dp0"
set PYTHON=python
where py >nul 2>nul && set PYTHON=py -3
%PYTHON% pubblica-dal-pc.py
pause
