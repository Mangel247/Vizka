package pe.vizka.app.domain.engine

/**
 * Salud de la mascota según el tiempo que lleva sin comer.
 *
 * El orden importa: cada etapa es peor que la anterior.
 */
enum class Health(val wire: Int) {
    OK(0),
    /** 2 días sin comer: cara apagada, se mueve despacio. */
    WEAK(1),
    /** 3 días sin comer: casi no se mueve. */
    VERY_WEAK(2),
    /** 4 días sin comer: ha muerto. */
    DEAD(3),
}

/** Lo que queda de una mascota que murió: se ve en Estadísticas. */
data class Memorial(
    val name: String,
    /** Etapa a la que llegó (0..4). */
    val level: Int,
    /** Días que vivió, desde el huevo hasta la muerte. */
    val daysLived: Int,
    /** Día en que se supo, en ISO (yyyy-MM-dd). */
    val diedDay: String,
)

/** Resultado de comprobar si ha muerto. */
data class DeathResult(
    /** El progreso de la mascota nueva: un huevo. */
    val state: ProgressState,
    val memorial: Memorial,
)

/**
 * Muerte por abandono (decidido 2026-09-26; regla 2 de CLAUDE.md).
 *
 * La mata **solo dejar de darle de comer**: distraerse, no estudiar o no pasear
 * no la matan mientras siga comiendo. Es la única mecánica que hace perder el
 * progreso, y llega por etapas y con avisos:
 *
 * | Sin comer | Salud      |
 * |-----------|------------|
 * | < 48 h    | [Health.OK] (a las 12 h ya tiene hambre, como siempre) |
 * | 48 h      | [Health.WEAK] |
 * | 72 h      | [Health.VERY_WEAK] |
 * | 96 h      | [Health.DEAD] |
 *
 * **El huevo no puede morir**: la cuenta empieza al salir del huevo. No hay
 * pausa manual. Un solo bocado la cura en cualquier etapa.
 *
 * Todo es puro: el instante llega como parámetro. En modo demostración el
 * tiempo se acelera como el resto ([timeScale]).
 */
object CareEngine {

    private const val HOUR_MS = 60 * 60_000L
    const val WEAK_AFTER_MS = 48 * HOUR_MS
    const val VERY_WEAK_AFTER_MS = 72 * HOUR_MS
    const val DEATH_AFTER_MS = 96 * HOUR_MS
    private const val DAY_MS = 24 * HOUR_MS

    /**
     * Desde cuándo cuenta el abandono, o `null` si no puede morir (el huevo).
     * Es el último bocado o la eclosión, lo que sea más reciente: recién salida
     * del huevo no se la puede culpar de no haber comido antes.
     */
    fun careSince(state: ProgressState): Long? {
        if (XpEngine.levelFor(state.totalXp) == 0 || state.hatchedAtMs == 0L) return null
        return maxOf(state.lastFedMs, state.hatchedAtMs)
    }

    fun health(state: ProgressState, nowMs: Long, timeScale: Int = 1): Health {
        val since = careSince(state) ?: return Health.OK
        val elapsed = (nowMs - since).coerceAtLeast(0L) * timeScale.coerceAtLeast(1)
        return when {
            elapsed >= DEATH_AFTER_MS -> Health.DEAD
            elapsed >= VERY_WEAK_AFTER_MS -> Health.VERY_WEAK
            elapsed >= WEAK_AFTER_MS -> Health.WEAK
            else -> Health.OK
        }
    }

    /**
     * Próximo instante en que empeorará la salud, o `null` si no hay ninguno
     * (huevo, o ya muerta). Sirve para programar el aviso aunque la app esté
     * cerrada.
     */
    fun nextChangeAt(state: ProgressState, nowMs: Long, timeScale: Int = 1): Long? {
        val since = careSince(state) ?: return null
        val scale = timeScale.coerceAtLeast(1)
        return listOf(WEAK_AFTER_MS, VERY_WEAK_AFTER_MS, DEATH_AFTER_MS)
            .map { since + it / scale }
            .firstOrNull { it > nowMs }
    }

    /**
     * Rellena los relojes que falten. Una mascota que ya había salido del huevo
     * antes de que existiera esta mecánica recibe como eclosión el momento de
     * la actualización: si no, podría morir nada más instalarla por un último
     * bocado de hace días.
     */
    fun ensureClocks(state: ProgressState, nowMs: Long): ProgressState {
        var s = state
        if (s.bornMs == 0L) s = s.copy(bornMs = nowMs)
        if (s.hatchedAtMs == 0L && XpEngine.levelFor(s.totalXp) >= 1) s = s.copy(hatchedAtMs = nowMs)
        return s
    }

    /**
     * Si ha muerto, devuelve el huevo nuevo y el recuerdo de la que se fue.
     *
     * Se pierden la XP, el ichu y la racha. Se conservan los contadores del
     * día (minutos paseados, meta ya premiada): no son de la mascota sino del
     * día, y reiniciarlos daría de golpe el ichu de todo lo paseado hoy.
     *
     * @param today día actual en ISO, inyectado.
     */
    fun checkDeath(
        state: ProgressState,
        nowMs: Long,
        timeScale: Int,
        petName: String,
        today: String,
    ): DeathResult? {
        if (health(state, nowMs, timeScale) != Health.DEAD) return null
        val since = careSince(state) ?: return null
        val diedAt = since + DEATH_AFTER_MS / timeScale.coerceAtLeast(1)
        val lived = if (state.bornMs == 0L) 0L
        else (diedAt - state.bornMs).coerceAtLeast(0L) * timeScale.coerceAtLeast(1)

        val memorial = Memorial(
            name = petName,
            level = XpEngine.levelFor(state.totalXp),
            daysLived = (lived / DAY_MS).toInt(),
            diedDay = today,
        )
        val egg = ProgressState(
            focusedMinutesToday = state.focusedMinutesToday,
            awardedBlocksToday = state.awardedBlocksToday,
            goalAwardedToday = state.goalAwardedToday,
            lastDay = state.lastDay,
            foodGeneratedToday = state.foodGeneratedToday,
            deviceSyncSeq = state.deviceSyncSeq,
            deviceSyncApplied = state.deviceSyncApplied,
            bornMs = nowMs,
        )
        return DeathResult(egg, memorial)
    }
}
