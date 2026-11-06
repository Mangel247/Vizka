#include "config.h"

#if defined(VIZKA_AUDIO_I2S)

#include "audio_i2s.h"

#include <driver/i2s.h>

static const i2s_port_t PORT   = I2S_NUM_0;
static const int        FRAMES = 128;      // ~6 ms por bloque a 22 050 Hz

// Amplitud de la onda a volumen 9; los niveles 0-8 son fracciones lineales.
// Arranca en AUDIO_PEAK_AMPLITUDE y se puede cambiar en caliente (comando
// `peak`) para buscar de oído el límite de cada altavoz.
static int16_t s_peak = AUDIO_PEAK_AMPLITUDE;
static int16_t s_sine[256];

static void buildSine() {
  for (int i = 0; i < 256; i++) s_sine[i] = (int16_t)(s_peak * sinf(2 * PI * i / 256));
}
static int16_t s_buf[FRAMES * 2];          // estéreo: el MAX promedia L y R

static volatile uint16_t s_freq   = 0;
static volatile uint8_t  s_volume = AUDIO_VOLUME_DEFAULT;
static TaskHandle_t      s_task   = nullptr;

// ── Voz ─────────────────────────────────────────────────────────────────────
// La frase se recibe entera (en la tarea del BLE) y se entrega a la tarea de
// audio por una cola de un hueco. Quien recibe el puntero es su dueño y lo
// libera al acabar: no hay memoria compartida a medias entre tareas.
struct Clip {
  uint8_t *data;
  uint32_t len;
  uint16_t rate;
  int16_t  pred;
  uint8_t  index;
};
static QueueHandle_t s_clips = nullptr;
static Clip          s_rx    = {};          // la que está llegando
static uint32_t      s_rxGot = 0;
static volatile bool s_speaking = false;

static const int16_t ADPCM_STEP[89] = {
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66,
    73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408,
    449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
    2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630,
    9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794,
    32767};
static const int8_t ADPCM_INDEX[16] = {-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8};

/** Un nibble IMA ADPCM -> muestra de 16 bits. Igual que el codificador de la app. */
static int16_t adpcmDecode(uint8_t nib, int32_t &pred, int &index) {
  const int32_t step = ADPCM_STEP[index];
  int32_t diff = step >> 3;
  if (nib & 4) diff += step;
  if (nib & 2) diff += step >> 1;
  if (nib & 1) diff += step >> 2;
  pred += (nib & 8) ? -diff : diff;
  if (pred > 32767) pred = 32767;
  if (pred < -32768) pred = -32768;
  index += ADPCM_INDEX[nib];
  if (index < 0) index = 0;
  if (index > 88) index = 88;
  return (int16_t)pred;
}

/**
 * Hace sonar una frase entera. La voz llega a menos muestras por segundo que
 * la salida (11 025 frente a 22 050): se interpola entre muestra y muestra.
 * Si llega otra frase mientras habla, corta esta y empieza la nueva.
 */
static void playClip(Clip c) {
  s_speaking = true;
  int32_t  pred  = c.pred;
  int      index = c.index;
  uint32_t nib   = 0;                       // siguiente nibble a decodificar
  const uint32_t nibbles = c.len * 2;
  int32_t  s0 = pred, s1 = pred;
  uint32_t frac = 0;
  const uint32_t step = (uint32_t)((uint64_t)c.rate * 65536 / AUDIO_SAMPLE_RATE);
  // Mismo techo que las melodías: la voz suena tan fuerte como ellas.
  const int32_t gain = (int32_t)s_peak * s_volume / 9;   // sobre 32767

  bool done = false;
  while (!done) {
    for (int i = 0; i < FRAMES; i++) {
      frac += step;
      while (frac >= 65536) {
        frac -= 65536;
        s0 = s1;
        if (nib < nibbles) {
          const uint8_t byte = c.data[nib >> 1];
          s1 = adpcmDecode((nib & 1) ? (byte >> 4) : (byte & 0x0F), pred, index);
          nib++;
        } else {
          s1 = 0;
          done = true;
        }
      }
      const int32_t v = s0 + (int32_t)(((int64_t)(s1 - s0) * frac) >> 16);
      const int16_t out = (int16_t)(v * gain / 32767);
      s_buf[2 * i] = s_buf[2 * i + 1] = out;
    }
    size_t written;
    i2s_write(PORT, s_buf, sizeof(s_buf), &written, portMAX_DELAY);
    if (uxQueueMessagesWaiting(s_clips)) break;   // otra frase: corta esta
  }
  free(c.data);
  s_speaking = false;
}

// Rampa de ~2 ms al empezar y acabar cada nota. Cortar una senoidal en seco
// deja un escalón en la onda, y el altavoz lo reproduce como un «clic» entre
// nota y nota. El piezo no lo notaba; un altavoz de verdad, sí.
static const int32_t RAMP = 32767 / 44;

static void audioTask(void *) {
  uint32_t phase = 0;       // 8 bits altos = índice en la tabla
  uint16_t lastF = 0;       // durante la caída se mantiene la última nota
  int32_t  amp   = 0;       // 0..32767

  for (;;) {
    Clip clip;
    if (s_clips && xQueueReceive(s_clips, &clip, 0) == pdTRUE) {
      playClip(clip);
      amp = 0;           // la melodía que sonara se dio por terminada
      s_freq = 0;
      continue;
    }

    const uint16_t f = s_freq;
    if (f) lastF = f;
    const int32_t target = f ? 32767L * s_volume / 9 : 0;

    if (target == 0 && amp == 0) {
      // Silencio: la tarea duerme hasta la próxima nota, en vez de generar
      // ceros sin parar y robarle CPU al único núcleo del C3.
      //
      // NO VACIAR EL DMA AQUÍ (i2s_zero_dma_buffer). En este punto los buffers
      // aún guardan los últimos ~20 ms de la nota, con su rampa de bajada, sin
      // haber sonado. Borrarlos cortaba cada nota a media onda: un chasquido
      // por nota, que en una melodía de siete sonaba a altavoz saturado. Con
      // tx_desc_auto_clear el driver ya rellena de silencio él solo cuando se
      // acaba lo escrito.
      ulTaskNotifyTake(pdTRUE, portMAX_DELAY);
      continue;
    }

    const uint32_t step = (uint32_t)((uint64_t)lastF * 4294967296ULL / AUDIO_SAMPLE_RATE);
    for (int i = 0; i < FRAMES; i++) {
      if (amp < target)      { amp += RAMP; if (amp > target) amp = target; }
      else if (amp > target) { amp -= RAMP; if (amp < target) amp = target; }
      const int16_t v = (int16_t)(((int32_t)s_sine[phase >> 24] * amp) >> 15);
      phase += step;
      s_buf[2 * i] = s_buf[2 * i + 1] = v;
    }
    size_t written;
    i2s_write(PORT, s_buf, sizeof(s_buf), &written, portMAX_DELAY);
  }
}

void audioI2sQuietPins() {
  const int pins[] = {PIN_I2S_BCLK, PIN_I2S_LRC, PIN_I2S_DIN};
  for (int p : pins) {
    pinMode(p, OUTPUT);
    digitalWrite(p, LOW);
  }
}

bool audioI2sInit() {
  buildSine();

  i2s_config_t cfg = {};
  cfg.mode                 = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_TX);
  cfg.sample_rate          = AUDIO_SAMPLE_RATE;
  cfg.bits_per_sample      = I2S_BITS_PER_SAMPLE_16BIT;
  cfg.channel_format       = I2S_CHANNEL_FMT_RIGHT_LEFT;
  cfg.communication_format = I2S_COMM_FORMAT_STAND_I2S;
  // 6 x 128 muestras = 35 ms de colchón. Con 4 (23 ms), un repintado de
  // pantalla algo largo en el C3, de un solo núcleo, podía dejar al DMA sin
  // datos a mitad de nota. La latencia extra no se nota en una melodía.
  cfg.dma_buf_count        = 6;
  cfg.dma_buf_len          = FRAMES;
  cfg.tx_desc_auto_clear   = true;          // si algo se retrasa, silencio y no basura

  i2s_pin_config_t pins = {};
  pins.mck_io_num   = I2S_PIN_NO_CHANGE;
  pins.bck_io_num   = PIN_I2S_BCLK;
  pins.ws_io_num    = PIN_I2S_LRC;
  pins.data_out_num = PIN_I2S_DIN;
  pins.data_in_num  = I2S_PIN_NO_CHANGE;

  if (i2s_driver_install(PORT, &cfg, 0, nullptr) != ESP_OK ||
      i2s_set_pin(PORT, &pins) != ESP_OK) {
    Serial.println(F("[AUD] ERROR: no se pudo configurar el I2S"));
    return false;
  }

  // Prioridad por encima de loop(): si el repintado de la pantalla (16 ms)
  // retrasara la síntesis, el DMA se quedaría sin muestras y la nota saldría
  // entrecortada. La tarea pasa casi todo el tiempo bloqueada en i2s_write,
  // así que no le quita CPU a nadie.
  s_clips = xQueueCreate(1, sizeof(Clip));
  xTaskCreate(audioTask, "audio", 3072, nullptr, 5, &s_task);
  Serial.printf("[AUD] MAX98357A por I2S  BCLK=%d LRC=%d DIN=%d  volumen %d/9\n",
                PIN_I2S_BCLK, PIN_I2S_LRC, PIN_I2S_DIN, s_volume);
  return true;
}

void audioI2sTone(uint16_t freq) {
  s_freq = freq;
  // La notificación se acumula aunque la tarea aún no esté esperando, así que
  // una nota que llega justo mientras se duerme no se pierde.
  if (freq && s_task) xTaskNotifyGive(s_task);
}

void audioI2sSetVolume(uint8_t v) { s_volume = v > 9 ? 9 : v; }

void audioI2sSetPeak(uint16_t peak) {
  // La tabla se rehace aunque esté sonando: como mucho se oye un chasquido
  // en esa nota, y solo pasa al ajustarlo desde la consola.
  s_peak = (int16_t)(peak > AUDIO_PEAK_MAX ? AUDIO_PEAK_MAX : peak);
  buildSine();
}

uint16_t audioI2sGetPeak() { return (uint16_t)s_peak; }

bool audioI2sSpeaking() { return s_speaking; }

void audioI2sVoicePacket(const uint8_t *data, size_t len) {
  if (len == 0 || !s_clips) return;
  switch (data[0]) {
    case 'S': {
      if (len < 10) return;
      free(s_rx.data);                       // una frase a medias se descarta
      s_rx = {};
      s_rxGot = 0;
      uint32_t total;
      memcpy(&total, data + 1, 4);
      if (total == 0 || total > VOICE_MAX_BYTES) {
        Serial.printf("[VOZ] Frase de %lu bytes: demasiado larga, se ignora\n", (unsigned long)total);
        return;
      }
      s_rx.data = (uint8_t *)malloc(total);
      if (!s_rx.data) {
        Serial.printf("[VOZ] Sin memoria para %lu bytes (libre %u)\n", (unsigned long)total,
                      (unsigned)ESP.getFreeHeap());
        return;
      }
      s_rx.len = total;
      memcpy(&s_rx.rate, data + 5, 2);
      memcpy(&s_rx.pred, data + 7, 2);
      s_rx.index = data[9] > 88 ? 88 : data[9];
      break;
    }
    case 'D': {
      if (!s_rx.data) return;
      const size_t n = len - 1;
      if (s_rxGot + n > s_rx.len) return;    // se salió de lo anunciado
      memcpy(s_rx.data + s_rxGot, data + 1, n);
      s_rxGot += n;
      break;
    }
    case 'E': {
      if (!s_rx.data) return;
      if (s_rxGot < s_rx.len) {
        // Se perdió algún trozo: mejor callar que soltar ruido.
        Serial.printf("[VOZ] Frase incompleta (%lu de %lu bytes)\n", (unsigned long)s_rxGot,
                      (unsigned long)s_rx.len);
        free(s_rx.data);
      } else {
        Serial.printf("[VOZ] Frase de %.1f s\n", s_rx.len * 2.0f / s_rx.rate);
        // Si aún había otra esperando, se sustituye (y se libera).
        Clip old;
        if (xQueueReceive(s_clips, &old, 0) == pdTRUE) free(old.data);
        xQueueSend(s_clips, &s_rx, 0);
        xTaskNotifyGive(s_task);
      }
      s_rx = {};
      s_rxGot = 0;
      break;
    }
  }
}

#endif   // VIZKA_AUDIO_I2S
