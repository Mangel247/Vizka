# Gestión de energía en Vizka (ESP32-C3)

Vizka funciona con batería LiPo, así que el consumo es un requisito de diseño.
Este documento recoge las cifras reales del chip, qué se ha aplicado y qué se
descartó, con el motivo.

---

## 1. Consumo del ESP32-C3 por modo

Cifras oficiales de Espressif para el **ESP32-C3** (no confundir con el ESP32
original, cuyos valores son distintos y peores):

| Modo | Consumo | Estado del enlace |
|---|---|---|
| Active — TX Wi-Fi | 285–335 mA | — |
| Active — RX | 84–87 mA | — |
| **Modem-sleep @ 160 MHz** | **20 mA** | conectado |
| **Modem-sleep @ 80 MHz** | **15 mA** | conectado |
| **Light-sleep** | **130 µA** | **BLE puede seguir conectado** |
| **Deep-sleep** | **5 µA** | desconectado, se pierde el contexto |
| Apagado (CHIP_EN bajo) | 1 µA | — |

Fuente: [ESP32-C3 Wireless Adventure §12.2.4](https://espressif.github.io/esp32-c3-book-en/chapter_12/12.2/12.2.4.html)
y el [datasheet oficial](https://www.espressif.com/sites/default/files/documentation/esp32-c3_datasheet_en.pdf) §5.6.

> **Nota:** el panel OLED SSD1306 consume del orden de **20 mA** por sí solo con
> muchos píxeles encendidos. Es decir, **la pantalla gasta tanto como el chip
> entero en modem-sleep.** Gestionarla es la mayor palanca de ahorro disponible.

---

## 2. Lo que se ha implementado

### 2.1 CPU a 80 MHz

`setCpuFrequencyMhz(80)` en `powerInit()`.

**Ahorro: 20 mA → 15 mA (25 %).** El firmware solo dibuja en una OLED y atiende
BLE; no hay carga que justifique 160 MHz.

80 MHz es el suelo: por debajo, la pila BLE del C3 empieza a fallar.

### 2.2 Escalera de apagado de pantalla

| Inactividad | Acción | Efecto |
|---|---|---|
| 1 min | Contraste 0xCF → 0x10 | reduce mucho el consumo del panel |
| 5 min | Panel apagado (comando `0xAE`) | ~20 mA → µA |
| — | La animación se congela con el panel apagado | ahorra CPU y bus I2C |

El BLE sigue conectado y recibiendo durante todo esto. Cualquier mensaje,
comando o conexión devuelve el sistema a plena actividad.

> ### ⚠️ Esta escalera está medida sobre la OLED, y la pantalla ha cambiado
>
> Desde 2026-08-08 la pantalla activa es la **GC9A01 redonda**, y el módulo
> montado es de **7 pines: no saca `BLK`**. Su retroiluminación va atada a VCC
> dentro de la placa, así que **no se puede apagar ni atenuar por software**.
>
> Consecuencias sobre la tabla de arriba:
>
> - **El escalón del minuto no hace nada.** No hay nada que atenuar.
> - **El de los 5 minutos deja el panel en negro y el controlador en reposo,
>   pero la luz sigue encendida.** El ahorro es una fracción del que daba la
>   OLED.
> - Solo el deep sleep apaga de verdad, porque corta la alimentación del chip.
>
> Las cifras de autonomía de la sección de abajo **son de la OLED y ya no
> valen**: con la redonda el consumo en reposo sube y, sobre todo, deja de
> bajar con la inactividad. Hay que volver a medir con la batería puesta.
>
> Recuperar el control de la luz es cuestión de hardware, no de firmware —el
> soporte ya está escrito—: un módulo de 8 pines con `BLK` (descomentar
> `PIN_TFT_BL` en `config.h`), o cortar VCC con un MOSFET.

### 2.3 Parámetros de conexión BLE de bajo consumo

Al conectarse un móvil se renegocia el enlace:

- Intervalo de conexión: **150–300 ms**
- Latencia de esclavo: **4** (puede ignorar 4 eventos seguidos si no tiene nada que decir)
- Timeout de supervisión: 6 s

La app envía cada 30 s, así que despertar la radio varias veces por segundo no
aportaba nada. Con estos valores la radio despierta **hasta 1,5 s** más espaciada.

### 2.4 Potencia de transmisión reducida

`NimBLEDevice::setPower(ESP_PWR_LVL_N0)` → **0 dBm** en lugar del máximo.
El dispositivo vive en el mismo escritorio que el móvil; la transmisión es el
pico de consumo del enlace.

### 2.5 Deep-sleep tras desconexión prolongada

Tras **30 minutos sin conexión BLE**: deep-sleep a **5 µA**, despertando cada
5 minutos para volver a anunciarse, o al tocar el sensor táctil.

Nunca se entra en deep-sleep con el móvil conectado: el usuario podría estar en
plena sesión de estudio.

---

## 3. Lo que se descartó, y por qué

### 3.1 Light-sleep automático con BLE conectado — **no disponible**

Sería el mayor ahorro posible: **130 µA manteniendo la conexión**, frente a los
15 mA actuales. Requiere `esp_pm_configure()` con `light_sleep_enable = true`.

**No es utilizable con el framework Arduino.** Su sdkconfig precompilado trae:

```
# CONFIG_PM_ENABLE is not set
# CONFIG_BT_CTRL_MODEM_SLEEP is not set
```

Sin `CONFIG_PM_ENABLE`, `esp_pm_configure()` devuelve `ESP_ERR_NOT_SUPPORTED`
y tampoco hay escalado dinámico de frecuencia (DFS).

**Para habilitarlo haría falta** migrar a ESP-IDF puro o recompilar las
librerías de Arduino con esas opciones. Se descartó por riesgo frente al
calendario del concurso, no por falta de interés técnico: es la mejora con
mayor recorrido si el proyecto continúa.

### 3.2 Modem-sleep a 2 MHz (~3 mA)

Apaga la radio. Inservible aquí: el producto depende de recibir estados por BLE.

### 3.3 Hibernación

Menor consumo aún, pero solo despierta por temporizador RTC: se perdería el
despertar por toque, que es una de las interacciones previstas del dispositivo.

---

## 4. Estimación de autonomía

Con batería **LiPo 3,7 V 2000 mAh** y un uso típico de estudiante:

| Escenario | Consumo aprox. | Autonomía estimada |
|---|---|---|
| Sesión activa, pantalla encendida | ~35 mA | ~57 h |
| Conectado, pantalla apagada | ~15 mA | ~130 h |
| Deep-sleep | ~5 µA | meses |

Uso realista (2 h de sesión activa al día, resto en reposo o deep-sleep):
**del orden de varias semanas entre cargas.**

> Estas cifras son **estimaciones a partir de los datos de Espressif**, no
> mediciones. Para obtener valores reales hace falta un multímetro en serie con
> la alimentación o un medidor USB. **Conviene medirlo antes de afirmarlo ante
> el jurado.**
>
> **Y además son de la OLED.** Con la GC9A01 de 7 pines la fila de «pantalla
> apagada» deja de existir tal cual: la luz no se apaga. No uses estos números
> para la memoria ni para el jurado sin volver a medir.

---

## 5. Comprobación

Desde el Monitor Serial:

```
power
```

Devuelve, por ejemplo:

```
[PWR] nivel=DIM cpu=80MHz inactivo=67s sin_ble=67s
```

Verificado sobre hardware: arranque a 80 MHz, atenuación al minuto y despertar
inmediato al recibir un mensaje. **El deep-sleep no se ha probado extremo a
extremo** (requiere 30 minutos sin conexión); el umbral se puede bajar en
`config.h` para comprobarlo.
