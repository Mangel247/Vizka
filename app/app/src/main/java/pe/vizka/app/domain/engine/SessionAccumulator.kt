package pe.vizka.app.domain.engine

import pe.vizka.app.domain.model.AppCategory

/**
 * Acumula el tiempo de paseo sin distracción y el de distracción continua a
 * partir de muestras periódicas.
 *
 * Durante el paseo suma **todo lo que no sea distraerse**: apps de estudio,
 * apps neutras y pantalla apagada. Estudiar con un libro y el móvil boca abajo
 * es exactamente lo que se quiere premiar.
 *
 * No consulta el reloj: el instante llega como parámetro en cada [sample]. Eso
 * la hace determinista y probable sin esperar tiempo real.
 *
 * ## Móvil dormido
 *
 * Con la pantalla apagada el procesador se duerme y el servicio deja de
 * muestrear: entre dos muestras pueden pasar horas. Ese hueco es tiempo sin
 * distracción, pero no puede contarse entero o un paseo olvidado sumaría toda
 * la noche. Por eso el tiempo sin tocar el móvil solo cuenta hasta
 * [idleLimitMs] después de la última vez que la pantalla estuvo encendida
 * (la sesión de 1 h 30 min de `docs/mecanica-comida.md`). Encenderla reanuda
 * la cuenta.
 *
 * ## Episodio de distracción
 *
 * [continuousDistractionMinutes] mide un episodio. Estudiar lo cierra al
 * instante; cualquier otra cosa que no distraiga (app neutra, pantalla apagada)
 * lo cierra tras [episodeEndMs]. Sin esto, quince minutos de TikTok a mediodía
 * seguían contando por la tarde.
 *
 * @param maxGapMs hueco entre muestras a partir del cual se considera que el
 *   móvil estuvo dormido: el hueco se trata como tiempo sin tocar el móvil.
 * @param idleLimitMs cuánto tiempo sin tocar el móvil cuenta como paseo.
 * @param episodeEndMs tiempo lejos de la distracción que cierra el episodio.
 */
class SessionAccumulator(
    private val maxGapMs: Long = 60_000L,
    private val idleLimitMs: Long = 90 * 60_000L,
    private val episodeEndMs: Long = 5 * 60_000L,
) {

    private var lastSampleMs: Long? = null
    private var lastActiveMs: Long? = null
    private var focusedMs: Long = 0
    private var distractionMs: Long = 0
    private var awayMs: Long = 0

    /** Minutos de paseo sin distracción acumulados hoy. */
    val focusedMinutes: Int get() = (focusedMs / 60_000L).toInt()

    /** Minutos del episodio de distracción en curso; 0 si no hay episodio. */
    val continuousDistractionMinutes: Int get() = (distractionMs / 60_000L).toInt()

    /**
     * Registra una muestra. El tiempo transcurrido desde la anterior se
     * atribuye a la categoría actual, salvo que el hueco sea tan largo que el
     * móvil tuvo que estar dormido.
     *
     * @param screenOn si la pantalla está encendida en este instante.
     * @param timeScale multiplicador del tiempo. Vale 1 en uso normal; el modo
     *   demostración lo sube para enseñar la evolución sin esperar días. Los
     *   límites se escalan con él, para que la demostración sea coherente.
     */
    fun sample(category: AppCategory, nowMs: Long, screenOn: Boolean, timeScale: Int = 1) {
        val scale = timeScale.coerceAtLeast(1)
        val last = lastSampleMs
        lastSampleMs = nowMs
        if (last == null) {                          // la primera muestra solo fija el origen
            if (screenOn) lastActiveMs = nowMs
            return
        }

        val real = (nowMs - last).coerceAtLeast(0L)
        val asleep = real > maxGapMs

        if (!asleep && category == AppCategory.DISTRACTION) {
            distractionMs += real * scale
            awayMs = 0
        } else {
            // Tiempo sin distracción: suma al paseo dentro del límite de
            // inactividad. Si el móvil durmió, el hueco es pantalla apagada
            // aunque ahora mismo se esté abriendo cualquier app.
            val credited = if (screenOn && !asleep) real else idleCredit(last, nowMs, scale)
            focusedMs += credited * scale

            if (!asleep && category == AppCategory.STUDY) {
                distractionMs = 0                    // estudiar cierra el episodio al instante
                awayMs = 0
            } else {
                awayMs += real * scale
                if (awayMs >= episodeEndMs) distractionMs = 0
            }
            if (asleep && category == AppCategory.DISTRACTION) awayMs = 0
        }

        if (screenOn) lastActiveMs = nowMs
    }

    /** Parte de [from, to] que cae dentro del límite de inactividad. */
    private fun idleCredit(from: Long, to: Long, scale: Int): Long {
        val active = lastActiveMs ?: return 0
        val limitEnd = active + idleLimitMs / scale
        return (minOf(to, limitEnd) - from).coerceIn(0L, to - from)
    }

    /**
     * Recupera los minutos de hoy ya guardados. El acumulador vive en memoria:
     * sin esto, reiniciar el servicio a mitad del día devolvía «Hoy» a cero.
     */
    fun restore(focusedMinutesToday: Int) {
        focusedMs = focusedMinutesToday.coerceAtLeast(0) * 60_000L
    }

    /** Reinicia el conteo diario, conservando el instante de la última muestra. */
    fun resetDaily() {
        focusedMs = 0
        distractionMs = 0
        awayMs = 0
    }
}
