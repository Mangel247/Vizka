# Cómo subir el firmware al ESP32 (guía paso a paso)

Guía para hacerlo por tu cuenta desde VS Code. Al final hay una sección de
problemas típicos: **si algo falla, búscalo ahí antes que nada.**

---

## Paso 0 — Abre la carpeta correcta (¡importante!)

En VS Code: **Archivo → Abrir carpeta…** y elige:

```
Vizka\firmware
```

**No abras `Vizka\` (la raíz del repo).** PlatformIO busca el archivo
`platformio.ini` en la raíz de la carpeta abierta; si abres el repo entero no
detecta el proyecto y no aparecen los botones.

Sabrás que lo detectó porque en la **barra azul de abajo** salen los iconos de
PlatformIO (✓ → 🔌 🗑) y un icono de alien 👽 en la barra lateral.

---

## Paso 1 — Conecta la placa por USB

Usa un cable que transfiera **datos** (muchos cables son solo de carga).

Para comprobar que Windows la ve: en la barra de abajo de VS Code, el nombre del
puerto (`Auto` o `COMx`). O desde la terminal de VS Code:

```
pio device list
```

Debe aparecer algo distinto de `COM1`. En esta placa aparece como
`USB-Enhanced-SERIAL CH343 (COM3)`.

> `COM1` es el puerto legacy de la placa madre, **no** es el ESP32. Si solo ves
> ese, la placa no está siendo reconocida (ver problemas típicos).

---

## Paso 2 — Cierra el Monitor Serial si lo tienes abierto

Este es **el error más frecuente**. El monitor mantiene el puerto COM ocupado y
el upload falla. Ciérralo con la papelera 🗑 del panel de terminal, o `Ctrl+C`.

---

## Paso 3 — Sube el código

Pulsa la **flecha →** en la barra azul de abajo (atajo: `Ctrl+Alt+U`).

Verás en la terminal cómo compila, luego `Connecting...`, luego el progreso de
escritura en porcentaje. Terminó bien si aparece:

```
Hash of data verified.
Leaving...
Hard resetting via RTS pin...
========================= [SUCCESS] Took XX seconds ====================
```

---

## Paso 4 — Mira la salida Serial

Pulsa el **enchufe 🔌** (atajo: `Ctrl+Alt+S`). Deberías ver el arranque:

```
== Vizka firmware - modulo 1 ==
[HW] Placa: ESP32-S3 (desarrollo)
[HW] I2C  SDA=8 SCL=9
[OLED] Inicializada
[BLE] Anunciando como "Vizka"
```

Si conectas el monitor tarde, ese texto ya pasó. Pulsa el **botón físico de
RESET / EN** de la placa para verlo otra vez.

Para salir del monitor: `Ctrl+C`.

---

## Equivalentes por terminal

Si prefieres la terminal de VS Code (`Ctrl+ñ`), desde la carpeta `firmware/`:

| Acción | Comando |
|---|---|
| Compilar los cuatro entornos | `pio run` |
| Subir, pantalla redonda      | `pio run -e s3-gc9a01 -t upload --upload-port COM3` |
| Subir, OLED pequeña          | `pio run -e s3-oled -t upload --upload-port COM3` |
| Ver Serial           | `pio device monitor -p COM3 -b 115200` |
| Listar puertos       | `pio device list` |
| Limpiar compilación  | `pio run -t clean` |

---

## Elegir placa Y pantalla

Cada combinación tiene su propio entorno, con el nombre `<placa>-<pantalla>`:

| Entorno | Placa | Pantalla |
|---|---|---|
| `s3-gc9a01` | ESP32-S3 (pruebas) | GC9A01 redonda 240×240 (SPI) |
| `s3-oled`   | ESP32-S3 (pruebas) | SSD1306 128×64 (I2C) |
| `c3-gc9a01` | **ESP32-C3 (objetivo)** | GC9A01 redonda |
| `c3-oled`   | **ESP32-C3 (objetivo)** | SSD1306 |

Cambiar de pantalla es **cambiar el `-e` del comando**, nada más: no hay que
editar ningún archivo ni recordar comentar una línea. El firmware es el mismo;
lo único que cambia es qué implementación de pantalla se compila.

```bash
pio run -e s3-gc9a01 -t upload --upload-port COM3   # redonda
pio run -e s3-oled   -t upload --upload-port COM3   # OLED
```

**No hay `default_envs` a propósito.** Así `pio run` a secas compila las cuatro
combinaciones —que es la única forma de que un fallo exclusivo del C3 no pase
inadvertido— y subir obliga a decir a dónde.

> El botón de subir del IDE no sabe cuál quieres: sin `default_envs` te pedirá
> elegir entorno. Desde la terminal, usa los comandos de arriba.

El cableado de cada pantalla está en
[conexiones-hardware.md](conexiones-hardware.md).

---

## Problemas típicos

### «could not open port COM3 / Access is denied»
El puerto está ocupado. Causas, por orden de probabilidad:
1. Tienes el **Monitor Serial abierto** → ciérralo.
2. Tienes otra ventana de VS Code o el Arduino IDE con el puerto abierto.
3. Desconecta y reconecta el cable USB.

### No aparece ningún COM nuevo al conectar
1. **Cambia el cable USB** — la causa nº1. Muchos son solo de carga.
2. Revisa el **Administrador de dispositivos** (clic derecho en Inicio):
   - ¿Aparece con un ⚠️ amarillo? Falta el driver → instala el del chip
     (CH340/CH343 de WCH, o CP210x de Silicon Labs).
   - ¿No aparece nada al conectar/desconectar? Prueba otro puerto USB.

### «Failed to connect to ESP32: Wrong boot mode detected»
La placa no entró en modo de programación. Fuerza el modo manual:
1. Mantén pulsado el botón **BOOT**.
2. Sin soltarlo, pulsa y suelta **RESET / EN**.
3. Suelta **BOOT**.
4. Lanza el upload de inmediato.

### El Monitor Serial se abre y «se queda cargando» / no sale nada

**No está colgado.** Si ves la cabecera `--- Terminal on COM3 | 115200 8-N-1`,
el puerto se abrió bien. El firmware **solo imprime al arrancar** o cuando le
mandas un comando, así que en reposo no muestra nada.

- Para ver el arranque: pulsa el botón **RESET / EN** de la placa.
- Para comprobar que responde: escribe `help` y pulsa **Enter**.

### El Monitor Serial se abre pero sale vacío
Suele ser el flag `ARDUINO_USB_CDC_ON_BOOT` mal puesto para el puerto que usas:
- Conectado por puerto **UART** (chip CH343/CP2102) → debe estar en **0**
- Conectado por puerto **USB nativo** del ESP32 → debe estar en **1**

Está en `platformio.ini`, en el bloque de cada placa. Si lo cambias, hay que
**volver a subir** el firmware para que surta efecto.

Comprueba también que la velocidad sea **115200**.

### Sale texto ilegible o símbolos raros
Velocidad incorrecta. Debe ser `115200` (ya está fijado en `monitor_speed`).

### «Please specify `upload_port`»
Hay varios puertos y no sabe cuál. Usa `--upload-port COM3`, o añade la línea
`upload_port = COM3` al bloque de tu placa en `platformio.ini`.
