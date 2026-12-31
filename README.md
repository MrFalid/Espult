# MouseBridge for Android

Android Studio project for porting the BLE connection layer of the iOS MouseBridge app.

## Current implementation
- Runtime Bluetooth permissions for Android 6–15.
- BLE scanning and device selection.
- GATT connect/disconnect and service discovery.
- Optional Nordic UART Service (NUS) RX/TX characteristic setup and TX notifications.

## Protocol status
The uploaded iOS IPA is a compiled app. Binary inspection found references to `BleMouseClient`, `ESP32_MouseBridge`, CoreBluetooth characteristic writes, and SwiftUI drag gestures, but no source code or readable packet specification. The NUS UUIDs in `MainActivity.kt` are a standard-profile starting point and are **not verified** against the iOS app or ESP32 firmware. Mouse movement/button payloads and any additional commands are not guessed. The ESP32 firmware is not modified.

## Build
Open the repository in Android Studio with JDK 17, sync Gradle, then run `assembleDebug`. Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Remaining work
Capture the exact service/characteristic UUIDs and write payloads from the original app or ESP32 firmware. Then implement the matching touchpad, movement, click, and other controls on Android without changing the ESP32.
