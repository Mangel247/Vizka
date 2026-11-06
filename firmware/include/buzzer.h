// ── Vizka · Sonido: melodías por buzzer piezo o por altavoz I2S ─────────────
// El nombre «buzzer» es histórico: con VIZKA_AUDIO_I2S el mismo repertorio sale
// por un amplificador MAX98357A y un altavoz (ver audio_i2s.h).
// El sonido es la mitad de la personalidad de una mascota: una subida de nivel
// silenciosa pasa desapercibida, y con sonido se nota desde el otro lado de la
// habitación. Es lo que más se va a ver (oír) en el video de avance.
//
// TODO lo de aquí es NO BLOQUEANTE. El C3 tiene un solo núcleo: un delay() de
// dos segundos tocando una fanfarria congelaría el BLE y la animación. Las
// melodías se reproducen nota a nota desde buzzerTick(), llamado en loop().
#pragma once

#include <Arduino.h>

/**
 * Repertorio. El orden solo importa para MELODIES[] en el .cpp y para los
 * nombres de la consola Serial.
 */
enum class Melody : uint8_t {
  BOOT,       // arranque: tres notas cortas, que no moleste
  LEVEL_UP,   // evolución: la fanfarria, el momento estrella
  GOAL,       // meta de estudio cumplida
  STREAK,     // racha de días
  HAPPY,      // el usuario vuelve a concentrarse
  WAKE,       // la mascota despierta
  WORRIED,    // aviso suave: se está distrayendo
  SLEEPY,     // se va a dormir
  TOUCH,      // caricia del sensor táctil
  FEED,       // un bocado de ichu: «ñam»
  FAREWELL,   // se ha ido: despedida lenta, que baja
  COUNT
};

/** Prepara la salida de sonido (buzzer o altavoz I2S) en silencio. */
void buzzerInit();

/** Arranca una melodía; corta la que estuviera sonando. No bloquea. */
void buzzerPlay(Melody m);

/** Corta el sonido inmediatamente. */
void buzzerStop();

/** Avanza la melodía en curso. Llamar desde loop(). */
void buzzerTick();

bool buzzerIsPlaying();

// ── Silencio ────────────────────────────────────────────────────────────────
// Una mascota que pita en mitad de la biblioteca es una mascota que se apaga.
void buzzerSetMuted(bool muted);
bool buzzerIsMuted();

/** Volumen 0-9. Con altavoz I2S arranca en AUDIO_VOLUME_DEFAULT; con buzzer, en 9. */
void    buzzerSetVolume(uint8_t v);
uint8_t buzzerGetVolume();

/**
 * Techo del volumen 9 con altavoz I2S (amplitud de 16 bits). Se guarda en la
 * placa. Devuelve false con buzzer piezo, que no lo tiene.
 */
bool     buzzerSetPeak(uint16_t peak);
uint16_t buzzerGetPeak();

/**
 * Política de sonido: decide qué suena ante una actualización del protocolo.
 *
 * Vive aquí y no en el parser porque «qué merece sonido» es una decisión del
 * módulo de sonido, no del que lee JSON. Recuerda el último evento anunciado
 * para no repetir la fanfarria con cada latido de 30 s de la app.
 *
 * @param prevState estado ANTES de aplicar el mensaje
 * @param newState  estado después
 * @param event     campo `event` del mensaje ("" si no venía)
 */
void buzzerAnnounce(const String &prevState, const String &newState, const String &event);

// ── Consola de diagnóstico ──────────────────────────────────────────────────
const char *melodyName(Melody m);
bool        melodyFromName(const String &name, Melody &out);
void        buzzerPrintMelodies();
void        buzzerPrintStatus();
