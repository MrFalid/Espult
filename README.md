# MouseBridge for Android

Android client and matching ESP32-S3 firmware for the MouseBridge BLE mouse bridge.

## Android controls
- BLE scan, device selection, connect and disconnect.
- One-finger touchpad movement.
- Two-finger vertical scrolling.
- Left and right mouse buttons.
- Button press/release for dragging and holding.

## BLE profile
- Advertised device name: `ESP32_MouseBridge`
- Service: `6E400001-B5A3-F393-E0A9-E50E24DCCA9E`
- Write characteristic: `6E400002-B5A3-F393-E0A9-E50E24DCCA9E`
- Commands are UTF-8 text terminated by newline.

## Command protocol
- `M:dx,dy\n` — relative pointer movement.
- `L\n` / `R\n` — legacy left/right click.
- `P:L\n` / `U:L\n` — left button press/release.
- `P:R\n` / `U:R\n` — right button press/release.
- `S:0,wheel\n` — vertical wheel movement.

The original firmware commands `M:`, `L`, and `R` remain supported. The updated sketch adds explicit button hold/release and wheel handling.

## ESP32-S3 firmware
Open `firmware/ESP32_MouseBridge/ESP32_MouseBridge.ino` in Arduino IDE, select the correct ESP32-S3 board and USB mode, then compile and flash. Firmware compatibility depends on the ESP32 Arduino core version and USB HID configuration used by the board.

## Build Android
Open the project in Android Studio with JDK 17, sync Gradle, then run `assembleDebug`. GitHub Actions is configured to build a debug APK and publish it as an artifact when the workflow succeeds.

## Validation status
The source changes have been committed, but the Android build and hardware behavior have not yet been verified on a physical ESP32-S3/Android device.
