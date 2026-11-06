# Vizka — guía para empezar

Mascota física (ESP32) + app Android que detecta si el estudiante estudia o se
distrae usando el uso real del móvil, y reacciona con estados emocionales y
evolución tipo Tamagotchi. Proyecto para el I Concurso de Proyectos FIEE-UNMSM.

---

## ⚠️ Antes de nada: extrae en una ruta CORTA

**Extrae este proyecto en algo como `C:\vizka`**, no en
`C:\Users\TuNombre\Downloads\Nueva carpeta\proyecto\...`.

Windows tiene un límite de 260 caracteres en las rutas, y la librería Bluetooth
que usamos (NimBLE) tiene carpetas muy anidadas. Si la ruta de partida es larga,
la compilación **falla con errores que no mencionan las rutas para nada**:

```
fatal error: ../include/store/config/ble_store_config.h: No such file or directory
```

Parece que falta un archivo. No falta: es que Windows no puede abrirlo porque la
ruta completa se pasa del límite. Está comprobado — desde `C:\vizka` compila; desde
una ruta larga, no.

---

## Qué hay aquí

| Carpeta | Contenido |
|---|---|
| `firmware/` | Código del dispositivo ESP32 (PlatformIO) |
| `app/` | App Android (Kotlin + Jetpack Compose, Gradle) |
| `docs/` | Documentación. **Empieza por `conexiones-hardware.md`** |
| `firmware/dist/` | Binarios ya compilados, por si quieres probar sin compilar |

---

## Camino rápido: probar sin compilar nada

En `firmware/dist/` está todo listo:

- **`vizka-c3-oled.bin`** — firmware para ESP32-C3 con la OLED pequeña.
  Se graba en la dirección `0x0` desde <https://espressif.github.io/esptool-js/>
  (Chrome o Edge).
- **`vizka-app-debug.apk`** — la app Android.
- **`LEEME.md`** — instrucciones detalladas de las dos cosas, incluido el permiso
  de «acceso a datos de uso», que hay que dar a mano y es donde todo el mundo se
  atasca.

---

## Camino completo: compilar el firmware

1. Instala **Visual Studio Code** y, dentro, la extensión **PlatformIO IDE**.
2. Abre la carpeta **`firmware/`** (no la raíz del proyecto: PlatformIO necesita
   ver el `platformio.ini` en la carpeta que abre).
3. La primera compilación **tarda varios minutos y necesita internet**: está
   descargando el compilador de RISC-V y cinco librerías. Las siguientes son de
   segundos.

### Compilar y subir

```bash
pio run -e c3-oled -t upload
```

**Hay que indicar el entorno con `-e`.** No hay entorno por defecto a propósito:
el proyecto soporta dos placas y dos pantallas, y sin decirlo no se puede
adivinar cuál quieres.

| Entorno | Placa | Pantalla |
|---|---|---|
| `c3-oled` | ESP32-C3 | SSD1306 128×64 (I2C) |
| `c3-gc9a01` | ESP32-C3 | GC9A01 redonda 240×240 (SPI) |
| `s3-oled` | ESP32-S3 | SSD1306 |
| `s3-gc9a01` | ESP32-S3 | GC9A01 redonda |

`pio run` sin `-e` compila los cuatro sin subir nada. Úsalo antes de dar por
buenos unos cambios: el C3 tiene menos memoria que el S3 y hay fallos que solo
aparecen ahí.

### Ver qué hace el dispositivo

```bash
pio device monitor -e c3-oled
```

Escribe `help` y Enter: hay una consola con comandos para cambiar el estado de
la mascota, probar melodías y diagnosticar la pantalla. **Sirve para probarlo
todo sin la app.**

---

## Compilar la app

Necesitas **Android Studio**. Desde `app/`:

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

El APK sale en `app/build/outputs/apk/debug/`. Son 137 pruebas unitarias y deben
pasar todas.

---

## Conexiones

Están en **[`docs/conexiones-hardware.md`](docs/conexiones-hardware.md)**, con el
detalle de por qué cada pin. Resumen para ESP32-C3:

| Componente | Pines |
|---|---|
| OLED SSD1306 (I2C) | `SDA`→**GPIO 8**, `SCL`→**GPIO 9**, `VCC`→**3V3** |
| GC9A01 redonda (SPI) | `SCL`→**6**, `SDA`→**7**, `DC`→**5**, `CS`→**10**, `RST`→**1** |
| Buzzer pasivo | `+`→**GPIO 4** |
| Táctil TTP223 | `I/O`→**GPIO 3** |
| Botón de alimentar | pulsador de **GPIO 21** a GND (con 1 kΩ en serie); para probar vale el **BOOT** de la placa |

⚠️ Todo a **3.3 V**, nunca a 5 V. Y no uses GPIO 2 para nada: es un pin de
*strapping* y puede impedir que la placa arranque.

---

## Reglas del proyecto

Antes de tocar código, estas cuatro no se negocian — están explicadas en
`CLAUDE.md`:

1. **La placa objetivo es el ESP32-C3.** El S3 es solo banco de pruebas. Nunca
   optimizar para el S3.
2. **El progreso se frena, nunca retrocede.** Ninguna mecánica puede restar XP;
   es el diferenciador frente a las apps punitivas y está comprometido en la
   inscripción al concurso.
3. **Todo el procesamiento es local.** No hay servidor ni telemetría.
4. **La lógica de dominio es pura y testeable.** Nada de relojes ni sensores
   dentro de `domain/`: el tiempo se inyecta como parámetro.

---

## Documentación

| Documento | Para qué |
|---|---|
| `docs/conexiones-hardware.md` | Cableado verificado de todo |
| `docs/como-subir-firmware.md` | Grabar el firmware, con solución de problemas |
| `docs/como-compilar-app.md` | Compilar la app |
| `docs/protocolo-ble.md` | Contrato app↔firmware. **Fuente única de verdad** |
| `docs/mecanica-comida.md` | Diseño de comida y hambre (cerrado, sin implementar) |
| `docs/ahorro-energia.md` | Consumo y qué se hizo para bajarlo |
| `CLAUDE.md` | Estado del proyecto, reglas y tropiezos ya resueltos |

**`CLAUDE.md` tiene una sección de «tropiezos ya resueltos»** con una docena de
problemas que costaron horas cada uno. Léela antes de pelearte con algo: hay
buenas probabilidades de que ya esté ahí.
