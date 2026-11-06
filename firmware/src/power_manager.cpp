#include "power_manager.h"

#include <esp_sleep.h>

#include "buzzer.h"
#include "config.h"
#include "display_manager.h"
#include "pet_state.h"

#if defined(ESP32)
#include <esp32-hal-cpu.h>
#endif

static PowerLevel s_level = PowerLevel::ACTIVE;
static unsigned long s_lastActivityMs = 0;
static unsigned long s_disconnectedSinceMs = 0;

void powerInit() {
  // Bajar de 160 a 80 MHz. Este firmware solo dibuja en una OLED y atiende
  // BLE: no hay nada que justifique el doble de reloj. Por debajo de 80 MHz
  // la pila BLE empieza a dar problemas, así que 80 es el suelo seguro.
  setCpuFrequencyMhz(CPU_FREQ_MHZ);
  Serial.printf("[PWR] CPU a %d MHz\n", getCpuFrequencyMhz());

  s_lastActivityMs = millis();
  s_disconnectedSinceMs = millis();
  s_level = PowerLevel::ACTIVE;
}

void powerNoteActivity() {
  s_lastActivityMs = millis();
  if (s_level != PowerLevel::ACTIVE) {
    displaySetOn(true);
    displaySetContrast(OLED_CONTRAST_FULL);
    s_level = PowerLevel::ACTIVE;
    g_pet.needsRedraw = true;
    Serial.println(F("[PWR] Despierta: vuelve a ACTIVE"));
  }
}

PowerLevel powerCurrentLevel() { return s_level; }

/**
 * Deep sleep: se pierde el contexto y al despertar el chip arranca desde
 * setup(). Solo se entra si NO hay móvil conectado, porque este modo tumba
 * la conexión BLE (TRM tabla 9.3-2: BT solo despierta desde light-sleep).
 */
static void enterDeepSleep() {
  Serial.println(F("[PWR] Sin conexion prolongada: entrando en deep sleep."));
  Serial.printf("[PWR] Despertara en %d s, o al tocar el sensor.\n", POWER_WAKE_INTERVAL_S);
  Serial.flush();

  displaySetOn(false);
  // Cortar el PWM antes de dormir: si el buzzer se quedase a medias, el pin
  // conservaria su nivel y el piezo se iria a dormir chillando.
  buzzerStop();

  // Despertar por tiempo, para volver a anunciarse periodicamente.
  esp_sleep_enable_timer_wakeup((uint64_t)POWER_WAKE_INTERVAL_S * 1000000ULL);

  // Y por toque del usuario. El C3 puede despertar de deep sleep con GPIO
  // normales (0-5); el S3 usa otro mecanismo, asi que se guarda por chip.
#if defined(CONFIG_IDF_TARGET_ESP32C3)
  esp_deep_sleep_enable_gpio_wakeup(1ULL << PIN_TOUCH, ESP_GPIO_WAKEUP_GPIO_HIGH);
#elif defined(CONFIG_IDF_TARGET_ESP32S3)
  esp_sleep_enable_ext1_wakeup(1ULL << PIN_TOUCH, ESP_EXT1_WAKEUP_ANY_HIGH);
#endif

  esp_deep_sleep_start();   // no retorna
}

bool powerSleepNow() {
  if (g_pet.bleConnected) {
    Serial.println(F("[PWR] Con movil conectado no se duerme: desconecta la app primero."));
    return false;
  }
  if (g_pet.pendingDirty || g_pet.cacheDirty) {
    Serial.println(F("[PWR] El recuerdo aun no esta guardado: espera 30 s y repite."));
    return false;
  }
  enterDeepSleep();
  return true;   // no se llega: el chip arranca de nuevo desde setup()
}

void powerTick() {
  const unsigned long now = millis();

  // Mientras haya móvil conectado nunca se duerme del todo: el usuario podría
  // estar en plena sesión de estudio y la mascota debe seguir reaccionando.
  if (g_pet.bleConnected) {
    s_disconnectedSinceMs = now;
  }

  const unsigned long idle = now - s_lastActivityMs;
  const unsigned long offline = now - s_disconnectedSinceMs;

  // Deep sleep solo tras mucho tiempo SIN conexión.
  if (!g_pet.bleConnected && offline >= POWER_DEEP_SLEEP_MS) {
    s_level = PowerLevel::DEEP_SLEEP;
    enterDeepSleep();
    return;
  }

  if (idle >= POWER_SCREEN_OFF_MS) {
    if (s_level != PowerLevel::SCREEN_OFF) {
      s_level = PowerLevel::SCREEN_OFF;
      displaySetOn(false);
      Serial.println(F("[PWR] Pantalla apagada por inactividad"));
    }
    return;
  }

  if (idle >= POWER_DIM_MS) {
    if (s_level != PowerLevel::DIM) {
      s_level = PowerLevel::DIM;
      displaySetContrast(OLED_CONTRAST_DIM);
      Serial.println(F("[PWR] Pantalla atenuada"));
    }
    return;
  }
}

void powerPrintStatus() {
  const char *name = "?";
  switch (s_level) {
    case PowerLevel::ACTIVE:     name = "ACTIVE"; break;
    case PowerLevel::DIM:        name = "DIM"; break;
    case PowerLevel::SCREEN_OFF: name = "SCREEN_OFF"; break;
    case PowerLevel::DEEP_SLEEP: name = "DEEP_SLEEP"; break;
  }
  Serial.printf("[PWR] nivel=%s cpu=%dMHz inactivo=%lus sin_ble=%lus\n",
                name, getCpuFrequencyMhz(),
                (millis() - s_lastActivityMs) / 1000,
                g_pet.bleConnected ? 0UL : (millis() - s_disconnectedSinceMs) / 1000);
}
