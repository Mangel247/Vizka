# Mecánica de comida, hambre y progresión

> **Estado: implementada en lo esencial (2026-09-25).** Generación de comida,
> tope diario, almacén, botón de alimentar, bonus, umbrales de nivel y hambre.
> Los números viven en `FoodRules` y `XpEngine` (`ProgressEngine.kt`).
>
> **Pendiente:** la pregunta «¿sigues ahí?» de §4 (hoy solo está el límite de
> 90 min con la pantalla apagada), los niveles de distracción de §6, alimentar
> desde la app como red de seguridad (§5) y un aviso de hambre por notificación.

---

## 1. El bucle

```
No distraerse  →  genera COMIDA  →  alimentar con el botón físico  →  XP  →  nivel
```

La comida es un recurso intermedio. Separar "ganar" de "gastar" convierte el
progreso en un ritual con el dispositivo, en lugar de un número que sube solo.

**Consecuencia deliberada:** sin el dispositivo no se puede alimentar. Es lo que
hace que el hardware sea imprescindible y no un accesorio.

**Sin móvil sí se puede** (decidido 2026-09-25): el dispositivo recuerda la
etapa, la XP y el ichu que tenía, y come de ese ichu. Al reconectar le cuenta a
la app cuántos bocados dio y la app los guarda. Detalle en
`docs/protocolo-ble.md` («Sin móvil: el recuerdo del dispositivo»).

---

## 2. Números

**La comida es ichu** (*Jarava ichu*, antes *Stipa ichu*): la paja de la puna,
que es el grueso de la dieta de la vizcacha peruana (*Lagidium peruanum*), casi
toda de gramíneas. Se cuenta en **manojos de ichu**. (Decidido 2026-09-25.)

| Parámetro | Valor |
|---|---|
| Comida generada | **1 manojo cada 15 min** sin distracción |
| Tope diario de generación | **16 manojos** (equivale a 4 h) |
| Almacén máximo | **40 manojos** |
| XP por manojo | **10 XP** |
| Bonus por meta diaria | **+20 XP** |
| Bonus por racha | **+50 XP** |
| Caducidad de la comida | **No caduca** |

**La comida no caduca a propósito.** Caducar contradiría el principio del
proyecto —*el progreso se frena, nunca retrocede*— y castigaría justo a quien
más estudia en época de exámenes sin acordarse del ritual. El almacén lleno
(40 comidas ≈ 2,5 días al tope) ya crea la urgencia necesaria.

### Umbrales de nivel

| Nivel | XP | Usuario normal | Usuario intenso |
|---|---|---|---|
| Huevo | 0–99 | — | — |
| Cría | 100–399 | día 2 | día 1 |
| Joven | 400–1499 | día 6 | día 3 |
| Adulto | 1500–5999 | día 21 | día 8 |
| Sabio | 6000+ | ~3 meses | ~1 mes |

Cada nivel cuesta unas 4 veces el anterior. La primera evolución llega el primer
o segundo día para enganchar; la última exige constancia sostenida.

> **Nota:** con estos umbrales, un usuario de 30 min al día no alcanza Sabio en
> un plazo razonable. Es una decisión consciente: el nivel máximo distingue a
> quien mantiene el hábito. Si en las pruebas resulta desmotivador, bajar el
> umbral de Sabio es el ajuste más directo.

---

## 2b. Muerte por abandono (decidido 2026-09-26, implementado 2026-09-27)

La mata **solo dejar de darle de comer**: distraerse, no estudiar o no pasear
no la matan mientras siga comiendo. Es la única mecánica que hace perder el
progreso, y **se aparta del Anexo 1** («la ausencia de refuerzo es la única
consecuencia negativa»): el informe final debe presentarla como consecuencia
del descuido, no de la distracción.

| Tiempo sin comer | Salud | Se ve | Aviso |
|---|---|---|---|
| < 48 h | Bien (a las 12 h, hambre, como siempre) | — | — |
| 48 h | **Débil** | Triste, colores apagados, se mueve la mitad; «estoy debil» | Notificación |
| 72 h | **Muy débil** | Casi no se mueve, colores muy apagados; «muy debil» | Notificación |
| 96 h | **Muere** | Despedida: cierra los ojos, sube y se desvanece | Notificación |

- **Un solo bocado la cura** en cualquier etapa.
- **El huevo no puede morir**: la cuenta empieza al salir del huevo (o con el
  último bocado, lo que sea más reciente).
- **No hay pausa manual** para viajes o exámenes.
- Al morir se pierden XP, ichu y racha; queda un **recuerdo** (nombre, etapa,
  días vividos) en Estadísticas y empieza un huevo nuevo.
- Los avisos de salud **no se pueden desactivar** y llegan con la app cerrada:
  una alarma se programa en el instante exacto de cada empeoramiento.
- Decide la app (la placa no tiene reloj). Los bocados dados sin móvil cuentan
  al conectar: al conectarse, la app espera 1,5 s a la sincronización antes de
  juzgar. Si la app ya declaró la muerte antes de que la placa se conectara,
  esos bocados llegan tarde y se descartan.
- En modo demostración el abandono también se acelera.

Lógica pura en `CareEngine.kt`; alarmas y avisos en `CareController.kt`.

## 3. Estado «con hambre»

**No es un estado nuevo: es un modificador** que se combina con los existentes.

| Estado base | Con hambre |
|---|---|
| `sad` | triste y con hambre |
| `worried` | preocupado y con hambre |
| `happy`, `excited` | **pasa a solo "con hambre"** (no tiene sentido estar feliz con hambre) |
| `idle` | con hambre |
| `sleepy`, `disconnected` | el estado base manda; dormido no pide de comer |

### Cuándo aparece

Cuando **hay comida almacenada** y han pasado **más de 12 horas** desde la última
vez que se alimentó.

Se eligió así en vez de un contador que decae: la mascota no reclama comida
cuando no hay, y el aviso es una llamada a la acción real, no un reproche
arbitrario. En la práctica pide de comer una o dos veces al día.

### Cómo se representa

- **Protocolo:** una bandera, no estados nuevos.
  `{"state":"sad","hungry":true,"food":12}`
- **Pantalla:** un **indicador pequeño** junto a la mascota, no un sprite nuevo
  por combinación. Dieciséis sprites adicionales serían inasumibles.

---

## 4. Sesiones y anti-farmeo

| Regla | Valor |
|---|---|
| Duración de una sesión | **1 h 30 min** |
| Al cumplirse, con actividad reciente en el móvil | Renueva sola, sin molestar |
| Al cumplirse, sin actividad | Pregunta **«¿sigues ahí?»** |
| Espera máxima a la respuesta | **10 min**, con la generación pausada |
| Formas de responder | Botón del dispositivo o notificación |
| Si no responde | Termina la sesión; **conserva lo ganado** |

**Por qué no se pregunta el horario de sueño:** lo declararía el propio tramposo.
Y por qué no se pregunta siempre: forzar una confirmación cada 25 minutos impone
un ritmo Pomodoro a quien no estudia así.

El disparador es la **inactividad prolongada**, no la hora del reloj: quien
estudia de madrugada no debe recibir más fricción que nadie.

**Límite honesto:** "móvil sin tocar" es a la vez el mejor estado de estudio y el
de dormir; con datos del teléfono son indistinguibles. El objetivo no es hacer
imposible el fraude, sino que **rinda menos que estudiar**.

---

## 5. Entradas físicas del dispositivo

| Entrada | Componente | Función |
|---|---|---|
| **Acariciar** | Sensor táctil TTP223 | Gesto afectivo. Detalle, sin efecto en el progreso |
| **Alimentar** | Pulsador propio (`PIN_FEED_EXT`); el BOOT de la placa también vale para probar | Da un manojo de ichu por bocado (10 XP) |

**Un bocado por pulsación** (decidido 2026-09-25; sustituye al «todo de golpe»
original). Darle de comer poco a poco es parte del vínculo: cada pulsación es un
«ñam» y unos corazones. Para no obligar a pulsar veinte veces, **mantener el
botón 2 s empieza a dar un manojo cada 300 ms** hasta soltarlo. La repetición se
detiene sola si se acaba el ichu o si la mascota evoluciona, para que la
fanfarria suene entera; para seguir hay que soltar y volver a pulsar.

> **Pendiente de decidir:** si se permite alimentar también desde la app (con
> menos XP que por el botón) como red de seguridad ante batería agotada o avería.
> Sin esa red, un fallo del dispositivo bloquea toda la progresión.

---

## 6. Niveles de distracción

Sustituye la clasificación binaria actual:

| Nivel | Ejemplo | Efecto sobre la generación |
|---|---|---|
| Estudio | Classroom, Drive | Genera |
| Neutra | Ajustes, cámara | **Genera** (decidido 2026-09-25, ver abajo) |
| Distrae un poco | WhatsApp, YouTube | Frena a medias |
| Distrae mucho | TikTok, Instagram | Corta |

**Decisión 2026-09-25 — genera todo lo que no distrae.** Durante el paseo
generan las apps de estudio, las neutras y la pantalla apagada: lo que se premia
es *no distraerse*, no usar apps concretas. Ya implementado para la XP actual.
La pantalla apagada solo cuenta hasta 90 min desde el último uso del móvil; es
la versión mínima de la sesión de §4, sin la pregunta «¿sigues ahí?»: encender
la pantalla reanuda la cuenta.

**Margen de cortesía:** los primeros minutos en una app que "distrae un poco" no
cuentan. Premia el uso puntual —leer y responder un mensaje— y penaliza quedarse
enganchado, que es la distinción que importa.

---

## 7. Renombrados

| Antes | Ahora |
|---|---|
| «Iniciar monitoreo» / «Empezar a estudiar» | **«Salir a pasear»** (hecho) |
| «Terminar sesión» | **«Volver a la madriguera»** (hecho) |

Las notificaciones de la mascota (aburrida, con hambre) deben ser **escasas y de
baja prioridad**: una app contra la distracción del móvil que bombardea a
notificaciones se contradice a sí misma.

Detalle a favor del diseño: la respuesta a «tengo hambre» es **pulsar el botón
del dispositivo**, no abrir el teléfono. La notificación empuja fuera de la
pantalla.
