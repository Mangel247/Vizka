package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.vizka.app.domain.model.PetState

class CareEngineTest {

    private val h = 60 * 60_000L
    private val t0 = 1_000_000_000L

    /** Una cría que salió del huevo y comió por última vez en t0. */
    private fun cria(lastFed: Long = t0) = ProgressState(
        totalXp = 150, food = 3, lastFedMs = lastFed, hatchedAtMs = t0 - 10 * h, bornMs = t0 - 30 * h,
        lastDay = "2026-09-27",
    )

    // ── Etapas ─────────────────────────────────────────────────────────────

    @Test
    fun `sin comer empeora por etapas y muere a los cuatro dias`() {
        val s = cria()
        assertEquals(Health.OK, CareEngine.health(s, t0 + 47 * h))
        assertEquals(Health.WEAK, CareEngine.health(s, t0 + 48 * h))
        assertEquals(Health.VERY_WEAK, CareEngine.health(s, t0 + 72 * h))
        assertEquals(Health.DEAD, CareEngine.health(s, t0 + 96 * h))
    }

    @Test
    fun `un solo bocado la cura en cualquier etapa`() {
        val muyDebil = cria()
        val comio = FeedEngine.feed(muyDebil, nowMs = t0 + 80 * h).state
        assertEquals(Health.OK, CareEngine.health(comio, t0 + 80 * h))
        assertEquals(Health.OK, CareEngine.health(comio, t0 + 80 * h + 47 * h))
    }

    @Test
    fun `el huevo no puede morir`() {
        val huevo = ProgressState(totalXp = 50, lastFedMs = t0, bornMs = t0)
        assertEquals(Health.OK, CareEngine.health(huevo, t0 + 1000 * h))
        assertNull(CareEngine.checkDeath(huevo, t0 + 1000 * h, 1, "Vizka", "2026-10-30"))
    }

    @Test
    fun `la cuenta empieza al salir del huevo, no con el ultimo bocado de huevo`() {
        // Comió de huevo hace mucho; sale del huevo por el bonus de la meta.
        val s = ProgressState(totalXp = 150, lastFedMs = t0, hatchedAtMs = t0 + 90 * h)
        assertEquals(Health.OK, CareEngine.health(s, t0 + 100 * h))
    }

    @Test
    fun `en modo demo el abandono tambien se acelera`() {
        assertEquals(Health.DEAD, CareEngine.health(cria(), t0 + 96 * h / 60, timeScale = 60))
    }

    // ── Eclosión ───────────────────────────────────────────────────────────

    @Test
    fun `comer hasta salir del huevo marca la eclosion`() {
        val r = FeedEngine.feed(ProgressState(totalXp = 95, food = 1), nowMs = 777L)
        assertEquals(777L, r.state.hatchedAtMs)
    }

    @Test
    fun `el bonus de la meta tambien puede marcar la eclosion`() {
        val r = ProgressEngine.update(ProgressState(totalXp = 90, lastDay = "d"), 60, 60, "d", nowMs = 555L)
        assertEquals(555L, r.state.hatchedAtMs)
    }

    @Test
    fun `una mascota de antes de esta mecanica no muere al instalarla`() {
        val vieja = ProgressState(totalXp = 300, lastFedMs = t0 - 200 * h)
        val s = CareEngine.ensureClocks(vieja, t0)
        assertEquals(t0, s.hatchedAtMs)
        assertEquals(Health.OK, CareEngine.health(s, t0 + h))
    }

    // ── Muerte ─────────────────────────────────────────────────────────────

    @Test
    fun `antes de los cuatro dias no muere`() {
        assertNull(CareEngine.checkDeath(cria(), t0 + 95 * h, 1, "Manguito", "2026-10-01"))
    }

    @Test
    fun `al morir vuelve a ser un huevo sin XP, ichu ni racha`() {
        val s = cria().copy(streakDays = 5)
        val d = CareEngine.checkDeath(s, t0 + 100 * h, 1, "Manguito", "2026-10-01")
        assertNotNull(d)
        d!!
        assertEquals(0, d.state.totalXp)
        assertEquals(0, d.state.food)
        assertEquals(0, d.state.streakDays)
        assertEquals(0L, d.state.hatchedAtMs)
        assertEquals(t0 + 100 * h, d.state.bornMs)
        assertEquals(Health.OK, CareEngine.health(d.state, t0 + 1000 * h))   // es huevo
    }

    @Test
    fun `al morir se conservan los contadores del dia`() {
        val s = cria().copy(focusedMinutesToday = 90, awardedBlocksToday = 6, foodGeneratedToday = 6)
        val d = CareEngine.checkDeath(s, t0 + 100 * h, 1, "Manguito", "2026-10-01")!!
        assertEquals(90, d.state.focusedMinutesToday)
        assertEquals(6, d.state.awardedBlocksToday)
        // Sin esto, el paseo de hoy daría de golpe todo su ichu al huevo nuevo.
        val tras = ProgressEngine.update(d.state, 90, 999, "2026-09-27", nowMs = t0 + 100 * h)
        assertEquals(0, tras.state.food)
    }

    @Test
    fun `el recuerdo guarda nombre, etapa y dias vividos`() {
        val d = CareEngine.checkDeath(cria(), t0 + 100 * h, 1, "Manguito", "2026-10-01")!!
        assertEquals("Manguito", d.memorial.name)
        assertEquals(1, d.memorial.level)
        // Nació 30 h antes de t0 y murió a las 96 h: 126 h = 5 días enteros.
        assertEquals(5, d.memorial.daysLived)
        assertEquals("2026-10-01", d.memorial.diedDay)
    }

    // ── Avisos y alarma ────────────────────────────────────────────────────

    @Test
    fun `la alarma apunta al siguiente empeoramiento`() {
        val s = cria()
        assertEquals(t0 + 48 * h, CareEngine.nextChangeAt(s, t0 + h))
        assertEquals(t0 + 72 * h, CareEngine.nextChangeAt(s, t0 + 50 * h))
        assertEquals(t0 + 96 * h, CareEngine.nextChangeAt(s, t0 + 80 * h))
        assertNull(CareEngine.nextChangeAt(ProgressState(totalXp = 10), t0))   // huevo
    }

    @Test
    fun `solo se avisa de debil y muy debil`() {
        assertNull(CareNotices.forStage(Health.OK, "M"))
        assertNotNull(CareNotices.forStage(Health.WEAK, "M"))
        assertNotNull(CareNotices.forStage(Health.VERY_WEAK, "M"))
    }

    // ── La distracción sigue sin restar ────────────────────────────────────

    @Test
    fun `debil se la ve triste, pero la evolucion manda`() {
        assertEquals(PetState.SAD, StateEngine.withHealth(PetState.HAPPY, Health.WEAK))
        assertEquals(PetState.SAD, StateEngine.withHealth(PetState.IDLE, Health.VERY_WEAK))
        assertEquals(PetState.LEVEL_UP, StateEngine.withHealth(PetState.LEVEL_UP, Health.WEAK))
        assertEquals(PetState.HAPPY, StateEngine.withHealth(PetState.HAPPY, Health.OK))
    }

    @Test
    fun `distraerse no acerca la muerte`() {
        // Solo el tiempo sin comer cuenta: una distracción larga no cambia nada.
        val s = cria()
        val tras = ProgressEngine.update(s, 0, 60, "2026-09-27", nowMs = t0 + 10 * h)
        assertEquals(s.lastFedMs, tras.state.lastFedMs)
        assertTrue(CareEngine.health(tras.state, t0 + 10 * h) == Health.OK)
    }
}
