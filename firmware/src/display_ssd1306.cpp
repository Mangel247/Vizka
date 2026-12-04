// ── Implementación para la OLED SSD1306 128x64 (I2C) ────────────────────────
// Solo se compila si NO está definida VIZKA_DISPLAY_GC9A01 (ver platformio.ini).
// La alternativa es src/display_gc9a01.cpp; ambas cumplen display_manager.h.
#include "config.h"

#if !defined(VIZKA_DISPLAY_GC9A01)

#include "display_manager.h"

#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>
#include <Wire.h>

#include "pet_state.h"
#include "animation.h"
#include "sprites.h"

static Adafruit_SSD1306 display(OLED_WIDTH, OLED_HEIGHT, &Wire, -1);
static bool    s_ready = false;
static uint8_t s_addr  = 0;   // 0 = no se encontró pantalla
static bool    s_on    = true;

bool    displayIsReady() { return s_ready; }

// El giro libre es cosa de la pantalla redonda; la OLED va siempre recta.
void displaySetRotation(int) { Serial.println(F("[OLED] El giro solo existe en la GC9A01")); }
int  displayGetRotation() { return 0; }
uint8_t displayAddress() { return s_addr; }

// ── Sondeo del bus ──────────────────────────────────────────────────────────
// Adafruit_SSD1306::begin() NO comprueba que la pantalla exista (solo falla si
// no hay memoria), así que verificamos el bus nosotros.
static bool i2cProbe(uint8_t addr) {
  Wire.beginTransmission(addr);
  return Wire.endTransmission() == 0;   // 0 = el dispositivo respondió (ACK)
}

// Sondea cada dirección UNA sola vez y guarda el resultado: repetir sondas
// sobre un bus vacío acaba devolviendo falsos positivos.
void displayScan(int sda, int scl) {
  Wire.end();
  Wire.begin(sda, scl);
  delay(50);                            // el SSD1306 tarda en despertar

  s_addr = 0;
  Serial.printf("[I2C] Escaneando bus (SDA=%d SCL=%d)...\n", sda, scl);
  int found = 0;
  for (uint8_t a = 1; a < 127; a++) {
    if (i2cProbe(a)) {
      Serial.printf("[I2C]   dispositivo en 0x%02X\n", a);
      if (a == 0x3C || a == 0x3D) s_addr = a;   // direcciones del SSD1306
      found++;
    }
  }
  if (found == 0) {
    Serial.println(F("[I2C]   NINGUN dispositivo encontrado."));
    Serial.println(F("[I2C]   Revisa: alimentacion (3V3/GND), SDA/SCL intercambiados,"));
    Serial.println(F("[I2C]   soldaduras del modulo, y que los pines sean los correctos."));
    Serial.println(F("[I2C]   Puedes probar otros pines sin recompilar: scan <sda> <scl>"));
  }
}

// Comandos crudos al SSD1306. Declarado aqui porque lo usan tanto el control
// de energia como el diagnostico.
static bool ssd1306Cmd(uint8_t c);

// ── Inicialización ──────────────────────────────────────────────────────────
static bool openDisplay() {
  if (s_addr == 0) {
    Serial.println(F("[OLED] No hay pantalla en el bus: sigo sin ella."));
    s_ready = false;
    return false;
  }
  // periphBegin=false porque Wire.begin() ya se hizo con nuestros pines.
  s_ready = display.begin(SSD1306_SWITCHCAPVCC, s_addr, true, false);
  Serial.printf("[OLED] %s en 0x%02X\n", s_ready ? "Inicializada" : "Fallo al inicializar", s_addr);
  if (s_ready) {
    display.clearDisplay();
    display.display();
  }
  return s_ready;
}

void displayPrintPins() {
  Serial.printf("[OLED] SSD1306 128x64 I2C  SDA=%d SCL=%d\n", PIN_I2C_SDA, PIN_I2C_SCL);
}

bool displayInit(int sda, int scl) {
  displayScan(sda, scl);
  return openDisplay();
}

// ── Dibujado ────────────────────────────────────────────────────────────────
// Nombres de los niveles, para la barra superior.
static const char *LEVEL_NAMES[] = {"Huevo", "Cria", "Joven", "Adulto", "Sabio"};

bool displayIsOn() { return s_on; }

void displaySetOn(bool on) {
  if (!s_ready || on == s_on) return;
  // 0xAF enciende el panel, 0xAE lo apaga. Apagado el controlador conserva
  // la RAM de video, asi que al volver reaparece lo ultimo dibujado.
  ssd1306Cmd(on ? 0xAF : 0xAE);
  s_on = on;
}

void displaySetContrast(uint8_t value) {
  if (!s_ready) return;
  ssd1306Cmd(0x81);
  ssd1306Cmd(value);
}

void displayRender() {
  if (!s_ready) return;   // sin pantalla, el estado se sigue viendo por Serial
  if (!s_on) return;      // panel apagado: dibujar seria gastar I2C para nada

  display.clearDisplay();
  display.setTextColor(SSD1306_WHITE);
  display.setTextSize(1);

  const unsigned long now = millis();
  const AnimFrame anim = animationForPet(now);
  const uint8_t body = anim.body;
  // Comiendo: la OLED no tiene caras de comer propias. La boca abierta de
  // «excited» y la cerrada y contenta de «happy», alternadas, se leen igual
  // como masticar.
  const uint8_t expr = !anim.eating ? anim.expr
                       : expressionIndexFor(anim.chewOpen ? "excited" : "happy");

  // El destello de subida de nivel invierte toda la pantalla: es barato y se
  // nota muchisimo mas que cualquier cambio de sprite.
  display.invertDisplay(anim.flash);

  // ── Barra superior: nivel (o debilidad) y conexión ────────────────────────
  // Débil, el aviso ocupa el sitio del nombre de la etapa: en la redonda va
  // en texto bajo la mascota, y aquí, solo con el movimiento más lento, no se
  // entendía. «muy debil» llega justo hasta el contador de ichu.
  display.setCursor(g_pet.health >= 2 ? 1 : 2, 0);
  if (g_pet.health >= 2)      display.print(F("muy debil"));
  else if (g_pet.health == 1) display.print(F("debil"));
  else                        display.print(LEVEL_NAMES[body]);
  display.setCursor(OLED_WIDTH - 22, 0);
  display.print(g_pet.bleConnected ? F("BLE") : F("---"));

  // Manojos de ichu en el centro; con hambre, un "!" detrás. En 128 px no cabe
  // la palabra, y un asterisco es lo más parecido a un manojo en esta fuente.
  display.setCursor(56, 0);
  display.print('*');
  display.print(g_pet.food);
  if (g_pet.hungry) display.print('!');

  // ── La mascota, centrada y con el movimiento del estado ───────────────────
  const int spriteX = (OLED_WIDTH - SPRITE_BODY_W) / 2 + anim.dx;
  const int spriteY = 12 + anim.dy;

  // Despedida: en monocromo no hay fundido; en la segunda mitad parpadea,
  // cada vez más a menudo invisible, mientras sube.
  const bool ghostHidden = anim.fade > 128 && ((millis() / 120) % 2 == 0);
  if (!ghostHidden)
  display.drawBitmap(spriteX, spriteY, SPRITE_BODIES[body].bmp,
                     SPRITE_BODY_W, SPRITE_BODY_H, SSD1306_WHITE);

  // La expresión se superpone en el hueco que declara cada cuerpo.
  const unsigned char *face = (anim.exprFrame == 1 && SPRITE_EXPRESSIONS[expr].f1)
                                  ? SPRITE_EXPRESSIONS[expr].f1
                                  : SPRITE_EXPRESSIONS[expr].f0;
  if (!ghostHidden)
  display.drawBitmap(spriteX + SPRITE_BODIES[body].faceX,
                     spriteY + SPRITE_BODIES[body].faceY,
                     face, SPRITE_EXPR_W, SPRITE_EXPR_H, SSD1306_WHITE);

  // ── Manojo de ichu ────────────────────────────────────────────────────────
  // Sale de la comisura (abajo a la derecha de la cara) y se va metiendo en la
  // boca: lo que pasa de la comisura no se pinta. Con contorno negro, como los
  // corazones, porque blanco sobre el cuerpo blanco no se vería.
  if (anim.ichuStep != ICHU_NONE) {
    const int mouthX = spriteX + SPRITE_BODIES[body].faceX + SPRITE_EXPR_W / 2 + 2;
    const int mouthY = spriteY + SPRITE_BODIES[body].faceY + SPRITE_EXPR_H - 3;
    const int x0 = mouthX - anim.ichuStep * ICHU_OLED_W / EAT_STEPS;
    const int y0 = mouthY - ICHU_OLED_H / 2;
    for (uint8_t pass = 0; pass < 2; pass++) {       // 0 = contorno, 1 = paja
      for (uint8_t y = 0; y < ICHU_OLED_H; y++) {
        for (uint8_t x = 0; x < ICHU_OLED_W; x++) {
          if (!(ICHU_OLED_BMP[y][x >> 3] & (0x80 >> (x & 7)))) continue;
          const int px = x0 + x, py = y0 + y;
          if (px < mouthX) continue;
          if (pass == 0) {
            display.drawPixel(px - 1, py, SSD1306_BLACK);
            display.drawPixel(px + 1, py, SSD1306_BLACK);
            display.drawPixel(px, py - 1, SSD1306_BLACK);
            display.drawPixel(px, py + 1, SSD1306_BLACK);
          } else {
            display.drawPixel(px, py, SSD1306_WHITE);
          }
        }
      }
    }
  }

  // ── Corazones de la caricia ───────────────────────────────────────────────
  // En monocromo, un corazón blanco sobre el cuerpo blanco desaparecería: se
  // le pinta primero un contorno negro corriéndolo un píxel en cada dirección.
  // Posiciones en píxeles del sprite de 48x48: esquinas altas, libres de
  // cuerpo en todas las etapas. Suben desde la altura de la cabeza hasta
  // asomar un poco por encima del sprite.
  static const int8_t HX[ANIM_HEARTS] = {1, 40};
  static const int8_t HY_START = 14, HY_TOP = -4;
  for (uint8_t i = 0; i < ANIM_HEARTS; i++) {
    if (!(anim.hearts & (1 << i))) continue;
    const int hx = spriteX + HX[i];
    const int hy = spriteY + HY_START - (HY_START - HY_TOP) * anim.heartRise[i] / 255;
    static const int8_t OFF[4][2] = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
    for (auto &o : OFF) {
      display.drawBitmap(hx + o[0], hy + o[1], HEART_BMP, HEART_W, HEART_H, SSD1306_BLACK);
    }
    display.drawBitmap(hx, hy, HEART_BMP, HEART_W, HEART_H, SSD1306_WHITE);
  }

  // ── Barra de XP al pie ────────────────────────────────────────────────────
  // Progreso dentro del nivel actual, no absoluto: así siempre avanza algo.
  long lo = LEVEL_XP_MIN[body], hi = LEVEL_XP_MAX[body];   // pet_state.h
  long clamped = g_pet.xp < lo ? lo : (g_pet.xp > hi ? hi : g_pet.xp);
  int filled = hi > lo ? (int)((clamped - lo) * (OLED_WIDTH - 4) / (hi - lo)) : 0;

  display.drawRect(1, OLED_HEIGHT - 5, OLED_WIDTH - 2, 4, SSD1306_WHITE);
  if (filled > 0) display.fillRect(2, OLED_HEIGHT - 4, filled, 2, SSD1306_WHITE);

  display.display();
}

// ── Diagnóstico ─────────────────────────────────────────────────────────────
// Sondeo continuo para cazar contactos intermitentes. Reinicia el bus en cada
// pasada para que el periférico no arrastre estados raros entre sondas.
void displayWatch(int sda, int scl) {
  Serial.printf("[WATCH] Vigilando 0x3C/0x3D en SDA=%d SCL=%d durante 30s.\n", sda, scl);
  Serial.println(F("[WATCH] Mueve los cables UNO A UNO y mira cuando aparece/desaparece."));
  Serial.println(F("[WATCH] El cable que provoque el cambio es el que falla."));

  int last = -1;                        // -1 = aún sin medir
  unsigned long end = millis() + 30000;
  while (millis() < end) {
    Wire.end();
    Wire.begin(sda, scl);
    delay(20);
    int now = i2cProbe(0x3C) ? 0x3C : (i2cProbe(0x3D) ? 0x3D : 0);
    if (now != last) {
      if (now) Serial.printf("[WATCH] %6lus  APARECE en 0x%02X\n", millis() / 1000, now);
      else     Serial.printf("[WATCH] %6lus  se pierde\n", millis() / 1000);
      last = now;
    }
    delay(300);
  }
  Serial.println(F("[WATCH] Fin."));
  s_addr = last > 0 ? (uint8_t)last : 0;
  openDisplay();
}

// Envía comandos crudos al SSD1306, sin pasar por Adafruit_GFX, para distinguir
// "la pantalla no funciona" de "no estamos dibujando bien".
static bool ssd1306Cmd(uint8_t c) {
  Wire.beginTransmission(s_addr);
  Wire.write(0x00);                     // Co=0, D/C=0 -> flujo de comandos
  Wire.write(c);
  return Wire.endTransmission() == 0;
}

void displayHardwareTest(uint32_t spiHz) {
  (void)spiHz;                            // la OLED va por I2C: no aplica
  if (s_addr == 0) {
    Serial.println(F("[TEST] No hay pantalla detectada. Ejecuta 'scan' primero."));
    return;
  }
  Serial.printf("[TEST] Pantalla en 0x%02X (init previo: %s)\n",
                s_addr, s_ready ? "ok" : "fallo");

  // 0x8D/0x14: bomba de carga interna. Sin ella el panel no se ilumina aunque
  // el chip responda por I2C: es la causa mas comun de "responde pero negro".
  Serial.printf("[TEST] bomba de carga ... %s\n",
                (ssd1306Cmd(0x8D) && ssd1306Cmd(0x14)) ? "ok" : "FALLO I2C");
  Serial.printf("[TEST] contraste al maximo ... %s\n",
                (ssd1306Cmd(0x81) && ssd1306Cmd(0xFF)) ? "ok" : "FALLO I2C");
  Serial.printf("[TEST] encender panel ... %s\n", ssd1306Cmd(0xAF) ? "ok" : "FALLO I2C");

  // 0xA5 = "entire display ON": ilumina TODOS los pixeles ignorando la RAM.
  Serial.printf("[TEST] TODOS los pixeles ON ... %s\n", ssd1306Cmd(0xA5) ? "ok" : "FALLO I2C");
  Serial.println(F("[TEST] >>> MIRA LA PANTALLA AHORA (5 segundos) <<<"));
  Serial.println(F("[TEST]     Si sigue apagada -> problema de hardware/alimentacion."));
  Serial.println(F("[TEST]     Si se ilumina    -> el panel va bien, fallo al dibujar."));
  delay(5000);

  ssd1306Cmd(0xA4);                     // volver a mostrar el contenido de la RAM
  Serial.println(F("[TEST] Fin. Vuelvo al contenido normal."));
  g_pet.needsRedraw = true;
}

#endif   // !VIZKA_DISPLAY_GC9A01
