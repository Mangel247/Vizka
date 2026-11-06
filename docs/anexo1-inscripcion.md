# Anexo 1 — Formato de Inscripción
## I Concurso de Proyectos de Innovación, Emprendimiento e Investigación — FIEE, UNMSM

> **Instrucciones de uso de este borrador**
> - Las secciones I y II están en blanco: solo tú tienes los datos del equipo.
> - Los marcadores **`[CITA: …]`** señalan afirmaciones que necesitan una fuente
>   real. **No las he inventado**: búscalas y reemplázalas, o suaviza la frase.
>   Un dato inventado en un documento académico es un riesgo serio.
> - Los costos son **referenciales**; verifícalos en tiendas locales antes de enviar.

---

## I. Título del proyecto

**Vizka: dispositivo IoT afectivo con vinculación conductual para la mitigación
de la procrastinación digital en estudiantes universitarios**

*(Alternativa más corta y comercial: «Vizka: compañero físico de hábitos de estudio»)*

---

## II. Datos del equipo concursante

**Nombre del equipo:** _______________

**Número de integrantes:** _____

| Código | Apellidos y Nombres | Escuela | Correo institucional | Ciclo (según SUM) |
|---|---|---|---|---|
|  |  |  |  |  |
|  |  |  |  |  |
|  |  |  |  |  |

**Coordinador(a):** _______________

> Recuerda: si hay integrantes de ciclos distintos, el proyecto se inscribe
> automáticamente en la categoría del ciclo más alto (Categoría A: 1º–6º;
> Categoría B: 7º–10º).

---

## III. Descripción del proyecto

### 1. Descripción general del problema

La masificación del teléfono inteligente ha introducido en el entorno de estudio
una fuente de interrupción permanente. A diferencia de las distracciones
tradicionales, las aplicaciones de redes sociales y entretenimiento están
diseñadas mediante técnicas de economía de la atención —desplazamiento infinito,
notificaciones intermitentes, recompensa variable— para maximizar el tiempo de
permanencia del usuario. El resultado es la **procrastinación digital**: el
estudiante se sienta a estudiar con intención genuina, pero fragmenta su sesión
en microinterrupciones que degradan la profundidad del aprendizaje.

El fenómeno tiene tres características que agravan el problema:

**a) Es invisible para quien lo padece.** El estudiante subestima
sistemáticamente el tiempo que dedica a aplicaciones de distracción durante sus
sesiones de estudio. La autoevaluación no es un instrumento fiable, porque el
consumo ocurre en episodios breves y repetidos que no se registran en la memoria
como tiempo perdido.

**b) El costo real no es el tiempo consumido, sino el de reenfoque.** Tras una
interrupción, recuperar el estado de concentración profunda requiere un periodo
adicional considerable. Una sesión de dos horas interrumpida seis veces no
equivale a dos horas menos las interrupciones: puede equivaler a una fracción
mucho menor de trabajo efectivo. `[CITA: añadir referencia sobre costo de
cambio de tarea / attention residue, p. ej. Mark et al. o Leroy (2009)]`

**c) Las soluciones disponibles fallan por el mismo punto.** Las herramientas
actuales —temporizadores Pomodoro, aplicaciones de bloqueo, gamificación tipo
Forest— dependen de que el usuario **declare manualmente** que está estudiando.
Se puede iniciar el temporizador y abrir otra aplicación de inmediato: el sistema
no lo detecta porque no observa el comportamiento real, solo la intención
declarada. La herramienta mide honestidad, no conducta.

En el contexto peruano, este problema se superpone a condiciones de estudio ya
exigentes: alta carga académica, desplazamientos prolongados y, en universidades
públicas como la UNMSM, una proporción significativa de estudiantes que combinan
estudio con trabajo. `[CITA: añadir dato de INEI/ENAHO o de la Oficina de
Estadística de la UNMSM sobre estudiantes que trabajan]` En ese escenario, cada
hora de estudio efectivo tiene un valor marginal alto, y perderla por
fragmentación atencional tiene consecuencias directas sobre el rendimiento
académico y la permanencia.

### 2. Justificación del proyecto: motivación e innovación

#### 2.1 Motivación

El equipo identifica una brecha concreta: **existen muchas herramientas para
gestionar el tiempo de estudio, pero prácticamente ninguna que observe si el
estudio realmente ocurre.** Esa brecha no es de diseño de interfaz sino de
arquitectura: las aplicaciones se ejecutan en el mismo dispositivo que causa la
distracción y, al hacerlo, compiten por la misma pantalla que pretenden liberar.

Una notificación que dice «vuelve a estudiar» aparece en el mismo lugar donde el
usuario está distrayéndose, y se descarta con el mismo gesto reflejo con el que
se descartan todas las demás. **El canal está saturado.**

#### 2.2 Innovación

Vizka introduce tres elementos diferenciales:

**a) Estado derivado de comportamiento real, no de declaración manual.**
La aplicación utiliza `UsageStatsManager`, una API de bajo nivel de Android que
permite consultar qué aplicación se encuentra en primer plano. El sistema no
pregunta al estudiante si está estudiando: **lo observa**. Esta es la diferencia
sustantiva frente a Forest, Focus Pet, ClawdBot, DeskBuddy y productos análogos,
que se basan en temporizadores manuales o sensores de presencia física —los
cuales detectan que el usuario está sentado frente al escritorio, pero no que
esté trabajando.

**b) Traslado del canal de retroalimentación fuera de la pantalla.**
La respuesta emocional se materializa en un **objeto físico externo** al teléfono.
Un dispositivo sobre el escritorio que cambia de expresión ocupa un canal
sensorial distinto y no compite con el contenido que causa la distracción. La
retroalimentación se percibe como presencia acompañante y no como interrupción.

**c) Vínculo afectivo como mecanismo de adherencia, sin castigo.**
El sistema aplica gamificación de progresión (esquema tipo Tamagotchi: huevo →
cría → joven → adulto → sabio) con una decisión de diseño conductual explícita:
**la distracción no resta puntos, solo detiene el avance.** El objetivo es evitar
la espiral de abandono característica de las aplicaciones punitivas, donde el
usuario que falla un día percibe su progreso como arruinado y deserta. El
refuerzo es positivo e intermitente; la ausencia de refuerzo es la única
consecuencia negativa.

#### 2.3 Consideración ética y de privacidad

El proyecto trata datos de comportamiento sensibles, y esto se aborda por diseño:

- **Todo el procesamiento es local.** Los datos de uso no salen del dispositivo
  del usuario. No hay servidor, backend ni telemetría en el MVP.
- **El permiso `PACKAGE_USAGE_STATS` es de acceso especial**, otorgado
  manualmente por el usuario en los Ajustes del sistema, con pantalla explicativa
  previa sobre qué se lee y para qué.
- **El consentimiento para análisis agregado es una pantalla separada y
  opcional**, rechazable sin afectar ninguna funcionalidad. De aceptarse, se
  comparten únicamente métricas agregadas y anonimizadas (minutos enfocados vs.
  distraídos), nunca nombres de aplicaciones ni identidad.

### 3. Objetivos

#### 3.1 Objetivo general

Diseñar, implementar y validar un sistema ciberfísico compuesto por un
dispositivo IoT de sobremesa y una aplicación Android, capaz de inferir el estado
de concentración de un estudiante a partir de su uso real del teléfono y de
retroalimentarlo mediante un canal afectivo no intrusivo, con el fin de reducir
la procrastinación digital durante sus sesiones de estudio.

#### 3.2 Objetivos específicos

1. **Desarrollar el firmware** del dispositivo sobre ESP32-C3, implementando un
   periférico BLE con servicio GATT propio, un motor de animaciones sobre pantalla
   OLED SSD1306, señalización acústica por PWM, entrada táctil capacitiva y
   gestión de bajo consumo.
2. **Desarrollar la aplicación Android** en Kotlin con Jetpack Compose,
   incorporando un servicio en primer plano que consulte `UsageStatsManager`
   durante las sesiones configuradas.
3. **Formular e implementar el motor de inferencia de estado** como una función
   pura y determinista, que traduzca tiempos acumulados en aplicaciones de
   estudio y distracción a uno de ocho estados discretos, y **validarla mediante
   pruebas unitarias automatizadas**.
4. **Implementar el sistema de progresión** (XP, niveles, rachas) y la
   persistencia local con Room, garantizando que ningún dato de uso abandone el
   dispositivo del usuario.
5. **Establecer el canal de comunicación BLE** entre aplicación y dispositivo,
   con un protocolo documentado y versionado como fuente única de verdad para
   ambos componentes.
6. **Construir el prototipo físico funcional**, integrando electrónica,
   alimentación autónoma por batería LiPo con circuito de carga, y encapsulado.
7. **Validar el sistema con usuarios reales**, midiendo la variación en la
   proporción de tiempo enfocado antes y después de la intervención.

### 4. Diseño de la investigación: metodología y estrategias

#### 4.1 Tipo y enfoque

Investigación **aplicada** de carácter **tecnológico**, orientada al desarrollo
de un artefacto. La validación adopta un diseño **cuasi-experimental
intrasujeto** (medición pre-test / post-test sobre los mismos participantes),
donde cada estudiante actúa como su propio control.

**Variable independiente:** uso del sistema Vizka.
**Variable dependiente principal:** proporción de tiempo enfocado sobre tiempo
total de sesión, medida por la propia instrumentación de la aplicación.
**Variables secundarias:** número de cambios a aplicaciones de distracción por
hora; duración media del episodio de distracción; adherencia (días de uso).

#### 4.2 Metodología de desarrollo

Desarrollo **incremental por módulos**, con integración vertical temprana: se
prioriza obtener un camino funcional completo entre los extremos del sistema
antes de profundizar en cada componente. Esta decisión reduce el riesgo de
descubrir incompatibilidades de integración en fases tardías, un factor crítico
dado el cronograma del concurso.

Cada módulo se da por cerrado solo tras **verificación sobre hardware real**, no
sobre simulación.

#### 4.3 Arquitectura de la solución

```
   [ Teléfono Android ]                      [ Dispositivo Vizka ]
 ┌───────────────────────┐                 ┌────────────────────────┐
 │ UsageStatsManager     │                 │ ESP32-C3 (RISC-V)      │
 │ Motor de estado (puro)│  ── BLE GATT ─► │ OLED SSD1306 128×64    │
 │ Sistema XP / niveles  │     JSON        │ Buzzer PWM             │
 │ Persistencia (Room)   │                 │ Sensor táctil TTP223   │
 │ Servicio en 1er plano │                 │ LiPo + TP4056          │
 └───────────────────────┘                 └────────────────────────┘
```

La inteligencia se concentra deliberadamente en el teléfono; el dispositivo actúa
como **terminal de representación**. Esta separación simplifica el firmware,
reduce el consumo energético y minimiza el riesgo de fallo durante la
demostración: si el dispositivo se reinicia, no se pierde ningún dato, porque
toda la persistencia reside en la aplicación.

#### 4.4 Tecnologías

| Componente | Tecnología |
|---|---|
| Microcontrolador | ESP32-C3 (RISC-V, BLE 5.0 integrado) |
| Entorno de firmware | PlatformIO + framework Arduino |
| Librerías de firmware | NimBLE-Arduino, Adafruit SSD1306/GFX, ArduinoJson |
| Aplicación móvil | Kotlin + Jetpack Compose |
| Persistencia local | Room (SQLite) |
| Detección de uso | `UsageStatsManager` (Android API) |
| Comunicación | Bluetooth Low Energy, servicio GATT propio |
| Control de versiones | Git |

#### 4.5 Fases y actividades

| Fase | Actividades | Resultado esperado |
|---|---|---|
| **1. Firmware base** | Proyecto PlatformIO, servidor BLE, parser JSON, control de OLED, diagnóstico I2C | Dispositivo que recibe estados y los representa |
| **2. Motor de animaciones** | Sprites embebidos en flash, máquina de estados, sonido, entrada táctil, bajo consumo | Los 8 estados y 5 niveles operativos |
| **3. Canal aplicación–dispositivo** | Cliente BLE en Android, permisos, interfaz de prueba | Sistema integrado extremo a extremo |
| **4. Motor de inferencia** | Función pura de estado + pruebas unitarias; servicio en primer plano | Estado derivado de uso real |
| **5. Persistencia y visualización** | Room, sistema XP/niveles, panel de estadísticas, consentimiento | Aplicación funcionalmente completa |
| **6. Integración física** | Alimentación por batería, encapsulado, ensamblaje | Prototipo autónomo |
| **7. Validación** | Prueba con usuarios, análisis de datos | Evidencia cuantitativa de efecto |

#### 4.6 Estado de avance a la fecha de inscripción

El proyecto **no parte de cero**. A la fecha de presentación se encuentra
verificado sobre hardware:

- Firmware con servidor BLE operativo, servicio GATT propio y parser JSON.
- Comunicación teléfono → dispositivo **validada extremo a extremo**: mensajes
  enviados por BLE modifican el estado representado en la pantalla OLED.
- Protocolo de comunicación documentado y herramientas de diagnóstico integradas.
- Estructura de la aplicación Android y cliente BLE implementados.

#### 4.7 Producto esperado

Un **prototipo funcional completo** (dispositivo físico + aplicación instalable),
el protocolo de comunicación documentado, el código fuente de ambos componentes,
y un informe con los resultados de la validación con usuarios.

### 5. Alcance

#### 5.1 Beneficiarios

**Directos:** estudiantes universitarios de pregrado que estudian con presencia
del teléfono en su entorno de trabajo. La validación inicial se realizará con
estudiantes de la **Facultad de Ingeniería Electrónica y Eléctrica de la UNMSM**.

**Indirectos:**
- Estudiantes de educación secundaria y de academias preuniversitarias, donde la
  presión de resultados y la vulnerabilidad a la distracción digital son mayores.
- Instituciones educativas, que podrían disponer de indicadores agregados y
  anonimizados sobre hábitos de estudio de sus cohortes.
- Personas con dificultades de autorregulación atencional, para quienes la
  retroalimentación externa continua tiene valor documentado.

#### 5.2 Alcance geográfico

**Fase de desarrollo y validación:** Lima Metropolitana, con sede en la
FIEE-UNMSM (Ciudad Universitaria, Cercado de Lima).

**Proyección:** el sistema no depende de infraestructura local, conectividad a
internet ni servidores. Funciona de forma autónoma con cualquier teléfono Android
compatible, lo que lo hace **replicable a escala nacional sin adaptación
técnica**, incluidas zonas con conectividad limitada.

#### 5.3 Delimitación

**Incluido en el MVP:** los ocho estados emocionales, los cinco niveles de
evolución, detección de uso, motor de inferencia, sistema XP, persistencia local,
panel de estadísticas y comunicación BLE.

**Excluido explícitamente (declarado como trabajo futuro):** sincronización en la
nube, aprendizaje automático para personalización de umbrales, expansión con
microSD para skins descargables, versión para iOS —donde no existe una API
equivalente a `UsageStatsManager` disponible para aplicaciones de terceros— y
modo autónomo sin aplicación.

### 6. Recursos involucrados

#### 6.1 Personas

| Rol | Responsabilidad | Integrante |
|---|---|---|
| Coordinador(a) | Gestión, cronograma, interlocución con la comisión | |
| Desarrollo de firmware | Programación del ESP32-C3, electrónica | |
| Desarrollo móvil | Aplicación Android, motor de inferencia | |
| Diseño e integración física | Sprites, encapsulado, ensamblaje | |
| Validación y documentación | Pruebas con usuarios, análisis, informe | |

**Asesoría:** docente asesor de la FIEE *(por designar)*.

#### 6.2 Software

**Costo total en licencias: S/ 0.00.** Todas las herramientas son gratuitas o de
código abierto, lo que refuerza la replicabilidad del proyecto.

| Herramienta | Uso | Licencia |
|---|---|---|
| PlatformIO + framework Arduino | Desarrollo de firmware | Código abierto |
| NimBLE-Arduino | Pila BLE de bajo consumo | Apache 2.0 |
| Adafruit SSD1306 / GFX | Control de pantalla | BSD |
| ArduinoJson | Análisis del protocolo | MIT |
| Android Studio | Desarrollo móvil | Gratuito |
| Kotlin, Jetpack Compose, Room | Aplicación Android | Apache 2.0 |
| Git | Control de versiones | Código abierto |
| Piskel / GIMP | Diseño de sprites | Código abierto |

#### 6.3 Equipos y materiales

> **Costos referenciales en soles.** Verificar en proveedores locales
> (Paruro, tiendas de electrónica en línea) antes del envío definitivo.

| Ítem | Cant. | Costo unit. (S/) | Subtotal (S/) |
|---|---|---|---|
| Módulo ESP32-C3 (WROOM/MINI) | 1 | 30 | 30 |
| Pantalla OLED SSD1306 0.96" I2C | 1 | 20 | 20 |
| Sensor táctil capacitivo TTP223 | 1 | 6 | 6 |
| Buzzer pasivo | 1 | 4 | 4 |
| Batería LiPo 3.7 V 2000 mAh | 1 | 38 | 38 |
| Módulo de carga TP4056 con protección | 1 | 10 | 10 |
| Regulador 3.3 V, interruptor, pasivos | 1 | 15 | 15 |
| Protoboard, cables, estaño, consumibles | — | 30 | 30 |
| Encapsulado (impresión 3D o acrílico) | 1 | 45 | 45 |
| **Subtotal por unidad** | | | **198** |
| Margen por contingencia (~15 %) | | | 30 |
| **TOTAL ESTIMADO POR PROTOTIPO** | | | **≈ S/ 228** |

**Equipos ya disponibles (sin costo para el proyecto):** computadoras personales
del equipo, teléfonos Android para pruebas, multímetro y herramientas de soldadura.

**Costo de escalamiento:** en producción por volumen (≥ 100 unidades), el costo de
materiales por unidad se reduce significativamente, lo que sustenta la viabilidad
del modelo de negocio.

#### 6.4 Proyección de sostenibilidad

El proyecto contempla dos vías de sostenibilidad económica:

**a) Modelo freemium (B2C).** El dispositivo se comercializa como producto físico
y la aplicación base es gratuita. Los ingresos recurrentes provienen de
personalizaciones estéticas (skins de la mascota) e informes analíticos
avanzados. La ventaja competitiva es doble: el componente físico crea una barrera
de entrada que las aplicaciones puramente digitales no tienen, y la detección
automática de conducta es una funcionalidad que la competencia no ofrece.

**b) Modelo institucional (B2B).** Licenciamiento a academias preuniversitarias y
centros de reforzamiento, que obtienen indicadores agregados y anonimizados sobre
los hábitos de estudio de sus alumnos —un dato del que hoy carecen— y pueden
ofrecer el dispositivo como elemento diferenciador de su propuesta educativa.

---

## Notas de cierre para el equipo

**Antes de convertir a PDF y enviar:**

1. Completar las secciones I y II con los datos reales del equipo.
2. Sustituir **todos** los marcadores `[CITA: …]` por referencias verificables, o
   reformular la afirmación para que no requiera una fuente.
3. Verificar los costos con proveedores reales.
4. Asignar los roles de la sección 6.1 a personas concretas.
5. Confirmar la categoría (A o B) según el ciclo más alto del equipo.

**Fechas del cronograma oficial:**

| Hito | Fecha |
|---|---|
| Inscripción (este documento en PDF, vía Google Forms) | 24 jul – **16 ago 2026** |
| Envío del video (máx. 5 min) | 26 – 28 ago 2026 |
| Anuncio de preseleccionados | 4 set 2026 |
| Entrega del informe final | hasta 13 nov 2026 |
| Exposición y evaluación final | 23 – 25 nov 2026 |

Enlace de inscripción: https://forms.gle/uXNF9xmb6e75Zvoh9
Consultas: concursoproyectosfiee@gmail.com
