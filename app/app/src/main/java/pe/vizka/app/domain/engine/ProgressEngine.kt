package pe.vizka.app.domain.engine

/**
 * Progreso persistente de la mascota.
 *
 * Es un valor plano y serializable: lo guarda el repositorio y lo consume el
 * motor. No contiene lógica.
 */
data class ProgressState(
    val totalXp: Int = 0,
    val focusedMinutesToday: Int = 0,
    /** Bloques de [FoodRules.MINUTES_PER_FOOD] min ya convertidos en comida hoy. */
    val awardedBlocksToday: Int = 0,
    val goalAwardedToday: Boolean = false,
    val streakDays: Int = 0,
    /** Último día procesado, en formato ISO (yyyy-MM-dd). Vacío = nunca. */
    val lastDay: String = "",
    /** Comida almacenada, esperando a que se la den. */
    val food: Int = 0,
    /** Comida generada hoy, para el tope diario. */
    val foodGeneratedToday: Int = 0,
    /**
     * Referencia del hambre: la última vez que comió o, si nunca ha comido,
     * cuando tuvo comida por primera vez. 0 = aún no aplica.
     */
    val lastFedMs: Long = 0L,
    /** Último lote de bocados sin móvil recibido del dispositivo. -1 = ninguno. */
    val deviceSyncSeq: Long = -1L,
    /** Cuántos bocados de ese lote están ya aplicados. */
    val deviceSyncApplied: Int = 0,
    /** Cuándo empezó esta mascota (el huevo). 0 = aún sin fijar. */
    val bornMs: Long = 0L,
    /**
     * Cuándo salió del huevo. Desde ahí puede morir de abandono: el huevo no
     * (ver [CareEngine]). 0 = sigue siendo huevo, o aún sin fijar.
     */
    val hatchedAtMs: Long = 0L,
)

/**
 * Marca la eclosión si [next] acaba de dejar de ser huevo. Se llama en todos
 * los sitios donde puede subir la XP: comer, y los bonus de meta y racha.
 */
internal fun stampHatch(prev: ProgressState, next: ProgressState, nowMs: Long): ProgressState =
    if (next.hatchedAtMs == 0L &&
        XpEngine.levelFor(prev.totalXp) == 0 &&
        XpEngine.levelFor(next.totalXp) >= 1
    ) next.copy(hatchedAtMs = nowMs) else next

/** Resultado de una actualización: nuevo estado y qué eventos se dispararon. */
data class ProgressUpdate(
    val state: ProgressState,
    val leveledUp: Boolean = false,
    val goalJustReached: Boolean = false,
    val streakJustAwarded: Boolean = false,
    /** Comida que entró en el almacén en esta vuelta. */
    val foodAdded: Int = 0,
)

/**
 * Números de la mecánica de comida (`docs/mecanica-comida.md` §2).
 *
 * Todos en un único sitio para poder reequilibrarlos jugando.
 */
object FoodRules {
    /**
     * La comida es **ichu** (*Jarava ichu*), la paja de la puna que es el grueso
     * de la dieta de la vizcacha peruana. Se cuenta en manojos.
     */
    const val NAME = "ichu"

    /** "1 manojo de ichu", "12 manojos de ichu". */
    fun label(count: Int): String =
        if (count == 1) "1 manojo de $NAME" else "$count manojos de $NAME"

    /** Minutos de paseo sin distracción que genera cada comida. */
    const val MINUTES_PER_FOOD = 15
    /** Tope diario de comida generada (equivale a 4 h). */
    const val DAILY_CAP = 16
    /** Capacidad del almacén. Lo que se genere con él lleno se pierde. */
    const val STORE_MAX = 40
    const val XP_PER_FOOD = 10
    /** Tiempo con comida guardada sin comer a partir del cual tiene hambre. */
    const val HUNGRY_AFTER_MS = 12 * 60 * 60_000L

    /**
     * ¿Tiene hambre? Solo si hay comida guardada: la mascota no reclama lo que
     * no existe, así que el aviso siempre tiene una acción posible detrás.
     *
     * @param timeScale velocidad del modo demostración; el hambre se acelera
     *   igual que el resto del tiempo.
     */
    fun isHungry(state: ProgressState, nowMs: Long, timeScale: Int = 1): Boolean =
        state.food > 0 &&
            state.lastFedMs > 0 &&
            (nowMs - state.lastFedMs) * timeScale.coerceAtLeast(1) >= HUNGRY_AFTER_MS
}

/**
 * Reglas de experiencia y evolución.
 *
 * Principio de diseño del proyecto: **la distracción nunca resta**. El progreso
 * se frena, no retrocede. Una app que castiga produce abandono, y aquí el
 * objetivo es la permanencia.
 */
object XpEngine {

    const val GOAL_BONUS = 20
    const val STREAK_BONUS = 50

    /**
     * Umbral SUPERIOR de XP de cada nivel; el último es abierto. Cada nivel
     * cuesta unas cuatro veces el anterior (`docs/mecanica-comida.md` §2).
     */
    private val LEVEL_MAX = intArrayOf(99, 399, 1499, 5999)

    val LEVEL_NAMES = arrayOf("Huevo", "Cría", "Joven", "Adulto", "Sabio")

    /** Nivel (0..4) correspondiente a una cantidad de XP. */
    fun levelFor(xp: Int): Int {
        for (i in LEVEL_MAX.indices) {
            if (xp <= LEVEL_MAX[i]) return i
        }
        return LEVEL_MAX.size          // Sabio
    }

    /** Rango [min, max] de XP del nivel indicado. El último no tiene techo real. */
    fun levelRange(level: Int): IntRange {
        val lo = if (level == 0) 0 else LEVEL_MAX[level - 1] + 1
        val hi = if (level < LEVEL_MAX.size) LEVEL_MAX[level] else LEVEL_MAX.last() + 4000
        return lo..hi
    }

    /** Progreso dentro del nivel actual, de 0f a 1f. */
    fun levelProgress(xp: Int): Float {
        val range = levelRange(levelFor(xp))
        val span = (range.last - range.first).coerceAtLeast(1)
        return ((xp - range.first).coerceAtLeast(0).toFloat() / span).coerceIn(0f, 1f)
    }
}

/**
 * Aplica las reglas de progreso a partir del tiempo de paseo observado.
 *
 * Pasear sin distraerse **no da XP directamente: genera comida**, y la XP llega
 * al dársela a la mascota con el botón del dispositivo ([FeedEngine]). Los
 * bonus de meta y de racha sí se suman directamente.
 *
 * **Función pura**: recibe el estado anterior y los datos del momento, y
 * devuelve el estado nuevo. Ni consulta el reloj ni escribe en disco, así que
 * se puede probar día a día sin esperar a que pase el tiempo.
 *
 * @param today fecha actual en ISO (yyyy-MM-dd), inyectada desde fuera.
 * @param nowMs instante actual, para la referencia del hambre.
 * @param dailyFoodCap tope diario de comida; `null` lo desactiva (modo
 *   demostración, donde los días no se aceleran y el tope lo bloquearía todo).
 */
object ProgressEngine {

    fun update(
        previous: ProgressState,
        focusedMinutesToday: Int,
        dailyGoalMinutes: Int,
        today: String,
        nowMs: Long = 0L,
        dailyFoodCap: Int? = FoodRules.DAILY_CAP,
    ): ProgressUpdate {
        val levelBefore = XpEngine.levelFor(previous.totalXp)
        var state = previous
        var streakAwarded = false

        // ── Cambio de día ──────────────────────────────────────────────────
        if (previous.lastDay.isEmpty()) {
            state = state.copy(lastDay = today)
        } else if (previous.lastDay != today) {
            // La racha continúa solo si ayer se cumplió la meta.
            val continued = previous.goalAwardedToday
            val newStreak = if (continued) previous.streakDays + 1 else 0
            var xp = previous.totalXp
            if (continued && newStreak >= 2) {
                xp += XpEngine.STREAK_BONUS
                streakAwarded = true
            }
            state = previous.copy(
                totalXp = xp,
                focusedMinutesToday = 0,
                awardedBlocksToday = 0,
                goalAwardedToday = false,
                streakDays = newStreak,
                lastDay = today,
                foodGeneratedToday = 0,
            )
        }

        // ── Comida por bloques de paseo completados ────────────────────────
        val blocks = focusedMinutesToday / FoodRules.MINUTES_PER_FOOD
        val newBlocks = (blocks - state.awardedBlocksToday).coerceAtLeast(0)
        val capLeft = dailyFoodCap?.let { (it - state.foodGeneratedToday).coerceAtLeast(0) }
            ?: Int.MAX_VALUE
        val generated = minOf(newBlocks, capLeft)
        val added = minOf(generated, (FoodRules.STORE_MAX - state.food).coerceAtLeast(0))
        // Si nunca ha comido, el hambre se cuenta desde que tiene comida.
        val hungerBase = if (state.lastFedMs == 0L && added > 0) nowMs else state.lastFedMs

        // ── Meta diaria: se premia una sola vez al día ─────────────────────
        var xp = state.totalXp
        var goalReached = false
        if (!state.goalAwardedToday &&
            dailyGoalMinutes > 0 &&
            focusedMinutesToday >= dailyGoalMinutes
        ) {
            xp += XpEngine.GOAL_BONUS
            goalReached = true
        }

        val newState = state.copy(
            totalXp = xp,
            focusedMinutesToday = focusedMinutesToday,
            // Avanzan todos los bloques, también los que el tope o el almacén
            // lleno dejaron sin comida: no se recuperan más tarde.
            awardedBlocksToday = maxOf(blocks, state.awardedBlocksToday),
            goalAwardedToday = state.goalAwardedToday || goalReached,
            food = state.food + added,
            foodGeneratedToday = state.foodGeneratedToday + generated,
            lastFedMs = hungerBase,
        )

        return ProgressUpdate(
            state = stampHatch(previous, newState, nowMs),
            leveledUp = XpEngine.levelFor(xp) > levelBefore,
            goalJustReached = goalReached,
            streakJustAwarded = streakAwarded,
            foodAdded = added,
        )
    }
}

/** Resultado de dar de comer. */
data class FeedResult(
    val state: ProgressState,
    val eaten: Int,
    val xpGained: Int,
    val leveledUp: Boolean,
)

/**
 * Dar de comer: **un manojo por pulsación**.
 *
 * Darle de comer poco a poco es parte del vínculo, así que cada pulsación es
 * un bocado. Para no obligar a pulsar veinte veces, mantener el botón pulsado
 * repite el bocado deprisa; eso lo hace el dispositivo mandando un aviso por
 * bocado, y aquí cada aviso sigue siendo uno (`docs/mecanica-comida.md` §5).
 */
object FeedEngine {

    fun feed(state: ProgressState, nowMs: Long): FeedResult {
        if (state.food <= 0) return FeedResult(state, eaten = 0, xpGained = 0, leveledUp = false)
        val gained = FoodRules.XP_PER_FOOD
        val newState = state.copy(
            totalXp = state.totalXp + gained,
            food = state.food - 1,
            lastFedMs = nowMs,
        )
        return FeedResult(
            state = stampHatch(state, newState, nowMs),
            eaten = 1,
            xpGained = gained,
            leveledUp = XpEngine.levelFor(newState.totalXp) > XpEngine.levelFor(state.totalXp),
        )
    }
}

/** Resultado de guardar los bocados que el dispositivo dio sin móvil. */
data class SyncResult(
    val state: ProgressState,
    /** Bocados nuevos aplicados ahora (0 si era un reenvío ya guardado). */
    val eaten: Int,
    val leveledUp: Boolean,
)

/**
 * Bocados dados sin móvil (`firmware/include/offline_store.h`).
 *
 * El dispositivo manda CUÁNTOS bocados comió, no cuánta XP o ichu tiene:
 * mientras estuvo solo, el paseo del móvil pudo encontrar ichu y la meta pudo
 * dar su bonus, y valores absolutos lo pisarían. Aquí cada bocado es un
 * [FeedEngine.feed] normal, así que la cuenta es la misma que con el botón.
 *
 * El dispositivo reenvía el lote hasta que se confirme, con los bocados
 * acumulados. Por eso se recuerda qué lote llegó y cuántos se aplicaron: un
 * reenvío solo aplica la diferencia, y uno repetido no aplica nada.
 */
object DeviceSyncEngine {

    fun apply(state: ProgressState, seq: Long, bites: Int, nowMs: Long): SyncResult {
        val already = if (state.deviceSyncSeq == seq) state.deviceSyncApplied else 0
        val delta = (bites - already).coerceAtLeast(0)
        val levelBefore = XpEngine.levelFor(state.totalXp)

        var s = state
        var eaten = 0
        repeat(delta) {
            val r = FeedEngine.feed(s, nowMs)
            s = r.state
            eaten += r.eaten
        }
        s = s.copy(deviceSyncSeq = seq, deviceSyncApplied = maxOf(bites, already))
        return SyncResult(
            state = s,
            eaten = eaten,
            leveledUp = XpEngine.levelFor(s.totalXp) > levelBefore,
        )
    }
}
