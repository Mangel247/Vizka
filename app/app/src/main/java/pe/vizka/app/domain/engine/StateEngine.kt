package pe.vizka.app.domain.engine

import pe.vizka.app.domain.model.AppCategory
import pe.vizka.app.domain.model.PetEvent
import pe.vizka.app.domain.model.PetState

/**
 * Umbrales que gobiernan las transiciones de estado.
 *
 * Son configurables por el usuario (ver especificación del proyecto): los
 * valores por defecto son el punto de partida, no una constante del sistema.
 */
data class StateThresholds(
    /** Distracción continua a partir de la cual la mascota se preocupa. */
    val worriedAfterMinutes: Int = 5,
    /** Distracción continua a partir de la cual se pone triste. */
    val sadAfterMinutes: Int = 15,
) {
    init {
        require(worriedAfterMinutes > 0) { "worriedAfterMinutes debe ser positivo" }
        require(sadAfterMinutes > worriedAfterMinutes) {
            "sadAfterMinutes ($sadAfterMinutes) debe ser mayor que worriedAfterMinutes ($worriedAfterMinutes)"
        }
    }
}

/**
 * Fotografía de la situación en un instante. Todo lo que el motor necesita
 * para decidir: no consulta relojes, sensores ni base de datos.
 */
data class SessionSnapshot(
    /** ¿Hay una sesión de estudio en curso (por horario o iniciada a mano)? */
    val sessionActive: Boolean,
    /** Categoría de la app que está en primer plano. */
    val foregroundCategory: AppCategory,
    /** Minutos del episodio de distracción en curso (ver [SessionAccumulator]). */
    val continuousDistractionMinutes: Int,
    /** Minutos de paseo sin distracción acumulados hoy. */
    val focusedMinutesToday: Int,
    /** Meta diaria configurada, en minutos. */
    val dailyGoalMinutes: Int,
    /** La meta de hoy ya se celebró (evita repetir la animación). */
    val goalAlreadyCelebrated: Boolean = false,
    /** Se acaba de cerrar una racha que aún no se ha celebrado. */
    val streakPending: Boolean = false,
    /** Se acaba de subir de nivel. */
    val leveledUp: Boolean = false,
)

/** Lo que el motor decide: un estado y, opcionalmente, un evento puntual. */
data class StateDecision(
    val state: PetState,
    val event: PetEvent? = null,
)

/**
 * Traduce el comportamiento observado a un estado emocional.
 *
 * **Es una función pura**: mismas entradas, mismas salidas, sin efectos
 * secundarios. Toda la ambigüedad del mundo real (¿qué app está en primer
 * plano?, ¿cuánto lleva?) se resuelve antes, al construir el [SessionSnapshot].
 * Eso permite probar exhaustivamente la lógica sin emulador ni dispositivo.
 *
 * ## Orden de prioridad
 *
 * Varias condiciones pueden cumplirse a la vez. Se resuelven en este orden,
 * de más a menos importante:
 *
 * 1. **Subida de nivel** — es el momento más gratificante; nada lo pisa.
 * 2. **Meta diaria alcanzada** — se celebra una sola vez al día.
 * 3. **Racha cumplida** — igual, celebración única.
 * 4. **Sin sesión activa** — fuera de horario la mascota duerme.
 * 5. **Distracción sostenida** — preocupación y luego tristeza.
 * 6. **Estudiando** — contento.
 * 7. **App neutra** — neutral.
 */
object StateEngine {

    fun decide(
        snapshot: SessionSnapshot,
        thresholds: StateThresholds = StateThresholds(),
    ): StateDecision {
        // 1. Subir de nivel manda sobre todo lo demás.
        if (snapshot.leveledUp) {
            return StateDecision(PetState.LEVEL_UP, PetEvent.LEVEL_UP)
        }

        // 2. Meta diaria: solo cuando se cruza y aún no se ha celebrado.
        if (isGoalReached(snapshot) && !snapshot.goalAlreadyCelebrated) {
            return StateDecision(PetState.EXCITED, PetEvent.GOAL_REACHED)
        }

        // 3. Racha de días consecutivos.
        if (snapshot.streakPending) {
            return StateDecision(PetState.EXCITED, PetEvent.STREAK)
        }

        // 4. Fuera de sesión, la mascota descansa.
        if (!snapshot.sessionActive) {
            return StateDecision(PetState.SLEEPY)
        }

        // 5-7. Dentro de sesión, manda lo que el usuario esté haciendo.
        return when (snapshot.foregroundCategory) {
            AppCategory.DISTRACTION -> StateDecision(distractionState(snapshot, thresholds))
            AppCategory.STUDY -> StateDecision(PetState.HAPPY)
            AppCategory.NEUTRAL -> StateDecision(PetState.IDLE)
        }
    }

    /**
     * Una meta de 0 minutos no se considera alcanzable: se interpreta como
     * "sin meta configurada", no como "meta cumplida al instante".
     */
    private fun isGoalReached(s: SessionSnapshot): Boolean =
        s.dailyGoalMinutes > 0 && s.focusedMinutesToday >= s.dailyGoalMinutes

    /**
     * Distracción breve NO penaliza: mirar una notificación no debe entristecer
     * a la mascota. Solo la distracción sostenida cambia el estado.
     */
    private fun distractionState(s: SessionSnapshot, t: StateThresholds): PetState = when {
        s.continuousDistractionMinutes >= t.sadAfterMinutes -> PetState.SAD
        s.continuousDistractionMinutes >= t.worriedAfterMinutes -> PetState.WORRIED
        else -> PetState.IDLE
    }

    /**
     * El hambre no es un estado: es un modificador (`docs/mecanica-comida.md`
     * §3). Estar contenta con hambre no tiene sentido, así que la alegría pasa
     * a reposo y el indicador de hambre hace el resto. La tristeza, la
     * preocupación y la evolución se mantienen: dicen algo más importante.
     */
    fun withHunger(state: PetState, hungry: Boolean): PetState =
        if (hungry && (state == PetState.HAPPY || state == PetState.EXCITED)) PetState.IDLE
        else state

    /**
     * Débil de hambre, no puede estar contenta ni tranquila: se la ve triste.
     * La evolución se mantiene (dice algo más importante) y la debilidad no
     * cambia ninguna otra regla.
     */
    fun withHealth(state: PetState, health: Health): PetState =
        if ((health == Health.WEAK || health == Health.VERY_WEAK) && state != PetState.LEVEL_UP) {
            PetState.SAD
        } else state
}
