# Espult Remote

Android remote desktop client and Windows 10 host for devices on the same Wi-Fi network.

## Windows host
1. Install Python 3.10+ from https://www.python.org/downloads/windows/ and enable **Add Python to PATH**.
2. Open the repository folder on the PC and run `host\start.cmd`.
3. If Windows Firewall asks, allow Python on **Private networks only**.
4. The console prints a one-time URL containing the pairing PIN.

## Android client
Install the APK from the GitHub Actions artifact. Open Espult Remote, paste the complete URL printed by the Windows host, and tap **Подключиться**.

## Implemented
- Continuous desktop stream over WebSocket (JPEG, target 15 FPS).
- Mouse movement, left/right press and release, and scroll.
- Keyboard input through the phone keyboard.
- Random pairing PIN required for control connection.
- One-command Windows dependency installation and host startup.

## Security
This prototype is for a trusted private LAN. Do not expose port 8765 to the public internet or forward it on your router. The stream and control channel are not encrypted; use only on a trusted network. Treat the pairing URL/PIN as a password.

## Limitations
Captures the primary Windows display. Performance depends on Wi-Fi, display resolution, and PC hardware. Protected content may appear black. Multi-monitor selection and advanced simultaneous-key shortcuts are not implemented. Hardware testing is still required.
