package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XpEngineTest {

    @Test
    fun `los umbrales de nivel siguen el diseno de la comida`() {
        assertEquals(0, XpEngine.levelFor(0))       // Huevo
        assertEquals(0, XpEngine.levelFor(99))
        assertEquals(1, XpEngine.levelFor(100))     // Cria
        assertEquals(1, XpEngine.levelFor(399))
        assertEquals(2, XpEngine.levelFor(400))     // Joven
        assertEquals(2, XpEngine.levelFor(1499))
        assertEquals(3, XpEngine.levelFor(1500))    // Adulto
        assertEquals(3, XpEngine.levelFor(5999))
        assertEquals(4, XpEngine.levelFor(6000))    // Sabio
        assertEquals(4, XpEngine.levelFor(99999))
    }

    @Test
    fun `el progreso dentro del nivel va de cero a uno`() {
        assertEquals(0f, XpEngine.levelProgress(0), 0.01f)
        assertEquals(1f, XpEngine.levelProgress(99), 0.01f)
        assertEquals(0f, XpEngine.levelProgress(100), 0.01f)
    }

    @Test
    fun `hay un nombre por nivel`() {
        assertEquals(5, XpEngine.LEVEL_NAMES.size)
    }
}

class ProgressEngineTest {

    private val hoy = "2026-07-26"
    private val manana = "2026-07-27"
    private val pasado = "2026-07-28"

    private fun upd(prev: ProgressState, minutes: Int, goal: Int = 999, day: String = hoy,
                    now: Long = 1_000L, cap: Int? = FoodRules.DAILY_CAP) =
        ProgressEngine.update(prev, minutes, goal, day, now, cap)

    // ── Comida ─────────────────────────────────────────────────────────────

    @Test
    fun `sin paseo no se genera comida`() {
        val r = upd(ProgressState(lastDay = hoy), 0)
        assertEquals(0, r.state.food)
    }

    @Test
    fun `cada 15 minutos de paseo generan una comida`() {
        val r = upd(ProgressState(lastDay = hoy), 45)
        assertEquals(3, r.state.food)
        assertEquals(3, r.foodAdded)
    }

    @Test
    fun `un bloque incompleto no da comida`() {
        val r = upd(ProgressState(lastDay = hoy), 14)
        assertEquals(0, r.state.food)
    }

    @Test
    fun `pasear no da XP directamente`() {
        val r = upd(ProgressState(lastDay = hoy), 120)
        assertEquals(0, r.state.totalXp)
    }

    @Test
    fun `un bloque ya convertido no se paga dos veces`() {
        var s = upd(ProgressState(lastDay = hoy), 15).state
        s = upd(s, 20).state
        assertEquals(1, s.food)
    }

    @Test
    fun `hay un tope diario de comida generada`() {
        val r = upd(ProgressState(lastDay = hoy), 10 * 60)     // 40 bloques
        assertEquals(FoodRules.DAILY_CAP, r.state.food)
    }

    @Test
    fun `en modo demo no hay tope diario`() {
        val r = upd(ProgressState(lastDay = hoy), 10 * 60, cap = null)
        assertEquals(FoodRules.STORE_MAX, r.state.food)          // 40 bloques, almacen lleno
    }

    @Test
    fun `con el almacen lleno la comida nueva se pierde`() {
        val prev = ProgressState(lastDay = hoy, food = FoodRules.STORE_MAX - 1)
        val r = upd(prev, 60)
        assertEquals(FoodRules.STORE_MAX, r.state.food)
        assertEquals(1, r.foodAdded)
        assertEquals(4, r.state.foodGeneratedToday)              // cuentan para el tope
    }

    @Test
    fun `la primera comida fija la referencia del hambre`() {
        val r = upd(ProgressState(lastDay = hoy), 15, now = 5_000L)
        assertEquals(5_000L, r.state.lastFedMs)
    }

    @Test
    fun `la referencia del hambre no se mueve con comida nueva`() {
        val prev = ProgressState(lastDay = hoy, food = 2, lastFedMs = 1_000L)
        val r = upd(prev, 30, now = 9_000L)
        assertEquals(1_000L, r.state.lastFedMs)
    }

    // ── Meta diaria ────────────────────────────────────────────────────────

    @Test
    fun `cumplir la meta diaria da bonus una sola vez`() {
        var r = upd(ProgressState(lastDay = hoy), 60, goal = 60)
        assertTrue(r.goalJustReached)
        assertEquals(XpEngine.GOAL_BONUS, r.state.totalXp)

        r = upd(r.state, 61, goal = 60)
        assertFalse(r.goalJustReached)
        assertEquals(XpEngine.GOAL_BONUS, r.state.totalXp)
    }

    @Test
    fun `una meta de cero nunca se considera cumplida`() {
        val r = upd(ProgressState(lastDay = hoy), 10, goal = 0)
        assertFalse(r.goalJustReached)
    }

    @Test
    fun `el bonus de la meta puede hacer evolucionar`() {
        val r = upd(ProgressState(totalXp = 90, lastDay = hoy), 60, goal = 60)
        assertTrue(r.leveledUp)
    }

    // ── Cambio de día y rachas ─────────────────────────────────────────────

    @Test
    fun `al cambiar de dia se reinicia el conteo diario pero no la comida guardada`() {
        val ayer = ProgressState(focusedMinutesToday = 90, awardedBlocksToday = 6,
            foodGeneratedToday = 6, food = 6, lastDay = hoy)
        val r = upd(ayer, 0, goal = 60, day = manana)
        assertEquals(0, r.state.focusedMinutesToday)
        assertEquals(0, r.state.awardedBlocksToday)
        assertEquals(0, r.state.foodGeneratedToday)
        assertEquals(6, r.state.food)                            // la comida no caduca
        assertFalse(r.state.goalAwardedToday)
    }

    @Test
    fun `cumplir la meta y seguir al dia siguiente aumenta la racha`() {
        val ayer = ProgressState(goalAwardedToday = true, streakDays = 0, lastDay = hoy)
        val r = upd(ayer, 0, goal = 60, day = manana)
        assertEquals(1, r.state.streakDays)
    }

    @Test
    fun `no cumplir la meta rompe la racha`() {
        val ayer = ProgressState(goalAwardedToday = false, streakDays = 5, lastDay = hoy)
        val r = upd(ayer, 0, goal = 60, day = manana)
        assertEquals(0, r.state.streakDays)
    }

    @Test
    fun `una racha de dos dias da bonus`() {
        val dia1 = ProgressState(totalXp = 100, goalAwardedToday = true,
            streakDays = 1, lastDay = hoy)
        val r = upd(dia1, 0, goal = 60, day = manana)
        assertTrue(r.streakJustAwarded)
        assertEquals(100 + XpEngine.STREAK_BONUS, r.state.totalXp)
    }

    @Test
    fun `el primer dia de racha aun no da bonus`() {
        val dia0 = ProgressState(totalXp = 100, goalAwardedToday = true,
            streakDays = 0, lastDay = hoy)
        val r = upd(dia0, 0, goal = 60, day = manana)
        assertFalse(r.streakJustAwarded)
        assertEquals(100, r.state.totalXp)
    }

    @Test
    fun `romper la racha nunca resta XP ni comida`() {
        // Principio del proyecto: el progreso se frena, no retrocede.
        val prev = ProgressState(totalXp = 300, food = 5, goalAwardedToday = false,
            streakDays = 7, lastDay = hoy)
        val r = upd(prev, 0, goal = 60, day = pasado)
        assertEquals(300, r.state.totalXp)
        assertEquals(5, r.state.food)
        assertEquals(0, r.state.streakDays)
    }

    @Test
    fun `la primera ejecucion solo fija el dia`() {
        val r = upd(ProgressState(), 0, goal = 60)
        assertEquals(hoy, r.state.lastDay)
        assertEquals(0, r.state.streakDays)
    }
}

class FeedEngineTest {

    @Test
    fun `cada pulsacion le da un solo manojo`() {
        val r = FeedEngine.feed(ProgressState(totalXp = 10, food = 5), nowMs = 7_000L)
        assertEquals(1, r.eaten)
        assertEquals(FoodRules.XP_PER_FOOD, r.xpGained)
        assertEquals(20, r.state.totalXp)
        assertEquals(4, r.state.food)
        assertEquals(7_000L, r.state.lastFedMs)
    }

    @Test
    fun `varias pulsaciones seguidas se lo van comiendo todo`() {
        var s = ProgressState(totalXp = 0, food = 3)
        repeat(5) { s = FeedEngine.feed(s, nowMs = 1L).state }   // dos de más
        assertEquals(0, s.food)
        assertEquals(3 * FoodRules.XP_PER_FOOD, s.totalXp)
    }

    @Test
    fun `el nombre de la comida se cuenta en manojos de ichu`() {
        assertEquals("1 manojo de ichu", FoodRules.label(1))
        assertEquals("12 manojos de ichu", FoodRules.label(12))
        assertEquals("0 manojos de ichu", FoodRules.label(0))
    }

    @Test
    fun `sin comida no pasa nada`() {
        val prev = ProgressState(totalXp = 10, lastFedMs = 3_000L)
        val r = FeedEngine.feed(prev, nowMs = 7_000L)
        assertEquals(0, r.eaten)
        assertEquals(prev, r.state)
        assertFalse(r.leveledUp)
    }

    @Test
    fun `comer puede hacer evolucionar`() {
        val r = FeedEngine.feed(ProgressState(totalXp = 95, food = 1), nowMs = 1L)
        assertTrue(r.leveledUp)
        assertEquals(1, XpEngine.levelFor(r.state.totalXp))
    }

    @Test
    fun `comer nunca resta XP`() {
        val r = FeedEngine.feed(ProgressState(totalXp = 500, food = 0), nowMs = 1L)
        assertEquals(500, r.state.totalXp)
    }
}

class HungerTest {

    private val h = FoodRules.HUNGRY_AFTER_MS

    @Test
    fun `sin comida guardada nunca tiene hambre`() {
        assertFalse(FoodRules.isHungry(ProgressState(food = 0, lastFedMs = 1L), nowMs = 10 * h))
    }

    @Test
    fun `con comida y mas de 12 horas sin comer tiene hambre`() {
        val s = ProgressState(food = 3, lastFedMs = 1_000L)
        assertFalse(FoodRules.isHungry(s, nowMs = 1_000L + h - 1))
        assertTrue(FoodRules.isHungry(s, nowMs = 1_000L + h))
    }

    @Test
    fun `en modo demo el hambre tambien se acelera`() {
        val s = ProgressState(food = 3, lastFedMs = 1_000L)
        assertTrue(FoodRules.isHungry(s, nowMs = 1_000L + h / 60, timeScale = 60))
    }

    @Test
    fun `el hambre apaga la alegria pero no la tristeza ni la evolucion`() {
        assertEquals(pe.vizka.app.domain.model.PetState.IDLE,
            StateEngine.withHunger(pe.vizka.app.domain.model.PetState.HAPPY, hungry = true))
        assertEquals(pe.vizka.app.domain.model.PetState.IDLE,
            StateEngine.withHunger(pe.vizka.app.domain.model.PetState.EXCITED, hungry = true))
        assertEquals(pe.vizka.app.domain.model.PetState.SAD,
            StateEngine.withHunger(pe.vizka.app.domain.model.PetState.SAD, hungry = true))
        assertEquals(pe.vizka.app.domain.model.PetState.LEVEL_UP,
            StateEngine.withHunger(pe.vizka.app.domain.model.PetState.LEVEL_UP, hungry = true))
        assertEquals(pe.vizka.app.domain.model.PetState.HAPPY,
            StateEngine.withHunger(pe.vizka.app.domain.model.PetState.HAPPY, hungry = false))
    }
}
