#include <WiFi.h>
#include <HTTPClient.h>

// WiFi credentials
const char* ssid = "YOUR_WIFI_NAME";
const char* password = "YOUR_WIFI_PASSWORD";

// Laptop backend URL
const char* serverURL = "http://192.168.120.225:8000/api/esp32/reading";

void setup() {
  Serial.begin(115200);
  delay(1000);

  Serial.println("NILM ESP32 Starting...");

  WiFi.begin(ssid, password);

  Serial.print("Connecting to WiFi");

  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print(".");
  }

  Serial.println("\nWiFi Connected!");

  Serial.print("ESP32 IP: ");
  Serial.println(WiFi.localIP());
}

void loop() {

  if (WiFi.status() == WL_CONNECTED) {

    // Generate simulated power reading
    float power = random(80, 251);

    HTTPClient http;

    http.begin(serverURL);
    http.addHeader("Content-Type", "application/json");

    // Create JSON request
    String jsonData = "{\"power\":" + String(power, 2) + "}";

    // Send reading to FastAPI
    int httpResponseCode = http.POST(jsonData);

    Serial.print("Power sent: ");
    Serial.print(power);
    Serial.println(" W");

    Serial.print("Server response code: ");
    Serial.println(httpResponseCode);

    if (httpResponseCode > 0) {
      Serial.println(http.getString());
    } else {
      Serial.println("Failed to connect to backend!");
    }

    http.end();

  } else {

    Serial.println("WiFi disconnected. Reconnecting...");
    WiFi.reconnect();

  }

  delay(2000);
}
