# Vizka 🥚

Compañero físico de hábitos de estudio: un dispositivo tipo mascota (ESP32-C3 +
OLED) vinculado por BLE a una app Android que detecta, con datos reales de uso del
celular, si el estudiante está enfocado o distraído, y reacciona con animaciones,
sonidos y una progresión de niveles tipo Tamagotchi.

## Estructura del repo

```
Vizka/
├── docs/          Especificaciones y el contrato BLE (fuente única de verdad)
├── firmware/      ESP32-C3 · PlatformIO + NimBLE + Adafruit SSD1306
└── app/           Android · Kotlin + Jetpack Compose + Room + Hilt  (pendiente)
```

## Firmware — estado actual (Módulo 1)

Andamiaje mínimo demostrable **sin la app**:
- Servidor BLE que recibe JSON por una característica GATT de escritura.
- Parser de JSON → salida por Serial.
- OLED SSD1306 con un sprite de prueba + el estado recibido.

### Placas

> **La placa objetivo del proyecto es el ESP32-C3.** El ESP32-S3 está soportado
> solo como banco de pruebas temporal mientras llega el C3 — no es la placa
> final y no se debe optimizar nada para él.

Hay **dos placas y dos pantallas**, y cada combinación es un entorno con el
nombre `<placa>-<pantalla>`:

| Entorno | Placa | Pantalla | Rol |
|---|---|---|---|
| `c3-gc9a01` | ESP32-C3 | GC9A01 redonda 240×240 | **Objetivo real del proyecto** |
| `c3-oled`   | ESP32-C3 | SSD1306 128×64 | Objetivo, con la pantalla de respaldo |
| `s3-gc9a01` | ESP32-S3 | GC9A01 redonda | Banco de pruebas *(lo que se usa hoy)* |
| `s3-oled`   | ESP32-S3 | SSD1306 128×64 | Banco de pruebas, respaldo |

Cambiar de pantalla es cambiar el `-e` del comando; no hay que editar ningún
archivo. La OLED se mantiene viva a propósito como plan B de la demo.

```bash
pio run                                             # compila los cuatro
pio run -e s3-gc9a01 -t upload --upload-port COM3   # subir la redonda
```

**No hay `default_envs` a propósito**: así `pio run` verifica las cuatro
combinaciones y un fallo exclusivo del C3 no pasa inadvertido. El que manda
para decisiones de memoria y rendimiento es siempre el C3.

### Cómo compilar y probar

> Guía detallada paso a paso, con solución de problemas:
> [`docs/como-subir-firmware.md`](docs/como-subir-firmware.md)

1. Abre la carpeta `firmware/` en VS Code (con la extensión PlatformIO instalada).
2. Pulsa **Build** (✓) y luego **Upload** (→) con la placa conectada por USB.
3. Abre el **Serial Monitor** (icono de enchufe) a 115200 baudios.
4. Desde el móvil, con la app **nRF Connect** (gratis): escanea → conéctate a
   `Vizka` → en el servicio `8e7a1000-…` escribe en la característica
   `8e7a1001-…` un JSON como:

   ```json
   {"state":"happy","level":3,"xp":145}
   ```

   Verás el JSON en el Serial y el estado actualizado en la OLED.

Contrato completo en [`docs/protocolo-ble.md`](docs/protocolo-ble.md).

### Consola de pruebas por Serial

Para probar sin el móvil, escribe en el Monitor Serial y pulsa Enter:

| Comando | Qué hace |
|---|---|
| `happy`, `sad`, `idle`… | Cambia el estado directamente |
| `{"state":"sad","level":2}` | JSON completo (mismo parser que BLE) |
| `status` | Estado, nivel, XP y si hay BLE conectado |
| `scan` / `scan <sda> <scl>` | Escanea el bus I2C (pines de `config.h` u otros) |
| `watch` | Sondeo continuo 30 s — caza contactos intermitentes |
| `test` | Prueba de hardware de la pantalla (enciende todos los píxeles) |
| `help` | Lista los comandos y los estados válidos |

## App Android

Pendiente (siguiente fase). Ver el plan de implementación acordado.
