package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.vizka.app.domain.model.VizkaNotice

class NotificationPolicyTest {

    private val hoy = "2026-09-24"
    private val manana = "2026-09-25"

    /** Una tarde cualquiera: nada que celebrar ni que avisar. */
    private fun input(
        leveledUp: Boolean = false,
        level: Int = 1,
        goalJustReached: Boolean = false,
        goalReachedToday: Boolean = false,
        streakJustAwarded: Boolean = false,
        streakDays: Int = 0,
        focused: Int = 10,
        goal: Int = 60,
        distraction: Int = 0,
        hour: Int = 15,
        today: String = hoy,
    ) = NotificationInput(
        petName = "Vizka",
        leveledUp = leveledUp,
        level = level,
        goalJustReached = goalJustReached,
        goalReachedToday = goalReachedToday,
        streakJustAwarded = streakJustAwarded,
        streakDays = streakDays,
        focusedMinutesToday = focused,
        dailyGoalMinutes = goal,
        continuousDistractionMinutes = distraction,
        hourOfDay = hour,
        today = today,
    )

    private val todo = NotificationPrefs()
    private val nada = NotificationPrefs(achievements = false, distraction = false, streakReminder = false)

    @Test
    fun `sin eventos no se notifica nada`() {
        val d = NotificationPolicy.decide(input(), NotifierMemory(), todo)
        assertTrue(d.post.isEmpty())
        assertFalse(d.cancelDistraction)
    }

    // ── Logros ─────────────────────────────────────────────────────────────

    @Test
    fun `evolucionar notifica con el nombre de la nueva etapa`() {
        val d = NotificationPolicy.decide(input(leveledUp = true, level = 2), NotifierMemory(), todo)
        val aviso = d.post.single()
        assertTrue(aviso is VizkaNotice.LevelUp)
        assertTrue(aviso.text.contains("Joven"))
    }

    @Test
    fun `evolucion y meta en la misma vuelta dan dos avisos`() {
        val d = NotificationPolicy.decide(
            input(leveledUp = true, goalJustReached = true, goalReachedToday = true),
            NotifierMemory(), todo,
        )
        assertEquals(2, d.post.size)
    }

    @Test
    fun `la racha celebrada dice cuantos dias lleva`() {
        val d = NotificationPolicy.decide(
            input(streakJustAwarded = true, streakDays = 4), NotifierMemory(), todo,
        )
        val aviso = d.post.single()
        assertTrue(aviso is VizkaNotice.Streak)
        assertTrue(aviso.title.contains("4"))
    }

    @Test
    fun `con los logros desactivados no se celebra nada`() {
        val d = NotificationPolicy.decide(
            input(leveledUp = true, goalJustReached = true, streakJustAwarded = true, streakDays = 3),
            NotifierMemory(), todo.copy(achievements = false),
        )
        assertTrue(d.post.isEmpty())
    }

    // ── Distracción ────────────────────────────────────────────────────────

    @Test
    fun `una distraccion corta no avisa`() {
        val d = NotificationPolicy.decide(
            input(distraction = NotificationPolicy.NUDGE_MINUTES - 1), NotifierMemory(), todo,
        )
        assertTrue(d.post.isEmpty())
        assertFalse(d.memory.distractionNudged)
    }

    @Test
    fun `al cruzar el umbral se avisa una vez`() {
        val d = NotificationPolicy.decide(
            input(distraction = NotificationPolicy.NUDGE_MINUTES), NotifierMemory(), todo,
        )
        assertTrue(d.post.single() is VizkaNotice.Distraction)
        assertTrue(d.memory.distractionNudged)
    }

    @Test
    fun `en el mismo episodio no se repite el aviso`() {
        val d = NotificationPolicy.decide(
            input(distraction = 40), NotifierMemory(distractionNudged = true), todo,
        )
        assertTrue(d.post.isEmpty())
        assertFalse(d.cancelDistraction)
    }

    @Test
    fun `volver a estudiar retira el aviso y abre un episodio nuevo`() {
        val vuelta = NotificationPolicy.decide(
            input(distraction = 0), NotifierMemory(distractionNudged = true), todo,
        )
        assertTrue(vuelta.cancelDistraction)
        assertFalse(vuelta.memory.distractionNudged)

        val otra = NotificationPolicy.decide(
            input(distraction = NotificationPolicy.NUDGE_MINUTES), vuelta.memory, todo,
        )
        assertTrue(otra.post.single() is VizkaNotice.Distraction)
    }

    @Test
    fun `activar el aviso a mitad de episodio no dispara uno atrasado`() {
        val apagado = NotificationPolicy.decide(
            input(distraction = 20), NotifierMemory(), todo.copy(distraction = false),
        )
        assertTrue(apagado.post.isEmpty())

        val encendido = NotificationPolicy.decide(input(distraction = 21), apagado.memory, todo)
        assertTrue(encendido.post.isEmpty())
    }

    @Test
    fun `el aviso de distraccion nunca reprocha`() {
        val d = NotificationPolicy.decide(input(distraction = 30), NotifierMemory(), todo)
        val aviso = d.post.single()
        val texto = (aviso.title + " " + aviso.text).lowercase()
        listOf("pierdes", "perder", "mal", "fallaste", "decepcion").forEach {
            assertFalse("contiene '$it': $texto", texto.contains(it))
        }
    }

    // ── Racha en riesgo ────────────────────────────────────────────────────

    @Test
    fun `por la noche con racha y meta pendiente se recuerda`() {
        val d = NotificationPolicy.decide(
            input(streakDays = 3, focused = 20, goal = 60, hour = 20), NotifierMemory(), todo,
        )
        val aviso = d.post.single()
        assertTrue(aviso is VizkaNotice.StreakReminder)
        assertTrue(aviso.text.contains("40 min"))
        assertEquals(hoy, d.memory.streakReminderDay)
    }

    @Test
    fun `antes de la hora no se recuerda`() {
        val d = NotificationPolicy.decide(
            input(streakDays = 3, hour = NotificationPolicy.STREAK_REMINDER_HOUR - 1),
            NotifierMemory(), todo,
        )
        assertTrue(d.post.isEmpty())
    }

    @Test
    fun `sin racha no hay nada que recordar`() {
        val d = NotificationPolicy.decide(input(streakDays = 0, hour = 21), NotifierMemory(), todo)
        assertTrue(d.post.isEmpty())
    }

    @Test
    fun `con la meta cumplida no se recuerda`() {
        val d = NotificationPolicy.decide(
            input(streakDays = 3, goalReachedToday = true, focused = 60, hour = 21),
            NotifierMemory(), todo,
        )
        assertTrue(d.post.isEmpty())
    }

    @Test
    fun `el recordatorio sale como mucho una vez al dia`() {
        val mem = NotifierMemory(streakReminderDay = hoy)
        val mismoDia = NotificationPolicy.decide(input(streakDays = 3, hour = 22), mem, todo)
        assertTrue(mismoDia.post.isEmpty())

        val otroDia = NotificationPolicy.decide(
            input(streakDays = 3, hour = 20, today = manana), mem, todo,
        )
        assertTrue(otroDia.post.single() is VizkaNotice.StreakReminder)
    }

    @Test
    fun `con todo desactivado no sale ningun aviso`() {
        val d = NotificationPolicy.decide(
            input(leveledUp = true, distraction = 30, streakDays = 3, hour = 21),
            NotifierMemory(), nada,
        )
        assertTrue(d.post.isEmpty())
    }
}
