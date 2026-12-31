@echo off
setlocal
cd /d "%~dp0"
where py >nul 2>nul
if errorlevel 1 (
  echo Python 3 is required. Install it from https://www.python.org/downloads/windows/
  echo During installation enable "Add Python to PATH".
  pause
  exit /b 1
)
py -3 -m pip install --upgrade pip
py -3 -m pip install aiohttp mss Pillow pynput
if errorlevel 1 (
  echo Dependency installation failed.
  pause
  exit /b 1
)
py -3 host.py
pause
