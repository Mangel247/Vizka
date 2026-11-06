// ── Vizka · Recuerdo sin móvil ──────────────────────────────────────────────
// La placa guarda en su memoria interna (NVS) una COPIA de lo último que le
// mandó el móvil: etapa, XP, ichu y hambre. Al arrancar sin móvil se muestra
// eso, y no un huevo recién puesto.
//
// Sin móvil también se le puede dar de comer con el ichu recordado: cada bocado
// resta un manojo y suma XP aquí, y puede evolucionar. Esos bocados quedan
// PENDIENTES hasta que la app los guarda:
//
//   1. Al reconectar, la placa manda {"event":"sync","seq":S,"bites":N}.
//      Manda cuántos bocados comió, NO cuánta XP o ichu tiene: mientras
//      estuvo sola, el móvil pudo juntar ichu en un paseo, y mandar valores
//      absolutos lo pisaría.
//   2. La app los aplica y contesta con su estado y "ack_seq"/"ack_bites".
//   3. Solo entonces la placa borra los pendientes y abre un lote nuevo.
//      Si la confirmación no llega, reenvía; el número de lote evita que la
//      app aplique dos veces lo mismo.
//
// El móvil sigue siendo quien manda: este recuerdo es solo para la pantalla y
// para no dejar a la mascota inservible sin él.
#pragma once

#include <Arduino.h>

/** Carga el recuerdo de la flash y lo pone en g_pet. Antes del primer dibujo. */
void offlineInit();

/**
 * Guarda en flash con mesura, reenvía la sincronización mientras no se
 * confirme y cierra la celebración de una evolución sin móvil. Desde loop().
 */
void offlineTick();

enum class OfflineBite : uint8_t { ATE, LEVEL_UP, NO_FOOD };

/** Un bocado sin móvil, con el ichu recordado. */
OfflineBite offlineBite();

/** Para el comando `status` de la consola. */
void offlinePrintStatus();
