/*
  Espult discovery firmware for ESP32 Dev Module (classic ESP32).
  Board: "ESP32 Dev Module" in Arduino IDE.
  USB is used for power/programming/serial diagnostics; the PC remote-control
  service remains the Windows Espult Host on TCP port 8765.

  Configure WIFI_SSID and WIFI_PASSWORD before flashing.
*/
#include <WiFi.h>
#include <WiFiUdp.h>

static const char* WIFI_SSID = "YOUR_WIFI_NAME";
static const char* WIFI_PASSWORD = "YOUR_WIFI_PASSWORD";
static const uint16_t HOST_PORT = 8765;
static const uint16_t DISCOVERY_PORT = 8766;
static const uint32_t SCAN_INTERVAL_MS = 15000;
static const uint32_t BEACON_INTERVAL_MS = 2500;

WiFiUDP udp;
IPAddress hostAddress;
bool hostFound = false;
uint32_t lastScan = 0;
uint32_t lastBeacon = 0;

bool probeHost(const IPAddress& address) {
  WiFiClient client;
  client.setTimeout(120);
  bool ok = client.connect(address, HOST_PORT);
  client.stop();
  return ok;
}

void findHost() {
  if (WiFi.status() != WL_CONNECTED) return;

  IPAddress local = WiFi.localIP();
  IPAddress mask = WiFi.subnetMask();
  IPAddress network(
    local[0] & mask[0],
    local[1] & mask[1],
    local[2] & mask[2],
    local[3] & mask[3]
  );

  // Typical home Wi-Fi is a /24. Respect the first three subnet octets.
  for (uint16_t last = 1; last < 255; ++last) {
    IPAddress candidate(network[0], network[1], network[2], (uint8_t)last);
    if (candidate == local) continue;
    if (probeHost(candidate)) {
      hostAddress = candidate;
      hostFound = true;
      Serial.printf("ESPULT_HOST=http://%u.%u.%u.%u:%u/\n",
                    hostAddress[0], hostAddress[1], hostAddress[2],
                    hostAddress[3], HOST_PORT);
      return;
    }
    delay(2);
  }

  hostFound = false;
  Serial.println("ESPULT_HOST_NOT_FOUND");
}

void sendBeacon() {
  if (!hostFound || WiFi.status() != WL_CONNECTED) return;

  char message[80];
  snprintf(message, sizeof(message), "ESPULT|http://%u.%u.%u.%u:%u/",
           hostAddress[0], hostAddress[1], hostAddress[2],
           hostAddress[3], HOST_PORT);

  IPAddress broadcast(
    (WiFi.localIP()[0] & WiFi.subnetMask()[0]) | (uint8_t)~WiFi.subnetMask()[0],
    (WiFi.localIP()[1] & WiFi.subnetMask()[1]) | (uint8_t)~WiFi.subnetMask()[1],
    (WiFi.localIP()[2] & WiFi.subnetMask()[2]) | (uint8_t)~WiFi.subnetMask()[2],
    (WiFi.localIP()[3] & WiFi.subnetMask()[3]) | (uint8_t)~WiFi.subnetMask()[3]
  );

  udp.beginPacket(broadcast, DISCOVERY_PORT);
  udp.write((const uint8_t*)message, strlen(message));
  udp.endPacket();
}

void connectWiFi() {
  WiFi.mode(WIFI_STA);
  WiFi.setSleep(false);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  Serial.printf("Connecting to Wi-Fi: %s\n", WIFI_SSID);

  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print(".");
  }

  Serial.printf("\nESP32 IP: %s\n", WiFi.localIP().toString().c_str());
  udp.begin(DISCOVERY_PORT);
  hostFound = false;
  lastScan = 0;
}

void setup() {
  Serial.begin(115200);
  delay(300);
  Serial.println("\nEspult ESP32 Dev Module discovery starting");
  connectWiFi();
}

void loop() {
  if (WiFi.status() != WL_CONNECTED) {
    hostFound = false;
    delay(500);
    if (WiFi.status() != WL_CONNECTED) connectWiFi();
    return;
  }

  uint32_t now = millis();
  if (!hostFound || now - lastScan >= SCAN_INTERVAL_MS) {
    lastScan = now;
    findHost();
  }

  if (hostFound && now - lastBeacon >= BEACON_INTERVAL_MS) {
    lastBeacon = now;
    sendBeacon();
  }

  delay(20);
}
