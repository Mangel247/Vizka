// ── Vizka · Estado de la mascota ──────────────────────────────────────────
// Estado compartido entre la tarea BLE, la consola Serial y el bucle principal.
#pragma once

#include <Arduino.h>

struct PetState {
  String state     = "idle";
  int    level     = 0;
  long   xp        = 0;
  String lastEvent = "";
  int    food      = 0;       // manojos de ichu guardados (los cuenta la app)
  bool   hungry    = false;   // modificador: se muestra con un indicador
  int    health    = 0;       // 0 bien, 1 débil, 2 muy débil (días sin comer)

  // Murió de abandono: despedida con el cuerpo que tenía (`farewellLevel`),
  // antes de mostrar el huevo nuevo. La pide la tarea BLE; loop() la arranca.
  volatile bool farewellPending = false;
  int           farewellLevel   = 0;
  unsigned long farewellStartMs = 0;   // 0 = sin despedida en curso

  // La app confirmó que ha comido. Lo escribe la tarea BLE y lo consume
  // loop() (feed_button), que es quien arranca la reacción: volatile.
  volatile bool fedPending = false;
  // La app pidió parar de dar de comer seguido (se acabó el ichu o acaba de
  // evolucionar): el botón mantenido deja de repetir hasta que se suelte.
  volatile bool feedHaltPending = false;
  // La app pidió una caricia (su botón «Acariciar», plan B del sensor). Lo
  // escribe la tarea BLE y lo consume loop() (touch_input).
  volatile bool petPending = false;

  // Escritos desde la tarea del stack BLE, leídos desde loop(): volatile.
  volatile bool bleConnected = false;
  volatile bool needsRedraw  = true;

  // Caricia del sensor táctil. Es una reacción LOCAL que se superpone al
  // estado sin cambiarlo: acariciarla no le dice nada a la app ni altera el
  // progreso. Solo los escribe loop() (touch_input), así que no son volatile.
  unsigned long petStartMs = 0;
  unsigned long petUntilMs = 0;   // 0 = no se la está acariciando

  // Comiendo ichu. Otra reacción local: la arranca cada bocado confirmado por
  // la app (feed_button) y dura mientras sigan llegando. Solo loop().
  unsigned long eatStartMs   = 0;
  unsigned long eatChewEndMs = 0;   // 0 = no está comiendo

  // ── Recuerdo sin móvil (offline_store) ──
  // Bocados dados sin móvil que la app aún no ha guardado, y el lote al que
  // pertenecen. Los escribe loop() (al comer) y la tarea BLE (al confirmar la
  // app): volatile.
  volatile uint16_t offlineBites = 0;
  volatile uint32_t offlineSeq   = 0;
  // Hay algo que guardar en flash: el recuerdo (etapa, XP, ichu) o los bocados.
  volatile bool cacheDirty   = false;
  volatile bool pendingDirty = false;
};

extern PetState g_pet;

/** Valor de petElapsedMs() cuando no hay caricia en curso. */
static const unsigned long PET_NONE = 0xFFFFFFFFUL;

/** Milisegundos desde que empezó la caricia en curso, o PET_NONE. */
inline unsigned long petElapsedMs(unsigned long now) {
  // La resta con signo aguanta el desbordamiento de millis() a los 49 días.
  if (g_pet.petUntilMs == 0 || (long)(now - g_pet.petUntilMs) >= 0) return PET_NONE;
  return now - g_pet.petStartMs;
}

// Tramos de XP de cada nivel, para la barra o el anillo de progreso. DEBEN
// coincidir con XpEngine de la app (docs/mecanica-comida.md §2). El último
// tramo no tiene techo real: el máximo solo sirve para dibujar.
static const long LEVEL_XP_MIN[] = {0, 100, 400, 1500, 6000};
static const long LEVEL_XP_MAX[] = {99, 399, 1499, 5999, 10000};

// XP de cada manojo de ichu. DEBE coincidir con FoodRules.XP_PER_FOOD de la
// app: sin móvil, la mascota come y crece con la cuenta de aquí.
static const long XP_PER_FOOD = 10;

/** Nivel (0..4) de una cantidad de XP, con los tramos de arriba. */
inline int levelForXp(long xp) {
  int lvl = 0;
  for (int i = 1; i < 5; i++) {
    if (xp >= LEVEL_XP_MIN[i]) lvl = i;
  }
  return lvl;
}

// Estados válidos del protocolo (ver docs/protocolo-ble.md).
bool isValidState(const String &s);
void printValidStates();
