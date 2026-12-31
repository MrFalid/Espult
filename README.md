# Espult Remote

Android remote desktop client and Windows 10 host. Both devices must be on the same trusted Wi-Fi/LAN.

## One-command Windows setup (CMD)
Paste this single line into Command Prompt:

```bat
curl -L https://github.com/MrFalid/Espult/archive/refs/heads/main.zip -o "%TEMP%\espult.zip" && tar -xf "%TEMP%\espult.zip" -C "%TEMP%" && call "%TEMP%\Espult-main\host\start.cmd"
```

The launcher installs Python 3.12 using winget if Python is missing, installs the required packages, then starts the host. If winget is unavailable, install Python 3 from python.org and enable Add Python to PATH.

When started, the CMD window prints the PC's local address, for example `http://192.168.1.20:8765/`.

## Android
Install the APK from GitHub Actions. Open Espult Remote, enter the local address printed in CMD, and tap **Подключиться**.

## Features
- Continuous desktop stream over WebSocket (JPEG, target 15 FPS).
- Mouse movement, left/right press and release, and scroll.
- Keyboard input from the phone.
- No PIN or password; any device able to reach port 8765 on the LAN can control the PC.

## Security
**No PIN means no access control.** Anyone on the same reachable network can view and control the Windows desktop. Use only on a trusted private network. Do not expose port 8765 to the public internet or forward it on your router. The stream and control channel are unencrypted.

## Limitations
Captures the primary Windows display. Performance depends on Wi-Fi, display resolution, and PC hardware. Protected content may appear black. Multi-monitor selection and advanced simultaneous-key shortcuts are not implemented. Hardware testing is still required.
