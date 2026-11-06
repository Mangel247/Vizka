#include "offline_store.h"

#include <Preferences.h>
#include <esp_random.h>

#include "ble_server.h"
#include "pet_state.h"

// La flash aguanta un número limitado de escrituras por sector, y comer con el
// botón mantenido son tres bocados por segundo. Se escribe con mesura:
//   - los bocados pendientes, 2 s después del último (lo que importa no perder);
//   - el recuerdo de lo que manda el móvil, como mucho cada 30 s, salvo que
//     cambie la etapa, que se guarda enseguida.
// Perder los últimos bocados por un corte de luz es inofensivo: ese ichu sigue
// intacto en el móvil.
static const uint16_t PENDING_SAVE_MS = 2000;
static const uint16_t CACHE_SAVE_MS   = 30000;

// Mientras la app no confirme, se reenvía cada tanto.
static const uint16_t SYNC_RETRY_MS = 5000;

// Lo que dura la celebración de una evolución sin móvil. Con móvil la cierra
// la app; sin él, nadie más lo haría.
static const uint16_t LOCAL_LEVEL_UP_MS = 6000;

static Preferences   s_prefs;
static bool          s_ready            = false;
static int           s_savedLevel       = -1;
static unsigned long s_lastCacheWrite   = 0;
static unsigned long s_lastPendingEdit  = 0;
static unsigned long s_lastSync         = 0;
static bool          s_syncedOnce       = false;
static unsigned long s_celebrateUntilMs = 0;

// Todo junto: el recuerdo y los pendientes deben ir SIEMPRE a la par. Si se
// guardaran los bocados sin el ichu ya restado, tras un reinicio se podría
// volver a comer el mismo manojo y la app lo contaría dos veces.
static void saveAll(unsigned long now) {
  if (!s_ready) return;
  s_prefs.putUChar("lvl", (uint8_t)g_pet.level);
  s_prefs.putLong("xp", g_pet.xp);
  s_prefs.putShort("food", (int16_t)g_pet.food);
  s_prefs.putBool("hungry", g_pet.hungry);
  s_prefs.putUChar("health", (uint8_t)g_pet.health);
  s_prefs.putUShort("bites", g_pet.offlineBites);
  s_prefs.putULong("seq", g_pet.offlineSeq);
  s_savedLevel      = g_pet.level;
  s_lastCacheWrite  = now;
  g_pet.cacheDirty   = false;
  g_pet.pendingDirty = false;
}

void offlineInit() {
  s_ready = s_prefs.begin("vizka", false);
  if (!s_ready) {
    Serial.println(F("[MEM] ERROR: no se pudo abrir la memoria interna"));
    return;
  }
  g_pet.level        = s_prefs.getUChar("lvl", 0);
  g_pet.xp           = s_prefs.getLong("xp", 0);
  g_pet.food         = s_prefs.getShort("food", 0);
  g_pet.hungry       = s_prefs.getBool("hungry", false);
  // Sin reloj no puede empeorar sola: se queda con la última salud que supo.
  g_pet.health       = s_prefs.getUChar("health", 0);
  g_pet.offlineBites = s_prefs.getUShort("bites", 0);
  // Un lote al azar la primera vez: si se borrara la flash y se empezara
  // siempre en 0, la app podría confundir un lote nuevo con uno ya guardado.
  if (!s_prefs.isKey("seq")) s_prefs.putULong("seq", esp_random());
  g_pet.offlineSeq = s_prefs.getULong("seq", 0);
  s_savedLevel = g_pet.level;
  g_pet.needsRedraw = true;
  Serial.printf("[MEM] Recuerdo: nivel=%d xp=%ld ichu=%d pendientes=%u\n",
                g_pet.level, g_pet.xp, g_pet.food, g_pet.offlineBites);
}

OfflineBite offlineBite() {
  if (g_pet.food <= 0) return OfflineBite::NO_FOOD;

  g_pet.food--;
  g_pet.xp += XP_PER_FOOD;
  g_pet.hungry = false;
  g_pet.health = 0;   // un solo bocado la cura, también sin móvil
  g_pet.offlineBites++;
  g_pet.pendingDirty = true;
  s_lastPendingEdit  = millis();
  g_pet.needsRedraw  = true;

  const int lvl = levelForXp(g_pet.xp);
  if (lvl > g_pet.level) {
    g_pet.level = lvl;
    g_pet.state = "level_up";
    s_celebrateUntilMs = millis() + LOCAL_LEVEL_UP_MS;
    return OfflineBite::LEVEL_UP;
  }
  return OfflineBite::ATE;
}

void offlineTick() {
  const unsigned long now = millis();

  // Fin de la celebración de una evolución sin móvil.
  if (s_celebrateUntilMs && (long)(now - s_celebrateUntilMs) >= 0) {
    s_celebrateUntilMs = 0;
    if (!g_pet.bleConnected && g_pet.state.equals("level_up")) {
      g_pet.state = "idle";
      g_pet.needsRedraw = true;
    }
  }

  // ── Guardar ──
  if (g_pet.pendingDirty && now - s_lastPendingEdit >= PENDING_SAVE_MS) {
    saveAll(now);
  } else if (g_pet.cacheDirty &&
             (g_pet.level != s_savedLevel || now - s_lastCacheWrite >= CACHE_SAVE_MS)) {
    saveAll(now);
  }

  // ── Sincronizar ──
  if (!g_pet.bleConnected) {
    s_syncedOnce = false;
    return;
  }
  if (g_pet.offlineBites == 0) return;
  if (s_syncedOnce && now - s_lastSync < SYNC_RETRY_MS) return;
  char json[64];
  snprintf(json, sizeof(json), "{\"event\":\"sync\",\"seq\":%lu,\"bites\":%u}",
           (unsigned long)g_pet.offlineSeq, (unsigned)g_pet.offlineBites);
  // Falla mientras la app aún no se ha suscrito: se reintenta en la siguiente
  // vuelta sin esperar, porque aún no ha salido nada.
  if (bleNotifyJson(json)) {
    s_lastSync   = now;
    s_syncedOnce = true;
  }
}

void offlinePrintStatus() {
  Serial.printf("[MEM] recuerdo: nivel=%d xp=%ld ichu=%d | sin guardar en la app: %u bocados (lote %lu)\n",
                g_pet.level, g_pet.xp, g_pet.food, (unsigned)g_pet.offlineBites,
                (unsigned long)g_pet.offlineSeq);
}
