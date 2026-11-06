package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import pe.vizka.app.domain.model.AppCategory
import pe.vizka.app.domain.model.AppCategory.DISTRACTION
import pe.vizka.app.domain.model.AppCategory.NEUTRAL
import pe.vizka.app.domain.model.AppCategory.STUDY

class SessionAccumulatorTest {

    private val minute = 60_000L

    /** Acumulador con muestras cada minuto: el hueco "dormido" empieza a los 5. */
    private fun acc() = SessionAccumulator(
        maxGapMs = 5 * minute,
        idleLimitMs = 90 * minute,
        episodeEndMs = 5 * minute,
    )

    /** Muestrea cada minuto de [from] a [to] (incluidos) con la pantalla encendida. */
    private fun SessionAccumulator.run(category: AppCategory, from: Int, to: Int, screenOn: Boolean = true) {
        for (m in from..to) sample(category, m * minute, screenOn)
    }

    // ── Qué suma al paseo ──────────────────────────────────────────────────

    @Test
    fun `la primera muestra no acumula nada`() {
        val a = acc()
        a.sample(STUDY, 0, screenOn = true)
        assertEquals(0, a.focusedMinutes)
    }

    @Test
    fun `estudiar suma al paseo`() {
        val a = acc()
        a.run(STUDY, 0, 3)
        assertEquals(3, a.focusedMinutes)
    }

    @Test
    fun `una app neutra tambien suma`() {
        val a = acc()
        a.run(NEUTRAL, 0, 4)
        assertEquals(4, a.focusedMinutes)
    }

    @Test
    fun `la distraccion no suma y se cuenta aparte`() {
        val a = acc()
        a.run(DISTRACTION, 0, 4)
        assertEquals(0, a.focusedMinutes)
        assertEquals(4, a.continuousDistractionMinutes)
    }

    @Test
    fun `la pantalla apagada suma mientras el servicio sigue despierto`() {
        val a = acc()
        a.sample(NEUTRAL, 0, screenOn = true)
        a.run(NEUTRAL, 1, 10, screenOn = false)
        assertEquals(10, a.focusedMinutes)
    }

    // ── Móvil dormido ──────────────────────────────────────────────────────

    @Test
    fun `un hueco de movil dormido suma como pantalla apagada`() {
        val a = acc()
        a.sample(STUDY, 0, screenOn = true)
        a.sample(NEUTRAL, 40 * minute, screenOn = false)    // durmió 40 min
        assertEquals(40, a.focusedMinutes)
    }

    @Test
    fun `sin tocar el movil solo cuenta hasta el limite de inactividad`() {
        // Paseo olvidado: el móvil pasa la noche en la mesa.
        val a = acc()
        a.sample(STUDY, 0, screenOn = true)
        a.sample(NEUTRAL, 8 * 60 * minute, screenOn = false)
        assertEquals(90, a.focusedMinutes)
    }

    @Test
    fun `el limite tambien vale si el servicio no llega a dormirse`() {
        // Con música de fondo la CPU sigue despierta y muestrea con normalidad.
        val a = acc()
        a.sample(NEUTRAL, 0, screenOn = true)
        a.run(NEUTRAL, 1, 200, screenOn = false)
        assertEquals(90, a.focusedMinutes)
    }

    @Test
    fun `encender la pantalla reanuda la cuenta`() {
        val a = acc()
        a.sample(STUDY, 0, screenOn = true)
        a.sample(NEUTRAL, 3 * 60 * minute, screenOn = true)  // vuelve tras 3 h: 90 min
        a.run(STUDY, 181, 190)                                // +10
        assertEquals(100, a.focusedMinutes)
    }

    @Test
    fun `al volver del sueno abriendo tiktok el hueco no cuenta como distraccion`() {
        val a = acc()
        a.sample(STUDY, 0, screenOn = true)
        a.sample(DISTRACTION, 30 * minute, screenOn = true)
        assertEquals(30, a.focusedMinutes)
        assertEquals(0, a.continuousDistractionMinutes)
    }

    @Test
    fun `en modo demo el limite de inactividad tambien se acelera`() {
        val a = acc()
        a.sample(STUDY, 0, screenOn = true, timeScale = 60)
        // 3 min reales dormido; el límite demo es 90 s reales = 90 min de demo.
        a.sample(NEUTRAL, 3 * minute, screenOn = false, timeScale = 60)
        assertEquals(90, a.focusedMinutes)
    }

    // ── Episodio de distracción ────────────────────────────────────────────

    @Test
    fun `estudiar cierra el episodio al instante`() {
        val a = acc()
        a.run(DISTRACTION, 0, 4)
        a.sample(STUDY, 5 * minute, screenOn = true)
        assertEquals(0, a.continuousDistractionMinutes)
    }

    @Test
    fun `una app neutra breve no cierra el episodio`() {
        val a = acc()
        a.run(DISTRACTION, 0, 10)
        a.run(NEUTRAL, 11, 13)                  // 3 min fuera
        assertEquals(10, a.continuousDistractionMinutes)
        a.run(DISTRACTION, 14, 16)              // vuelve: el episodio sigue
        assertEquals(13, a.continuousDistractionMinutes)
    }

    @Test
    fun `cinco minutos fuera de la distraccion cierran el episodio`() {
        val a = acc()
        a.run(DISTRACTION, 0, 20)
        a.run(NEUTRAL, 21, 25)                  // 5 min fuera
        assertEquals(0, a.continuousDistractionMinutes)
    }

    @Test
    fun `la pantalla apagada cierra el episodio`() {
        val a = acc()
        a.run(DISTRACTION, 0, 20)
        a.sample(NEUTRAL, 3 * 60 * minute, screenOn = false)
        assertEquals(0, a.continuousDistractionMinutes)
    }

    @Test
    fun `un episodio nuevo empieza de cero`() {
        val a = acc()
        a.run(DISTRACTION, 0, 20)
        a.run(NEUTRAL, 21, 30)
        a.run(DISTRACTION, 31, 33)
        assertEquals(3, a.continuousDistractionMinutes)
    }

    // ── Día y reinicios ────────────────────────────────────────────────────

    @Test
    fun `resetDaily pone los contadores a cero`() {
        val a = acc()
        a.run(STUDY, 0, 4)
        a.resetDaily()
        assertEquals(0, a.focusedMinutes)
    }

    @Test
    fun `restore retoma los minutos de hoy`() {
        val a = acc()
        a.restore(42)
        a.run(STUDY, 0, 3)
        assertEquals(45, a.focusedMinutes)
    }

    @Test
    fun `un reloj que retrocede no resta tiempo`() {
        val a = acc()
        a.sample(STUDY, 10 * minute, screenOn = true)
        a.sample(STUDY, 5 * minute, screenOn = true)
        assertEquals(0, a.focusedMinutes)
    }
}
