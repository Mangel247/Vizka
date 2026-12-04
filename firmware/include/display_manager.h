// ── Vizka · Gestor de pantalla ────────────────────────────────────────────
// Interfaz única para las DOS pantallas del proyecto. Nadie fuera de aquí
// toca un driver concreto. La implementación se elige al compilar, con la
// bandera VIZKA_DISPLAY_GC9A01 de platformio.ini:
//
//   definida     -> src/display_gc9a01.cpp   GC9A01 redonda 240x240 (SPI)
//   sin definir  -> src/display_ssd1306.cpp  OLED SSD1306 128x64    (I2C)
//
// Que esta interfaz no cambiara al añadir la pantalla redonda fue el objetivo:
// power_manager, main y la consola no saben cuál está montada.
#pragma once

#include <Arduino.h>

// Prepara la pantalla y devuelve si quedó operativa. El resto del firmware
// funciona igual aunque no haya pantalla.
//
// `sda`/`scl` solo los usa la OLED, que va por I2C; la GC9A01 los ignora. Se
// mantienen en la firma para que el comando `scan` de la consola —pensado
// para cazar cables sueltos del bus I2C— siga compilando con las dos.
bool displayInit(int sda, int scl);

/** Escribe en Serial el cableado que espera la pantalla compilada. */
void displayPrintPins();

// Redibuja la interfaz con el contenido actual de g_pet. No hace nada si no
// hay pantalla detectada.
void displayRender();

// Giro de la imagen, en grados (positivo = horario), para un módulo montado
// torcido. Se guarda en NVS. Solo la GC9A01; en la OLED no hace nada.
void displaySetRotation(int deg);
int  displayGetRotation();

bool    displayIsReady();
uint8_t displayAddress();   // 0 si no se encontró ninguna

// ── Ahorro de energía ───────────────────────────────────────────────────────
// La pantalla es el mayor consumidor del montaje, muy por encima del propio
// chip en reposo: en la OLED por los pixeles encendidos (~20 mA), en la
// GC9A01 por la retroiluminación, que va encendida siempre.

/** Enciende o apaga el panel. Es el mayor ahorro posible en las dos. */
void displaySetOn(bool on);

/**
 * Intensidad, 0x00-0xFF. En la OLED es el contraste del SSD1306; en la
 * GC9A01, el duty de la retroiluminación. Atenuar ahorra en las dos.
 */
void displaySetContrast(uint8_t value);

/** ¿Esta el panel encendido? Sirve para no gastar I2C dibujando a ciegas. */
bool displayIsOn();

// ── Diagnóstico (expuesto por la consola Serial) ────────────────────────────
void displayScan(int sda, int scl);        // escaneo puntual del bus
void displayWatch(int sda, int scl);       // sondeo continuo 30 s: cables sueltos

/**
 * Prueba visual: enciende la pantalla con un patrón inconfundible 5 s.
 *
 * @param spiHz si es distinto de 0, reinicia el enlace a esa velocidad antes
 *   de dibujar. Sirve para descartar problemas de integridad de señal sin
 *   recompilar: si a 10 MHz se ve y a 40 no, el cableado no da para 40.
 *   La OLED lo ignora, que va por I2C.
 */
void displayHardwareTest(uint32_t spiHz = 0);
