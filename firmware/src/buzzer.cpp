#include "buzzer.h"

#include <Preferences.h>

#include "audio_i2s.h"
#include "config.h"

// Volumen y techo elegidos en la consola: se guardan para que sobrevivan a un
// reinicio. Espacio propio para no mezclarlos con el recuerdo de la mascota.
static Preferences s_audioPrefs;
static bool        s_audioPrefsOk = false;

// ── Notas ───────────────────────────────────────────────────────────────────
// Solo de C5 hacia arriba. Un buzzer piezo pequeño apenas mueve aire por
// debajo de ~500 Hz: las notas graves se escriben igual pero no se oyen, así
// que las melodías tristes bajan de tono sin bajar de octava.
#define REST 0
#define C5   523
#define E5   659
#define F5   698
#define G5   784
#define A5   880
#define C6  1047
#define E6  1319
#define G6  1568
#define A6  1760
#define C7  2093

struct Note {
  uint16_t freq;   // Hz; 0 = silencio
  uint16_t ms;
};

// Duraciones mínimas de 45 ms: por debajo el piezo no llega a arrancar y en
// vez de una nota se oye un chasquido.
static const Note MEL_BOOT[]     = {{G5, 60}, {C6, 60}, {E6, 90}};
static const Note MEL_LEVEL_UP[] = {{C6, 90}, {E6, 90},  {G6, 90}, {C7, 200},
                                    {REST, 50}, {G6, 80}, {C7, 300}};
static const Note MEL_GOAL[]     = {{C6, 80}, {G6, 80}, {C7, 180}};
static const Note MEL_STREAK[]   = {{E6, 70}, {REST, 40}, {E6, 70},
                                    {REST, 40}, {G6, 90}, {C7, 200}};
static const Note MEL_HAPPY[]    = {{E6, 70}, {G6, 120}};
static const Note MEL_WAKE[]     = {{C6, 70}, {E6, 70}, {G6, 110}};
// Aviso, NO castigo: dos notas que bajan, suaves y cortas. El proyecto no
// penaliza al usuario que se distrae (regla 2), y el sonido tampoco debe
// sonar a error.
static const Note MEL_WORRIED[]  = {{A5, 120}, {F5, 170}};
static const Note MEL_SLEEPY[]   = {{G5, 130}, {E5, 150}, {C5, 240}};
static const Note MEL_TOUCH[]    = {{E6, 50}, {A6, 70}};
// Un bocado de ichu: «ñam», dos notas que bajan. Corto a propósito: con el
// botón mantenido suena uno cada 300 ms y cada bocado tiene que acabar antes
// del siguiente. Baja, al revés que la caricia (dos notas que suben).
static const Note MEL_FEED[]     = {{G6, 50}, {E6, 80}};
// Despedida: cuatro notas lentas que bajan y se apagan. Tiene que sonar a
// adiós, no a error: nada de notas cortas ni de disonancias.
static const Note MEL_FAREWELL[] = {{E6, 240}, {C6, 240}, {A5, 300}, {REST, 90}, {F5, 520}};

struct MelodyDef {
  const char *name;
  const Note *notes;
  uint8_t     count;
};

#define MELODY_DEF(id, arr) {id, arr, (uint8_t)(sizeof(arr) / sizeof(arr[0]))}

// El orden DEBE coincidir con enum class Melody.
static const MelodyDef MELODIES[] = {
    MELODY_DEF("boot",     MEL_BOOT),
    MELODY_DEF("level_up", MEL_LEVEL_UP),
    MELODY_DEF("goal",     MEL_GOAL),
    MELODY_DEF("streak",   MEL_STREAK),
    MELODY_DEF("happy",    MEL_HAPPY),
    MELODY_DEF("wake",     MEL_WAKE),
    MELODY_DEF("worried",  MEL_WORRIED),
    MELODY_DEF("sleepy",   MEL_SLEEPY),
    MELODY_DEF("touch",    MEL_TOUCH),
    MELODY_DEF("feed",     MEL_FEED),
    MELODY_DEF("farewell", MEL_FAREWELL),
};
static const size_t MELODIES_N = sizeof(MELODIES) / sizeof(MELODIES[0]);

static_assert(MELODIES_N == (size_t)Melody::COUNT,
              "MELODIES[] y enum class Melody se han desincronizado");

// ── Estado del reproductor ──────────────────────────────────────────────────
static const MelodyDef *s_current   = nullptr;
static uint8_t          s_noteIdx   = 0;
static unsigned long    s_phaseMs   = 0;      // inicio de la fase en curso
static bool             s_inGap     = false;  // true = silencio entre notas
static bool             s_muted     = false;
static bool             s_ready     = false;

// Volumen 0-9. En el piezo no se ha tocado nunca (siempre al máximo), y así se
// queda por defecto para no cambiar cómo suena el montaje con buzzer.
#if defined(VIZKA_AUDIO_I2S)
static uint8_t          s_volume    = AUDIO_VOLUME_DEFAULT;
#else
static uint8_t          s_volume    = 9;
#endif

// Melodía solicitada pero aún no arrancada. buzzerPlay() se llama también
// desde la tarea del stack BLE (a través del parser), y el LEDC lo toca solo
// loop(): igual que con needsRedraw, la callback deja el encargo y el bucle
// principal lo ejecuta. Así ningún registro se escribe desde dos tareas.
// 0xFF = nada pendiente.
static volatile uint8_t s_pending = 0xFF;

// ── Salida de sonido ────────────────────────────────────────────────────────
// Lo ÚNICO de este módulo que sabe qué hardware suena. Las melodías, el
// secuenciador y la política de cuándo sonar son iguales para las dos salidas.
#if defined(VIZKA_AUDIO_I2S)

// Amplificador MAX98357A: la síntesis la hace la tarea de audio_i2s.cpp;
// aquí solo se le dice qué nota toca.
static void toneOn(uint16_t freq) {
  if (!s_ready) return;
  audioI2sTone(freq);
}

void buzzerInit() {
  s_audioPrefsOk = s_audioPrefs.begin("audio", false);
  if (s_audioPrefsOk) {
    s_volume = s_audioPrefs.getUChar("vol", s_volume);
    audioI2sSetPeak(s_audioPrefs.getUShort("peak", AUDIO_PEAK_AMPLITUDE));
  }
  audioI2sSetVolume(s_volume);
  s_ready = audioI2sInit();
}

#else

// Buzzer piezo por PWM.
// Arduino-ESP32 2.0.17: API LEDC antigua (ledcSetup/ledcAttachPin). En la 3.x
// esto es ledcAttach(pin, freq, bits); si algún día se sube el core, este es
// el único sitio que hay que tocar.
static void toneOn(uint16_t freq) {
  if (!s_ready) return;
  if (freq == REST || s_volume == 0) {
    ledcWrite(BUZZER_LEDC_CHANNEL, 0);
    return;
  }
  // ledcWriteTone() reconfigura el timer en CADA nota. Es justo lo que
  // queremos: powerInit() baja la CPU a 80 MHz y con ello cambia el reloj del
  // LEDC, así que recalcular por nota mantiene la melodía afinada pase lo que
  // pase con la frecuencia del chip.
  ledcWriteTone(BUZZER_LEDC_CHANNEL, freq);
  ledcWrite(BUZZER_LEDC_CHANNEL, BUZZER_DUTY * s_volume / 9);
}

void buzzerInit() {
  s_audioPrefsOk = s_audioPrefs.begin("audio", false);
  if (s_audioPrefsOk) s_volume = s_audioPrefs.getUChar("vol", s_volume);
  ledcSetup(BUZZER_LEDC_CHANNEL, 2000, BUZZER_LEDC_BITS);
  ledcAttachPin(PIN_BUZZER, BUZZER_LEDC_CHANNEL);
  ledcWrite(BUZZER_LEDC_CHANNEL, 0);
  s_ready = true;
  Serial.printf("[BUZ] Buzzer en GPIO %d (canal LEDC %d)\n", PIN_BUZZER, BUZZER_LEDC_CHANNEL);
}

#endif

void buzzerSetVolume(uint8_t v) {
  s_volume = v > 9 ? 9 : v;
#if defined(VIZKA_AUDIO_I2S)
  audioI2sSetVolume(s_volume);
#endif
  if (s_audioPrefsOk) s_audioPrefs.putUChar("vol", s_volume);
  Serial.printf("[BUZ] Volumen %d/9 (guardado)\n", s_volume);
}

bool buzzerSetPeak(uint16_t peak) {
#if defined(VIZKA_AUDIO_I2S)
  audioI2sSetPeak(peak);
  if (s_audioPrefsOk) s_audioPrefs.putUShort("peak", audioI2sGetPeak());
  Serial.printf("[BUZ] Techo del volumen 9: %u (guardado; de fabrica %u)\n",
                audioI2sGetPeak(), (unsigned)AUDIO_PEAK_AMPLITUDE);
  return true;
#else
  (void)peak;
  return false;   // el buzzer piezo no tiene techo ajustable
#endif
}

uint16_t buzzerGetPeak() {
#if defined(VIZKA_AUDIO_I2S)
  return audioI2sGetPeak();
#else
  return 0;
#endif
}

uint8_t buzzerGetVolume() { return s_volume; }

void buzzerStop() {
  toneOn(REST);
  s_current = nullptr;
  s_inGap   = false;
  s_pending = 0xFF;
}

bool buzzerIsPlaying() { return s_current != nullptr || s_pending != 0xFF; }

void buzzerPlay(Melody m) {
  if (s_muted || !s_ready) return;
  if ((uint8_t)m >= MELODIES_N) return;
  s_pending = (uint8_t)m;   // lo arranca buzzerTick(), desde loop()
}

/** Arranque real de la melodía. Solo se llama desde buzzerTick(). */
static void startMelody(uint8_t idx) {
  // Traza: sin ella no hay forma de saber por que sono (o no sono) algo, y con
  // el buzzer sin soldar es lo unico que confirma que la politica funciona.
  Serial.printf("[BUZ] > %s\n", MELODIES[idx].name);
  s_current = &MELODIES[idx];
  s_noteIdx = 0;
  s_inGap   = false;
  s_phaseMs = millis();
  toneOn(s_current->notes[0].freq);
}

void buzzerTick() {
  // Una melodía nueva corta la que estuviera sonando: el evento más reciente
  // es el que importa.
  if (s_pending != 0xFF) {
    const uint8_t idx = s_pending;
    s_pending = 0xFF;
    startMelody(idx);
  }

  if (!s_current) return;

  const unsigned long elapsed = millis() - s_phaseMs;

  if (!s_inGap) {
    if (elapsed < s_current->notes[s_noteIdx].ms) return;
    // Fin de la nota: un respiro antes de la siguiente.
    toneOn(REST);
    s_inGap   = true;
    s_phaseMs = millis();
    return;
  }

  if (elapsed < BUZZER_NOTE_GAP_MS) return;

  s_noteIdx++;
  if (s_noteIdx >= s_current->count) {
    buzzerStop();
    return;
  }
  s_inGap   = false;
  s_phaseMs = millis();
  toneOn(s_current->notes[s_noteIdx].freq);
}

void buzzerSetMuted(bool muted) {
  s_muted = muted;
  if (muted) buzzerStop();
  Serial.printf("[BUZ] Sonido %s\n", muted ? "SILENCIADO" : "activo");
}

bool buzzerIsMuted() { return s_muted; }

// ── Política de sonido ──────────────────────────────────────────────────────
static bool melodyForEvent(const String &event, Melody &out) {
  if (event.equals("level_up"))     { out = Melody::LEVEL_UP; return true; }
  if (event.equals("goal_reached")) { out = Melody::GOAL;     return true; }
  if (event.equals("streak"))       { out = Melody::STREAK;   return true; }
  if (event.equals("wake"))         { out = Melody::WAKE;     return true; }
  if (event.equals("fed"))          { out = Melody::FEED;     return true; }
  if (event.equals("died"))         { out = Melody::FAREWELL; return true; }
  // Pulsó el botón sin comida guardada: el mismo aviso suave de siempre, que
  // no suena a error. No es culpa de nadie; solo falta pasear un poco más.
  if (event.equals("no_food"))      { out = Melody::WORRIED;  return true; }
  return false;
}

// Respuestas a un botón: llegan una vez por pulsación y nunca con el latido,
// así que no se filtran. Pulsar dos veces seguidas sin comida debe sonar dos
// veces, o parecería que el botón dejó de funcionar.
static bool isButtonReply(const String &event) {
  return event.equals("fed") || event.equals("no_food");
}

static bool melodyForState(const String &state, Melody &out) {
  if (state.equals("level_up")) { out = Melody::LEVEL_UP; return true; }
  if (state.equals("happy") || state.equals("excited")) { out = Melody::HAPPY; return true; }
  if (state.equals("worried") || state.equals("sad"))   { out = Melody::WORRIED; return true; }
  if (state.equals("sleepy"))   { out = Melody::SLEEPY;  return true; }
  // idle y disconnected no suenan: idle es el reposo normal y un pitido cada
  // vez que se cae el BLE convertiría un enlace inestable en una alarma.
  return false;
}

void buzzerAnnounce(const String &prevState, const String &newState, const String &event) {
  static String s_lastEvent;

  if (event.length()) {
    // La app manda un latido cada 30 s con el mismo contenido. Sin esta
    // comprobación, un `level_up` se quedaría sonando cada medio minuto.
    if (!event.equals(s_lastEvent) || isButtonReply(event)) {
      s_lastEvent = event;
      Melody m;
      if (melodyForEvent(event, m)) {
        buzzerPlay(m);
        return;
      }
    }
  } else {
    // Un mensaje sin evento cierra el anterior: si el mismo evento vuelve más
    // tarde, es un evento nuevo de verdad y debe sonar.
    s_lastEvent = "";
  }

  if (newState.equals(prevState)) return;   // latido sin cambios: silencio

  Melody m;
  if (melodyForState(newState, m)) buzzerPlay(m);
}

// ── Consola ─────────────────────────────────────────────────────────────────
const char *melodyName(Melody m) {
  return (uint8_t)m < MELODIES_N ? MELODIES[(uint8_t)m].name : "?";
}

bool melodyFromName(const String &name, Melody &out) {
  for (size_t i = 0; i < MELODIES_N; i++) {
    if (name.equalsIgnoreCase(MELODIES[i].name)) {
      out = (Melody)i;
      return true;
    }
  }
  return false;
}

void buzzerPrintMelodies() {
  Serial.print(F("      melodias: "));
  for (size_t i = 0; i < MELODIES_N; i++) {
    Serial.print(MELODIES[i].name);
    if (i + 1 < MELODIES_N) Serial.print(F(", "));
  }
  Serial.println();
}

void buzzerPrintStatus() {
#if defined(VIZKA_AUDIO_I2S)
  Serial.printf("[BUZ] salida=altavoz I2S vol=%d/9 %s %s\n", s_volume,
#else
  Serial.printf("[BUZ] salida=buzzer GPIO %d vol=%d/9 %s %s\n", PIN_BUZZER, s_volume,
#endif
                s_muted ? "silenciado" : "activo",
                s_current ? melodyName((Melody)(s_current - MELODIES)) : "(en reposo)");
}
