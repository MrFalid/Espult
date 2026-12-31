#include <Arduino.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>
#include <USB.h>
#include <USBHIDMouse.h>

#define SERVICE_UUID           "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
#define CHARACTERISTIC_UUID_RX "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"
#define CHARACTERISTIC_UUID_TX "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"

USBHIDMouse Mouse;
BLEServer *pServer = nullptr;
BLECharacteristic *pTxCharacteristic = nullptr;
bool deviceConnected = false;
String rxBuffer;

static void moveMouse(int dx, int dy, int wheel = 0) {
  while (dx != 0 || dy != 0 || wheel != 0) {
    int sx = constrain(dx, -127, 127);
    int sy = constrain(dy, -127, 127);
    int sw = constrain(wheel, -127, 127);
    Mouse.move(sx, sy, sw);
    dx -= sx;
    dy -= sy;
    wheel -= sw;
  }
}

void handleCommand(const String &rawCmd) {
  String cmd = rawCmd;
  cmd.trim();
  if (cmd.length() == 0) return;

  // Backward-compatible original commands.
  if (cmd == "L") { Mouse.click(MOUSE_LEFT); return; }
  if (cmd == "R") { Mouse.click(MOUSE_RIGHT); return; }

  // Explicit press/release commands used by the Android client.
  if (cmd == "P:L") { Mouse.press(MOUSE_LEFT); return; }
  if (cmd == "U:L") { Mouse.release(MOUSE_LEFT); return; }
  if (cmd == "P:R") { Mouse.press(MOUSE_RIGHT); return; }
  if (cmd == "U:R") { Mouse.release(MOUSE_RIGHT); return; }

  if (cmd.startsWith("M:") || cmd.startsWith("S:")) {
    bool scroll = cmd.startsWith("S:");
    int commaIdx = cmd.indexOf(',', 2);
    if (commaIdx <= 2) return;
    int dx = cmd.substring(2, commaIdx).toInt();
    int dy = cmd.substring(commaIdx + 1).toInt();
    if (scroll) moveMouse(0, 0, dy);
    else moveMouse(dx, dy);
  }
}

class ServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer *server) override { deviceConnected = true; }
  void onDisconnect(BLEServer *server) override {
    deviceConnected = false;
    Mouse.release(MOUSE_LEFT);
    Mouse.release(MOUSE_RIGHT);
    BLEDevice::startAdvertising();
  }
};

class RxCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic *characteristic) override {
    String value = characteristic->getValue();
    if (value.length() == 0) return;

    bool hadNewline = false;
    for (size_t i = 0; i < value.length(); ++i) {
      char c = value[i];
      if (c == '\n') {
        handleCommand(rxBuffer);
        rxBuffer = "";
        hadNewline = true;
      } else if (c != '\r') {
        if (rxBuffer.length() < 64) rxBuffer += c;
        else rxBuffer = ""; // discard an oversized/incomplete command safely
      }
    }
    // Preserve the original firmware behavior for clients that send one command per BLE write without a newline.
    if (!hadNewline && rxBuffer.length() > 0) {
      handleCommand(rxBuffer);
      rxBuffer = "";
    }
  }
};

void setup() {
  Serial.begin(115200);
  Mouse.begin();
  USB.begin();

  BLEDevice::init("ESP32_MouseBridge");
  pServer = BLEDevice::createServer();
  pServer->setCallbacks(new ServerCallbacks());

  BLEService *service = pServer->createService(SERVICE_UUID);

  pTxCharacteristic = service->createCharacteristic(
    CHARACTERISTIC_UUID_TX, BLECharacteristic::PROPERTY_NOTIFY);
  pTxCharacteristic->addDescriptor(new BLE2902());

  BLECharacteristic *rx = service->createCharacteristic(
    CHARACTERISTIC_UUID_RX,
    BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR);
  rx->setCallbacks(new RxCallbacks());

  service->start();

  BLEAdvertising *advertising = BLEDevice::getAdvertising();
  advertising->addServiceUUID(SERVICE_UUID);
  advertising->setScanResponse(true);
  advertising->setMinPreferred(0x06);
  advertising->setMinPreferred(0x12);
  BLEDevice::startAdvertising();
}

void loop() {
  delay(10);
}
