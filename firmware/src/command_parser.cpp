#include "command_parser.h"

#include <Arduino.h>
#include <ArduinoJson.h>

#include "buzzer.h"
#include "pet_state.h"
#include "power_manager.h"

bool applyStateJson(const std::string &json, const char *src) {
  Serial.printf("[%s] RX raw: %s\n", src, json.c_str());

  // El sonido depende de la TRANSICIÓN, no del estado final: hay que guardar
  // el estado anterior antes de sobreescribirlo.
  const String prevState = g_pet.state;
  const int    prevLevel = g_pet.level;

  JsonDocument doc;
  DeserializationError err = deserializeJson(doc, json);
  if (err) {
    Serial.printf("[%s] JSON invalido: %s\n", src, err.c_str());
    return false;
  }

  // La app confirma que guardó los bocados dados sin móvil (offline_store.h).
  // Solo cuenta si es ESTE lote y cubre todos los bocados: si no, se sigue
  // reenviando. Confirmado, se abre un lote nuevo y se borran los pendientes.
  if (doc["ack_seq"].is<uint32_t>()) {
    const uint32_t seq   = doc["ack_seq"].as<uint32_t>();
    const uint16_t bites = doc["ack_bites"] | 0;
    if (seq == g_pet.offlineSeq && bites >= g_pet.offlineBites && g_pet.offlineBites > 0) {
      Serial.printf("[MEM] La app guardo %u bocados dados sin movil\n", (unsigned)bites);
      g_pet.offlineBites = 0;
      g_pet.offlineSeq   = seq + 1;
      g_pet.pendingDirty = true;
    }
  }

  // Murió de abandono: la despedida lleva el cuerpo que tenía, y el mensaje
  // trae ya el huevo nuevo. Los bocados sin móvil que quedaran eran de ella:
  // se descartan, y los valores de la app se aplican sin esperar.
  const bool died = doc["event"].is<const char *>() &&
                    strcmp(doc["event"].as<const char *>(), "died") == 0;
  if (died) {
    g_pet.farewellLevel   = prevLevel;
    g_pet.farewellPending = true;
    if (g_pet.offlineBites > 0) {
      g_pet.offlineBites = 0;
      g_pet.offlineSeq   = g_pet.offlineSeq + 1;
      g_pet.pendingDirty = true;
    }
  }

  // `state` es obligatorio; el resto son opcionales y mantienen el valor previo.
  if (doc["state"].is<const char *>()) g_pet.state = doc["state"].as<const char *>();
  if (doc["health"].is<int>())         g_pet.health = doc["health"].as<int>();

  // Con bocados sin confirmar, los valores de la app van por detrás de los de
  // aquí (no sabe aún lo que comió): aplicarlos haría retroceder la XP o la
  // etapa en pantalla hasta que llegara la confirmación. Se esperan.
  if (g_pet.offlineBites == 0) {
    if (doc["level"].is<int>())   g_pet.level  = doc["level"].as<int>();
    if (doc["xp"].is<long>())     g_pet.xp     = doc["xp"].as<long>();
    if (doc["food"].is<int>())    g_pet.food   = doc["food"].as<int>();
    if (doc["hungry"].is<bool>()) g_pet.hungry = doc["hungry"].as<bool>();
    g_pet.cacheDirty = true;   // el recuerdo, al día (offline_store lo guarda)
  }
  g_pet.lastEvent = doc["event"].is<const char *>() ? doc["event"].as<const char *>() : "";

  // Ha comido: la reacción (corazones, balanceo) la arranca loop(), que es
  // el único que toca la caricia. Aquí solo se deja el encargo.
  if (g_pet.lastEvent.equals("fed")) g_pet.fedPending = true;
  // Caricia pedida desde la app: la misma reacción que tocar el sensor.
  if (g_pet.lastEvent.equals("pet")) g_pet.petPending = true;
  // Sin ichu, o evolucionando: si el botón está mantenido, que deje de
  // repetir. La evolución merece su fanfarria entera, sin bocados encima.
  if (g_pet.lastEvent.equals("no_food") || g_pet.lastEvent.equals("level_up")) {
    g_pet.feedHaltPending = true;
  }

  // No rechazamos estados desconocidos (para no romper si la app añade alguno),
  // pero avisamos: casi siempre es una errata.
  if (!isValidState(g_pet.state)) {
    Serial.printf("[%s] AVISO: estado desconocido \"%s\"\n", src, g_pet.state.c_str());
    printValidStates();
  }

  Serial.printf("[%s] state=%s level=%d xp=%ld food=%d hungry=%d event=%s\n", src,
                g_pet.state.c_str(), g_pet.level, g_pet.xp, g_pet.food, g_pet.hungry,
                g_pet.lastEvent.length() ? g_pet.lastEvent.c_str() : "(none)");

  g_pet.needsRedraw = true;
  powerNoteActivity();   // recibir un estado despierta la pantalla
  buzzerAnnounce(prevState, g_pet.state, g_pet.lastEvent);
  return true;
}
