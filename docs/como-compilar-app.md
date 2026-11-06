# Cómo compilar e instalar la app Android

## Paso 0 — Instalar Android Studio (una sola vez)

Descárgalo de [developer.android.com/studio](https://developer.android.com/studio)
(~1 GB) y acepta la instalación **estándar**: incluye el SDK de Android, Gradle y
su propio JDK 17.

> No hace falta desinstalar otras versiones de Java: Android Studio usa la suya
> internamente y no interfiere con la del sistema.

---

## Paso 1 — Abrir el proyecto

En Android Studio: **File → Open…** y selecciona la carpeta:

```
Vizka\app
```

⚠️ **La carpeta `app`, no la raíz `Vizka`.** El proyecto Gradle vive ahí.
(Sí, dentro hay otra carpeta `app`: es el módulo. Es la convención de Android.)

Al abrirlo, Android Studio hará el **Gradle Sync**: descarga dependencias y
genera el *wrapper*. **La primera vez tarda varios minutos.** Si ofrece
actualizar el Android Gradle Plugin o Kotlin, **acepta** — su asistente mantiene
las versiones coherentes.

Si pide instalar componentes del SDK (platform 35, build-tools), acepta también.

---

## Paso 2 — Preparar el móvil

1. **Ajustes → Información del teléfono** → toca 7 veces en *Número de compilación*
   → se activan las Opciones de desarrollador.
2. **Ajustes → Opciones de desarrollador** → activa **Depuración por USB**.
3. Conecta el móvil por USB y **acepta el diálogo de autorización** que aparece.

El móvil debe salir en el desplegable de dispositivos, arriba en Android Studio.

---

## Paso 3 — Ejecutar

Pulsa el botón **▶ Run** (o `Shift+F10`). Compila, instala y abre la app.

### Generar un APK suelto

**Build → Build Bundle(s)/APK(s) → Build APK(s)**. Queda en:

```
app\app\build\outputs\apk\debug\app-debug.apk
```

Ese archivo se puede pasar al móvil e instalar a mano (hay que permitir
«orígenes desconocidos»).

---

## Paso 4 — Probar la conexión con el dispositivo

1. Enciende el ESP32 con el firmware cargado.
2. Activa el **Bluetooth** del móvil.
3. Abre la app y pulsa **Conectar**.
4. Acepta los permisos de Bluetooth que pida.
5. Cuando el estado sea **«Conectado ✓»**, pulsa cualquier botón de estado.

La pantalla OLED debe cambiar, y arriba a la derecha pasar de `BLE.` a `BLE*`.

El panel **Registro** de la app muestra lo que va ocurriendo: útil si algo falla.

---

## Problemas típicos

### El Gradle Sync falla la primera vez
Casi siempre es una versión del plugin. Acepta la actualización que proponga
Android Studio (**AGP Upgrade Assistant**) y vuelve a sincronizar.

### «No se encontró el dispositivo (timeout)»
1. ¿Está el ESP32 encendido y con el firmware cargado?
2. ¿Hay otra app conectada al dispositivo? **BLE admite una sola conexión**:
   si tienes nRF Connect conectado, desconéctalo primero.
3. Comprueba en el Monitor Serial que dice `[BLE] Anunciando como "Vizka"`.

### La app pide permiso de ubicación
Normal en Android 11 e inferiores: el escaneo BLE lo exigía. En Android 12+
usamos `BLUETOOTH_SCAN` con `neverForLocation` y ya no hace falta.

### No aparece el móvil en Android Studio
1. Depuración USB activada.
2. Aceptaste el diálogo de autorización en el móvil.
3. Prueba otro cable — muchos son solo de carga.
