# MouseBridge for Android

Android Studio project for porting the iOS MouseBridge BLE client.

## Implemented
- Android BLE permissions and scanning.
- BLE device selection, GATT connect/disconnect and service discovery.
- Uses the two UUIDs recovered from the original IPA:
  - Service: `6E400001-B5A3-F393-E0A9-E50E24DCCA9E`
  - Write characteristic: `6E400002-B5A3-F393-E0A9-E50E24DCCA9E`
- GATT write transport with response/no-response support and MTU negotiation.
- ESP32 firmware is not modified.

## Protocol reverse engineering status
The IPA contains the BLE client, the service and write-characteristic UUIDs, a CoreBluetooth characteristic-write call, and SwiftUI drag-gesture code. The actual mouse payload encoding (movement, button state, click/release, scrolling) is not present as readable strings. It must be recovered from the app's machine code or a BLE capture from a working iPhone session. The Android app does not send guessed packets.

## Build
Open in Android Studio with JDK 17, sync Gradle, then run `assembleDebug`. The GitHub Actions workflow also attempts an Android debug build and publishes the APK as an artifact when the workflow succeeds.
