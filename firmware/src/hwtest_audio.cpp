// ── Vizka · Prueba de hardware del amplificador MAX98357A ───────────────────
// Programa AISLADO: no forma parte del firmware normal. Solo se compila en los
// entornos *-audiotest de platformio.ini, y sirve para comprobar el cableado
// del amplificador y el altavoz antes de escribir el modulo de audio de verdad.
//
// Al arrancar repite en bucle: tono de 440 Hz, escala, barrido de 200 a
// 4000 Hz y dos segundos de silencio. Por Serial, un digito 0-9 cambia el
// volumen (0 = silencio). Empieza bajo a proposito: los altavoces de movil
// son de 0,5-1 W y se fuerzan facil.
#include <Arduino.h>
#include <driver/i2s.h>

#if defined(CONFIG_IDF_TARGET_ESP32S3)
  static const int PIN_BCLK = 15, PIN_LRC = 16, PIN_DIN = 17;
#else
  static const int PIN_BCLK = 4, PIN_LRC = 1, PIN_DIN = 20;
#endif

static const int SAMPLE_RATE = 22050;
static const i2s_port_t PORT = I2S_NUM_0;

static volatile int s_volume = 2;          // 0-9, cada paso ~10 % del maximo
static int16_t s_sine[256];
static int16_t s_buf[256 * 2];             // estereo: el MAX promedia L y R

static void pollSerial() {
  while (Serial.available()) {
    char c = (char)Serial.read();
    if (c >= '0' && c <= '9') {
      s_volume = c - '0';
      Serial.printf("[AUD] volumen %d/9\n", s_volume);
    }
  }
}

// Toca `ms` milisegundos de una frecuencia; freqEnd != freq hace un barrido.
static void play(float freq, float freqEnd, uint32_t ms) {
  static uint32_t phase = 0;               // 24.8 en punto fijo sobre la tabla
  const uint32_t totalFrames = (uint32_t)SAMPLE_RATE * ms / 1000;
  uint32_t done = 0;
  while (done < totalFrames) {
    pollSerial();
    const int n = min<uint32_t>(256, totalFrames - done);
    for (int i = 0; i < n; i++) {
      const float f = freq + (freqEnd - freq) * (float)(done + i) / totalFrames;
      const uint32_t step = (uint32_t)(f * 256.0f * 256.0f / SAMPLE_RATE);
      int32_t v = (freq > 0) ? (int32_t)s_sine[(phase >> 8) & 0xFF] * s_volume / 9 : 0;
      phase += step;
      s_buf[2 * i] = s_buf[2 * i + 1] = (int16_t)v;
    }
    size_t written;
    i2s_write(PORT, s_buf, n * 2 * sizeof(int16_t), &written, portMAX_DELAY);
    done += n;
  }
}

void setup() {
  Serial.begin(115200);
  delay(300);
  Serial.println(F("\n== Vizka - prueba del MAX98357A =="));
  Serial.printf("[AUD] BCLK=%d LRC=%d DIN=%d  %d Hz\n", PIN_BCLK, PIN_LRC, PIN_DIN, SAMPLE_RATE);
  Serial.println(F("[AUD] Escribe 0-9 + Enter para el volumen (0 = silencio)"));

  // Amplitud maxima al 50 % del rango: incluso con volumen 9 queda margen y
  // no se recorta la onda, que en un altavoz pequeno suena a chasquido.
  for (int i = 0; i < 256; i++) s_sine[i] = (int16_t)(16000 * sinf(2 * PI * i / 256));

  i2s_config_t cfg = {};
  cfg.mode                 = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_TX);
  cfg.sample_rate          = SAMPLE_RATE;
  cfg.bits_per_sample      = I2S_BITS_PER_SAMPLE_16BIT;
  cfg.channel_format       = I2S_CHANNEL_FMT_RIGHT_LEFT;
  cfg.communication_format = I2S_COMM_FORMAT_STAND_I2S;
  cfg.dma_buf_count        = 6;
  cfg.dma_buf_len          = 256;
  cfg.tx_desc_auto_clear   = true;      // silencio si el bucle se retrasa

  i2s_pin_config_t pins = {};
  pins.mck_io_num   = I2S_PIN_NO_CHANGE;
  pins.bck_io_num   = PIN_BCLK;
  pins.ws_io_num    = PIN_LRC;
  pins.data_out_num = PIN_DIN;
  pins.data_in_num  = I2S_PIN_NO_CHANGE;

  esp_err_t e1 = i2s_driver_install(PORT, &cfg, 0, nullptr);
  esp_err_t e2 = i2s_set_pin(PORT, &pins);
  Serial.printf("[AUD] driver=%s pines=%s\n", esp_err_to_name(e1), esp_err_to_name(e2));
}

void loop() {
  static const float SCALE[] = {523, 587, 659, 698, 784, 880, 988, 1047};
  Serial.printf("[AUD] tono 440 Hz (volumen %d/9)\n", s_volume);
  play(440, 440, 1000);
  Serial.println(F("[AUD] escala do-do"));
  for (float f : SCALE) play(f, f, 250);
  Serial.println(F("[AUD] barrido 200 -> 4000 Hz"));
  play(200, 4000, 3000);
  Serial.println(F("[AUD] silencio"));
  play(0, 0, 2000);
}
