# Vizka — contexto del proyecto

Concurso de proyectos FIEE-UNMSM. Mascota física (ESP32) + app Android que
detecta si el estudiante estudia o se distrae usando datos reales de uso del
móvil, y reacciona con estados emocionales y evolución tipo Tamagotchi.

**El proyecto se llamaba EstudIA.** Se renombró a Vizka (de *vizcacha*, roedor
andino) el 2026-07-26. No debe quedar ninguna referencia al nombre viejo.

## Fechas que mandan

| Hito | Fecha |
|---|---|
| Video de avance (5 min) — **elimatoria** | 26–28 agosto 2026 |
| Informe final | 13 noviembre 2026 |
| Exposición final | 23–25 noviembre 2026 |

El video de agosto solo sirve para pasar de ronda. La versión buena es la de
noviembre: ahí van la pantalla redonda, la mecánica de comida y la validación
con usuarios.

## Estado: qué funciona y está verificado en hardware

- **Firmware**: servidor BLE (NimBLE), parser JSON, pantalla con sprites, motor
  de animaciones por estado, gestión de energía, buzzer con melodías, consola de
  diagnóstico.
- **Dos pantallas, una interfaz**: `display_manager.h` la abstrae y
  `VIZKA_DISPLAY_GC9A01` elige cuál se compila — GC9A01 redonda 240×240 (SPI,
  activa) o SSD1306 128×64 (I2C, plan B). Las dos verificadas en hardware.
- **Sonido por altavoz**: amplificador MAX98357A por I2S en los entornos
  `*-gc9a01`; buzzer piezo en los `*-oled`. Mismas melodías, cambia solo la
  salida (`audio_i2s.cpp`). Verificado en S3 2026-09-18.
  El volumen (`vol`) y su techo (`peak`) se ajustan por consola y se guardan
  en NVS (espacio `audio`); el techo de fábrica sigue en `AUDIO_PEAK_AMPLITUDE`.
- **Caricia con el TTP223**: ojos contentos, balanceo, corazones y melodía.
  Reacción local superpuesta al estado (`petStartMs`/`petUntilMs`), sin tocar
  estado ni XP. Desde 2026-10-25 avisa a la app (`{"event":"pet"}`, una por
  caricia), que solo la cuenta en Estadísticas.
- **Vigilante del enlace huérfano** (2026-10-25): la placa corta la conexión
  tras 90 s sin escrituras (`bleTick`) y la app manda el estado cada 30 s
  aunque no haya paseo. Compilado; **sin probar con el móvil**.
- **Pruebas en la placa** (2026-10-25): `prueba` recorre comer, débil, muy
  débil y despedida en 30 s; `dormir` entra en reposo profundo para medir el
  consumo (ver `docs/comandos-consola.md`).
- **Arte detallado** en la GC9A01 (2026-09-18): cinco etapas en pixel art de
  72x72 importadas de imágenes generadas (`assets/art/`), con paleta propia por
  etapa, las ocho caras de estado generadas sobre cada dibujo y el fondo de la
  madriguera. La OLED sigue con sus sprites monocromos de 48x48.
- **App**: cliente BLE, detección de uso real (`UsageStatsManager`), motor de
  estado, XP/niveles/rachas persistentes, pestañas, onboarding, clasificación de
  apps, gráfico semanal, widget, modo demo (×15, ×60 o ×120). Usa el MISMO arte a color que el
  dispositivo (`export_app_art.py`), y las herramientas de desarrollo traen un
  visor de etapas que también las refleja en la pantalla física por BLE.
- **Notificaciones puntuales** (2026-09-24): logros (evolución, meta, racha),
  un aviso por episodio de distracción de 15 min que se retira solo al volver a
  estudiar, y recordatorio de racha desde las 20:00, como mucho uno al día. La
  decisión es pura (`NotificationPolicy`) y cada tipo se desactiva en Ajustes.
  Compilado y probado en unidad; **sin verificar aún en el móvil**.
- **Paseo** (2026-09-25): el progreso se gana mientras la mascota está «de
  paseo» (la sesión) y el usuario **no está en apps de distracción**: estudio,
  neutras y pantalla apagada suman. La pantalla apagada cuenta hasta 90 min
  desde el último uso del móvil (un paseo olvidado no suma toda la noche). El
  episodio de distracción se cierra al estudiar o tras 5 min fuera de apps de
  distracción. Los minutos del día persisten y se reinician a medianoche
  (`SessionAccumulator`). **Sin verificar aún en el móvil.**
- **Comida y botón de alimentar** (2026-09-25): pasear ya **no da XP directa**,
  genera **ichu** (la paja de la puna; 1 manojo cada 15 min, tope 16/día salvo
  en demo, almacén de 40). El botón BOOT de la placa (`PIN_FEED`) o el pulsador
  externo (`PIN_FEED_EXT`: GPIO 0 en C3 desde 2026-12-03, antes 21; 18 en S3; cada entrada se filtra por
  separado) da **un bocado por pulsación**; mantenido 2 s, uno cada 300 ms. Cada
  bocado avisa a la app por la característica Evento (NOTIFY,
  `{"event":"feed"}`); la app da un manojo (10 XP) y contesta `fed` / `no_food` /
  `level_up`, y con los dos últimos el botón deja de repetir. Umbrales nuevos
  100/400/1500/6000 y bonus de meta +20 y racha +50. Hambre: comida guardada y
  12 h sin comer; es un indicador, no un estado. Lógica en `ProgressEngine.kt`
  (`FoodRules`, `FeedEngine`), respuesta en `FeedController`. Firmware subido a
  la S3; **circuito completo sin verificar aún con el móvil**.
- **Animación de comer** (2026-09-25): cada bocado confirmado asoma un manojo de
  ichu por la comisura que se va metiendo en la boca mientras mastica (boca
  abierta/cerrada, ojos ^ ^, cabeza que sube y baja); luego lo saborea con
  corazones. Con el botón mantenido encadena manojos. Caras `eat_open` y
  `eat_chew` generadas por `import_art.py`, manojo 20x11 con contorno.
  `animationStartBite()`; manda sobre la caricia pero no sobre `level_up`. En
  la OLED alterna las caras happy/excited. Consola: `bite`. Vista previa:
  `tools/preview_eat.py`. Subida a la S3; **sin ver aún en la pantalla física**.
- **Recuerdo sin móvil** (2026-09-25, `offline_store.cpp`): la placa guarda en
  NVS etapa, XP, ichu y hambre; al arrancar sin móvil los muestra (cara normal,
  pie «sin movil») y come del ichu recordado, pudiendo evolucionar. Los bocados
  quedan pendientes y al reconectar manda `{"event":"sync","seq","bites"}`
  (cuántos, nunca valores absolutos); la app los aplica con `DeviceSyncEngine`
  y confirma con `ack_seq`/`ack_bites`. La app manda además el estado nada más
  conectar (`DeviceController`, antes `FeedController`). Probado en la S3 por
  consola (comer, evolucionar, reiniciar, confirmar) y **verificado con el
  móvil real el 2026-09-26**: 8 bocados sin móvil, la app pasó de 40 a 32 ichu
  y de 110 a 190 XP, y la placa quedó igual.
- **Muerte por abandono** (2026-09-27, `CareEngine` + `CareController`): solo
  por no comer. 48 h débil, 72 h muy débil, 96 h muere; un bocado la cura; el
  huevo no muere (la cuenta empieza al salir del huevo); sin pausa manual. Al
  morir: huevo nuevo sin XP, ichu ni racha, y un recuerdo en Estadísticas.
  Avisos no desactivables con alarma aunque la app esté cerrada. En la placa:
  `health` apaga colores y movimiento (en la OLED, además, «debil» o «muy
  debil» en lugar del nombre de la etapa), y el evento `died` hace la despedida
  (sube y se desvanece) con la melodía `farewell`. Probado en la S3 por consola;
  **sin probar con el móvil**.
- **Carcasa «madriguera»** (2026-10-24): roca de 78 × 78 × 75 mm a partir de
  un modelo de Tripo, vaciada y adaptada por `tools/carcasa/build_case.py`
  (Blender sin interfaz). 3 STL en `assets/carcasa/salida/`: roca, base y
  pletina de la pantalla. El botón de comer es un pulsador 12x12 con tapa
  redonda que asoma por la roca y se pega a un asiento plano (2026-11-28; antes
  cuna, piedrita y portapulsador). Encaje comprobado por geometría
  con medidas **de catálogo**; **sin imprimir aún**. Guía en
  `assets/carcasa/LEEME.md`.
- **Hablar con la mascota** (2026-11-06, pestaña Hablar): por escrito o con la
  voz (reconocedor de Android, preferencia sin conexión) y contesta con voz
  sintética del móvil. Sin IA ni internet: `ChatEngine` reconoce frases comunes
  (cómo estás, hambre, cuánto he estudiado, nivel, racha, pasear, ánimo,
  cariño…) y responde con el estado real; el huevo no habla, débil siempre pide
  comida y nunca regaña. Cada respuesta pone su ánimo unos segundos en la placa
  (`DeviceController.react`); «vamos a pasear» empieza el paseo. La voz sale
  por el **altavoz de la placa** (`PetVoice` sintetiza a WAV, `VoiceCodec` lo
  comprime a IMA ADPCM 11 kHz y va por la característica Voz; la placa mueve
  la boca mientras habla) o por el móvil si no hay placa. **Sin probar en el
  móvil.**
- **Placa montada: ESP32-S3 SuperMini** (2026-12-03, entorno `s3mini-gc9a01`).
  El C3 SuperMini se dañó ese día: mudo por USB y por UART0 incluso en modo
  descarga (24 arranques controlados desde la S3 sin un byte). La S3 SuperMini
  (S3FH4R2, 4 MB de flash, USB nativo) cabe en la carcasa y usa solo GPIO 1-13:
  pantalla 12/11/13/10/9, I2S 5/6/7, táctil 4, botón 1. Esquema en
  `entregas/conexiones-s3.png`. Verificado: arranca, pantalla en la carcasa.
- **Giro libre de la imagen** (2026-12-04): el módulo quedó torcido en la
  ventana; `rot <grados>` por consola gira la imagen en software (positivo =
  horario) y se guarda en NVS (espacio `pantalla`). Puesto a 22°.
- **Comer y acariciar desde la app** (2026-12-04, plan B de los botones
  físicos): tarjeta «Cuidar a …» en la pestaña Mascota. Comer usa el mismo
  `FeedEngine` que el botón; acariciar manda el evento `pet` y la placa hace la
  reacción del sensor. Verificado en la S3 por consola; app instalada.
- **154 pruebas unitarias**, 0 fallos. Toda la lógica de dominio es pura.

## Reglas del proyecto

1. **La placa objetivo es el ESP32-C3.** El ESP32-S3 es solo banco de pruebas
   porque el C3 aún no llega. Nunca optimizar para el S3; el C3 es más limitado
   (1 núcleo RISC-V, menos flash: 49% usado frente a 19% en S3). `pio run` sin
   argumentos compila los cuatro entornos: úsalo antes de dar nada por bueno.
2. **La distracción frena el progreso, nunca lo resta.** Es el diferenciador
   frente a las apps punitivas, está en el Anexo 1 y hay pruebas que lo
   garantizan: ninguna mecánica ligada a distraerse puede restar XP. **La única
   forma de perder el progreso es que la mascota muera por abandono** (dejar de
   alimentarla durante días, con avisos antes), decidido el 2026-09-26 y
   distinto de lo que dice el Anexo 1 ya entregado: el informe final debe
   explicarlo como consecuencia del descuido, no de la distracción.
3. **Todo el procesamiento es local.** No hay servidor ni telemetría. Es un
   compromiso de privacidad del Anexo 1, no una limitación técnica.
4. **La lógica de dominio es pura y testeable.** Nada de relojes ni sensores
   dentro de `domain/`: las fechas y el tiempo se inyectan como parámetros.

## Comandos

```bash
# Firmware (desde firmware/)
# Entornos: <placa>-<pantalla>. c3-gc9a01 c3-oled s3-gc9a01 s3-oled
pio run                                   # compila LOS CUATRO (no hay default_envs)
pio run -e s3-gc9a01 -t upload --upload-port COM3   # pantalla redonda (lo de hoy)
pio run -e s3-oled   -t upload --upload-port COM3   # OLED pequeña (plan B)
pio run -e c3-gc9a01                      # placa objetivo — la que manda
pio run -e s3mini-gc9a01 -t upload --upload-port COM9  # la montada desde 2026-12-03
pio run -e s3-audiotest -t upload --upload-port COM3   # prueba aislada del altavoz

# App (desde app/) — necesita JAVA_HOME al JDK de Android Studio
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :app:assembleDebug :app:testDebugUnitTest

# Sprites (desde firmware/tools/)
python import_art.py          # assets/art/*.png -> include/sprites_art.h (GC9A01) + vistas previas
python preview_eat.py         # animación de comer -> preview_art_comer.png/.gif (tras import_art)
python export_app_art.py      # el mismo arte -> PNG de la app + ui/PetSprites.kt
python gen_sprites.py         # arte ASCII -> PNG           (cadena monocroma, OLED)
python build_sprites.py       # PNG -> include/sprites.h    (cadena monocroma, OLED)
python export_app_assets.py   # PNG monocromos -> app (en desuso desde el arte a color)
python preview_sprites.py     # hoja de contactos ampliada

# Carcasa (desde firmware/tools/carcasa/) — Blender en el PATH
blender --background --factory-startup --python build_case.py   # -> assets/carcasa/salida/*.stl + vistas
```

El móvil está conectado por **depuración inalámbrica**, no USB (el cable daba
desconexiones constantes). `adb devices` para ver el identificador.

## Tropiezos ya resueltos — no repetirlos

- **`Adafruit_SSD1306::begin()` no comprueba que la pantalla exista**; solo falla
  si no hay memoria. Hay que sondear el bus I2C a mano.
- **`UsageStatsManager` da transiciones, no estado.** Si el usuario lleva 10 min
  en TikTok no hay eventos nuevos: hay que recordar la última app vista
  (`ForegroundTracker`), o el sistema concluye que no usa nada.
- **BLE status 133 en Android**: conectar en el mismo instante en que se detiene
  el escaneo. Hay que dejar ~350 ms. Y **cerrar siempre el cliente GATT** en los
  intentos fallidos, o se agotan las ranuras y todo falla en silencio.
- **Renegociar parámetros de conexión dentro de `onConnect` tumba el enlace.**
  Se retiró; si se recupera, hacerlo segundos después de conectar.
- **El paquete BLE son 31 bytes.** Nombre en el anuncio y UUID de 128 bits en la
  scan response, o el dispositivo aparece sin nombre.
- **`Image(painter=…)` no acepta `filterQuality`.** Para pixel art nítido hay que
  usar `Image(bitmap = ImageBitmap.imageResource(...), filterQuality = None)`.
- **`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` no acepta URI de paquete.**
  Con uno lanza `ActivityNotFoundException`. Envolver siempre los intents de
  ajustes en try/catch: que un botón de ayuda cierre la app es peor que no tenerlo.
- **`CONFIG_PM_ENABLE` no está activado** en el framework Arduino, así que el
  light-sleep automático con BLE conectado (130 µA) no está disponible.
- **Xiaomi/MIUI** mata servicios en segundo plano: hace falta excluir la app de
  la optimización de batería y activar «Inicio automático».
- El montaje en protoboard ha dado **contactos intermitentes** dos veces. Soldar
  antes de la demo.
- **`config.h` incluye `Arduino.h` a propósito.** El mapa de pines se decide con
  `CONFIG_IDF_TARGET_ESP32S3`, que llega desde `sdkconfig.h`. Un archivo que
  incluyera `config.h` primero compilaba con los pines de la OTRA placa, en
  silencio. Pasó con `display_gc9a01.cpp`.
- **La GC9A01 no se puede detectar**: sin `MISO` no hay acuse, así que no existe
  el equivalente al `scan` del I2C. El diagnóstico es el comando `test`.
- **El reposo de la GC9A01 es con la inversión ENCENDIDA.** La secuencia de
  arranque de la librería termina en `INVON` a propósito: sin ella los colores
  salen complementarios. El destello de subida de nivel es *apagar* la
  inversión, no encenderla. Mandar `invertDisplay(flash)` a secas la apagaba en
  el primer fotograma y dejaba la mascota permanentemente azul (complementario
  del pardo). Está en `TFT_INVERT_BASE`.
- **El módulo GC9A01 montado es de 7 pines y no saca `BLK`**: la luz trasera va
  atada a VCC y no se puede apagar ni atenuar. El escalón de atenuado del gestor
  de energía queda sin efecto, y «pantalla apagada» solo pone el panel en negro
  con la luz encendida. Los módulos de 8 pines sí lo permiten: descomentar
  `PIN_TFT_BL` en `config.h`. Que la pantalla brille NO prueba que funcione,
  solo que tiene alimentación.
- **Con el MAX98357A en el C3, el `RST` de la pantalla va a 3V3.** Al C3 no le
  sobran pines: `LRC` ocupa el GPIO 1 que tenía el `RST`. `config.h` lo resuelve
  solo (`PIN_TFT_RST = -1` con `VIZKA_AUDIO_I2S`), pero hay que cablearlo así.
- **El audio I2S necesita una tarea propia.** El buzzer suena con solo fijar una
  frecuencia; el I2S exige entregar muestras sin parar. Por eso la síntesis va
  en una tarea de FreeRTOS con prioridad sobre `loop()`: si el repintado de la
  pantalla la retrasara, las notas saldrían entrecortadas.
- **El importador de arte: la nariz no es «cualquier rojizo».** El pelaje
  tostado también tiene r >> g; lo que distingue el rosa es que tiene tanto azul
  como verde. Sin esa condición la nariz del adulto se fundía con la mejilla y
  todas sus bocas salían sobre la mandíbula.
- **Nunca `i2s_zero_dma_buffer()` al acabar una nota.** Parece higiénico, pero
  en ese momento el DMA aún guarda los últimos ~20 ms de la nota sin sonar:
  borrarlos la corta a media onda y da un chasquido por nota. Una melodía de
  siete notas sonaba «saturada» a cualquier volumen. `tx_desc_auto_clear` ya
  rellena de silencio solo.
- **Las notificaciones BLE se recortan a 20 bytes si la app no pide MTU.** Con
  el MTU por defecto (23), `{"event":"feed"}` cabía pero la sincronización
  llegaba como `{"event":"sync","seq` y se descartaba en silencio: la placa
  reenviaba sin fin y cada lado mostraba sus números. La app pide MTU 185 nada
  más conectar y busca los servicios en `onMtuChanged`.
- **El buzzer usa el canal LEDC 0 y la retroiluminación el 2.** Los canales van
  emparejados por timer (0-1 → timer 0, 2-3 → timer 1) y el buzzer cambia la
  frecuencia de su timer en cada nota: compartirlo haría parpadear la pantalla
  al ritmo de la melodía.

- **Nunca la batería en el pin 5V con el USB enchufado, ni 5 V en un GPIO.**
  En la SuperMini el 5V va directo al VBUS del USB, sin diodo; el chip aguanta
  3,6 V como máximo. El C3 murió el 2026-12-03 con la LiPo (vía TP4056) en el
  5V y el USB a la vez. Montaje correcto: diodo Schottky (1N5817) entre OUT+ y
  5V, o interruptor; pantalla y TTP223 a 3V3, nunca a 5V.

## Documentación

| Documento | Contenido |
|---|---|
| `docs/protocolo-ble.md` | Contrato app↔firmware. **Fuente única de verdad** |
| `docs/anexo1-inscripcion.md` | Inscripción al concurso (ya entregada) |
| `docs/mecanica-comida.md` | Comida, hambre, sesiones. **Implementada en lo esencial**; el documento lista lo que falta |
| `docs/ahorro-energia.md` | Cifras reales del C3 y qué se aplicó |
| `docs/especificacion-sprites.md` | Formato del arte |
| `docs/conexiones-hardware.md` | Cableado verificado |
| `docs/como-subir-firmware.md`, `docs/como-compilar-app.md` | Guías con solución de problemas |
| `docs/comandos-consola.md` | Chuleta: subir a la C3, volumen, estados y diagnóstico por consola |

## Pendiente, por orden

**Antes del video (26 ago):**
2. Montaje físico: batería, soldadura, encapsulado
4. Guion del video

**Para noviembre:**
6. Resto de la mecánica de comida: «¿sigues ahí?», niveles de distracción,
   alimentar desde la app y aviso de hambre (ver `docs/mecanica-comida.md`).
   El núcleo y el botón ya están.
7. Room, estadísticas completas, pantalla de consentimiento
8. **Validación con usuarios reales** — reclutar en septiembre, medir en octubre.
   Comprometida en el Anexo 1; si se empieza en noviembre no da tiempo.

## Deuda técnica conocida

- Historial en `SharedPreferences` como texto plano. Cumple para 7 días y 5
  evoluciones; migrar a Room cuando haga falta analizar sesión a sesión.
- Sin Hilt: contenedor manual en `VizkaApp`. Entra cuando llegue Room.
- Los sprites son correctos y legibles pero **no son arte de dibujante**. El
  pipeline permite sustituirlos sin tocar código.
- **Las caras de estado de la GC9A01 se generan, no se dibujan.** Las imágenes
  fuente solo traen la cara neutra; `import_art.py` localiza ojos, nariz y
  hocico en cada etapa y redibuja ojos y boca. Si se cambia una imagen, revisar
  `preview_art_caras.png`: la detección depende de que los ojos sean manchas
  negras aisladas y la nariz rosa (con tanto azul como verde).
- **El huevo no tiene cara**: expresa el estado solo con el movimiento.
- `gen_color_sprites.py` y `sprites_color.h` quedaron sin uso al llegar el arte
  importado. Se conservaron porque no había git; ahora que lo hay, se pueden
  borrar sin miedo.
- La app se conecta al primer dispositivo que encuentra; con dos Vizka encendidos
  haría falta un selector.
- **Control de versiones** (desde 2026-11-06): repo `Mangel247/Vizka` en
  GitHub, rama `main`. `gh` no está instalado; `git push` usa las credenciales
  guardadas en Windows. Fuera del repo (`.gitignore`): compilados, APK,
  `local.properties` y los STL intermedios de `salida/revision/`.
