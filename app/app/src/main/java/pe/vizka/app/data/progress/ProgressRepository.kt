package pe.vizka.app.data.progress

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pe.vizka.app.domain.engine.ProgressState
import java.time.LocalDate

private const val PREFS = "vizka_progress"

/**
 * Guarda el progreso de la mascota entre reinicios.
 *
 * Usa SharedPreferences porque lo que hay que persistir son unos pocos
 * escalares. El historial de sesiones —que sí necesita consultas y agregados—
 * entrará en Room cuando se construya el panel de estadísticas.
 *
 * Escriben dos sitios a la vez: el paseo ([pe.vizka.app.service.MonitoringService])
 * y el botón de alimentar del dispositivo. Por eso todo cambio pasa por
 * [update], que es atómico: leer, transformar y guardar sin que el otro se
 * cuele en medio y deshaga lo que acaba de hacer.
 */
class ProgressRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<ProgressState> = _state.asStateFlow()

    /** Meta diaria en minutos. Configurable desde la pantalla de ajustes. */
    var dailyGoalMinutes: Int
        get() = prefs.getInt(KEY_GOAL, DEFAULT_GOAL)
        set(value) = prefs.edit().putInt(KEY_GOAL, value.coerceAtLeast(0)).apply()

    private fun load() = ProgressState(
        totalXp = prefs.getInt(KEY_XP, 0),
        focusedMinutesToday = prefs.getInt(KEY_FOCUSED, 0),
        awardedBlocksToday = prefs.getInt(KEY_BLOCKS, 0),
        goalAwardedToday = prefs.getBoolean(KEY_GOAL_DONE, false),
        streakDays = prefs.getInt(KEY_STREAK, 0),
        lastDay = prefs.getString(KEY_DAY, "").orEmpty(),
        food = prefs.getInt(KEY_FOOD, 0),
        foodGeneratedToday = prefs.getInt(KEY_FOOD_TODAY, 0),
        lastFedMs = prefs.getLong(KEY_LAST_FED, 0L),
        deviceSyncSeq = prefs.getLong(KEY_SYNC_SEQ, -1L),
        deviceSyncApplied = prefs.getInt(KEY_SYNC_APPLIED, 0),
        bornMs = prefs.getLong(KEY_BORN, 0L),
        hatchedAtMs = prefs.getLong(KEY_HATCHED, 0L),
    )

    /** Aplica [transform] al estado actual y lo guarda, sin carreras. */
    @Synchronized
    fun update(transform: (ProgressState) -> ProgressState): ProgressState {
        val next = transform(_state.value)
        save(next)
        return next
    }

    private fun save(state: ProgressState) {
        prefs.edit()
            .putInt(KEY_XP, state.totalXp)
            .putInt(KEY_FOCUSED, state.focusedMinutesToday)
            .putInt(KEY_BLOCKS, state.awardedBlocksToday)
            .putBoolean(KEY_GOAL_DONE, state.goalAwardedToday)
            .putInt(KEY_STREAK, state.streakDays)
            .putString(KEY_DAY, state.lastDay)
            .putInt(KEY_FOOD, state.food)
            .putInt(KEY_FOOD_TODAY, state.foodGeneratedToday)
            .putLong(KEY_LAST_FED, state.lastFedMs)
            .putLong(KEY_SYNC_SEQ, state.deviceSyncSeq)
            .putInt(KEY_SYNC_APPLIED, state.deviceSyncApplied)
            .putLong(KEY_BORN, state.bornMs)
            .putLong(KEY_HATCHED, state.hatchedAtMs)
            .apply()
        _state.value = state
    }

    /** Borra todo el progreso. Útil para probar y para el botón de reinicio. */
    @Synchronized
    fun reset() {
        prefs.edit().clear().apply()
        _state.value = ProgressState()
    }

    companion object {
        const val DEFAULT_GOAL = 60

        private const val KEY_XP = "total_xp"
        private const val KEY_FOCUSED = "focused_today"
        private const val KEY_BLOCKS = "blocks_today"
        private const val KEY_GOAL_DONE = "goal_done"
        private const val KEY_STREAK = "streak"
        private const val KEY_DAY = "last_day"
        private const val KEY_GOAL = "daily_goal"
        private const val KEY_FOOD = "food"
        private const val KEY_FOOD_TODAY = "food_today"
        private const val KEY_LAST_FED = "last_fed_ms"
        private const val KEY_SYNC_SEQ = "device_sync_seq"
        private const val KEY_SYNC_APPLIED = "device_sync_applied"
        private const val KEY_BORN = "born_ms"
        private const val KEY_HATCHED = "hatched_ms"

        /** Fecha de hoy en ISO, que es lo que espera ProgressEngine. */
        fun today(): String = LocalDate.now().toString()
    }
}
