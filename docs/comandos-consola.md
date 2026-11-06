# Comandos de la consola del dispositivo

Chuleta para subir el firmware a la **ESP32-C3** y probar la mascota desde el
PC, sin necesidad del móvil. Los comandos de PlatformIO se ejecutan **desde la
carpeta `firmware/`**, en una terminal abierta después de configurar el PATH.

---

## Subir el firmware

```bash
pio run -e c3-gc9a01 -t upload --upload-port COM4
```

| Entorno | Cuándo usarlo |
|---|---|
| `c3-gc9a01` | **C3 con pantalla redonda y altavoz** (el montaje actual) |
| `c3-oled` | C3 con la OLED pequeña y buzzer (plan B) |
| `s3-gc9a01` | Banco de pruebas S3 con pantalla redonda (`--upload-port COM3`) |

⚠️ El entorno tiene que coincidir con la pantalla conectada. Con `c3-oled` y la
pantalla redonda puesta, el firmware arranca pero **no se ve nada**: ni siquiera
intenta usarla.

**Si no sube** («Failed to connect»): mantén pulsado **BOOT**, pulsa y suelta
**RESET**, suelta **BOOT** y vuelve a ejecutar el comando.

**Si el puerto no es COM4:**

```bash
pio device list
```

La C3 aparece como «Dispositivo serie USB» con `VID:PID=303A:1001`.

---

## Abrir la consola

```bash
pio device monitor -p COM4 -b 115200
```

Escribe un comando y pulsa **Enter**. Para salir del monitor: **Ctrl + C**.

> El monitor ocupa el puerto: ciérralo antes de volver a subir el firmware.

---

## Volumen y sonido

| Comando | Qué hace |
|---|---|
| `vol` | Muestra el volumen actual (0–9) |
| `vol 8` | Cambia el volumen (de `0` a `9`). **Se guarda** |
| `peak` | Muestra el techo: cuánto suena el volumen 9 |
| `peak 12800` | Sube (o baja) el techo, de `500` a `30000`. **Se guarda** y suena la fanfarria para oírlo |
| `mute` | Silencia todo |
| `unmute` | Vuelve a activar el sonido |
| `beep` | Suena la fanfarria de evolución |
| `beep <melodía>` | Suena una melodía concreta, p. ej. `beep feed` |

**Melodías:** `boot`, `level_up`, `goal`, `streak`, `happy`, `wake`,
`worried`, `sleepy`, `touch`, `feed`, `farewell`.

### Más fuerte que el volumen 9

El volumen 9 llega al **techo**, que de fábrica es `6400` de un máximo de
`32767`: estaba calibrado para un altavoz de móvil que saturaba ahí. Si con tu
altavoz el 9 suena limpio, súbelo poco a poco y escucha:

```text
peak 9600
peak 12800
peak 16000
```

Quédate con el último que suene **limpio**. Si suena rasposo o «roto», baja al
anterior. Al subir el techo, todos los niveles suben a la vez (son fracciones
de él). El volumen y el techo se guardan en la placa y sobreviven al reinicio.

Más ganancia por hardware, en el pin `GAIN` del MAX98357A:

| Pin `GAIN` | Ganancia |
|---|---|
| Al aire (por defecto) | 9 dB |
| A GND | 12 dB |
| Resistencia de 100 kΩ a GND | 15 dB |

Con buzzer piezo (entornos `*-oled`) no hay techo: `peak` no hace nada.

---

## Estados de la mascota

Escribe el nombre del estado tal cual:

| Comando | Cómo se ve |
|---|---|
| `idle` | Tranquila: respira y parpadea |
| `happy` | Contenta: bota y se balancea |
| `excited` | Muy contenta: salta |
| `worried` | Preocupada: tiembla |
| `sad` | Triste: se hunde despacio, con lágrimas |
| `sleepy` | Dormida: casi quieta, con «Z» |
| `level_up` | Evolución: salta y la pantalla destella |
| `disconnected` | Ojos en X |

> Con el móvil conectado, la app vuelve a mandar el estado real en menos de
> 30 s y pisa lo que hayas puesto. Para probar con calma, desconecta el móvil.

---

## Etapa, XP, ichu, hambre y salud

Para todo lo demás, escribe un mensaje JSON igual que los que manda la app:

| Para probar | Comando |
|---|---|
| Etapa (0 huevo · 1 cría · 2 joven · 3 adulto · 4 sabio) | `{"state":"happy","level":3}` |
| XP del anillo | `{"state":"idle","level":1,"xp":250}` |
| Contador de ichu | `{"state":"idle","food":12}` |
| Hambre | `{"state":"idle","food":5,"hungry":true}` |
| Débil (2 días sin comer) | `{"state":"sad","health":1}` |
| Muy débil (3 días sin comer) | `{"state":"sad","health":2}` |
| Volver a la normalidad | `{"state":"idle","hungry":false,"health":0}` |
| Evolución con fanfarria | `{"state":"level_up","level":2,"event":"level_up"}` |
| Meta cumplida | `{"state":"excited","event":"goal_reached"}` |

⚠️ **Cuidado con estos dos:** cambian el **recuerdo** que la placa guarda en
su memoria, y se ven al reiniciarla sin móvil:

| Para probar | Comando |
|---|---|
| Muerte (despedida y huevo nuevo) | `{"state":"idle","level":0,"xp":0,"food":0,"health":0,"event":"died"}` |
| Fijar etapa, XP e ichu a mano | `{"state":"idle","level":1,"xp":120,"food":5}` |

Al conectar el móvil, la app vuelve a mandar los valores reales: el recuerdo
se corrige solo. Pero la muerte **descarta los bocados dados sin móvil que
estuvieran pendientes**: compruébalo con `status` antes de probarla.

---

## Comer y caricias

| Comando | Qué hace |
|---|---|
| `bite` | Solo la animación de comer y su sonido. No cambia nada |
| `feed` | Igual que pulsar el botón de comer. **Con móvil:** pide un bocado a la app. **Sin móvil:** come del ichu recordado y lo deja pendiente para la app |
| `pet` | Caricia de 3 segundos, sin tocar el sensor. Con móvil, la app la cuenta en Estadísticas |

---

## Pruebas en la pantalla física

| Comando | Qué hace |
|---|---|
| `prueba` | Recorrido de 30 s sin app: dos bocados (comer), débil, muy débil y despedida. Va diciendo por consola qué deberías ver. No cambia nada guardado: al final la salud vuelve a la de antes |
| `dormir` | Reposo profundo **ya**, sin esperar los 30 min. Despierta a los 5 min o al tocar el sensor, y debe arrancar con su recuerdo. Se niega con el móvil conectado o con el recuerdo sin guardar (espera 30 s tras el último cambio) |

**Medir el consumo:** pon el multímetro en serie con la batería (en el cable
`B+` del cargador) y apunta la corriente en cada momento:

| Momento | Cómo llegar |
|---|---|
| Activa, con móvil | Conectada a la app, tocándola |
| Pantalla apagada | 5 min sin tocarla (`power` dice en qué escalón está) |
| Reposo profundo | `dormir` con la app desconectada |

Con esas tres cifras y los 1200 mAh de la batería sale la autonomía real para
el informe. El cable USB tiene que estar **desconectado**: si no, alimenta él.

---

## Diagnóstico

| Comando | Qué muestra |
|---|---|
| `status` | Estado, etapa, XP, ichu, hambre, Bluetooth, pantalla, sonido, botones y bocados pendientes |
| `help` | La lista de comandos |
| `power` | Gestión de energía (atenuado, apagado de pantalla) |
| `test` | Barras de colores en la pantalla durante 5 s: de arriba abajo, **rojo, verde, azul, blanco, crema y ámbar** |
| `test 10` | Lo mismo con el SPI más lento (10 MHz), para descartar cables largos |
| `scan` | Busca dispositivos en el bus I2C (solo la OLED) |
| `scan <sda> <scl>` | Lo mismo en otros pines, p. ej. `scan 4 5` |
| `watch` | Durante 30 s avisa cada vez que la OLED aparece o desaparece: sirve para cazar cables sueltos |

**Leer la prueba `test`:**

| Qué ves | Dónde mirar |
|---|---|
| Nada | Alimentación, o CS, DC o RST mal conectados |
| Blanco o ruido | SDA o SCL (los del SPI) mal conectados, o reloj demasiado alto: prueba `test 10` |
| Rojo y azul cambiados | El módulo es RGB y no BGR |
| Todo en su color opuesto | `TFT_INVERT_BASE` a `0` en `config.h` |

La pantalla redonda no se puede detectar (no tiene línea de vuelta): `test` y
lo que ves en ella son la única forma de saber si funciona.
