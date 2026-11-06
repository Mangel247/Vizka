// ── Vizka · Botón de alimentar ──────────────────────────────────────────────
// Dar de comer a la mascota (docs/mecanica-comida.md §5). El dispositivo no
// sabe cuánto ichu hay ni cuánta XP da: eso vive en la app. Cada pulsación es
// un bocado; mantenida 2 s, repite uno cada 300 ms. Por cada bocado solo
// avisa por BLE ({"event":"feed"}) y la app contesta con el evento `fed`,
// `no_food` o `level_up`, que es lo que dispara la reacción y el sonido.
//
// Sin móvil come del ichu que recuerda la placa (offline_store.h), y la app lo
// guarda al reconectar. Sin ichu recordado, pulsar solo da un aviso.
#pragma once

#include <Arduino.h>

/** Configura los pines del botón (PIN_FEED y PIN_FEED_EXT, activos a nivel bajo). */
void feedInit();

/** Lee el botón y arranca la reacción de comer cuando la app la confirma. */
void feedTick();

/** Lo mismo que pulsar el botón (comando `feed` de la consola). */
void feedPress();

/** ¿Está pulsado ahora mismo? (para la consola de diagnóstico) */
bool feedIsPressed();
