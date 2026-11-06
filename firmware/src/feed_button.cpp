#include "feed_button.h"

#include "animation.h"
#include "ble_server.h"
#include "buzzer.h"
#include "config.h"
#include "offline_store.h"
#include "pet_state.h"
#include "power_manager.h"

// Un pulsador mecánico rebota varios milisegundos al cerrar: sin filtrar, una
// pulsación mandaría dos o tres avisos seguidos.
static const uint16_t DEBOUNCE_MS = 30;

// Mantener pulsado: tras HOLD_MS empieza a dar un manojo cada REPEAT_MS.
// Dos segundos separan bien «pulsé y no solté enseguida» de «quiero darle
// muchos»; unos tres bocados por segundo se ven y se oyen como comer deprisa
// sin que la melodía de cada uno se pise con la siguiente.
static const uint16_t HOLD_MS   = 2000;
static const uint16_t REPEAT_MS = 300;


/**
 * Una entrada del botón, filtrada por su cuenta.
 *
 * Las dos entradas (BOOT y pulsador externo) dan de comer, pero NO se funden en
 * una sola señal: si una se queda atascada a GND (un cable suelto en la
 * protoboard, ya pasó), la otra tiene que seguir funcionando. Por eso solo
 * cuenta una pulsación que EMPIEZA con la placa en marcha (`armed`): una
 * entrada atascada desde el arranque nunca da de comer ni repite.
 */
struct FeedInput {
  int           pin;
  bool          raw;
  bool          stable;        // true = pulsado, ya filtrado
  unsigned long rawSinceMs;
  bool          armed;         // pulsación vista empezar: puede repetir
  unsigned long nextRepeatMs;
};

static FeedInput s_inputs[] = {
    {PIN_FEED, false, false, 0, false, 0},
    {PIN_FEED_EXT, false, false, 0, false, 0},
};

// La app pidió parar (sin ichu o evolucionando). Dura hasta que se suelten
// todos los botones: para seguir hay que volver a pulsar a propósito.
static bool s_halted = false;

static bool readPin(int pin) { return digitalRead(pin) == LOW; }

void feedInit() {
  const unsigned long now = millis();
  for (FeedInput &in : s_inputs) {
    if (in.pin < 0) continue;
    // Pull-up: los botones cierran a GND. El BOOT de la placa ya trae su
    // propia resistencia; el interno no estorba y cubre un pulsador suelto.
    pinMode(in.pin, INPUT_PULLUP);
    in.raw = in.stable = readPin(in.pin);
    in.rawSinceMs = now;
    if (in.stable) {
      Serial.printf("[FED] AVISO: GPIO %d se lee pulsado al arrancar. Si nadie lo "
                    "pulsa, algo lo une a GND: revisa el cableado.\n", in.pin);
    }
  }
  Serial.printf("[FED] Boton de comer: BOOT en GPIO %d, externo en GPIO %d\n",
                PIN_FEED, PIN_FEED_EXT);
}

bool feedIsPressed() {
  for (const FeedInput &in : s_inputs) {
    if (in.pin >= 0 && in.stable) return true;
  }
  return false;
}

void feedPress() {
  powerNoteActivity();   // pulsar despierta la pantalla

  // Con móvil, manda él: sabe cuánto ichu hay de verdad.
  if (g_pet.bleConnected) {
    if (bleNotifyEvent("feed")) return;
    // Conectado pero sin suscripción: una app antigua, o aún conectando.
    // Comer del recuerdo aquí dejaría bocados que esa app nunca guardaría.
    Serial.println(F("[FED] La app aun no escucha el boton: prueba en un momento"));
    buzzerPlay(Melody::WORRIED);
    s_halted = true;
    return;
  }

  // Sin móvil, come del ichu recordado; la app lo sabrá al reconectar.
  switch (offlineBite()) {
    case OfflineBite::ATE:
      animationStartBite(millis());
      buzzerPlay(Melody::FEED);
      Serial.printf("[FED] Sin movil: comio del recuerdo (quedan %d)\n", g_pet.food);
      break;
    case OfflineBite::LEVEL_UP:
      // La evolución, entera y sin bocados encima: deja de repetir.
      buzzerPlay(Melody::LEVEL_UP);
      s_halted = true;
      Serial.printf("[FED] Sin movil: ha evolucionado a nivel %d\n", g_pet.level);
      break;
    case OfflineBite::NO_FOOD:
      // Aviso suave: no es un error, solo no queda ichu guardado.
      buzzerPlay(Melody::WORRIED);
      s_halted = true;   // mantenido, no repetir el aviso cada 300 ms
      Serial.println(F("[FED] Sin movil y sin ichu recordado"));
      break;
  }
}

void feedTick() {
  const unsigned long now = millis();

  // La app confirmó el bocado: a masticar (ver animation.h).
  if (g_pet.fedPending) {
    g_pet.fedPending = false;
    animationStartBite(now);
    powerNoteActivity();
  }
  if (g_pet.feedHaltPending) {
    g_pet.feedHaltPending = false;
    s_halted = true;
  }

  bool anyArmed = false;
  for (FeedInput &in : s_inputs) {
    if (in.pin < 0) continue;
    const bool raw = readPin(in.pin);
    if (raw != in.raw) {
      in.raw = raw;
      in.rawSinceMs = now;
    }
    if (in.raw != in.stable && now - in.rawSinceMs >= DEBOUNCE_MS) {
      in.stable = in.raw;
      in.armed  = in.stable;
      if (in.stable) {
        // Pulsación nueva: un bocado ahora, y la repetición si no se suelta.
        s_halted = false;
        in.nextRepeatMs = now + HOLD_MS;
        feedPress();
      }
    }
    if (in.armed) anyArmed = true;

    // Mantenido: un bocado cada REPEAT_MS, hasta soltar o hasta que la app
    // diga basta.
    if (in.armed && !s_halted && (long)(now - in.nextRepeatMs) >= 0) {
      in.nextRepeatMs = now + REPEAT_MS;
      feedPress();
    }
  }
  if (!anyArmed) s_halted = false;
}
