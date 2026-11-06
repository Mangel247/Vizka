package pe.vizka.app.data.progress

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pe.vizka.app.domain.engine.Memorial
import java.time.LocalDate

private const val PREFS = "vizka_history"

/** Minutos enfocados de un día concreto. */
data class DayStat(val date: LocalDate, val focusedMinutes: Int)

/** Una evolución: cuándo alcanzó la mascota cada nivel. */
data class LevelEvent(val level: Int, val date: LocalDate)

/**
 * Historial diario y de evoluciones.
 *
 * Se guarda como texto plano (`fecha:minutos;…`) porque son a lo sumo unas
 * decenas de registros y las consultas son triviales. El día que haga falta
 * analizar sesión a sesión —no día a día— tocará Room; hasta entonces esto
 * cumple sin añadir dependencias ni migraciones.
 */
class HistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _days = MutableStateFlow(loadDays())
    val days: StateFlow<List<DayStat>> = _days.asStateFlow()

    private val _levels = MutableStateFlow(loadLevels())
    val levels: StateFlow<List<LevelEvent>> = _levels.asStateFlow()

    /** Caricias por día (las cuenta el sensor táctil del dispositivo). */
    private val _pets = MutableStateFlow(loadPets())
    val pets: StateFlow<Map<LocalDate, Int>> = _pets.asStateFlow()

    /** Mascotas que murieron, de la más reciente a la más antigua. */
    private val _memorials = MutableStateFlow(loadMemorials())
    val memorials: StateFlow<List<Memorial>> = _memorials.asStateFlow()

    /**
     * Guarda el recuerdo de una mascota que murió y borra su línea de
     * evoluciones: son de ella, y la nueva debe poder registrar las suyas.
     */
    fun recordDeath(memorial: Memorial) {
        val list = listOf(memorial) + _memorials.value
        prefs.edit()
            .putString(KEY_MEMORIALS, list.joinToString(";") { m ->
                // Separadores fuera del nombre: es lo único que escribe el usuario.
                val name = m.name.replace(';', ' ').replace('|', ' ')
                "$name|${m.level}|${m.daysLived}|${m.diedDay}"
            })
            .remove(KEY_LEVELS)
            .apply()
        _memorials.value = list
        _levels.value = emptyList()
    }

    /** Registra (o actualiza) los minutos enfocados de un día. */
    fun recordDay(date: LocalDate, focusedMinutes: Int) {
        val map = _days.value.associate { it.date to it.focusedMinutes }.toMutableMap()
        if (map[date] == focusedMinutes) return          // nada que escribir
        map[date] = focusedMinutes

        // Solo interesan las últimas semanas: el gráfico muestra 7 días.
        val recent = map.entries
            .sortedByDescending { it.key }
            .take(KEEP_DAYS)
            .associate { it.key to it.value }

        prefs.edit().putString(
            KEY_DAYS,
            recent.entries.joinToString(";") { "${it.key}:${it.value}" },
        ).apply()
        _days.value = recent.map { DayStat(it.key, it.value) }.sortedBy { it.date }
    }

    /** Suma una caricia al día [date]. */
    fun recordPet(date: LocalDate) {
        val map = _pets.value.toMutableMap()
        map[date] = (map[date] ?: 0) + 1
        val recent = map.entries
            .sortedByDescending { it.key }
            .take(KEEP_DAYS)
            .associate { it.key to it.value }
        prefs.edit().putString(
            KEY_PETS,
            recent.entries.joinToString(";") { "${it.key}:${it.value}" },
        ).apply()
        _pets.value = recent
    }

    /** Caricias de los últimos [n] días, hoy incluido. */
    fun petsInLast(n: Int): Int {
        val desde = LocalDate.now().minusDays((n - 1).toLong())
        return _pets.value.filterKeys { !it.isBefore(desde) }.values.sum()
    }

    /** Anota una evolución, si ese nivel no se había alcanzado antes. */
    fun recordLevel(level: Int, date: LocalDate) {
        if (_levels.value.any { it.level == level }) return
        val list = (_levels.value + LevelEvent(level, date)).sortedBy { it.level }
        prefs.edit().putString(
            KEY_LEVELS,
            list.joinToString(";") { "${it.level}:${it.date}" },
        ).apply()
        _levels.value = list
    }

    /** Los últimos [n] días, rellenando con ceros los que no tienen registro. */
    fun lastDays(n: Int = 7): List<DayStat> {
        val map = _days.value.associate { it.date to it.focusedMinutes }
        val today = LocalDate.now()
        return (n - 1 downTo 0).map { offset ->
            val d = today.minusDays(offset.toLong())
            DayStat(d, map[d] ?: 0)
        }
    }

    fun reset() {
        prefs.edit().clear().apply()
        _days.value = emptyList()
        _levels.value = emptyList()
        _memorials.value = emptyList()
        _pets.value = emptyMap()
    }

    private fun loadPets(): Map<LocalDate, Int> =
        parse(prefs.getString(KEY_PETS, "")) { d, v -> LocalDate.parse(d) to v.toInt() }.toMap()

    private fun loadMemorials(): List<Memorial> {
        val raw = prefs.getString(KEY_MEMORIALS, "")
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.split(';').mapNotNull { entry ->
            val f = entry.split('|')
            if (f.size != 4) return@mapNotNull null
            runCatching { Memorial(f[0], f[1].toInt(), f[2].toInt(), f[3]) }.getOrNull()
        }
    }

    private fun loadDays(): List<DayStat> =
        parse(prefs.getString(KEY_DAYS, "")) { d, v -> DayStat(LocalDate.parse(d), v.toInt()) }
            .sortedBy { it.date }

    private fun loadLevels(): List<LevelEvent> =
        parse(prefs.getString(KEY_LEVELS, "")) { l, d -> LevelEvent(l.toInt(), LocalDate.parse(d)) }
            .sortedBy { it.level }

    private fun <T> parse(raw: String?, build: (String, String) -> T): List<T> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.split(';').mapNotNull { entry ->
            val i = entry.indexOf(':')
            if (i <= 0) return@mapNotNull null
            runCatching { build(entry.substring(0, i), entry.substring(i + 1)) }.getOrNull()
        }
    }

    private companion object {
        const val KEEP_DAYS = 30
        const val KEY_DAYS = "days"
        const val KEY_LEVELS = "levels"
        const val KEY_MEMORIALS = "memorials"
        const val KEY_PETS = "pets"
    }
}
