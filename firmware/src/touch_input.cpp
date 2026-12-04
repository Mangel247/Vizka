#include "touch_input.h"

#include "ble_server.h"
#include "buzzer.h"
#include "config.h"
#include "pet_state.h"
#include "power_manager.h"

// El TTP223 filtra por su cuenta, pero una protoboard mete contactos
// intermitentes (ya pasó dos veces en este proyecto). Un cambio tiene que
// mantenerse 25 ms para contar.
static const uint16_t DEBOUNCE_MS  = 25;

// Al soltar, la caricia sigue un poco: cortarla en seco en el mismo instante
// en que levantas el dedo se siente brusco, como si a la mascota le diera igual.
static const uint16_t PET_TAIL_MS  = 1200;

// Varios toques seguidos no disparan la melodía cada vez: con toquecitos
// rápidos sonaría a alarma en vez de a ronroneo.
static const uint16_t MELODY_GAP_MS = 700;

static bool          s_stable      = false;   // estado ya filtrado
static bool          s_raw         = false;
static unsigned long s_rawSinceMs  = 0;
static unsigned long s_lastMelody  = 0;
static bool          s_melodyOnce  = false;   // aún no ha sonado ninguna

void touchInit() {
  // Pull-down: si el sensor se desconecta, el pin al aire podría leerse como
  // toques fantasma. Con él, desconectado significa "sin tocar".
  pinMode(PIN_TOUCH, INPUT_PULLDOWN);
  s_raw = s_stable = digitalRead(PIN_TOUCH) == HIGH;
  s_rawSinceMs = millis();
  Serial.printf("[TCH] Sensor tactil en GPIO %d\n", PIN_TOUCH);
}

bool touchIsPressed() { return s_stable; }

static void onPress(unsigned long now) {
  // Empieza una caricia nueva solo si no había una en curso: si la cola de la
  // anterior aún dura, se continúa y los corazones no pegan un salto.
  //
  // A la app se le avisa una vez por caricia, no por toque: es lo que cuenta
  // en Estadísticas. Sin móvil no se guarda: no da XP ni comida, y una
  // caricia de hace horas no le dice nada a nadie.
  if (petElapsedMs(now) == PET_NONE) {
    g_pet.petStartMs = now;
    bleNotifyEvent("pet");
  }

  if (!s_melodyOnce || now - s_lastMelody >= MELODY_GAP_MS) {
    buzzerPlay(Melody::TOUCH);
    s_lastMelody = now;
    s_melodyOnce = true;
  }
  powerNoteActivity();   // tocarla despierta la pantalla
  Serial.println(F("[TCH] Caricia"));
}

// Lo que dura una caricia pedida desde la app: no hay dedo que la prorrogue.
static const unsigned long REMOTE_PET_MS = 2500;

void touchTick() {
  const unsigned long now = millis();

  // Caricia desde la app: igual que un toque, pero sin avisarle de vuelta
  // (ya la ha contado ella) y con una duración fija.
  if (g_pet.petPending) {
    g_pet.petPending = false;
    if (petElapsedMs(now) == PET_NONE) g_pet.petStartMs = now;
    if (g_pet.petUntilMs == 0 || (long)(now + REMOTE_PET_MS - g_pet.petUntilMs) > 0) {
      g_pet.petUntilMs = now + REMOTE_PET_MS;
    }
    if (!s_melodyOnce || now - s_lastMelody >= MELODY_GAP_MS) {
      buzzerPlay(Melody::TOUCH);
      s_lastMelody = now;
      s_melodyOnce = true;
    }
    powerNoteActivity();
    Serial.println(F("[TCH] Caricia desde la app"));
  }
  const bool raw = digitalRead(PIN_TOUCH) == HIGH;

  if (raw != s_raw) {
    s_raw = raw;
    s_rawSinceMs = now;
  }
  if (s_raw != s_stable && now - s_rawSinceMs >= DEBOUNCE_MS) {
    s_stable = s_raw;
    if (s_stable) onPress(now);
  }

  // Mientras el dedo siga ahí, la caricia se va prorrogando.
  if (s_stable) {
    g_pet.petUntilMs = now + PET_TAIL_MS;
    powerNoteActivity();   // una caricia larga no debe atenuar la pantalla
  }
}
