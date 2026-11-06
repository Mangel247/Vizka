// ── Vizka · Gestión de energía ──────────────────────────────────────────────
// El dispositivo va con batería LiPo, así que el consumo es un requisito, no
// un adorno. Referencia: ESP32 TRM cap. 9 «Low-Power Management».
#pragma once

#include <Arduino.h>

/** Escalones de ahorro, de menos a más agresivo. */
enum class PowerLevel {
  ACTIVE,       // pantalla al máximo, todo funcionando
  DIM,          // pantalla atenuada tras un rato sin actividad
  SCREEN_OFF,   // panel apagado; BLE sigue conectado y recibiendo
  DEEP_SLEEP,   // solo si NO hay móvil conectado: se pierde el contexto
};

/** Fija la frecuencia de CPU y deja el sistema en estado ACTIVE. */
void powerInit();

/**
 * Registra que ha pasado algo relevante (mensaje BLE, toque, cambio de
 * estado). Reinicia los contadores y devuelve el sistema a ACTIVE.
 */
void powerNoteActivity();

/** Avanza la máquina de ahorro. Llamar desde loop(). */
void powerTick();

PowerLevel powerCurrentLevel();

/**
 * Reposo profundo YA, sin esperar los 30 min: para medir el consumo con el
 * multímetro y probar que despierta. Se niega con móvil conectado o con el
 * recuerdo aún sin guardar (se perdería). Devuelve false si se negó.
 */
bool powerSleepNow();

/** Descripción legible del estado, para la consola de diagnóstico. */
void powerPrintStatus();
