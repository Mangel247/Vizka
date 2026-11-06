// ── Vizka · Salida de audio por I2S (amplificador MAX98357A) ────────────────
// Alternativa al buzzer piezo: el mismo repertorio de melodías (buzzer.cpp)
// sale por un altavoz de verdad. Se elige al compilar con VIZKA_AUDIO_I2S.
//
// A diferencia del buzzer, que suena con solo fijar una frecuencia en el
// LEDC, el I2S necesita que alguien le entregue muestras sin parar. Eso lo
// hace una tarea de FreeRTOS propia: buzzer.cpp solo le dice qué nota toca y
// ella sintetiza la onda. Así el secuenciador de melodías no cambia.
#pragma once

#include <Arduino.h>

/**
 * Fija BCLK, LRC y DIN a nivel bajo. Llamar LO PRIMERO en setup().
 *
 * Tras un reset esos pines quedan al aire hasta que audioI2sInit() los
 * configura, y el MAX98357A sigue alimentado: amplifica lo que capten los
 * cables, que en protoboard es la interferencia del SPI de la pantalla. Sin
 * reloj en BCLK el amplificador se queda en silencio.
 */
void audioI2sQuietPins();

/** Configura el I2S y arranca la tarea de síntesis. Devuelve si quedó lista. */
bool audioI2sInit();

/** Nota a sonar, en Hz. 0 = silencio (con caída suave, sin chasquido). */
void audioI2sTone(uint16_t freq);

/** Volumen 0-9. */
void audioI2sSetVolume(uint8_t v);

/** Amplitud del volumen 9 (techo), en muestras de 16 bits. */
void     audioI2sSetPeak(uint16_t peak);
uint16_t audioI2sGetPeak();

// ── Voz ─────────────────────────────────────────────────────────────────────
// Frases habladas que manda el móvil por BLE (característica Voz). Paquetes:
//   'S' + len u32 + rate u16 + predictor i16 + índice u8   empieza una frase
//   'D' + bytes                                            un trozo, en orden
//   'E'                                                    fin: que suene
// Ver docs/protocolo-ble.md. La voz manda sobre las melodías mientras suena.

/** Un paquete de la característica Voz. Se llama desde la tarea del BLE. */
void audioI2sVoicePacket(const uint8_t *data, size_t len);

/** ¿Está hablando? La animación mueve la boca mientras tanto. */
bool audioI2sSpeaking();
