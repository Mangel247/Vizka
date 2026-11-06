# Resumen de la sesión de trabajo — agosto 2026

> Complemento a `CLAUDE.md` (que se carga automáticamente). Aquí está el detalle
> cronológico y las decisiones descartadas, que no caben en el contexto base.

---

## 1. Objetivo

**Vizka**: mascota física (ESP32-C3 + OLED) + app Android que detecta con
`UsageStatsManager` si el estudiante estudia o se distrae, y traduce eso a un
estado emocional que envía por BLE al dispositivo. Progresión tipo Tamagotchi
(huevo → cría → joven → adulto → sabio).

Proyecto para el **I Concurso de Proyectos FIEE-UNMSM**. Se llamaba **EstudIA**;
renombrado a **Vizka** (de *vizcacha*) el 2026-07-26.

**Diferenciador:** el estado sale del comportamiento digital real, no de
temporizadores manuales. El sistema *observa*, no *pregunta*.

---

## 2. Cronología de lo construido

1. Planificación: monorepo `firmware/` + `app/`, fases de implementación
2. Módulo 1: PlatformIO + NimBLE + OLED + parser JSON
3. Soporte ESP32-S3 como banco de pruebas (el C3 no había llegado)
4. Diagnóstico I2C (la pantalla no encendía)
5. Consola Serial de diagnóstico
6. Módulo 2a: refactor de `main.cpp` (400 → 55 líneas, 5 módulos)
7. App Android base: proyecto Gradle + cliente BLE
8. Renombrado EstudIA → Vizka (88 ocurrencias, 24 archivos)
9. Anexo 1 de inscripción (**ya entregado por el usuario**)
10. Fase 4a: `StateEngine` puro + 24 pruebas
11. Fase 4b: detección de uso real + clasificación
12. Fase 4c: foreground service con envío automático
13. Módulo 5a: XP, niveles, rachas persistentes
14. Sprites: 3 iteraciones con primitivas + 4 con arte ASCII
15. Motor de animaciones con movimiento por estado
16. Gestión de energía (80 MHz + escalera de apagado)
17. Investigación web: cifras reales del C3
18. Rediseño estético: tema de la puna andina
19. Las 9 mejoras de UX (pestañas, onboarding, widget, modo demo…)
20. Diseño de la mecánica de comida (cerrado, sin implementar)

---

## 3. Decisiones técnicas y alternativas descartadas

| Alternativa descartada | Motivo |
|---|---|
| **Hilt** | Para 4 dependencias, contenedor manual es más claro. Entra con Room |
| **Room** ahora | Persistir 6 escalares no justifica migración a mitad de proyecto |
| **Light-sleep automático** (130 µA con BLE) | `CONFIG_PM_ENABLE` no activado en Arduino |
| **Modem-sleep 2 MHz** (~3 mA) | Apaga la radio; inservible aquí |
| **Hibernación** | Solo despierta por timer; se perdería el despertar por toque |
| **Caducidad de comida (7 días)** | Contradice «el progreso nunca retrocede». El usuario lo aceptó |
| **Horario de sueño declarado** | Lo declararía el propio tramposo |
| **Confirmación cada 25 min** | Impone ritmo Pomodoro a quien no estudia así |
| **Pantalla GC9A01 ahora** | Duplica el consumo; pospuesta a noviembre |
| **`lib/` de PlatformIO** | 5 librerías añaden complejidad sin aportar |
| **Librería de gráficos** | 7 barras y una línea no lo justifican |

---

## 4. Problemas resueltos (14)

Ver la lista completa en `CLAUDE.md` → «Tropiezos ya resueltos».

Los tres que más costaron:

**Pantalla que no encendía.** `Adafruit_SSD1306::begin()` solo devuelve `false`
si falla el `malloc`; **nunca comprueba que el chip exista**. Se añadió sondeo
manual del bus y los comandos `scan`, `watch`, `test`.

**Detección siempre en `IDLE`.** `UsageStatsManager` informa de *transiciones*,
no de estado. Si el usuario lleva 10 minutos en TikTok no hay eventos nuevos, y
la consulta concluía «no usa nada» — exactamente lo contrario de la verdad.
Solución: `ForegroundTracker` que recuerda la última app vista.

**BLE colgado en «Conectando…» (status 133).** Dos causas simultáneas:
conectar en el mismo instante en que se detiene el escaneo, y no cerrar el
cliente GATT en los intentos fallidos (Android agota las ranuras y falla en
silencio). Solución: 350 ms de margen, `closeGatt()` en todos los caminos y
timeout de 12 s.

---

## 5. Estado al cerrar la sesión

**Verificado en hardware:**
- Firmware compila en C3 (43.4% flash) y S3 (17.6%), sube y arranca
- BLE anunciando como `Vizka`, OLED con sprites y animaciones
- Gestión de energía activa (80 MHz, atenuación al minuto)
- App: 66 pruebas 0 fallos; detección real verificada (llegó a `worried` sola
  tras 5 min en TikTok)
- XP, niveles y rachas persistentes

**Diseñado sin implementar:** mecánica de comida (`docs/mecanica-comida.md`)

**En la especificación sin implementar:** buzzer, sensor táctil, bajo consumo
por inactividad prolongada verificado

**Sin probar:** deep-sleep completo, widget en pantalla de inicio, onboarding
tras el arreglo de insets, conexión BLE tras el arreglo del status 133

---

## 6. Lo inmediato

Estaba acordado empezar por **buzzer y sensor táctil** — están en la
especificación original, siguen sin implementar y son lo que más aporta al video
del 26–28 de agosto (sonido al subir de nivel, acariciar al bicho).

Pendientes por orden en `CLAUDE.md` → «Pendiente, por orden».

**Recomendación con urgencia: inicializar git.** El proyecto no tiene control de
versiones, y hay un compañero que va a tocar el código.

---

## 7. Preferencias del usuario observadas

- Pide **resumen tras cada módulo** antes de continuar (instrucción del inicio)
- Quiere entender **el porqué** de cada decisión, no solo el resultado
- Toma decisiones de diseño propias y las razona bien (rechazó el Pomodoro
  forzado por imponer un método; ajustó los umbrales de XP)
- Acepta correcciones cuando van argumentadas (retiró la caducidad de la comida
  al ver que contradecía su propio principio)

## 8. Convenciones de código

- Comentarios **en español**, explicando **por qué**, no qué
- **Sin tildes en cadenas Serial** del firmware (los terminales no siempre
  decodifican UTF-8)
- Archivos generados con cabecera «ARCHIVO GENERADO. No editar a mano»
- Tests con nombres descriptivos entre backticks

## 9. Datos que conviene no perder

- **TikTok es `com.zhiliaoapp.musically`** — conservó el paquete de Musical.ly
  tras la adquisición de 2018
- El **video de agosto es solo eliminatorio**; la versión buena es noviembre
- La app envía **latido cada 30 s** y el umbral de atenuación es 60 s → con la
  app activa la pantalla **nunca se apaga**. Es el comportamiento correcto, y
  salió de combinar ambos valores, no de un diseño explícito
- Un usuario normal tarda **~3 meses en llegar a Sabio** → empezando en agosto,
  en noviembre tendría la mascota al máximo para la sustentación
- Puerto de la placa: **COM3** (CH343, VID:PID `1A86:55D3`)
- Móvil: **Xiaomi 25100RA69G**, Android 16, por **depuración inalámbrica**
- El **Bluetooth del PC está apagado**: impide probar BLE desde el PC con `bleak`
