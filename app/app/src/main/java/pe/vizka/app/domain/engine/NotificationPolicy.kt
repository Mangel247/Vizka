package pe.vizka.app.domain.engine

import pe.vizka.app.domain.model.VizkaNotice

/** Qué tipos de aviso quiere recibir el usuario. Se eligen en Ajustes. */
data class NotificationPrefs(
    val achievements: Boolean = true,
    val distraction: Boolean = true,
    val streakReminder: Boolean = true,
)

/**
 * Lo que el servicio ha observado en esta vuelta del bucle.
 *
 * La hora y la fecha llegan como parámetros: la política no consulta relojes,
 * igual que el resto del dominio.
 */
data class NotificationInput(
    val petName: String,
    val leveledUp: Boolean,
    val level: Int,
    val goalJustReached: Boolean,
    val goalReachedToday: Boolean,
    val streakJustAwarded: Boolean,
    val streakDays: Int,
    val focusedMinutesToday: Int,
    val dailyGoalMinutes: Int,
    val continuousDistractionMinutes: Int,
    /** Hora local, 0..23. */
    val hourOfDay: Int,
    /** Fecha local en ISO (yyyy-MM-dd). */
    val today: String,
)

/** Lo que la política recuerda entre vueltas para no repetirse. */
data class NotifierMemory(
    /** Ya se avisó en el episodio de distracción actual. */
    val distractionNudged: Boolean = false,
    /** Último día en que se envió el recordatorio de racha. Vacío = nunca. */
    val streakReminderDay: String = "",
)

/** Resultado: avisos que enviar, avisos que retirar y la memoria nueva. */
data class NotificationDecision(
    val post: List<VizkaNotice> = emptyList(),
    val cancelDistraction: Boolean = false,
    val memory: NotifierMemory,
)

/**
 * Decide qué notificaciones puntuales enviar.
 *
 * Vizka no debe convertirse en otra fuente de notificaciones molestas, así que
 * la política es tacaña a propósito:
 *
 * - **Logros** (evolución, meta, racha): solo en el instante en que ocurren.
 * - **Distracción**: un único aviso por episodio, al cruzar [NUDGE_MINUTES].
 *   El episodio acaba cuando el usuario deja la distracción (ver
 *   [SessionAccumulator]), y entonces el aviso
 *   se retira solo: ya no tiene razón de estar ahí.
 * - **Racha en riesgo**: como mucho uno al día, a partir de
 *   [STREAK_REMINDER_HOUR], y solo si hay una racha que conservar.
 *
 * Ningún texto reprocha ni amenaza con perder progreso: el progreso se frena,
 * nunca retrocede.
 */
object NotificationPolicy {

    /** Minutos seguidos de distracción antes del aviso: coincide con «triste». */
    const val NUDGE_MINUTES = 15

    /** A partir de esta hora se recuerda la meta si hay racha en juego. */
    const val STREAK_REMINDER_HOUR = 20

    fun decide(
        input: NotificationInput,
        memory: NotifierMemory,
        prefs: NotificationPrefs,
    ): NotificationDecision {
        val post = mutableListOf<VizkaNotice>()
        var mem = memory
        var cancelDistraction = false
        val name = input.petName

        // ── Logros ─────────────────────────────────────────────────────────
        if (prefs.achievements) {
            if (input.leveledUp) {
                val etapa = XpEngine.LEVEL_NAMES[input.level.coerceIn(0, XpEngine.LEVEL_NAMES.lastIndex)]
                post += VizkaNotice.LevelUp(
                    title = "¡$name ha evolucionado!",
                    text = "Ahora es $etapa. Tu constancia la hizo crecer.",
                )
            }
            if (input.goalJustReached) {
                post += VizkaNotice.GoalReached(
                    title = "¡Meta cumplida!",
                    text = "${input.focusedMinutesToday} min enfocados hoy. $name está feliz.",
                )
            }
            if (input.streakJustAwarded) {
                post += VizkaNotice.Streak(
                    title = "¡${input.streakDays} días seguidos!",
                    text = "$name celebra tu racha.",
                )
            }
        }

        // ── Distracción ────────────────────────────────────────────────────
        // Dejar la distracción pone el contador a cero y cierra el episodio.
        if (input.continuousDistractionMinutes == 0 && mem.distractionNudged) {
            mem = mem.copy(distractionNudged = false)
            cancelDistraction = true
        } else if (input.continuousDistractionMinutes >= NUDGE_MINUTES && !mem.distractionNudged) {
            // Se marca como avisado aunque el tipo esté desactivado: activarlo
            // a mitad de episodio no debe disparar un aviso atrasado.
            mem = mem.copy(distractionNudged = true)
            if (prefs.distraction) {
                post += VizkaNotice.Distraction(
                    title = "$name lleva un rato esperándote",
                    text = "¿Volvemos a lo tuyo?",
                )
            }
        }

        // ── Racha en riesgo ────────────────────────────────────────────────
        val remaining = input.dailyGoalMinutes - input.focusedMinutesToday
        if (input.hourOfDay >= STREAK_REMINDER_HOUR &&
            input.streakDays >= 1 &&
            !input.goalReachedToday &&
            input.dailyGoalMinutes > 0 &&
            remaining > 0 &&
            mem.streakReminderDay != input.today
        ) {
            mem = mem.copy(streakReminderDay = input.today)
            if (prefs.streakReminder) {
                val dias = if (input.streakDays == 1) "1 día" else "${input.streakDays} días"
                post += VizkaNotice.StreakReminder(
                    title = "Tu racha de $dias sigue en pie",
                    text = "Te faltan $remaining min para la meta de hoy. $name te acompaña.",
                )
            }
        }

        return NotificationDecision(post, cancelDistraction, mem)
    }
}

/**
 * Avisos de salud (ver [CareEngine]). Van aparte de [NotificationPolicy] y no
 * se pueden desactivar: son lo único que separa a la mascota de una muerte que
 * el usuario no vio venir.
 *
 * Aquí sí se dice lo que pasará, sin rodeos, pero sin reproche: el tono es de
 * preocupación por ella, no de culpa.
 */
object CareNotices {

    /** Aviso al entrar en [health]; `null` si esa etapa no se avisa. */
    fun forStage(health: Health, petName: String): VizkaNotice? = when (health) {
        Health.WEAK -> VizkaNotice.Care(
            title = "$petName está débil",
            text = "Lleva dos días sin comer. Un manojo de ichu con el botón de la placa basta para que se recupere.",
        )
        Health.VERY_WEAK -> VizkaNotice.Care(
            title = "$petName no aguantará mucho más",
            text = "Tres días sin comer. Si no come hoy, no sobrevivirá: un solo bocado la salva.",
        )
        else -> null
    }

    fun died(memorial: Memorial): VizkaNotice = VizkaNotice.Care(
        title = "${memorial.name} se ha ido",
        text = "Tras cuatro días sin comer. Su recuerdo queda en Estadísticas; te espera un huevo nuevo.",
    )
}
