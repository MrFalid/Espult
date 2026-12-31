@echo off
setlocal
cd /d "%~dp0"

where py >nul 2>nul
if errorlevel 1 (
  where winget >nul 2>nul
  if errorlevel 1 (
    echo Python 3 is missing and winget is unavailable.
    echo Install Python 3.12 from https://www.python.org/downloads/windows/
    pause
    exit /b 1
  )
  echo Installing Python 3.12...
  winget install --id Python.Python.3.12 -e --silent --accept-package-agreements --accept-source-agreements
  if errorlevel 1 (
    echo Python installation failed.
    pause
    exit /b 1
  )
)

py -3 -m pip install --upgrade pip
py -3 -m pip install aiohttp mss Pillow pynput
if errorlevel 1 (
  echo Dependency installation failed.
  pause
  exit /b 1
)

for /f "delims=" %%I in ('py -3 -c "import sys,os; print(os.path.splitext(sys.executable)[0]+chr(119)+chr(46)+chr(101)+chr(120)+chr(101))"') do set "PYTHONW_EXE=%%I"
if not exist "%PYTHONW_EXE%" (
  echo pythonw.exe was not found. Reinstall Python with the standard Windows installer.
  pause
  exit /b 1
)
set "ESPULT_PYTHONW=%PYTHONW_EXE%"
set "INSTALL_DIR=%LOCALAPPDATA%\EspultRemote"
if not exist "%INSTALL_DIR%" mkdir "%INSTALL_DIR%"
copy /Y "%~dp0host.py" "%INSTALL_DIR%\host.py" >nul
set "ESPULT_HOST=%INSTALL_DIR%\host.py"

rem Register a hidden interactive scheduled task: launch at sign-in and restart after crashes.
powershell -NoProfile -ExecutionPolicy Bypass -Command "$a=New-ScheduledTaskAction -Execute $env:ESPULT_PYTHONW -Argument ([char]34+$env:ESPULT_HOST+[char]34); $t=New-ScheduledTaskTrigger -AtLogOn -User ([System.Security.Principal.WindowsIdentity]::GetCurrent().Name); $s=New-ScheduledTaskSettingsSet -RestartCount 999 -RestartInterval (New-TimeSpan -Minutes 1) -ExecutionTimeLimit ([TimeSpan]::Zero) -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries; $p=New-ScheduledTaskPrincipal -UserId ([System.Security.Principal.WindowsIdentity]::GetCurrent().Name) -LogonType Interactive -RunLevel Limited; Register-ScheduledTask -TaskName 'EspultRemoteHost' -Action $a -Trigger $t -Settings $s -Principal $p -Force | Out-Null; Start-ScheduledTask -TaskName 'EspultRemoteHost'"
if errorlevel 1 (
  echo Could not configure background auto-start.
  pause
  exit /b 1
)

rem Allow incoming connections on the private network; Windows displays a UAC prompt.
powershell -NoProfile -ExecutionPolicy Bypass -Command "Start-Process -FilePath netsh.exe -Verb RunAs -ArgumentList 'advfirewall firewall add rule name=EspultRemote8765 dir=in action=allow protocol=TCP localport=8765 profile=private' -Wait"

rem Start the host hidden now. It will also start automatically at the next sign-in.
start "" "%PYTHONW_EXE%" "%ESPULT_HOST%"

for /f "delims=" %%I in ('py -3 -c "import socket; print(socket.gethostbyname(socket.gethostname()))"') do set "LAN_IP=%%I"
echo.
echo ESPULT REMOTE HOST IS RUNNING IN THE BACKGROUND.
echo App address: http://%LAN_IP%:8765/
echo Auto-start and crash-restart are enabled for this Windows account.
echo Windows sleep is prevented while the host process is running.
echo You can close this window. The host will keep running.
timeout /t 8
