// ── Vizka · Firmware ESP32-C3 ─────────────────────────────────────────────
// Punto de entrada: solo arranca los módulos y ejecuta el bucle principal.
// La lógica vive en:
//   pet_state.*       estado compartido de la mascota
//   command_parser.*  interpreta el JSON del protocolo (BLE y Serial)
//   display_manager.* pantalla OLED y diagnóstico I2C
//   ble_server.*      periférico BLE
//   serial_console.*  consola de pruebas por Serial
//   buzzer.*          melodías por PWM (no bloqueantes)
//   feed_button.*     botón de alimentar (avisa a la app por BLE)

#include <Arduino.h>

#include "audio_i2s.h"
#include "ble_server.h"
#include "buzzer.h"
#include "config.h"
#include "animation.h"
#include "display_manager.h"
#include "feed_button.h"
#include "offline_store.h"
#include "pet_state.h"
#include "power_manager.h"
#include "serial_console.h"
#include "touch_input.h"

void setup() {
#if defined(VIZKA_AUDIO_I2S)
  // Antes que nada: con los pines del amplificador al aire, el altavoz saca
  // la interferencia del SPI de la pantalla durante todo el arranque.
  audioI2sQuietPins();
#endif
  Serial.begin(SERIAL_BAUD);
  delay(300);

  // Solo ASCII en Serial: los terminales no siempre decodifican UTF-8.
  Serial.println(F("\n== Vizka firmware - modulo 1 =="));
#if defined(CONFIG_IDF_TARGET_ESP32S3)
  Serial.println(F("[HW] Placa: ESP32-S3 (desarrollo)"));
#elif defined(CONFIG_IDF_TARGET_ESP32C3)
  Serial.println(F("[HW] Placa: ESP32-C3 (objetivo)"));
#endif
  // El cableado que se imprime depende de la pantalla compilada: cada
  // implementacion declara el suyo.
  displayPrintPins();

  // El recuerdo antes del primer dibujo: que arranque con su etapa, no en huevo.
  offlineInit();

  // Seguimos aunque no haya pantalla: el BLE funciona igual.
  displayInit(PIN_I2C_SDA, PIN_I2C_SCL);
  powerInit();
  // Después de powerInit a propósito: el LEDC deriva su reloj del de la CPU y
  // conviene configurarlo con la frecuencia definitiva ya puesta.
  buzzerInit();
  touchInit();
  feedInit();
  bleInit();

  Serial.println(F("[SER] Consola de pruebas lista: escribe 'help' + Enter"));
  g_pet.needsRedraw = true;
  buzzerPlay(Melody::BOOT);   // señal audible de que arrancó, útil sin pantalla
}

void loop() {
  serialConsolePoll();

  touchTick();   // antes de powerTick: una caricia despierta la pantalla
  feedTick();    // idem con el botón de comer
  offlineTick(); // guarda el recuerdo y sincroniza lo comido sin móvil
  bleTick();     // corta el enlace si la app lleva 90 s muda
  buzzerTick();
  powerTick();

  // La animacion solo corre con la pantalla en plena actividad: animar con el
  // panel atenuado o apagado gastaria CPU y bus I2C sin que nadie lo vea.
  if (powerCurrentLevel() == PowerLevel::ACTIVE) {
    const unsigned long now = millis();
    if (animationChanged(animationForPet(now))) {
      g_pet.needsRedraw = true;
    }
  }

  if (g_pet.needsRedraw) {
    g_pet.needsRedraw = false;
    displayRender();
  }
  // 40 ms de techo (~25 fps): mas no se aprecia y carga el bus I2C. Pero con
  // una melodia sonando hay que mirar el reloj mucho mas a menudo: las notas
  // duran 50-300 ms y con pasos de 40 ms el ritmo saldria cuantizado y sonaria
  // a otra melodia. El coste solo se paga durante el segundo que dura.
  delay(buzzerIsPlaying() ? BUZZER_LOOP_DELAY_MS : 40);
}
