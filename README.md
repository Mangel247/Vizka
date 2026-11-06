# Vizka 🥚

Mascota física de estudio para el **I Concurso de Proyectos FIEE-UNMSM**. Un
dispositivo ESP32 con pantalla redonda, vinculado por Bluetooth a una app
Android que detecta, con datos reales de uso del móvil, si el estudiante está
enfocado o distraído. La mascota —una vizcacha andina— reacciona con
emociones, sonidos y una evolución tipo Tamagotchi.

> **La distracción frena el progreso, nunca lo resta.** Y todo se procesa en el
> móvil: no hay servidor ni telemetría.

## Estructura del repo

```
Vizka/
├── app/        App Android · Kotlin + Jetpack Compose
├── firmware/   Dispositivo ESP32-C3 · PlatformIO + NimBLE
│   ├── assets/carcasa/   Carcasa «madriguera» imprimible (STL) y guía de montaje
│   └── tools/            Importador de arte, sprites y generador de la carcasa
└── docs/       Especificaciones y contrato BLE (fuente única de verdad)
```

Para empezar desde cero: [`EMPIEZA-AQUI.md`](EMPIEZA-AQUI.md).

## Cómo funciona

1. **De paseo.** El estudiante saca a pasear a la mascota (una sesión de
   estudio). Mientras no use apps de distracción, el paseo genera **ichu**, la
   paja de la puna: 1 manojo cada 15 min.
2. **A comer.** Con el botón del dispositivo se le da un bocado. Cada manojo da
   XP, y con XP la mascota evoluciona: huevo → cría → joven → adulto → sabio.
3. **Emociones.** La app vigila el uso real del móvil (`UsageStatsManager`) y
   la mascota se pone contenta, emocionada, preocupada, triste o somnolienta
   según lo que hace el estudiante.
4. **Cuidado.** Si se deja de alimentar durante días, se debilita y puede
   morir, siempre con avisos antes. Es la única forma de perder el progreso.

## App Android

| Pestaña | Qué hace |
|---|---|
| Mascota | Estado, nivel, ichu, paseo y conexión con el dispositivo |
| **Hablar** | Charla por texto o por voz; la mascota contesta con su estado real y con su propia voz, por el altavoz del dispositivo |
| Estadísticas | Minutos de estudio, gráfico semanal, rachas, caricias, evoluciones |
| Ajustes | Meta diaria, clasificación de apps, notificaciones y voz (niño, tierna, normal) |

Además: onboarding, widget de escritorio, notificaciones de logros, de
distracción y de racha, y modo demo (×15, ×60, ×120) para presentaciones.

La lógica de dominio es pura y está cubierta por **154 pruebas unitarias**.

```bash
cd app
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Guía con solución de problemas: [`docs/como-compilar-app.md`](docs/como-compilar-app.md).

## Firmware

- Servidor BLE (NimBLE) con estado, eventos y voz.
- Pantalla redonda GC9A01 (240×240) con arte en pixel art por etapa, o una OLED
  SSD1306 como plan B.
- Sonido por altavoz (MAX98357A, I2S) o buzzer; la mascota habla y mueve la boca.
- Caricia con sensor táctil y botón para comer.
- Recuerda su estado sin móvil y sincroniza al reconectar.

> **La placa objetivo es el ESP32-C3.** El ESP32-S3 es solo banco de pruebas.

| Entorno | Placa | Pantalla |
|---|---|---|
| `c3-gc9a01` | ESP32-C3 | GC9A01 redonda — **objetivo** |
| `c3-oled`   | ESP32-C3 | SSD1306 128×64 |
| `s3-gc9a01` | ESP32-S3 | GC9A01 redonda — banco de pruebas |
| `s3-oled`   | ESP32-S3 | SSD1306 128×64 |

```bash
cd firmware
pio run                                             # compila los cuatro entornos
pio run -e c3-gc9a01 -t upload --upload-port COM3   # sube a la placa objetivo
```

Guías: [`docs/como-subir-firmware.md`](docs/como-subir-firmware.md) ·
[`docs/comandos-consola.md`](docs/comandos-consola.md) (pruebas sin móvil por
el monitor serie).

## Carcasa

Roca de 78 × 78 × 75 mm en forma de madriguera, generada con Blender a partir
de un modelo base. Se imprime en 5 piezas (unos 33 g de PLA) y se cierra con 6
tornillos M2×8. Las piezas y el orden de montaje están en
[`firmware/assets/carcasa/LEEME.md`](firmware/assets/carcasa/LEEME.md).

## Documentación

| Documento | Contenido |
|---|---|
| [`protocolo-ble.md`](docs/protocolo-ble.md) | Contrato app ↔ firmware |
| [`conexiones-hardware.md`](docs/conexiones-hardware.md) | Cableado verificado |
| [`mecanica-comida.md`](docs/mecanica-comida.md) | Paseo, ichu, hambre y cuidado |
| [`ahorro-energia.md`](docs/ahorro-energia.md) | Consumo real del C3 |
| [`especificacion-sprites.md`](docs/especificacion-sprites.md) | Formato del arte |
| [`anexo1-inscripcion.md`](docs/anexo1-inscripcion.md) | Inscripción al concurso |
