// ── Vizka · Motor de animaciones ────────────────────────────────────────────
// Decide QUÉ dibujar y DÓNDE, no dibuja. Cada estado tiene su propio
// comportamiento de movimiento: es lo que hace que la mascota parezca viva en
// lugar de un icono que cambia.
#pragma once

#include <Arduino.h>

// ── Corazones de la caricia ─────────────────────────────────────────────────
// Suben desde los lados de la cabeza mientras se la acaricia. Este motor solo
// dice CUÁNTO ha subido cada uno (heartRise); DÓNDE se pintan lo decide cada
// pantalla, porque sus sprites tienen tamaños distintos y la cabeza cae en
// otro sitio (la GC9A01 incluso lo sabe por etapa, ver sprites_art.h).
static const uint8_t ANIM_HEARTS   = 2;
static const uint8_t HEART_W       = 7;
static const uint8_t HEART_H       = 6;

// 1 bit por píxel, MSB primero (formato Adafruit GFX).
static const uint8_t HEART_BMP[HEART_H] = {
    0x6C,   // .##.##.
    0xFE,   // #######
    0xFE,   // #######
    0x7C,   // .#####.
    0x38,   // ..###..
    0x10,   // ...#...
};

// ── Comer ───────────────────────────────────────────────────────────────────
// Cada bocado: un manojo de ichu asoma por la comisura y se lo va metiendo en
// la boca mientras mastica (boca que se abre y se cierra, ojos cerrados de
// gusto, cabeza que sube y baja). Al acabar, lo saborea: se balancea y le
// salen corazones. Con el botón mantenido llegan bocados sin parar y sigue
// masticando, un manojo tras otro.
static const uint16_t EAT_CHEW_MS  = 160;    // medio mordisco: abrir o cerrar
static const uint16_t EAT_TUFT_MS  = 960;    // lo que dura un manojo (3 mordiscos)
static const uint16_t EAT_SAVOR_MS = 1400;   // saborearlo después
static const uint8_t  EAT_STEPS    = 4;      // tramos en que se mete el manojo
static const uint8_t  ICHU_NONE    = 0xFF;

// Manojo para la OLED, 1 bit (formato Adafruit GFX). El atado a la izquierda,
// que es lo que entra en la boca; el abanico de hojas a la derecha.
static const uint8_t ICHU_OLED_W = 10;
static const uint8_t ICHU_OLED_H = 5;
static const uint8_t ICHU_OLED_BMP[ICHU_OLED_H][2] = {
    {0x02, 0x40},   // ......#..#
    {0x1D, 0x80},   // ...###.##.
    {0xFF, 0xC0},   // ##########
    {0x1D, 0x80},   // ...###.##.
    {0x02, 0x40},   // ......#..#
};

/** Lo que hay que pintar en este instante. */
struct AnimFrame {
  int8_t  dx;          // desplazamiento horizontal respecto al centro
  int8_t  dy;          // vertical; negativo = hacia arriba
  uint8_t body;        // índice de cuerpo (nivel)
  uint8_t expr;        // índice de expresión (estado)
  uint8_t exprFrame;   // 0 o 1: segundo frame de la cara (parpadeo)
  bool    flash;       // invertir la pantalla (celebración de subida de nivel)
  uint8_t hearts;      // bit i = corazón i visible
  uint8_t heartRise[ANIM_HEARTS];   // 0 = recién salido, 255 = arriba del todo
  bool    eating;      // comiendo: cara de comer en vez de la del estado
  bool    chewOpen;    // boca abierta (true) o cerrada masticando
  uint8_t ichuStep;    // 0..EAT_STEPS-1: cuánto manojo se ha metido; ICHU_NONE = no hay
  uint8_t desat;       // 0 = colores normales, 1 débil, 2 muy débil: apagados
  uint8_t fade;        // 0 = opaca, 255 = invisible (despedida)
};

// ── Despedida ───────────────────────────────────────────────────────────────
// Murió de abandono: cierra los ojos, se eleva despacio y se desvanece. Luego
// aparece el huevo nuevo, que ya venía en el mismo mensaje.
static const uint16_t FAREWELL_MS   = 4500;
static const int8_t   FAREWELL_RISE = 22;    // px de sprite que sube

/** Índice de expresión correspondiente a un estado del protocolo. */
uint8_t expressionIndexFor(const String &state);

/** Índice de cuerpo correspondiente a un nivel, acotado al rango. */
uint8_t bodyIndexFor(int level);

/**
 * Calcula el fotograma actual a partir del estado, el nivel y el reloj.
 *
 * @param petElapsedMs milisegundos desde que empezó la caricia en curso, o
 *   PET_NONE (pet_state.h). Se pasa como parámetro, en vez de leerlo aquí, para
 *   que este cálculo siga siendo una función pura del tiempo.
 */
AnimFrame animationCompute(const String &state, int level, unsigned long nowMs,
                           unsigned long petElapsedMs,
                           unsigned long eatElapsedMs = 0xFFFFFFFFUL,
                           unsigned long eatChewMs = 0,
                           uint8_t health = 0);

/** animationCompute con el estado actual de la mascota (g_pet). */
AnimFrame animationForPet(unsigned long nowMs);

/**
 * Empieza o prolonga la animación de comer: un bocado más. Si ya estaba
 * masticando, sigue sin cortar el manojo en curso y se asegura de que dure al
 * menos un manojo entero más.
 */
void animationStartBite(unsigned long nowMs);

/**
 * ¿Ha cambiado algo respecto a lo último dibujado?
 * Evita repintar la pantalla cuando el resultado sería idéntico: cada repintado
 * son ~1 KB por I2C.
 */
bool animationChanged(const AnimFrame &frame);
