#include "ble_server.h"

#include <Arduino.h>
#include <NimBLEDevice.h>

#include "audio_i2s.h"
#include "command_parser.h"
#include "config.h"
#include "pet_state.h"
#include "power_manager.h"

static NimBLEServer         *s_server    = nullptr;
static NimBLECharacteristic *s_eventChar = nullptr;

// Última señal de vida de la app: una escritura, o la conexión misma. Lo
// escribe la tarea del BLE y lo lee loop(); 32 bits se leen de una vez.
static volatile unsigned long s_lastHeardMs = 0;

// Las callbacks corren en la tarea del stack BLE, no en loop(). Por eso solo
// tocan datos y marcan needsRedraw: el dibujado (bus I2C) queda en loop(),
// que es lo correcto en el C3, de un solo núcleo.
class StateCharCallbacks : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic *pChar) override {
    s_lastHeardMs = millis();
    applyStateJson(pChar->getValue(), "BLE");
  }
};

#if defined(VIZKA_AUDIO_I2S)
// Voz: muchos paquetes seguidos, sin respuesta. Solo se apuntan; la tarea de
// audio decodifica y reproduce.
class VoiceCharCallbacks : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic *pChar) override {
    s_lastHeardMs = millis();
    NimBLEAttValue v = pChar->getValue();
    audioI2sVoicePacket(v.data(), v.length());
  }
};
#endif

class ServerCallbacks : public NimBLEServerCallbacks {
  void onConnect(NimBLEServer *pServer) override {
    s_lastHeardMs      = millis();
    g_pet.bleConnected = true;
    g_pet.needsRedraw  = true;
    powerNoteActivity();
    Serial.println(F("[BLE] Central conectada"));
  }

  // NOTA: aquí se renegociaban los parámetros de conexión para ahorrar energía
  // (intervalo largo + latencia de esclavo). Se retiró porque hacerlo dentro de
  // onConnect, mientras el móvil aún está descubriendo servicios, tumbaba el
  // enlace: se manifestaba como "no conecta".
  //
  // Si se quiere recuperar, hay que aplicarlo DESPUÉS de que la conexión se
  // asiente (unos segundos, desde loop()), y con valores más suaves. El ahorro
  // era pequeño comparado con apagar la pantalla, así que no compensa el riesgo
  // hasta que se pueda probar con calma.
  void onDisconnect(NimBLEServer *pServer) override {
    g_pet.bleConnected = false;
    // Sin movil sigue siendo ella: cara tranquila, con su recuerdo (etapa,
    // XP, ichu) y comiendo de lo guardado. El pie de la pantalla dice "sin
    // movil". Los ojos en X de "disconnected" invitaban poco a cuidarla.
    g_pet.state        = "idle";
    g_pet.needsRedraw  = true;
    powerNoteActivity();
    Serial.println(F("[BLE] Central desconectada - re-anunciando"));
    NimBLEDevice::startAdvertising();   // volver a ser visible
  }
};

void bleInit() {
  NimBLEDevice::init(BLE_DEVICE_NAME);

  // Bajar la potencia de TX: a medio metro del movil no hace falta el maximo,
  // y la transmision es el pico de consumo del enlace.
  NimBLEDevice::setPower(BLE_TX_POWER);
  NimBLEServer *pServer = NimBLEDevice::createServer();
  pServer->setCallbacks(new ServerCallbacks());
  s_server = pServer;

  NimBLEService *pService = pServer->createService(SVC_UUID);
  NimBLECharacteristic *pStateChar =
      pService->createCharacteristic(CHR_STATE_UUID, NIMBLE_PROPERTY::WRITE);
  pStateChar->setCallbacks(new StateCharCallbacks());
  // Evento: el dispositivo avisa a la app (hoy, el botón de comer). NimBLE
  // añade solo el descriptor 0x2902 con el que el móvil se suscribe.
  s_eventChar = pService->createCharacteristic(CHR_EVENT_UUID, NIMBLE_PROPERTY::NOTIFY);
#if defined(VIZKA_AUDIO_I2S)
  // Voz de la mascota. Sin respuesta para que quepan varios paquetes por
  // evento de conexión: con respuesta, una frase de 2 s tardaba más que ella.
  // Sin altavoz (OLED) no existe, y la app habla por el móvil.
  NimBLECharacteristic *pVoice = pService->createCharacteristic(
      CHR_VOICE_UUID, NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::WRITE);
  pVoice->setCallbacks(new VoiceCharCallbacks());
#endif
  pService->start();

  // Repartimos a mano el contenido del anuncio. El paquete BLE solo admite 31
  // bytes y un UUID de 128 bits ya ocupa 18: si dejamos que la librería meta
  // ahí también el nombre, puede quedarse fuera y el dispositivo aparece SIN
  // NOMBRE en los escáneres. Nombre en el anuncio, UUID en la scan response.
  NimBLEAdvertisementData advData;
  advData.setFlags(BLE_HS_ADV_F_DISC_GEN | BLE_HS_ADV_F_BREDR_UNSUP);
  advData.setName(BLE_DEVICE_NAME);

  NimBLEAdvertisementData scanData;
  scanData.setCompleteServices(NimBLEUUID(SVC_UUID));

  NimBLEAdvertising *pAdv = NimBLEDevice::getAdvertising();
  pAdv->setAdvertisementData(advData);
  pAdv->setScanResponseData(scanData);
  pAdv->setScanResponse(true);

  if (pAdv->start()) {
    Serial.printf("[BLE] Anunciando como \"%s\"\n", BLE_DEVICE_NAME);
  } else {
    Serial.println(F("[BLE] ERROR: no se pudo iniciar el anuncio"));
  }
  Serial.println(F("[BLE] Escribe JSON en la caracteristica de Estado, p.ej.:"));
  Serial.println(F("      {\"state\":\"happy\",\"level\":3,\"xp\":145}"));
}

void bleTick() {
  if (!s_server || s_server->getConnectedCount() == 0) return;
  const unsigned long now = millis();
  if (now - s_lastHeardMs < BLE_ORPHAN_TIMEOUT_MS) return;

  // Se reinicia antes de cortar: la desconexión tarda unos ms en confirmarse
  // y no hay que pedirla en cada vuelta de loop() mientras tanto.
  s_lastHeardMs = now;
  Serial.printf("[BLE] %lu s sin noticias de la app: enlace huerfano, se corta\n",
                BLE_ORPHAN_TIMEOUT_MS / 1000);
  for (uint16_t handle : s_server->getPeerDevices()) s_server->disconnect(handle);
  // onDisconnect vuelve a anunciarse.
}

bool bleNotifyJson(const char *json) {
  // Sin suscripción la notificación no llega a nadie: mejor decir que no se
  // envió, y que quien llama decida (reintentar, o comer del recuerdo).
  if (!s_eventChar || !s_server || s_server->getConnectedCount() == 0 ||
      s_eventChar->getSubscribedCount() == 0) {
    return false;
  }
  s_eventChar->setValue((uint8_t *)json, strlen(json));
  s_eventChar->notify();
  Serial.printf("[BLE] -> %s\n", json);
  return true;
}

bool bleNotifyEvent(const char *name) {
  char json[48];
  snprintf(json, sizeof(json), "{\"event\":\"%s\"}", name);
  return bleNotifyJson(json);
}
