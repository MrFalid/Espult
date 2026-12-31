@echo off
setlocal
cd /d "%~dp0"
where py >nul 2>nul
if errorlevel 1 (
  where winget >nul 2>nul
  if errorlevel 1 (
    echo Python 3 is missing and winget is unavailable.
    echo Install Python 3.12 from https://www.python.org/downloads/windows/
    echo Enable "Add Python to PATH", then run this file again.
    pause
    exit /b 1
  )
  echo Installing Python 3.12...
  winget install --id Python.Python.3.12 -e --silent --accept-package-agreements --accept-source-agreements
  if errorlevel 1 (
    echo Python installation failed. Install it manually from python.org.
    pause
    exit /b 1
  )
  set "PATH=%PATH%;%LocalAppData%\Programs\Python\Python312;%LocalAppData%\Programs\Python\Python312\Scripts"
)
where py >nul 2>nul
if errorlevel 1 (
  echo Python launcher was not found. Restart Windows or install Python manually.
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
