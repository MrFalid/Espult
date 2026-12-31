/*
  Espult discovery firmware - classic ESP32 Dev Module.
  Arduino IDE board: ESP32 Dev Module
  Serial monitor: 115200 baud
*/
#include <WiFi.h>
#include <WiFiUdp.h>

static const char* WIFI_SSID = "Ufanet-27";
static const char* WIFI_PASSWORD = "ENTER_WIFI_PASSWORD_HERE";
static const uint16_t HOST_PORT = 8765;
static const uint16_t DISCOVERY_PORT = 8766;
static const uint32_t BEACON_INTERVAL_MS = 2500;

WiFiUDP udp;
IPAddress hostAddress;
bool hostFound = false;
uint32_t lastBeacon = 0;
uint32_t lastScan = 0;

bool probeHost(const IPAddress& address) {
  WiFiClient client;
  client.setTimeout(180);
  bool ok = client.connect(address, HOST_PORT);
  client.stop();
  return ok;
}

void findHost() {
  if (WiFi.status() != WL_CONNECTED) return;
  IPAddress local = WiFi.localIP();
  IPAddress mask = WiFi.subnetMask();
  IPAddress network(local[0] & mask[0], local[1] & mask[1],
                    local[2] & mask[2], local[3] & mask[3]);

  // Scan common /24 home-LAN addresses for the Espult Windows host.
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
  Serial.println("Espult host not found. Check that Windows host is running.");
}

void sendBeacon() {
  if (!hostFound || WiFi.status() != WL_CONNECTED) return;
  char message[80];
  snprintf(message, sizeof(message), "ESPULT|http://%u.%u.%u.%u:%u/",
           hostAddress[0], hostAddress[1], hostAddress[2],
           hostAddress[3], HOST_PORT);

  IPAddress local = WiFi.localIP();
  IPAddress mask = WiFi.subnetMask();
  IPAddress broadcast((local[0] & mask[0]) | (uint8_t)~mask[0],
                      (local[1] & mask[1]) | (uint8_t)~mask[1],
                      (local[2] & mask[2]) | (uint8_t)~mask[2],
                      (local[3] & mask[3]) | (uint8_t)~mask[3]);
  udp.beginPacket(broadcast, DISCOVERY_PORT);
  udp.write((const uint8_t*)message, strlen(message));
  udp.endPacket();
}

void connectWiFi() {
  WiFi.mode(WIFI_STA);
  WiFi.setSleep(false);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  Serial.printf("Connecting to Wi-Fi %s", WIFI_SSID);
  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print(".");
  }
  Serial.printf("\nWi-Fi connected. ESP32 IP: %s\n",
                WiFi.localIP().toString().c_str());
  udp.begin(DISCOVERY_PORT);
  hostFound = false;
  lastScan = 0;
}

void setup() {
  Serial.begin(115200);
  delay(300);
  Serial.println("\nEspult ESP32 Dev Module starting");
  connectWiFi();
}

void loop() {
  if (WiFi.status() != WL_CONNECTED) {
    hostFound = false;
    Serial.println("Wi-Fi lost; reconnecting...");
    connectWiFi();
    return;
  }

  uint32_t now = millis();
  if (!hostFound || now - lastScan > 15000) {
    lastScan = now;
    findHost();
  }
  if (hostFound && now - lastBeacon >= BEACON_INTERVAL_MS) {
    lastBeacon = now;
    sendBeacon();
  }
  delay(20);
}
