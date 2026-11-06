// ── Vizka · Sensor táctil TTP223 ────────────────────────────────────────────
// Acariciar a la mascota. El TTP223 ya entrega una salida digital limpia
// (alto mientras se toca, con los puentes A y B abiertos), así que aquí solo se
// filtra el rebote y se traduce el toque en una caricia: animación, melodía y
// despertar de la pantalla.
//
// Es una reacción puramente local. No cambia el estado ni el progreso, y la
// app no se entera: el canal de eventos hacia el móvil sigue pendiente.
#pragma once

#include <Arduino.h>

/** Configura el pin del sensor. */
void touchInit();

/** Lee el sensor y gestiona la caricia. Llamar desde loop(). */
void touchTick();

/** ¿Se está tocando ahora mismo? (para la consola de diagnóstico) */
bool touchIsPressed();
