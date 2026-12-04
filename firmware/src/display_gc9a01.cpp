// ── Implementación para la GC9A01 redonda 240x240 (SPI) ─────────────────────
// Solo se compila si está definida VIZKA_DISPLAY_GC9A01 (ver platformio.ini).
// La alternativa es src/display_ssd1306.cpp; ambas cumplen display_manager.h.
//
// Dos diferencias de fondo con la OLED, y de ellas sale todo lo demás:
//
//   1. NO HAY BUFFER EN EL PANEL. La SSD1306 tenía su propia RAM de vídeo y
//      `display()` la volcaba entera. Aquí cada píxel viaja por SPI en cada
//      repintado: 240x240x2 = 115 KB por fotograma completo. Mandar eso 25
//      veces por segundo saturaría el bus, así que solo se envía el rectángulo
//      que ha cambiado, que entre fotogramas es la caja de la mascota.
//
//      La imagen se compone en el momento del volcado, sin lienzo en color:
//      el decorado (anillo y textos) vive en un lienzo de 1 bit de 7,2 KB y la
//      mascota se lee directamente de los sprites indexados de flash. Un
//      lienzo de 240x240 en color costaría 115 KB de RAM.
//
//   2. NO SE PUEDE DETECTAR. En I2C el dispositivo contesta con un ACK y por
//      eso existía el comando `scan`. Estos módulos SPI no exponen MISO: no
//      hay forma de preguntarles si están ahí. Si no se ve nada, el
//      diagnóstico es el comando `test` (barras de color).
#include "config.h"

#if defined(VIZKA_DISPLAY_GC9A01)

#include "display_manager.h"

#include <Adafruit_GC9A01A.h>
#include <Preferences.h>
#include <SPI.h>
#include <math.h>

#include "animation.h"
#include "pet_state.h"
#include "sprites_art.h"     // arte importado (tools/import_art.py); sprites.h es de la OLED

static Adafruit_GC9A01A tft(&SPI, PIN_TFT_DC, PIN_TFT_CS, PIN_TFT_RST);

static bool    s_ready      = false;
static bool    s_on         = true;
static uint8_t s_brightness = OLED_CONTRAST_FULL;   // el gestor de energía manda en 0-255

// ── Decorado ────────────────────────────────────────────────────────────────
// Anillo de XP, nombre del nivel, estado del enlace, ichu y hambre: un
// lienzo de 1 bit (7,2 KB) que solo se redibuja cuando cambia algo de eso, no
// en cada fotograma.
//
// No es un adorno de rendimiento: el anillo se traza con cosf/sinf y EL C3 NO
// TIENE FPU. En la placa objetivo esas trigonométricas son emulación por
// software; sacarlas del camino de cada fotograma es justo la clase de cosa
// que la regla 1 del proyecto pide no optimizar para el S3.
static const int16_t STRIDE = TFT_WIDTH / 8;        // 30 bytes por fila

static GFXcanvas1 *s_chrome  = nullptr;
static uint8_t     s_chBody  = 0xFF;
static long        s_chXp    = -1;
static int8_t      s_chBle   = -1;
static int         s_chFood  = -1;
static int8_t      s_chHungry = -1;
static int8_t      s_chHealth = -1;
static uint16_t    s_line[TFT_WIDTH];               // una fila ya coloreada

// ── Giro de la imagen ───────────────────────────────────────────────────────
// El panel solo gira de 90 en 90 grados (MADCTL). Si el módulo queda torcido
// dentro de la carcasa, la imagen se gira en software el ángulo que haga
// falta: como cada píxel se calcula en el momento de enviarlo (pushRegion),
// basta con preguntar, para cada punto de la pantalla, qué punto del dibujo
// recto le corresponde. La pantalla es redonda y el giro es sobre su centro,
// así que el círculo visible se queda entero dentro del dibujo.
// Positivo = la imagen gira en sentido horario. Se guarda en NVS y se ajusta
// por consola con `rot <grados>`, sin recompilar.
#ifndef TFT_ROTATION_DEG
#define TFT_ROTATION_DEG 0
#endif
static int16_t     s_rotDeg = 0;
static int32_t     s_rotCos = 65536, s_rotSin = 0;  // Q16
static Preferences s_rotPrefs;
static bool        s_rotPrefsOk = false;

static void applyRotation(int deg) {
  while (deg > 180) deg -= 360;
  while (deg < -180) deg += 360;
  s_rotDeg = (int16_t)deg;
  const float r = deg * (float)M_PI / 180.0f;
  s_rotCos = (int32_t)lroundf(cosf(r) * 65536.0f);
  s_rotSin = (int32_t)lroundf(sinf(r) * 65536.0f);
}

static uint16_t s_lastFg    = 0;
static bool     s_forceFull = true;

// Estado de inversión que cree tener el panel. -1 = aún sin fijar, para que el
// primer fotograma lo escriba pase lo que pase. Vive fuera de displayRender
// porque reiniciar el enlace (test <MHz>) rehace el arranque del controlador y
// deja el panel en su estado por defecto: hay que volver a mandarlo.
static int8_t s_inverted = -1;

/** Dónde y cómo quedó dibujada la mascota, para saber qué hay que borrar. */
struct PetDraw {
  int16_t x, y;
  uint8_t body, expr, frame;
  bool    valid;
  uint8_t hearts;                  // corazones de la caricia (bit i = visible)
  uint8_t heartRise[ANIM_HEARTS];
  bool    eating, chewOpen;        // comiendo: caras de comer
  uint8_t ichuStep;                // cuánto manojo se ha metido; ICHU_NONE = no hay
  uint8_t desat;                   // débil: colores apagados (0, 1, 2)
  uint8_t fade;                    // despedida: 0 opaca .. 255 invisible
};
static PetDraw s_prevPet = {0, 0, 0, 0, 0, false, 0, {0, 0}, false, false, ICHU_NONE, 0, 0};

/**
 * Mezcla dos colores RGB565: `t` de 0 (todo `a`) a 256 (todo `b`). En enteros
 * y por componentes: el C3 no tiene FPU.
 */
static inline uint16_t mix565(uint16_t a, uint16_t b, uint16_t t) {
  const int ra = a >> 11, ga = (a >> 5) & 63, ba = a & 31;
  const int rb = b >> 11, gb = (b >> 5) & 63, bb = b & 31;
  const int r = ra + ((rb - ra) * (int)t >> 8);
  const int g = ga + ((gb - ga) * (int)t >> 8);
  const int bl = ba + ((bb - ba) * (int)t >> 8);
  return (uint16_t)((r << 11) | (g << 5) | bl);
}

/** El mismo color hacia su gris: así se ve una mascota débil, sin brillo. */
static inline uint16_t desaturate(uint16_t c, uint8_t level) {
  const int r = c >> 11, g = (c >> 5) & 63, b = c & 31;
  const int y5 = (r * 2 + g + b * 2) / 6;                 // luminancia en 5 bits
  const uint16_t gray = (uint16_t)((y5 << 11) | ((y5 * 2) << 5) | y5);
  return mix565(c, gray, level >= 2 ? 205 : 128);       // 80 % o 50 % hacia gris
}

// Paleta del fondo ya girada a big-endian, que es como la quiere el panel. Se
// calcula una vez al arrancar en vez de en cada píxel de cada fotograma.
static uint16_t s_bgPalBE[16];

// ── Composición ─────────────────────────────────────────────────────────────
// Todo tiene que caber dentro del círculo: en un panel redondo las esquinas
// sencillamente no existen. Por eso la barra de XP de la OLED se convierte
// aquí en un anillo perimetral, que además aprovecha la forma en vez de
// pelearse con ella.
static const int16_t CX = TFT_WIDTH / 2;
static const int16_t CY = TFT_HEIGHT / 2;

static const int16_t RING_R_IN  = 110;
static const int16_t RING_R_OUT = 118;

static const uint8_t SPRITE_SCALE = 2;   // 72x72 -> 144x144, el mismo hueco que antes

// El movimiento viene en píxeles de la OLED y se escala x2. Con más, el rebote
// de `level_up` sacaba a la mascota fuera del anillo; 12 px de bote en 240 se
// siguen viendo de sobra.
static const int8_t ANIM_SCALE = 2;

static const int16_t LEVEL_TEXT_Y  = 20;
static const int16_t HUNGRY_TEXT_Y = 40;    // bajo el nivel, sobre la cabeza
static const int16_t BLE_TEXT_Y    = 200;

static const char *LEVEL_NAMES[] = {"Huevo", "Cria", "Joven", "Adulto", "Sabio"};

bool    displayIsReady() { return s_ready; }
uint8_t displayAddress() { return 0; }   // SPI: no hay dirección que devolver
bool    displayIsOn()    { return s_on; }

// ── Encendido y atenuado ────────────────────────────────────────────────────
// En una LCD no existe el «contraste» del SSD1306: lo que se atenúa es la luz
// trasera. Si el módulo saca BLK se controla por PWM; si no (los de 7 pines),
// la luz está atada a VCC dentro de la placa y no hay nada que hacer.
#if defined(PIN_TFT_BL)
static void backlightWrite(uint8_t duty) {
  ledcWrite(TFT_BL_LEDC_CHANNEL, duty);
}
#endif

void displaySetContrast(uint8_t value) {
  if (!s_ready) return;
  s_brightness = value;
#if defined(PIN_TFT_BL)
  if (s_on) backlightWrite(s_brightness);
#else
  // Sin BLK no se puede atenuar. Se guarda el valor y se calla: el gestor de
  // energía llama aquí igualmente y no tiene por qué saber qué módulo hay.
#endif
}

void displaySetOn(bool on) {
  if (!s_ready || on == s_on) return;
  s_on = on;

  if (on) {
#if defined(PIN_TFT_BL)
    tft.sendCommand(GC9A01A_DISPON);
    backlightWrite(s_brightness);
#else
    tft.sendCommand(GC9A01A_SLPOUT);
    // El controlador exige ~120 ms tras salir de reposo antes de aceptar
    // dibujo. Saltárselo deja la pantalla con basura.
    delay(120);
    tft.sendCommand(GC9A01A_DISPON);
    // Tras el reposo no se puede dar por bueno lo que hubiera en la RAM del
    // panel: se repinta entero.
    s_forceFull       = true;
    g_pet.needsRedraw = true;
#endif
  } else {
#if defined(PIN_TFT_BL)
    // Primero la luz y luego el panel: al revés se ve un fogonazo blanco.
    backlightWrite(0);
    tft.sendCommand(GC9A01A_DISPOFF);
#else
    // Sin BLK esto NO apaga la luz —seguirá encendida— pero sí deja el panel
    // en negro y el controlador en reposo, que es todo el ahorro disponible.
    tft.sendCommand(GC9A01A_DISPOFF);
    tft.sendCommand(GC9A01A_SLPIN);
#endif
  }
}

// ── Arranque ────────────────────────────────────────────────────────────────
void displayPrintPins() {
  Serial.printf("[TFT] GC9A01 240x240 SPI a %lu MHz\n", TFT_SPI_HZ / 1000000UL);
  Serial.printf("[TFT] SCK=%d MOSI=%d CS=%d DC=%d RST=%d\n",
                PIN_TFT_SCK, PIN_TFT_MOSI, PIN_TFT_CS, PIN_TFT_DC, PIN_TFT_RST);
#if defined(PIN_TFT_BL)
  Serial.printf("[TFT] BL=%d (atenuado por PWM disponible)\n", PIN_TFT_BL);
#else
  Serial.println(F("[TFT] Sin BL: la luz no se puede apagar ni atenuar"));
#endif
}

static void printNoBusProbe();

bool displayInit(int sda, int scl) {
  // La GC9A01 va por SPI: los pines I2C que recibe esta función no pintan
  // nada aquí. Se mantiene la firma para que el resto del firmware (y el
  // comando `scan`) compile igual con las dos pantallas.
  (void)sda;
  (void)scl;

  // Idempotente a propósito. El comando `scan` de la consola vuelve a llamar
  // aquí para reintentar la detección en la OLED; en la SPI no hay nada que
  // redetectar, y repetir el arranque dejaría huérfano el lienzo anterior.
  if (s_ready) {
    printNoBusProbe();
    return true;
  }

  for (int i = 0; i < 16; i++) s_bgPalBE[i] = __builtin_bswap16(ART_BG_PAL[i]);

  s_chrome = new GFXcanvas1(TFT_WIDTH, TFT_HEIGHT);
  if (!s_chrome || !s_chrome->getBuffer()) {
    Serial.println(F("[TFT] ERROR: sin memoria para el lienzo. Sigo sin pantalla."));
    s_ready = false;
    return false;
  }

  // MISO a -1: estos módulos no lo traen, la comunicación es solo de ida.
  SPI.begin(PIN_TFT_SCK, -1, PIN_TFT_MOSI, PIN_TFT_CS);
  tft.begin(TFT_SPI_HZ);
  tft.setRotation(0);
  tft.fillScreen(TFT_COL_BG);

#if defined(PIN_TFT_BL)
  ledcSetup(TFT_BL_LEDC_CHANNEL, TFT_BL_LEDC_HZ, TFT_BL_LEDC_BITS);
  ledcAttachPin(PIN_TFT_BL, TFT_BL_LEDC_CHANNEL);
  backlightWrite(s_brightness);
#endif

  s_rotPrefsOk = s_rotPrefs.begin("pantalla", false);
  applyRotation(s_rotPrefsOk ? s_rotPrefs.getShort("rot", TFT_ROTATION_DEG) : TFT_ROTATION_DEG);
  Serial.printf("[TFT] Giro de la imagen: %d grados (consola: rot <grados>)\n", s_rotDeg);

  s_ready     = true;
  s_on        = true;
  s_forceFull = true;

  // Ojo con el mensaje: dice que se ha inicializado, NO que exista. No hay
  // forma de comprobarlo por SPI (ver cabecera del archivo).
  Serial.println(F("[TFT] Inicializada (sin verificar: SPI no tiene acuse)"));
  return true;
}

// ── Primitivas sobre el lienzo del decorado ─────────────────────────────────
/**
 * Sector de corona circular, dibujado como radios consecutivos.
 * Pasos de medio grado: a r=118 un grado son ~2 px de arco y con pasos de un
 * grado el anillo saldría punteado.
 */
static void canvasArc(GFXcanvas1 *c, int16_t rIn, int16_t rOut,
                      float fromDeg, float toDeg) {
  for (float a = fromDeg; a <= toDeg; a += 0.5f) {
    const float rad = a * (float)DEG_TO_RAD;
    const float co = cosf(rad), si = sinf(rad);
    c->drawLine((int16_t)(CX + co * rIn), (int16_t)(CY + si * rIn),
                (int16_t)(CX + co * rOut), (int16_t)(CY + si * rOut), 1);
  }
}

static void canvasCenterText(GFXcanvas1 *c, const char *txt, int16_t y, uint8_t size) {
  int16_t  x1, y1;
  uint16_t w, h;
  c->setTextSize(size);
  c->setTextColor(1);
  c->getTextBounds(txt, 0, 0, &x1, &y1, &w, &h);
  c->setCursor((TFT_WIDTH - (int16_t)w) / 2, y);
  c->print(txt);
}

/**
 * Rehace el fondo fijo. Se llama solo cuando cambia lo que dibuja, no en cada
 * fotograma.
 */
static void rebuildChrome(uint8_t body, long xp, bool ble, int food, bool hungry, int health) {
  s_chBody   = body;
  s_chXp     = xp;
  s_chBle    = (int8_t)ble;
  s_chFood   = food;
  s_chHungry = (int8_t)hungry;
  s_chHealth = (int8_t)health;

  s_chrome->fillScreen(0);

  // ── Anillo de XP ──────────────────────────────────────────────────────────
  // Progreso dentro del nivel actual, no absoluto: así siempre avanza algo.
  // Mismos tramos que la app (pet_state.h).
  const long lo = LEVEL_XP_MIN[body], hi = LEVEL_XP_MAX[body];
  const long clamped = xp < lo ? lo : (xp > hi ? hi : xp);
  const float frac = hi > lo ? (float)(clamped - lo) / (float)(hi - lo) : 0.0f;

  // El recorrido pendiente se insinúa con una línea fina y el conseguido va
  // macizo: en un solo color es la forma de distinguirlos.
  canvasArc(s_chrome, RING_R_OUT - 1, RING_R_OUT, -90.0f, 270.0f);
  if (frac > 0.0f) canvasArc(s_chrome, RING_R_IN, RING_R_OUT, -90.0f, -90.0f + 360.0f * frac);

  canvasCenterText(s_chrome, LEVEL_NAMES[body], LEVEL_TEXT_Y, 2);
  // El hambre es un indicador, no un sprite (docs/mecanica-comida.md §3):
  // dieciséis combinaciones de estado y hambre serían inasumibles.
  // La debilidad manda sobre el hambre: dice lo mismo y más.
  if (health >= 2)      canvasCenterText(s_chrome, "muy debil", HUNGRY_TEXT_Y, 1);
  else if (health == 1) canvasCenterText(s_chrome, "estoy debil", HUNGRY_TEXT_Y, 1);
  else if (hungry)      canvasCenterText(s_chrome, "tengo hambre", HUNGRY_TEXT_Y, 1);

  char pie[24];
  // Sin móvil, dicho con palabras: sigue funcionando con su recuerdo, y así
  // se entiende por qué la app no refleja lo que se haga ahora.
  snprintf(pie, sizeof(pie), "%s  ichu %d", ble ? "BLE" : "sin movil", food);
  canvasCenterText(s_chrome, pie, BLE_TEXT_Y, 1);
}

// ── La mascota, en color ────────────────────────────────────────────────────
/**
 * ¿Cae este píxel de pantalla sobre la mascota? Si sí, deja su color en `out`.
 *
 * Los sprites son indexados: un byte por píxel con el índice de paleta, y el
 * índice 0 es TRANSPARENTE. Cada cuerpo trae su propia paleta, que es lo que
 * hace que la vizcacha cambie de color al evolucionar.
 */
static inline bool petPixel(const PetDraw &p, int16_t x, int16_t y, uint16_t &out) {
  const int16_t bx = x - p.x, by = y - p.y;
  if (bx < 0 || by < 0) return false;
  const int16_t sx = bx / SPRITE_SCALE, sy = by / SPRITE_SCALE;
  if (sx >= ART_W || sy >= ART_H) return false;

  const ArtStage &st = ART_STAGES[p.body];

  // Corazones primero: van por delante del cuerpo. Sus anclas son de cada
  // etapa (a los lados de SU cabeza) y el importador las deja siempre dentro
  // del lienzo del sprite, así que no hace falta recortar nada aparte.
  if (p.hearts) {
    for (uint8_t i = 0; i < ANIM_HEARTS; i++) {
      if (!(p.hearts & (1 << i))) continue;
      const int16_t hx0 = i == 0 ? st.heartLX : st.heartRX;
      const int16_t hy0 = st.heartYStart -
                          (int16_t)(st.heartYStart - st.heartYTop) * p.heartRise[i] / 255;
      const int16_t hx = sx - hx0, hy = sy - hy0;
      if (hx >= 0 && hy >= 0 && hx < HEART_W && hy < HEART_H &&
          (HEART_BMP[hy] & (0x80 >> hx))) {
        out = TFT_COL_HEART;
        return true;
      }
    }
  }

  // El manojo de ichu, también por delante: sale de la comisura hacia la
  // derecha. Al masticar se desplaza hacia la boca y lo que pasa de la
  // comisura desaparece, así que se ve cómo se lo va metiendo.
  if (p.ichuStep != ICHU_NONE && sx >= st.mouthX) {
    const int16_t shift = (int16_t)p.ichuStep * ART_ICHU_W / EAT_STEPS;
    const int16_t ix = sx - (st.mouthX - shift);
    const int16_t iy = sy - (st.mouthY - ART_ICHU_ANCHOR_Y);
    if (ix >= 0 && iy >= 0 && ix < ART_ICHU_W && iy < ART_ICHU_H) {
      const uint8_t c = ART_ICHU_PX[iy * ART_ICHU_W + ix];
      if (c) {
        out = ART_ICHU_PAL[c];
        return true;
      }
    }
  }

  // La cara: dentro de su rectángulo manda el fotograma de la expresión, que
  // es el MISMO dibujo con ojos y boca cambiados. Fuera, el cuerpo. El huevo
  // no tiene cara (faceW = 0) y expresa el ánimo solo con el movimiento.
  uint8_t idx;
  const int16_t fx = sx - st.faceX, fy = sy - st.faceY;
  if (st.faceW && fx >= 0 && fy >= 0 && fx < st.faceW && fy < st.faceH) {
    // Solo idle tiene parpadeo propio; el segundo fotograma de otros estados
    // (el de la OLED) aquí se queda en el primero.
    uint8_t slot = (p.expr == 0 && p.frame == 1) ? ART_FACE_BLINK : p.expr;
    if (p.eating) slot = p.chewOpen ? ART_FACE_EAT_OPEN : ART_FACE_EAT_CHEW;
    idx = st.face[slot][fy * st.faceW + fx];
  } else {
    idx = st.px[sy * ART_W + sx];
  }
  if (idx == 0) return false;   // transparente: se ve el fondo
  out = p.desat ? desaturate(st.pal[idx], p.desat) : st.pal[idx];
  return true;
}

// ── Volcado al panel ────────────────────────────────────────────────────────
/**
 * Compone y envía un rectángulo: decorado de fondo y mascota encima.
 *
 * La imagen nunca existe entera en RAM. Cada píxel se resuelve aquí, en el
 * momento de mandarlo, por capas: la mascota (sprite indexado), encima del
 * anillo y los textos (lienzo de 1 bit), encima del fondo de la madriguera
 * (80x80 indexado, a x3). Las tres viven en flash o en 7,2 KB de RAM.
 */
static void pushRegion(int16_t x0, int16_t y0, int16_t x1, int16_t y1,
                       const PetDraw &pet, uint16_t fg) {
  if (x0 < 0) x0 = 0;
  if (y0 < 0) y0 = 0;
  if (x1 > TFT_WIDTH - 1)  x1 = TFT_WIDTH - 1;
  if (y1 > TFT_HEIGHT - 1) y1 = TFT_HEIGHT - 1;
  if (x1 < x0 || y1 < y0) return;

  // El panel espera los colores en big-endian. Si se los pasamos en el orden
  // nativo, la librería recorre el buffer intercambiando bytes píxel a píxel;
  // dárselos ya girados nos ahorra ese repaso.
  const uint16_t fgBE = __builtin_bswap16(fg);

  const uint8_t *chrome = s_chrome->getBuffer();
  const int16_t  w      = x1 - x0 + 1;

  tft.startWrite();
  tft.setAddrWindow(x0, y0, w, y1 - y0 + 1);
  for (int16_t y = y0; y <= y1; y++) {
    // Punto del dibujo recto que cae en (x0, y): giro inverso sobre el centro,
    // en Q16. A lo largo de la fila se avanza sumando, sin multiplicar.
    const int32_t dx0 = x0 - CX, dy = y - CY;
    int32_t lxq = ((int32_t)CX << 16) + dx0 * s_rotCos + dy * s_rotSin + (1 << 15);
    int32_t lyq = ((int32_t)CY << 16) - dx0 * s_rotSin + dy * s_rotCos + (1 << 15);
    for (int16_t x = x0; x <= x1; x++, lxq += s_rotCos, lyq -= s_rotSin) {
      const int16_t lx = (int16_t)(lxq >> 16), ly = (int16_t)(lyq >> 16);
      if (lx < 0 || ly < 0 || lx >= TFT_WIDTH || ly >= TFT_HEIGHT) {
        s_line[x - x0] = 0;                                  // fuera del dibujo
        continue;
      }
      const uint8_t *row   = chrome + ly * STRIDE;
      const uint8_t *bgRow = ART_BG_PX + (ly / ART_BG_SCALE) * ART_BG_W;
      uint16_t c;
      if (pet.valid && petPixel(pet, lx, ly, c)) {
        // Despedida: la mascota se funde con lo que tiene detrás.
        if (pet.fade) {
          const uint16_t under = (row[lx >> 3] & (0x80 >> (lx & 7)))
                                     ? fg
                                     : __builtin_bswap16(s_bgPalBE[bgRow[lx / ART_BG_SCALE]]);
          c = mix565(c, under, pet.fade);
        }
        s_line[x - x0] = __builtin_bswap16(c);
      } else if (row[lx >> 3] & (0x80 >> (lx & 7))) {
        s_line[x - x0] = fgBE;                                // anillo y textos
      } else {
        s_line[x - x0] = s_bgPalBE[bgRow[lx / ART_BG_SCALE]];  // la madriguera
      }
    }
    tft.writePixels(s_line, w, true, true);   // true final = ya en big-endian
  }
  tft.endWrite();
}

/**
 * Envía un rectángulo dado en coordenadas del dibujo recto. Con giro, lo que
 * cambia ocupa en pantalla el rectángulo girado: se manda la caja que lo
 * contiene.
 */
static void pushLogical(int16_t x0, int16_t y0, int16_t x1, int16_t y1,
                        const PetDraw &pet, uint16_t fg) {
  if (s_rotDeg == 0) {
    pushRegion(x0, y0, x1, y1, pet, fg);
    return;
  }
  int32_t mnx = INT32_MAX, mny = INT32_MAX, mxx = INT32_MIN, mxy = INT32_MIN;
  const int16_t xs[2] = {x0, x1}, ys[2] = {y0, y1};
  for (int16_t xi : xs) {
    for (int16_t yi : ys) {
      const int32_t dx = xi - CX, dy = yi - CY;
      const int32_t sx = CX + ((dx * s_rotCos - dy * s_rotSin) >> 16);
      const int32_t sy = CY + ((dx * s_rotSin + dy * s_rotCos) >> 16);
      if (sx < mnx) mnx = sx;
      if (sx > mxx) mxx = sx;
      if (sy < mny) mny = sy;
      if (sy > mxy) mxy = sy;
    }
  }
  pushRegion(mnx - 2, mny - 2, mxx + 2, mxy + 2, pet, fg);
}

void displaySetRotation(int deg) {
  applyRotation(deg);
  if (s_rotPrefsOk) s_rotPrefs.putShort("rot", s_rotDeg);
  s_forceFull = true;
  Serial.printf("[TFT] Giro de la imagen: %d grados%s\n", s_rotDeg,
                s_rotPrefsOk ? " (guardado)" : " (sin NVS: se pierde al reiniciar)");
}

int displayGetRotation() { return s_rotDeg; }

/** Color de frente según el ánimo. La emoción se lee antes por el color. */
static uint16_t colorForState(const String &s) {
  if (s.equals("happy") || s.equals("excited")) return TFT_COL_HAPPY;
  if (s.equals("worried"))                      return TFT_COL_WORRIED;
  if (s.equals("sad"))                          return TFT_COL_SAD;
  if (s.equals("level_up"))                     return TFT_COL_LEVEL_UP;
  if (s.equals("sleepy"))                       return TFT_COL_SLEEPY;
  if (s.equals("disconnected"))                 return TFT_COL_DISCONNECTED;
  return TFT_COL_IDLE;
}

// ── Dibujado ────────────────────────────────────────────────────────────────
void displayRender() {
  if (!s_ready) return;
  if (!s_on) return;   // panel apagado: dibujar seria gastar SPI para nada

  const unsigned long now = millis();
  const AnimFrame anim = animationForPet(now);
  const uint8_t   body = anim.body;
  const uint8_t   expr = anim.expr;

  // Destello de subida de nivel: lo hace el PROPIO PANEL con su comando de
  // inversión, no nosotros intercambiando colores. Invertir la paleta en
  // software no cambia ni un bit del lienzo pero sí todo lo que se ve, así que
  // obligaría a reenviar los 240x240 en cada fotograma del destello: medido,
  // 34 ms por frame. Así son dos bytes por SPI y el destello sale gratis.
  //
  // OJO CON EL SENTIDO: el reposo de esta pantalla es INVERSION ENCENDIDA
  // (la secuencia de arranque de la librería acaba en INVON, y sin ella los
  // colores salen complementarios). El destello APAGA la inversión. Mandar
  // aquí `anim.flash` a secas apagaba la inversión en el primer fotograma y
  // dejaba toda la mascota en azul de forma permanente.
  const bool invert = TFT_INVERT_BASE ? !anim.flash : anim.flash;
  if ((int8_t)invert != s_inverted) {
    s_inverted = (int8_t)invert;
    tft.invertDisplay(invert);
  }

  const uint16_t fg = colorForState(g_pet.state);

  // El decorado solo se rehace si cambia algo suyo, no en cada fotograma.
  bool chromeChanged = false;
  if (body != s_chBody || g_pet.xp != s_chXp ||
      (int8_t)g_pet.bleConnected != s_chBle ||
      g_pet.food != s_chFood || (int8_t)g_pet.hungry != s_chHungry ||
      (int8_t)g_pet.health != s_chHealth) {
    rebuildChrome(body, g_pet.xp, g_pet.bleConnected, g_pet.food, g_pet.hungry, g_pet.health);
    chromeChanged = true;
  }

  PetDraw pet;
  pet.x     = CX - (ART_W * SPRITE_SCALE) / 2 + anim.dx * ANIM_SCALE;
  pet.y     = CY - (ART_H * SPRITE_SCALE) / 2 + anim.dy * ANIM_SCALE;
  pet.body  = body;
  pet.expr  = expr;
  pet.frame = anim.exprFrame;
  pet.valid = true;
  pet.hearts = anim.hearts;
  for (uint8_t i = 0; i < ANIM_HEARTS; i++) pet.heartRise[i] = anim.heartRise[i];
  pet.eating   = anim.eating;
  pet.chewOpen = anim.chewOpen;
  pet.ichuStep = anim.ichuStep;
  pet.desat    = anim.desat;
  pet.fade     = anim.fade;

  // Un cambio de color de ánimo repinta todo aunque nada se haya movido: el
  // decorado se dibuja con ese color y sus bits no cambian.
  const bool full = s_forceFull || chromeChanged || fg != s_lastFg;
  s_lastFg    = fg;
  s_forceFull = false;

  const int16_t SPR = ART_W * SPRITE_SCALE;

  if (full) {
    pushRegion(0, 0, TFT_WIDTH - 1, TFT_HEIGHT - 1, pet, fg);
  } else {
    // Solo se reenvía la caja que engloba a la mascota antes y después: lo
    // que deja atrás hay que taparlo con el decorado, y lo nuevo, pintarlo.
    // Los corazones caen siempre dentro de esta caja (el importador ancla
    // cada uno dentro del lienzo del sprite), así que no hace falta margen.
    int16_t x0 = pet.x, y0 = pet.y;
    int16_t x1 = pet.x + SPR - 1, y1 = pet.y + SPR - 1;
    if (s_prevPet.valid) {
      if (s_prevPet.x < x0) x0 = s_prevPet.x;
      if (s_prevPet.y < y0) y0 = s_prevPet.y;
      if (s_prevPet.x + SPR - 1 > x1) x1 = s_prevPet.x + SPR - 1;
      if (s_prevPet.y + SPR - 1 > y1) y1 = s_prevPet.y + SPR - 1;
    }
    pushLogical(x0, y0, x1, y1, pet, fg);
  }

  s_prevPet = pet;
}

// ── Diagnóstico ─────────────────────────────────────────────────────────────
// El sondeo del bus no tiene equivalente aquí: se explica en vez de callar,
// porque el comando `scan` sigue existiendo en la consola.
static void printNoBusProbe() {
  Serial.println(F("[TFT] La GC9A01 va por SPI y no responde a sondeos:"));
  Serial.println(F("[TFT] no hay 'scan' que valga. Usa 'test' para ver si pinta."));
}

void displayScan(int sda, int scl) {
  (void)sda;
  (void)scl;
  printNoBusProbe();
}

void displayWatch(int sda, int scl) {
  (void)sda;
  (void)scl;
  printNoBusProbe();
}

void displayHardwareTest(uint32_t spiHz) {
  if (!s_ready) {
    Serial.println(F("[TEST] La pantalla no se inicializo."));
    return;
  }

  if (spiHz) {
    // Reejecuta la secuencia de arranque del controlador al nuevo reloj.
    Serial.printf("[TEST] Reiniciando el enlace a %lu MHz\n", spiHz / 1000000UL);
    tft.begin(spiHz);
    tft.setRotation(0);
    s_forceFull = true;
    s_inverted  = -1;   // el arranque deja la inversión en su valor por defecto
  }

  // El arranque de la libreria deja INVON; hay que respetarlo tambien aqui o
  // las barras saldrian en su color complementario y el diagnostico mentiria.
  tft.invertDisplay(TFT_INVERT_BASE ? true : false);
  s_inverted = TFT_INVERT_BASE ? 1 : 0;

  // Despertar el panel ANTES de dibujar. Tras 5 min de inactividad el gestor
  // de energia lo deja en reposo, y sin esto el diagnostico pintaria sobre un
  // controlador dormido: no se veria nada y parecaria un fallo de cableado.
  if (!s_on) {
    Serial.println(F("[TEST] El panel estaba en reposo; despertandolo."));
    displaySetOn(true);
  }

  Serial.println(F("[TEST] Barras, 5 segundos. De ARRIBA a ABAJO deben salir:"));
  Serial.println(F("[TEST]   1 ROJO   2 VERDE   3 AZUL   4 BLANCO   5 crema   6 ambar"));
  Serial.println(F("[TEST] Lo que veas te dice donde mirar:"));
  Serial.println(F("[TEST]   Nada en pantalla        -> alimentacion, o CS/DC/RST mal."));
  Serial.println(F("[TEST]   Blanco o ruido          -> MOSI/SCK mal, o reloj SPI alto."));
  Serial.println(F("[TEST]   Rojo y azul cambiados   -> el modulo es RGB, no BGR."));
  Serial.println(F("[TEST]   Todo en su complementario (rojo->cian, blanco->negro)"));
  Serial.println(F("[TEST]                           -> pon TFT_INVERT_BASE a 0."));

#if defined(PIN_TFT_BL)
  backlightWrite(0xFF);
#endif
  // Las tres primarias puras van primero: son las unicas que delatan de un
  // vistazo un orden de color equivocado. Con solo tonos tierra, un rojo y un
  // azul intercambiados pueden pasar por "colores un poco raros".
  const uint16_t bars[] = {0xF800, 0x07E0, 0x001F, 0xFFFF,
                           TFT_COL_IDLE, TFT_COL_HAPPY};
  const int16_t n = sizeof(bars) / sizeof(bars[0]);
  for (int16_t i = 0; i < n; i++) {
    tft.fillRect(0, i * (TFT_HEIGHT / n), TFT_WIDTH, TFT_HEIGHT / n, bars[i]);
  }
  delay(5000);

#if defined(PIN_TFT_BL)
  backlightWrite(s_brightness);
#endif
  tft.fillScreen(TFT_COL_BG);
  s_forceFull = true;          // el lienzo guardado ya no refleja lo que se ve
  g_pet.needsRedraw = true;
  Serial.println(F("[TEST] Fin. Vuelvo al contenido normal."));
}

#endif   // VIZKA_DISPLAY_GC9A01
