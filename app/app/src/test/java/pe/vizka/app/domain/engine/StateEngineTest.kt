package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import pe.vizka.app.domain.model.AppCategory
import pe.vizka.app.domain.model.PetEvent
import pe.vizka.app.domain.model.PetState

/**
 * Pruebas del motor de estado.
 *
 * Cubren cada regla, los valores exactos de los umbrales (donde más suelen
 * esconderse los errores de "mayor" vs "mayor o igual") y el orden de
 * prioridad cuando varias condiciones se cumplen a la vez.
 */
class StateEngineTest {

    /** Sesión en curso, app neutra, nada especial. Punto de partida neutro. */
    private fun snapshot(
        sessionActive: Boolean = true,
        category: AppCategory = AppCategory.NEUTRAL,
        distractionMinutes: Int = 0,
        focusedToday: Int = 0,
        goal: Int = 60,
        goalCelebrated: Boolean = false,
        streakPending: Boolean = false,
        leveledUp: Boolean = false,
    ) = SessionSnapshot(
        sessionActive = sessionActive,
        foregroundCategory = category,
        continuousDistractionMinutes = distractionMinutes,
        focusedMinutesToday = focusedToday,
        dailyGoalMinutes = goal,
        goalAlreadyCelebrated = goalCelebrated,
        streakPending = streakPending,
        leveledUp = leveledUp,
    )

    // ── Reglas básicas ──────────────────────────────────────────────────────

    @Test
    fun `estudiando durante la sesion pone feliz a la mascota`() {
        val d = StateEngine.decide(snapshot(category = AppCategory.STUDY))
        assertEquals(PetState.HAPPY, d.state)
        assertNull(d.event)
    }

    @Test
    fun `app neutra durante la sesion deja el estado neutral`() {
        assertEquals(PetState.IDLE, StateEngine.decide(snapshot()).state)
    }

    @Test
    fun `fuera de sesion la mascota duerme`() {
        val d = StateEngine.decide(snapshot(sessionActive = false, category = AppCategory.STUDY))
        assertEquals(PetState.SLEEPY, d.state)
    }

    @Test
    fun `fuera de sesion la distraccion no importa`() {
        val d = StateEngine.decide(
            snapshot(sessionActive = false, category = AppCategory.DISTRACTION, distractionMinutes = 99)
        )
        assertEquals(PetState.SLEEPY, d.state)
    }

    // ── Umbrales de distracción ─────────────────────────────────────────────

    @Test
    fun `una distraccion breve no penaliza`() {
        val d = StateEngine.decide(
            snapshot(category = AppCategory.DISTRACTION, distractionMinutes = 2)
        )
        assertEquals(PetState.IDLE, d.state)
    }

    @Test
    fun `justo en el umbral de preocupacion ya se preocupa`() {
        val d = StateEngine.decide(
            snapshot(category = AppCategory.DISTRACTION, distractionMinutes = 5)
        )
        assertEquals(PetState.WORRIED, d.state)
    }

    @Test
    fun `un minuto antes del umbral aun no se preocupa`() {
        val d = StateEngine.decide(
            snapshot(category = AppCategory.DISTRACTION, distractionMinutes = 4)
        )
        assertEquals(PetState.IDLE, d.state)
    }

    @Test
    fun `entre los dos umbrales permanece preocupada`() {
        val d = StateEngine.decide(
            snapshot(category = AppCategory.DISTRACTION, distractionMinutes = 10)
        )
        assertEquals(PetState.WORRIED, d.state)
    }

    @Test
    fun `justo en el umbral de tristeza ya se entristece`() {
        val d = StateEngine.decide(
            snapshot(category = AppCategory.DISTRACTION, distractionMinutes = 15)
        )
        assertEquals(PetState.SAD, d.state)
    }

    @Test
    fun `un minuto antes de la tristeza sigue solo preocupada`() {
        val d = StateEngine.decide(
            snapshot(category = AppCategory.DISTRACTION, distractionMinutes = 14)
        )
        assertEquals(PetState.WORRIED, d.state)
    }

    @Test
    fun `los umbrales son configurables`() {
        val estrictos = StateThresholds(worriedAfterMinutes = 2, sadAfterMinutes = 4)
        val d = StateEngine.decide(
            snapshot(category = AppCategory.DISTRACTION, distractionMinutes = 2), estrictos
        )
        assertEquals(PetState.WORRIED, d.state)
    }

    // ── Meta diaria ─────────────────────────────────────────────────────────

    @Test
    fun `alcanzar la meta diaria emociona y emite evento`() {
        val d = StateEngine.decide(snapshot(focusedToday = 60, goal = 60))
        assertEquals(PetState.EXCITED, d.state)
        assertEquals(PetEvent.GOAL_REACHED, d.event)
    }

    @Test
    fun `superar la meta tambien la da por alcanzada`() {
        val d = StateEngine.decide(snapshot(focusedToday = 90, goal = 60))
        assertEquals(PetState.EXCITED, d.state)
    }

    @Test
    fun `la meta solo se celebra una vez`() {
        val d = StateEngine.decide(
            snapshot(focusedToday = 90, goal = 60, goalCelebrated = true, category = AppCategory.STUDY)
        )
        assertEquals(PetState.HAPPY, d.state)
        assertNull(d.event)
    }

    @Test
    fun `una meta de cero no se considera cumplida`() {
        // Meta 0 significa "sin meta configurada", no "cumplida al instante".
        val d = StateEngine.decide(snapshot(focusedToday = 0, goal = 0, category = AppCategory.STUDY))
        assertEquals(PetState.HAPPY, d.state)
    }

    // ── Racha y nivel ───────────────────────────────────────────────────────

    @Test
    fun `una racha pendiente emociona y emite evento`() {
        val d = StateEngine.decide(snapshot(streakPending = true))
        assertEquals(PetState.EXCITED, d.state)
        assertEquals(PetEvent.STREAK, d.event)
    }

    @Test
    fun `subir de nivel emite su propio estado y evento`() {
        val d = StateEngine.decide(snapshot(leveledUp = true))
        assertEquals(PetState.LEVEL_UP, d.state)
        assertEquals(PetEvent.LEVEL_UP, d.event)
    }

    // ── Prioridades entre condiciones simultáneas ───────────────────────────

    @Test
    fun `subir de nivel manda sobre la meta y la racha`() {
        val d = StateEngine.decide(
            snapshot(leveledUp = true, streakPending = true, focusedToday = 99, goal = 60)
        )
        assertEquals(PetState.LEVEL_UP, d.state)
    }

    @Test
    fun `la meta manda sobre la racha`() {
        val d = StateEngine.decide(snapshot(focusedToday = 99, goal = 60, streakPending = true))
        assertEquals(PetEvent.GOAL_REACHED, d.event)
    }

    @Test
    fun `subir de nivel manda incluso fuera de sesion`() {
        val d = StateEngine.decide(snapshot(sessionActive = false, leveledUp = true))
        assertEquals(PetState.LEVEL_UP, d.state)
    }

    @Test
    fun `la meta se celebra aunque el usuario este distraido`() {
        // Cumplió su meta: merece la celebración aunque ahora mire el móvil.
        val d = StateEngine.decide(
            snapshot(focusedToday = 60, goal = 60, category = AppCategory.DISTRACTION, distractionMinutes = 20)
        )
        assertEquals(PetState.EXCITED, d.state)
    }

    // ── Validación de configuración ─────────────────────────────────────────

    @Test
    fun `umbrales incoherentes se rechazan al construirlos`() {
        assertThrows(IllegalArgumentException::class.java) {
            StateThresholds(worriedAfterMinutes = 10, sadAfterMinutes = 5)
        }
    }

    @Test
    fun `un umbral no positivo se rechaza`() {
        assertThrows(IllegalArgumentException::class.java) {
            StateThresholds(worriedAfterMinutes = 0, sadAfterMinutes = 5)
        }
    }

    // ── Determinismo ────────────────────────────────────────────────────────

    @Test
    fun `la misma entrada produce siempre la misma salida`() {
        val s = snapshot(category = AppCategory.DISTRACTION, distractionMinutes = 7)
        assertEquals(StateEngine.decide(s), StateEngine.decide(s))
    }
}
