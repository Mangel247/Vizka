// ── Vizka · Configuración central del firmware ────────────────────────────
// Pines, direcciones y UUIDs en un solo lugar. Los UUIDs DEBEN coincidir con
// docs/protocolo-ble.md y con el cliente BLE de la app Android.
#pragma once

// OBLIGATORIO, no es un adorno: el mapa de pines de abajo se decide con
// CONFIG_IDF_TARGET_ESP32S3, que llega desde sdkconfig.h a través de Arduino.h.
// Sin esta línea, un archivo que incluyera config.h ANTES que Arduino.h
// compilaría con los pines de la otra placa, en silencio y sin ningún aviso.
#include <Arduino.h>

// ── Identidad BLE ───────────────────────────────────────────────────────────
#define BLE_DEVICE_NAME        "Vizka"

// UUIDs (ver docs/protocolo-ble.md — no cambiar sin actualizar ese archivo)
#define SVC_UUID               "8e7a1000-0b1c-4f2a-9c3d-1a2b3c4d5e6f"
#define CHR_STATE_UUID         "8e7a1001-0b1c-4f2a-9c3d-1a2b3c4d5e6f"  // WRITE  app  -> device
#define CHR_EVENT_UUID         "8e7a1002-0b1c-4f2a-9c3d-1a2b3c4d5e6f"  // NOTIFY device -> app (botón de comer)
#define CHR_VOICE_UUID         "8e7a1003-0b1c-4f2a-9c3d-1a2b3c4d5e6f"  // WRITE_NR app -> device (voz, solo I2S)

// ── Pantalla ────────────────────────────────────────────────────────────────
// Hay dos implementaciones y solo una entra en el binario, según la bandera
// VIZKA_DISPLAY_GC9A01 de platformio.ini:
//   definida     -> GC9A01 redonda 240x240 por SPI   (src/display_gc9a01.cpp)
//   sin definir  -> OLED SSD1306 128x64 por I2C      (src/display_ssd1306.cpp)
// La interfaz (display_manager.h) es la misma en los dos casos.

// ── OLED SSD1306 (I2C) ──────────────────────────────────────────────────────
#define OLED_WIDTH             128
#define OLED_HEIGHT            64
#define OLED_I2C_ADDR          0x3C   // usa 0x3D si tu módulo no responde en 0x3C

// ── GC9A01 redonda (SPI) ────────────────────────────────────────────────────
#define TFT_WIDTH              240
#define TFT_HEIGHT             240
#define TFT_RADIUS             120    // el panel es circular: fuera de aquí no se ve

// La GC9A01 necesita la inversión de pantalla ENCENDIDA para mostrar los
// colores correctos: la secuencia de arranque de la librería termina con
// INVON a propósito. Ese es el estado de reposo, y el destello de subida de
// nivel es apagarla un instante, no encenderla.
//
// Si algún módulo se comportara al revés (colores complementarios en reposo),
// se cambia aquí a 0 y se acabó.
#define TFT_INVERT_BASE        1

// 40 MHz es el punto seguro con cables Dupont. El chip admite más, pero en
// protoboard un reloj alto se traduce en pixeles con basura. Si al soldar
// quieres más fluidez, sube a 60-80 MHz y comprueba que no aparezcan artefactos.
#define TFT_SPI_HZ             40000000UL

// ── Retroiluminación: OPCIONAL, y el módulo de este proyecto NO la trae ─────
//
// El módulo montado tiene 7 pines (RST CS DC SDA SCL GND VCC) y ninguno es
// BLK: la luz trasera está atada a VCC dentro de la placa y NO SE PUEDE
// APAGAR NI ATENUAR por software. Eso deja sin efecto la parte del ahorro de
// energía que atenuaba la pantalla (ver docs/ahorro-energia.md).
//
// Los módulos de 8 pines sí sacan BLK. Si montas uno, define PIN_TFT_BL con un
// pin con PWM y el firmware recupera solo el atenuado y el apagado:
//   ESP32-S3 -> 21      ESP32-C3 -> 21 (el 0 es ahora el botón de comer)
// (En el S3 el 15 que figuraba aquí es el BCLK del altavoz: no sirve.)
// #define PIN_TFT_BL          21
//
// CANAL 2 A PROPÓSITO: el buzzer usa el canal 0 y cambia la frecuencia de SU
// timer en cada nota. En el LEDC de Arduino los canales se emparejan por timer
// (0-1 -> timer 0, 2-3 -> timer 1), así que compartir timer haría que la
// pantalla parpadease al ritmo de la melodía.
#define TFT_BL_LEDC_CHANNEL    2
#define TFT_BL_LEDC_BITS       8
#define TFT_BL_LEDC_HZ         5000

// ── Pines por placa ─────────────────────────────────────────────────────────
// El firmware compila igual para C3 y S3; solo cambia el mapa de pines.
// Puedes sobreescribir cualquiera desde platformio.ini con -D PIN_X=n.
#if defined(CONFIG_IDF_TARGET_ESP32S3)
  // ESP32-S3 DevKitC-1 (placa de desarrollo temporal)
  #ifndef PIN_I2C_SDA
    #define PIN_I2C_SDA        8
  #endif
  #ifndef PIN_I2C_SCL
    #define PIN_I2C_SCL        9
  #endif
  #ifndef PIN_TOUCH
    #define PIN_TOUCH          4      // sensor táctil TTP223 (salida activa a nivel alto)
  #endif
  #ifndef PIN_BUZZER
    #define PIN_BUZZER         5      // buzzer pasivo, PWM por LEDC
  #endif
  // GC9A01 por SPI. GPIO 12/11 son los pines nativos (IOMUX) del FSPI del S3:
  // usarlos evita pasar por la matriz de GPIO, que limita el reloj.
  #ifndef PIN_TFT_SCK
    #define PIN_TFT_SCK        12
  #endif
  #ifndef PIN_TFT_MOSI
    #define PIN_TFT_MOSI       11
  #endif
  #ifndef PIN_TFT_CS
    #define PIN_TFT_CS         10
  #endif
  #ifndef PIN_TFT_DC
    #define PIN_TFT_DC         13
  #endif
  #ifndef PIN_TFT_RST
    #define PIN_TFT_RST        14
  #endif
  // Amplificador MAX98357A por I2S (solo con VIZKA_AUDIO_I2S). 15-16-17 van
  // seguidos en el mismo lateral de la DevKitC-1.
  #ifndef PIN_I2S_BCLK
    #define PIN_I2S_BCLK       15
  #endif
  #ifndef PIN_I2S_LRC
    #define PIN_I2S_LRC        16
  #endif
  #ifndef PIN_I2S_DIN
    #define PIN_I2S_DIN        17
  #endif
#else
  // ESP32-C3 DevKitM-1 (placa objetivo final)
  #ifndef PIN_I2C_SDA
    #define PIN_I2C_SDA        8
  #endif
  #ifndef PIN_I2C_SCL
    #define PIN_I2C_SCL        9
  #endif
  #ifndef PIN_TOUCH
    #define PIN_TOUCH          3      // sensor táctil TTP223 (salida activa a nivel alto)
  #endif
  #ifndef PIN_BUZZER
    // GPIO 4 es además MTMS del JTAG del C3. Como GPIO normal funciona sin
    // problema; solo estorbaría si algún día se depura por JTAG por hardware.
    #define PIN_BUZZER         4      // buzzer pasivo, PWM por LEDC
  #endif
  // GC9A01 por SPI. GPIO 6/7/10 son los pines nativos (IOMUX) del FSPI del C3;
  // usarlos evita la matriz de GPIO, que limita el reloj máximo.
  //
  // Se evitan a propósito GPIO 2, 8 y 9: son pines de strapping del C3 y su
  // nivel en el arranque decide el modo de arranque. Un periférico colgado de
  // ellos puede dejar la placa sin arrancar.
  #ifndef PIN_TFT_SCK
    #define PIN_TFT_SCK        6
  #endif
  #ifndef PIN_TFT_MOSI
    #define PIN_TFT_MOSI       7
  #endif
  #ifndef PIN_TFT_CS
    #define PIN_TFT_CS         10
  #endif
  #ifndef PIN_TFT_DC
    #define PIN_TFT_DC         5
  #endif
  // GPIO 1 es una de las patillas del cristal de 32 kHz, que el DevKitM-1 no
  // monta: queda libre como GPIO normal.
  //
  // Con el amplificador I2S el GPIO 1 pasa a ser LRC, y al C3 no le sobran
  // pines. El RST de la pantalla se ata entonces a 3V3 (-1 = sin pin): la
  // secuencia de arranque ya hace un reset por software, así que no se pierde
  // nada salvo poder reiniciar el panel si se colgara.
  #ifndef PIN_TFT_RST
    #if defined(VIZKA_AUDIO_I2S)
      #define PIN_TFT_RST      -1
    #else
      #define PIN_TFT_RST      1
    #endif
  #endif
  // Amplificador MAX98357A por I2S. BCLK ocupa el GPIO 4 del buzzer: son
  // excluyentes, nunca se compilan los dos a la vez.
  #ifndef PIN_I2S_BCLK
    #define PIN_I2S_BCLK       4
  #endif
  #ifndef PIN_I2S_LRC
    #define PIN_I2S_LRC        1
  #endif
  #ifndef PIN_I2S_DIN
    #define PIN_I2S_DIN        20
  #endif
#endif

// ── Botón de alimentar ──────────────────────────────────────────────────────
// Dos entradas que hacen lo mismo; pulsar cualquiera da de comer. Las dos son
// pulsadores a GND, activos a nivel BAJO con el pull-up interno. -1 = no hay.
//
// PIN_FEED: el botón BOOT que ya trae la placa, para probar sin cablear nada.
//   ESP32-S3             -> GPIO 0
//   ESP32-C3 con GC9A01  -> GPIO 9
//   ESP32-C3 con OLED    -> ninguno: ahí el 9 es el SCL del I2C
// Son pines de strapping: mantenerlos pulsados AL ENCENDER entra en modo
// descarga. Sirven para probar, no para el botón que tocará el usuario.
//
// PIN_FEED_EXT: el pulsador del encapsulado, en un pin SIN strapping.
//   ESP32-S3 -> GPIO 18
//   ESP32-C3 -> GPIO 0 (desde 2026-12-03; antes el 21)
// El 0 del C3 no es de strapping (lo son el 2, el 8 y el 9) ni saca señal al
// arrancar, así que el pulsador va directo a GND, sin resistencia en serie. El
// 21 la necesitaba porque es el TX del UART0 y la ROM escribe por él al
// arrancar. Ojo: el 0 es también una pata del cristal opcional de 32 kHz; las
// placas C3 corrientes no lo montan. Si llega una pantalla de 8 pines, su
// PIN_TFT_BL irá al 21, que queda libre.
#ifndef PIN_FEED
  #if defined(CONFIG_IDF_TARGET_ESP32S3)
    #define PIN_FEED           0
  #elif defined(VIZKA_DISPLAY_GC9A01)
    #define PIN_FEED           9
  #else
    #define PIN_FEED           -1
  #endif
#endif
#ifndef PIN_FEED_EXT
  #if defined(CONFIG_IDF_TARGET_ESP32S3)
    #define PIN_FEED_EXT       18
  #else
    #define PIN_FEED_EXT       0
  #endif
#endif

// ── Paleta de la pantalla redonda (RGB565) ──────────────────────────────────
// El arte son sprites de 1 bit, así que la pantalla se dibuja a DOS colores:
// un fondo fijo y un color de frente que depende del estado de ánimo. No es
// una limitación heredada de la OLED, es la decisión: colorear la emoción
// entera se lee de un vistazo y mantiene el arte existente sin retocar.
//
// Los tonos salen del tema de la puna andina que ya usa la app.
#define TFT_COL_BG             0x1083   // casi negro azulado
#define TFT_COL_IDLE           0xEF18   // crema cálida
#define TFT_COL_HAPPY          0xFD87   // ámbar
#define TFT_COL_WORRIED        0xD4E9   // ocre
#define TFT_COL_SAD            0x7D1A   // azul frío
#define TFT_COL_LEVEL_UP       0xFEAA   // oro
#define TFT_COL_SLEEPY         0x9497   // lavanda apagada
#define TFT_COL_DISCONNECTED   0x6B8F   // gris
#define TFT_COL_HEART          0xEACE   // rosa: corazones de la caricia

// ── Serial ──────────────────────────────────────────────────────────────────
#define SERIAL_BAUD            115200

// ── Buzzer pasivo (PWM por LEDC) ────────────────────────────────────────────
// Canal 0 del LEDC. El C3 solo tiene 6 canales (0-5) y únicamente en modo
// low-speed; el 0 existe en las dos placas y no lo usa nadie más.
#define BUZZER_LEDC_CHANNEL    0

// Resolución de 10 bits: es la que fija ledcWriteTone() internamente, así que
// el duty hay que expresarlo en esa escala o el volumen sale mal.
#define BUZZER_LEDC_BITS       10
#define BUZZER_DUTY            512    // 50 % de 1024 = onda cuadrada = volumen máximo

// Silencio entre notas. Sin él, dos notas iguales seguidas suenan como una
// sola nota larga y la melodía pierde el ritmo.
#define BUZZER_NOTE_GAP_MS     14

// Con una melodía sonando, loop() baja su delay a este valor: las notas duran
// 60-260 ms y con los 40 ms del bucle normal el ritmo saldría cuantizado.
#define BUZZER_LOOP_DELAY_MS   4

// ── Audio por I2S (MAX98357A + altavoz) ─────────────────────────────────────
// Con VIZKA_AUDIO_I2S el mismo repertorio de melodías sale por el altavoz en
// vez de por el buzzer piezo (ver audio_i2s.h). Sin la bandera, todo sigue
// igual que antes.
#define AUDIO_SAMPLE_RATE      22050   // de sobra para tonos de hasta ~2 kHz

// Voz de la mascota: la sintetiza el móvil y llega comprimida (IMA ADPCM, 4
// bits por muestra). Se guarda entera antes de sonar, así que este es el
// tamaño máximo de una frase: 40 KB = ~7 s a 11 025 Hz. Hay dos a la vez
// como mucho (la que suena y la que llega).
#define VOICE_MAX_BYTES        40960

// Amplitud del nivel de volumen 9, en muestras de 16 bits (máximo 32767).
// La escala 0-9 se reparte linealmente por debajo de este valor.
//
// CALIBRADO AL ALTAVOZ DEL PROTOTIPO (móvil Samsung, 0,5-1 W, sin cámara de
// aire), de oído, 2026-09-18: 4267 suena limpio y 6400 ya satura. Con el 9 en
// 6400, el nivel 6 cae en el valor limpio conocido y el 7 y el 8 quedan como
// pasos intermedios. Antes la escala llegaba a 19200 y del 4 al 9 no había
// ningún nivel utilizable.
//
// Con un altavoz mayor o dentro de la carcasa con cámara de aire, aguantará
// más: sube este valor y vuelve a buscar de oído el límite.
#define AUDIO_PEAK_AMPLITUDE   6400

// Tope del comando `peak`: por encima, la onda de 16 bits empieza a recortarse
// (32767) y suena distorsionada aunque el altavoz aguante. Se deja margen.
#define AUDIO_PEAK_MAX         30000

// Volumen de arranque, 0-9: el 6 es el último valor verificado limpio.
// Se cambia en caliente con el comando `vol` de la consola.
#define AUDIO_VOLUME_DEFAULT   6

// ── Gestión de energía ──────────────────────────────────────────────────────
// Escalera de ahorro, de menos a más agresiva. Los tiempos se cuentan desde la
// última actividad (mensaje BLE, toque o cambio de estado).
//
// Referencia: ESP32 TRM cap. 9.3.9. Los valores de consumo son del ESP32
// original; en el C3 son del mismo orden. La pantalla OLED, sin embargo,
// consume ~20 mA por sí sola: apagarla ahorra más que cualquier modo del chip.

#define CPU_FREQ_MHZ           80     // 160 por defecto; 80 basta y es seguro para BLE
#define OLED_CONTRAST_FULL     0xCF
#define OLED_CONTRAST_DIM      0x10

#define POWER_DIM_MS           60000UL     //  1 min sin actividad -> atenuar
#define POWER_SCREEN_OFF_MS    300000UL    //  5 min -> apagar panel (BLE sigue vivo)
#define POWER_DEEP_SLEEP_MS    1800000UL   // 30 min SIN CONEXION BLE -> deep sleep

// Cada cuánto despierta el deep sleep para volver a anunciarse por BLE.
#define POWER_WAKE_INTERVAL_S  300         // 5 min

// ── Parámetros de conexión BLE (ahorro con el enlace establecido) ───────────
// Intervalo en unidades de 1.25 ms; timeout en unidades de 10 ms.
// Con latencia de esclavo, el periférico puede ignorar N eventos seguidos si
// no tiene nada que decir: la radio despierta mucho menos.
//   120 x 1.25 ms = 150 ms ; 240 x 1.25 ms = 300 ms
//   con latencia 4 -> hasta 1.5 s reales entre despertares obligatorios
#define BLE_CONN_INTERVAL_MIN  120
#define BLE_CONN_INTERVAL_MAX  240
#define BLE_SLAVE_LATENCY      4
#define BLE_SUPERVISION_TIMEOUT 600        // 6 s antes de dar el enlace por perdido

// Potencia de transmisión. El dispositivo vive en el mismo escritorio que el
// móvil: la potencia máxima solo gastaría batería.
#define BLE_TX_POWER           ESP_PWR_LVL_N0   // 0 dBm

// Vigilante del enlace huérfano. Si la app muere sin cerrar la conexión,
// Android puede dejar el enlace vivo: la placa se cree conectada, deja de
// anunciarse (la app, al volver, ya no la encuentra) y nunca entra en reposo
// profundo. La app escribe al menos cada 30 s mientras está conectada; tras
// 90 s sin una sola escritura, la placa corta y vuelve a anunciarse.
#define BLE_ORPHAN_TIMEOUT_MS  90000UL
