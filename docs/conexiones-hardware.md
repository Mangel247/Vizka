# Conexiones de hardware

Los pines se definen en [`firmware/include/config.h`](../firmware/include/config.h).
Si cambias el cableado, cambia ese archivo (y solo ese).

> **Hay dos pantallas y cada una tiene su entorno de compilación.** Se elige al
> subir, sin editar nada:
>
> ```bash
> pio run -e s3-gc9a01 -t upload --upload-port COM3   # GC9A01 redonda
> pio run -e s3-oled   -t upload --upload-port COM3   # SSD1306 pequeña
> ```
>
> Las dos están verificadas en hardware. La OLED se mantiene viva a propósito
> como plan B de la demo. Puedes dejar las dos cableadas a la vez: no comparten
> ni un pin, y cada firmware ignora la que no le toca.

---

## Pantalla GC9A01 redonda 1.28" 240×240 (SPI) — *la activa*

El módulo de este proyecto tiene **7 pines**: `RST CS DC SDA SCL GND VCC`
(verificado sobre el hardware, 2026-08-08). Entre paréntesis, los alias más
frecuentes, que cambian según el fabricante.

| Pin del módulo | ESP32-C3 (objetivo) | ESP32-S3 (pruebas) | Notas |
|---|---|---|---|
| `VCC` | **3V3** | **3V3** | ⚠️ 3.3 V, no 5 V |
| `GND` | `GND` | `GND` | |
| `SCL` (`SCK`, `CLK`) | **GPIO 6** | **GPIO 12** | reloj SPI |
| `SDA` (`MOSI`, `DIN`) | **GPIO 7** | **GPIO 11** | datos |
| `DC`  (`D/C`, `RS`)   | **GPIO 5** | **GPIO 13** | comando/dato |
| `CS`  (`CE`)          | **GPIO 10** | **GPIO 10** | selección |
| `RST` (`RES`)         | **GPIO 1** | **GPIO 14** | reinicio |

Son 7 cables. Si tu módulo trae además `MISO`/`SDO`, **déjalo sin conectar**: la
comunicación es solo de ida.

### ⚠️ Sin `BLK` no se puede apagar la luz

Los módulos de 7 pines llevan la retroiluminación **atada a VCC dentro de la
placa**. No hay pin que controlar: la luz está encendida mientras el módulo
tenga alimentación, y eso tiene consecuencias reales de consumo.

Lo que el firmware **sí** puede hacer sin `BLK`:

| Escalón de ahorro | Con `BLK` (8 pines) | Sin `BLK` (el nuestro) |
|---|---|---|
| Atenuar al minuto | baja el PWM de la luz | **no hace nada** |
| Apagar a los 5 min | luz a 0 + panel apagado | panel en negro y controlador en reposo; **la luz sigue encendida** |
| Deep sleep | todo apagado | todo apagado (se corta la alimentación del chip) |

O sea: el mayor consumidor del montaje deja de ser controlable. Tres salidas, de
menos a más trabajo:

1. **Vivir con ello** para el video de agosto. Funciona; solo gasta más batería.
2. **Módulo de 8 pines con `BLK`.** El firmware ya lo soporta: basta descomentar
   `PIN_TFT_BL` en `config.h` (GPIO 15 en el S3, GPIO 0 en el C3) y conectarlo.
3. **Cortar VCC con un MOSFET** gobernado por un GPIO. No alimentes el módulo
   directamente desde un GPIO: consume bastante más de lo que un pin del ESP32
   puede dar sin dañarse.

### Por qué estos pines y no otros

- **`SCL` y `SDA` son los pines nativos del SPI** (IOMUX) en cada chip: GPIO 6/7
  en el C3, GPIO 12/11 en el S3. Cualquier otro par funciona, pero pasa por la
  matriz de GPIO y limita el reloj máximo.
- **En el C3 se evitan GPIO 2, 8 y 9.** Son pines de *strapping*: su nivel en el
  arranque decide el modo de arranque del chip. Un periférico colgado ahí puede
  dejar la placa sin arrancar, y es un fallo desesperante de diagnosticar.
- **`BLK` necesita PWM**, no vale atarlo a 3V3. En una LCD no existe el comando
  de contraste que tenía la OLED: atenuar la pantalla *es* bajar el duty de la
  luz trasera, y de ahí sale el ahorro de energía por inactividad.
- GPIO 0 y 1 del C3 son las patillas del cristal de 32 kHz, que el DevKitM-1 no
  monta: quedan libres.

### Comprobar que funciona

**No se puede detectar por software.** En I2C el dispositivo contesta con un
ACK, y de ahí salía el comando `scan`. Estos módulos SPI no exponen `MISO`: no
hay forma de preguntarles si están ahí. El mensaje del arranque

```
[TFT] Inicializada (sin verificar: SPI no tiene acuse)
```

dice exactamente eso: se ha configurado, no que exista. El diagnóstico real es
el comando `test`, que pinta seis barras de color durante 5 segundos:

| Lo que ves | Dónde mirar |
|---|---|
| Nada, pantalla negra | Alimentación, o `CS`/`DC`/`RST` mal conectados |
| Blanco o ruido | `MOSI`/`SCL` mal, o el reloj SPI demasiado alto |
| Colores equivocados | El módulo espera otro orden de bytes |

Con este módulo la luz trasera se enciende en cuanto le llega alimentación,
aunque no le hables por SPI. **Que brille no significa que esté funcionando**;
significa que tiene 3.3 V. Lo que confirma el enlace de datos son las barras.

### Velocidad

`TFT_SPI_HZ` está en **40 MHz**, que es lo que aguanta un montaje con cables
Dupont. El chip admite más: **una vez soldado**, subir a 60–80 MHz casi divide
por dos el tiempo de volcado. Si al subirlo aparecen píxeles con basura, es que
el cableado no da para ese reloj.

Coste medido de un fotograma en el S3 a 80 MHz de CPU: **~16 ms** (4 ms de
dibujo + 12 ms de volcado por SPI).

---

## Pantalla OLED SSD1306 0.96" (I2C) — *alternativa, plan B*

El módulo tiene **4 pines**. Conexión:

| Pin del módulo OLED | ESP32-C3 (objetivo) | ESP32-S3 (pruebas) | Notas |
|---|---|---|---|
| `VCC` / `VDD` | **3V3** | **3V3** | ⚠️ 3.3 V, no 5 V |
| `GND`         | `GND`     | `GND`     | |
| `SDA`         | **GPIO 8** | **GPIO 8** | datos I2C |
| `SCL` / `SCK` | **GPIO 9** | **GPIO 9** | reloj I2C |

> ⚠️ **El orden de los pines varía entre módulos.** Algunos vienen como
> `GND VCC SCL SDA` y otros como `VCC GND SCL SDA`. **Lee siempre la serigrafía
> impresa en la placa**, no asumas el orden — invertir VCC y GND puede dañar el módulo.
>
> El módulo usado en este proyecto tiene el orden **`GND VCC SCL SDA`**
> (verificado sobre el hardware, 2026-07-24).

### ⚠️ Fiabilidad del montaje

Durante el desarrollo hubo detección **intermitente** del módulo: aparecía y
desaparecía del bus I2C entre reinicios. Con protoboard y cables Dupont es un
riesgo permanente. **Antes de la demo del concurso conviene soldar las
conexiones** en vez de fiarlo a los contactos de la protoboard.

Si vuelve a pasar, el firmware tiene comandos de diagnóstico por Serial:
`scan`, `scan <sda> <scl>`, `watch` y `test` (escribe `help` para la lista).

**Dirección I2C:** `0x3C` (la mayoría). Si la pantalla no responde, prueba `0x3D`
cambiando `OLED_I2C_ADDR` en `config.h`. Muchos módulos traen un puente soldable
en la parte de atrás para elegir entre las dos.

### Comprobar que funciona

Al arrancar, el Monitor Serial debe mostrar:

```
[OLED] Inicializada
```

Si en su lugar sale `[OLED] No se encontro el SSD1306`, revisa en este orden:
1. Cableado SDA/SCL (¿están intercambiados?)
2. Alimentación (¿llega 3.3 V al módulo?)
3. Dirección I2C (`0x3C` vs `0x3D`)

---

## Sensor táctil TTP223 *(implementado)*

| Pin del módulo | ESP32-C3 | ESP32-S3 |
|---|---|---|
| `VCC` | `3V3` | `3V3` |
| `GND` | `GND` | `GND` |
| `I/O` / `SIG` | **GPIO 3** | **GPIO 4** |

**No sueldes los puentes `A` y `B`.** Abiertos = salida activa a nivel alto y
modo momentáneo, que es lo que espera el firmware. La zona sensible es la cara
trasera: detecta a través de 1–2 mm de plástico.

Al tocarlo la mascota recibe una caricia: cierra los ojos, se balancea, le
salen corazones y suena la melodía `touch`. Es una reacción local: no cambia el
estado ni el progreso.

Para comprobarlo por Serial: `status` muestra `tactil=TOCANDO` o `libre`, y
`pet` simula una caricia sin tocar el sensor. Si `pet` se ve bien pero tocar no
hace nada, el fallo es de cableado.

---

## Botón de alimentar *(implementado)*

Hay **dos entradas y cualquiera da de comer**: el botón **BOOT** que ya trae la
placa, para probar sin cablear nada, y el **pulsador del encapsulado**, en un
pin propio. Cada una funciona por su cuenta: si una falla, la otra sigue.

| Montaje | BOOT de la placa | Pulsador externo |
|---|---|---|
| ESP32-C3 + GC9A01 | GPIO 9 | **GPIO 0** |
| ESP32-C3 + OLED | — (el 9 es el SCL) | **GPIO 0** |
| ESP32-S3 (cualquier pantalla) | GPIO 0 | **GPIO 18** |

**Pulsador externo:** una pata al GPIO y la otra a `GND`. El firmware activa el
pull-up interno, así que no hace falta resistencia a 3V3. En la C3 va **directo
al GPIO 0, sin resistencia en serie** (desde 2026-12-03): no es pin de
strapping ni saca señal al arrancar. Antes iba al GPIO 21, que es el TX del
UART0 y necesitaba 1 kΩ en serie por si se pulsaba al encender. El GPIO 0 es
también una pata del cristal opcional de 32 kHz, que las placas C3 corrientes
no llevan.

⚠️ El BOOT es un pin de *strapping*: **no lo mantengas pulsado al encender o al
reiniciar**, o la placa entra en modo descarga en vez de arrancar. Por eso el
botón que va a usar el usuario es el externo, en un pin que no lo es.

Si se monta un módulo GC9A01 de 8 pines, su retroiluminación (`PIN_TFT_BL`)
irá al GPIO 21, que quedó libre.

> **Pendiente en la S3 del banco (2026-09-25):** su GPIO 18 se lee siempre
> pulsado sin nada conectado a propósito; algo lo une a GND, probablemente un
> cable de la protoboard (está junto al 17, el `DIN` del altavoz). No afecta al
> BOOT, que sigue funcionando. Al arrancar, la consola lo avisa con
> `[FED] AVISO: GPIO 18 se lee pulsado al arrancar`.

Cada pulsación le da un manojo de ichu; mantenido 2 s, uno cada 300 ms. El
dispositivo lo pide a la app por BLE, que es quien sabe cuánto hay. Sin móvil
conectado suena el aviso suave y no pasa nada más.

Para comprobarlo por Serial: `status` muestra `boton_comer=PULSADO` o `libre`,
y debajo cada entrada por separado. `feed` equivale a pulsarlo.

---

## Buzzer pasivo *(implementado)*

| Pin del buzzer | ESP32-C3 | ESP32-S3 |
|---|---|---|
| `+` | **GPIO 4** | **GPIO 5** |
| `−` | `GND` | `GND` |

Debe ser **pasivo** (necesita una señal PWM para sonar). Un buzzer *activo* solo
emite un pitido fijo y no sirve para melodías.

En el C3, GPIO 4 es además `MTMS` del JTAG. Como GPIO normal funciona sin
problema; solo estorbaría depurando por JTAG con sonda física.

### Comprobar que funciona

Sin necesidad del móvil, por Serial:

```
beep            suena la fanfarria de subida de nivel
beep <melodia>  boot, level_up, goal, streak, happy, wake, worried, sleepy, touch
mute / unmute   silencia o reactiva
```

Al arrancar la placa suena el acorde `boot` y el Monitor muestra:

```
[BUZ] Buzzer en GPIO 5 (canal LEDC 0)
[BUZ] > boot
```

La línea `[BUZ] > <melodia>` aparece cada vez que arranca una melodía. **Si esa
línea sale pero no se oye nada, el problema es de cableado o del buzzer**, no
del firmware: repasa polaridad (`+` al GPIO, `−` a GND) y confirma que el módulo
sea pasivo.

Volumen: se controla con el duty del PWM (`BUZZER_DUTY` en `config.h`). Está al
50 %, que es el máximo; bajarlo a 128–256 lo hace más discreto.

---

## Amplificador MAX98357A + altavoz *(implementado, montaje con pantalla redonda)*

Sustituye al buzzer en los entornos `*-gc9a01`: las mismas nueve melodías salen
por un altavoz de verdad. Los entornos `*-oled` siguen usando el buzzer.

| Pin del MAX | ESP32-S3 | ESP32-C3 |
|---|---|---|
| `Vin` | 5V | 5V |
| `GND` | GND | GND |
| `BCLK` | **GPIO 15** | **GPIO 4** |
| `LRC` | **GPIO 16** | **GPIO 1** |
| `DIN` | **GPIO 17** | **GPIO 20** |
| `GAIN`, `SD` | al aire | al aire |

**Altavoz:** a los bornes `+` y `−`. **Ninguno de los dos cables va a GND**: la
salida es en puente y los dos bornes llevan señal.

**En el C3 el `RST` de la pantalla pasa a 3V3**, porque el GPIO 1 que usaba es
ahora `LRC`. El firmware ya lo sabe: con el audio I2S compila con `RST = -1`.

Volumen: arranca en 6/9. La escala está calibrada a un altavoz de móvil
Samsung) y se cambia con `vol <0-9>` en la consola. Si la placa se reinicia al
sonar, pon un electrolítico de 100–470 µF entre `Vin` y `GND` del MAX.

Para probar solo el amplificador, sin el firmware completo:

```bash
pio run -e s3-audiotest -t upload --upload-port COM3
```

Toca en bucle un tono, una escala y un barrido. Después hay que volver a subir
el firmware normal.

---

## Alimentación (montaje final)

Batería LiPo 3.7 V 2000 mAh → módulo TP4056 (carga a 500 mA) → regulador 3.3 V →
ESP32-C3. Pendiente de montar; durante el desarrollo se alimenta por USB.
