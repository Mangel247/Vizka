#include "animation.h"

#if defined(VIZKA_AUDIO_I2S)
#include "audio_i2s.h"   // hablando: mueve la boca
#endif

#include "pet_state.h"   // PET_NONE y, en animationForPet, g_pet

#include "sprites.h"

// El orden DEBE coincidir con SPRITE_EXPRESSIONS y con docs/protocolo-ble.md.
static const char *STATE_NAMES[] = {
    "idle", "happy", "worried", "sad", "excited", "level_up", "sleepy", "disconnected"};

/**
 * Comportamiento de movimiento de cada estado.
 *
 * La emoción no está solo en la cara: un personaje contento bota, uno triste
 * se hunde despacio y uno nervioso tiembla. Eso es lo que separa una mascota
 * viva de un icono que cambia de dibujo.
 */
struct StateAnim {
  int8_t   bounceAmp;      // px de rebote vertical
  uint16_t bouncePeriod;   // ms del ciclo completo
  int8_t   swayAmp;        // px de balanceo horizontal
  uint16_t swayPeriod;
  uint16_t blinkEveryMs;   // 0 = no parpadea
  bool     flash;          // invierte la pantalla al ritmo del rebote
};

// Indexado igual que STATE_NAMES.
static const StateAnim STATE_ANIMS[] = {
    // idle: respiración lenta y parpadeo de vez en cuando
    {1, 2600, 0,    0, 3500, false},
    // happy: bote alegre con un vaivén suave
    {3,  760, 2, 1900, 4200, false},
    // worried: no bota, tiembla
    {0,    0, 1,  190,    0, false},
    // sad: se hunde muy despacio, sin parpadear
    {1, 3400, 0,    0,    0, false},
    // excited: saltos francos
    {5,  380, 0,    0,    0, false},
    // level_up: salta y la pantalla destella
    {6,  320, 0,    0,    0, true},
    // sleepy: apenas se mueve, respiración muy lenta
    {1, 4800, 0,    0,    0, false},
    // disconnected: quieto; sin móvil no hay nada que celebrar
    {0,    0, 0,    0,    0, false},
};

/** Cuánto dura un parpadeo. Corto: un parpadeo largo parece sueño. */
static const uint16_t BLINK_MS = 140;

// Media onda seno en enteros (-127..127). Evita coma flotante en el bucle.
static const int8_t SIN16[16] = {
    0, 49, 90, 118, 127, 118, 90, 49, 0, -49, -90, -118, -127, -118, -90, -49};

/**
 * Onda periódica en píxeles.
 * @param hop si es true la onda nunca baja de la línea base: la mascota salta
 *   hacia arriba en lugar de hundirse en el suelo.
 */
static int8_t wave(unsigned long now, uint16_t period, int8_t amp, bool hop) {
  if (period == 0 || amp == 0) return 0;
  uint8_t idx = (uint8_t)(((now % period) * 16) / period);
  int v = ((int)SIN16[idx] * amp) / 127;
  if (hop) return (int8_t)-(v < 0 ? -v : v);   // negativo = hacia arriba
  return (int8_t)v;
}

uint8_t expressionIndexFor(const String &state) {
  for (uint8_t i = 0; i < SPRITE_EXPR_COUNT; i++) {
    if (state.equals(STATE_NAMES[i])) return i;
  }
  return 0;   // desconocido -> idle, el neutro seguro
}

uint8_t bodyIndexFor(int level) {
  if (level < 0) return 0;
  if (level >= SPRITE_BODY_COUNT) return SPRITE_BODY_COUNT - 1;
  return (uint8_t)level;
}

// ── Caricia ─────────────────────────────────────────────────────────────────
// Mientras se la acaricia, la mascota cierra los ojos contenta y se balancea
// despacio, como recostándose en la mano. Manda sobre cualquier estado —hasta
// triste o desconectada—: una caricia siempre recibe respuesta, que es justo lo
// que la hace sentir viva. Y no toca el estado real: al soltarla, vuelve a lo
// que estaba.
static const uint16_t PET_SWAY_MS   = 900;   // vaivén lento: recostarse, no temblar
static const uint16_t PET_BOB_MS    = 450;
static const uint16_t HEART_CYCLE   = 1000;  // cada corazón sube y desaparece en 1 s
static const uint16_t HEART_VISIBLE = 800;   // el 20 % final, oculto: "se esfuma"

// La subida va en escalones, no continua: el corazón solo cambia de altura
// unas 24 veces en su recorrido. Así se repinta al ritmo del bucle (~40 ms) y
// no en cada vuelta, y en pixel art un movimiento a saltos se ve natural.
static const uint8_t  HEART_STEPS   = 24;

/** Dos corazones desfasados subiendo; `elapsed` = desde que empezaron. */
static void addHearts(AnimFrame &f, unsigned long elapsed) {
  // Desfasados medio ciclo: mientras uno se esfuma, el otro va por la mitad,
  // así siempre hay algo subiendo.
  for (uint8_t i = 0; i < ANIM_HEARTS; i++) {
    const uint16_t t = (uint16_t)((elapsed + i * (HEART_CYCLE / 2)) % HEART_CYCLE);
    if (t < HEART_VISIBLE) {
      f.hearts |= (uint8_t)(1 << i);
      const uint16_t step = (uint32_t)t * HEART_STEPS / HEART_VISIBLE;
      f.heartRise[i] = (uint8_t)(step * 255 / (HEART_STEPS - 1));
    }
  }
}

static AnimFrame petFrame(uint8_t body, unsigned long now, unsigned long elapsed) {
  AnimFrame f{};
  f.body = body;
  f.expr = expressionIndexFor("happy");   // ojos en ^ ^: contenta
  f.exprFrame = 0;
  f.ichuStep = ICHU_NONE;
  f.dx = wave(now, PET_SWAY_MS, 2, false);
  f.dy = wave(now, PET_BOB_MS, 1, true);
  addHearts(f, elapsed);
  return f;
}

/**
 * Comiendo. Dos fases:
 *  - Masticar (hasta `chewMs`): la boca se abre y se cierra cada EAT_CHEW_MS,
 *    la cabeza sube al abrir y baja al cerrar, y el manojo se va metiendo en
 *    la boca en EAT_STEPS tramos por manojo.
 *  - Saborear (EAT_SAVOR_MS): boca cerrada, se balancea y le salen corazones.
 * Los ojos van cerrados de gusto todo el rato: es lo que dice «le encanta».
 */
static AnimFrame eatFrame(uint8_t body, unsigned long now, unsigned long elapsed,
                          unsigned long chewMs) {
  AnimFrame f{};
  f.body = body;
  f.expr = expressionIndexFor("happy");   // la OLED, sin caras de comer, usa estas
  f.eating = true;
  f.ichuStep = ICHU_NONE;

  if (elapsed < chewMs) {
    f.chewOpen = ((elapsed / EAT_CHEW_MS) % 2) == 0;
    f.dy = f.chewOpen ? -1 : 0;
    f.ichuStep = (uint8_t)((elapsed % EAT_TUFT_MS) * EAT_STEPS / EAT_TUFT_MS);
    return f;
  }

  const unsigned long savor = elapsed - chewMs;
  f.chewOpen = false;
  f.dx = wave(now, PET_SWAY_MS, 2, false);
  f.dy = wave(now, PET_BOB_MS, 1, true);
  addHearts(f, savor);
  return f;
}

AnimFrame animationCompute(const String &state, int level, unsigned long now,
                           unsigned long petElapsed, unsigned long eatElapsed,
                           unsigned long eatChewMs, uint8_t health) {
  // La evolución manda sobre todo: sus destellos y su fanfarria no se tapan
  // con bocados, aunque el último bocado sea justo el que la provocó.
  const bool levelUp = state.equals("level_up");
  if (!levelUp && eatElapsed != 0xFFFFFFFFUL) {
    return eatFrame(bodyIndexFor(level), now, eatElapsed, eatChewMs);
  }
  if (!levelUp && petElapsed != PET_NONE) return petFrame(bodyIndexFor(level), now, petElapsed);

  AnimFrame f{};
  f.expr = expressionIndexFor(state);
  f.body = bodyIndexFor(level);
  f.ichuStep = ICHU_NONE;

  StateAnim a = STATE_ANIMS[f.expr];

  // Débil de hambre: se mueve la mitad y más despacio; muy débil, casi nada.
  // La evolución no se toca: si evoluciona, es que acaba de comer.
  if (!levelUp && health >= 1) {
    a.bounceAmp    = health >= 2 ? 0 : (int8_t)((a.bounceAmp + 1) / 2);
    a.swayAmp      = health >= 2 ? 0 : (int8_t)((a.swayAmp + 1) / 2);
    a.bouncePeriod = (uint16_t)(a.bouncePeriod * 3 / 2);
    a.swayPeriod   = (uint16_t)(a.swayPeriod * 3 / 2);
    if (health >= 2 && a.blinkEveryMs) a.blinkEveryMs = 6000;
    f.desat = (uint8_t)(health > 2 ? 2 : health);
  }

  f.dy = wave(now, a.bouncePeriod, a.bounceAmp, true);
  f.dx = wave(now, a.swayPeriod, a.swayAmp, false);
  f.flash = a.flash && (f.dy != 0);

  // Parpadeo: un instante breve cada pocos segundos, no una alternancia
  // constante. Alternar al 50 % parecía un tic nervioso.
  f.exprFrame = 0;
  if (a.blinkEveryMs && SPRITE_EXPRESSIONS[f.expr].f1 != nullptr) {
    if ((now % a.blinkEveryMs) < BLINK_MS) f.exprFrame = 1;
  }
  return f;
}

// ── Con el estado real de la mascota ────────────────────────────────────────
/** ¿Sigue comiendo (masticando o saboreando) en `now`? */
static bool isEating(unsigned long now) {
  if (g_pet.eatChewEndMs == 0) return false;
  // Resta con signo: aguanta el desbordamiento de millis() a los 49 días.
  return (long)(now - (g_pet.eatChewEndMs + EAT_SAVOR_MS)) < 0;
}

/** Despedida: ojos cerrados, sube y se desvanece. `elapsed` desde que empezó. */
static AnimFrame farewellFrame(uint8_t body, unsigned long elapsed) {
  AnimFrame f{};
  f.body      = body;
  f.expr      = expressionIndexFor("idle");
  f.exprFrame = 1;                                   // ojos cerrados, en paz
  f.ichuStep  = ICHU_NONE;
  // A escalones, no continuo: unas 24 posiciones en todo el recorrido.
  const unsigned long step = elapsed * 24 / FAREWELL_MS;
  f.dy   = (int8_t)-(int)(step * FAREWELL_RISE / 24);
  f.fade = (uint8_t)(step * 255 / 24);
  f.desat = 2;
  return f;
}

AnimFrame animationForPet(unsigned long now) {
  // Una despedida pedida por la app empieza aquí, en loop().
  if (g_pet.farewellPending) {
    g_pet.farewellPending = false;
    g_pet.farewellStartMs = now ? now : 1;
    g_pet.eatChewEndMs    = 0;    // ni bocados ni caricias encima
    g_pet.petUntilMs      = 0;
  }
  if (g_pet.farewellStartMs) {
    const unsigned long el = now - g_pet.farewellStartMs;
    if (el < FAREWELL_MS) return farewellFrame(bodyIndexFor(g_pet.farewellLevel), el);
    g_pet.farewellStartMs = 0;
  }

  unsigned long eatElapsed = 0xFFFFFFFFUL, eatChew = 0;
  if (isEating(now)) {
    eatElapsed = now - g_pet.eatStartMs;
    eatChew    = g_pet.eatChewEndMs - g_pet.eatStartMs;
  } else {
    g_pet.eatChewEndMs = 0;
  }
  AnimFrame f = animationCompute(g_pet.state, g_pet.level, now, petElapsedMs(now), eatElapsed, eatChew,
                                 (uint8_t)(g_pet.health < 0 ? 0 : g_pet.health));
#if defined(VIZKA_AUDIO_I2S)
  // Hablando: la boca se abre y se cierra con las caras de comer, sin manojo.
  // El huevo no tiene boca: solo se mueve.
  if (audioI2sSpeaking() && !f.eating && bodyIndexFor(g_pet.level) > 0) {
    f.eating   = true;
    f.chewOpen = (now / 140) % 2 == 0;
    f.ichuStep = ICHU_NONE;
  }
#endif
  return f;
}

void animationStartBite(unsigned long now) {
  // Si ya estaba masticando se sigue con el mismo manojo; si estaba
  // saboreando o no comía, empieza una tanda nueva.
  const bool chewing = g_pet.eatChewEndMs != 0 && (long)(now - g_pet.eatChewEndMs) < 0;
  if (!chewing) g_pet.eatStartMs = now;
  // Este bocado se ve entero: al menos un manojo completo desde ahora, y el
  // final cae en un límite de manojo para no cortar uno a medias.
  const unsigned long need   = now + EAT_TUFT_MS - g_pet.eatStartMs;
  const unsigned long tufts  = (need + EAT_TUFT_MS - 1) / EAT_TUFT_MS;
  g_pet.eatChewEndMs = g_pet.eatStartMs + tufts * EAT_TUFT_MS;
  if (g_pet.eatChewEndMs == 0) g_pet.eatChewEndMs = 1;   // 0 significa «no come»
}

bool animationChanged(const AnimFrame &frame) {
  static AnimFrame last{127, 127, 255, 255, 255, false, 0xFF, {0, 0}, false, false, 0xFE, 0xFF, 0xFF};
  bool same = frame.dx == last.dx && frame.dy == last.dy && frame.body == last.body &&
              frame.expr == last.expr && frame.exprFrame == last.exprFrame &&
              frame.flash == last.flash && frame.hearts == last.hearts &&
              frame.eating == last.eating && frame.chewOpen == last.chewOpen &&
              frame.ichuStep == last.ichuStep && frame.desat == last.desat &&
              frame.fade == last.fade;
  // La posición de un corazón oculto no importa: compararla forzaría
  // repintados que no cambian nada visible.
  for (uint8_t i = 0; same && i < ANIM_HEARTS; i++) {
    if ((frame.hearts & (1 << i)) && frame.heartRise[i] != last.heartRise[i]) same = false;
  }
  if (same) return false;
  last = frame;
  return true;
}
