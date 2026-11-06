package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSyncEngineTest {

    private val xp = FoodRules.XP_PER_FOOD

    @Test
    fun `los bocados sin movil se guardan como bocados normales`() {
        val r = DeviceSyncEngine.apply(ProgressState(totalXp = 200, food = 5), seq = 7, bites = 3, nowMs = 1L)
        assertEquals(3, r.eaten)
        assertEquals(200 + 3 * xp, r.state.totalXp)
        assertEquals(2, r.state.food)
        assertEquals(7L, r.state.deviceSyncSeq)
        assertEquals(3, r.state.deviceSyncApplied)
    }

    @Test
    fun `no pisa el ichu que el movil encontro mientras tanto`() {
        // Al desconectarse habia 5; el paseo del movil encontro 4 mas (9), y
        // el dispositivo comio 3 de sus 5. Deben quedar 6, no 2.
        val r = DeviceSyncEngine.apply(ProgressState(totalXp = 200, food = 9), seq = 1, bites = 3, nowMs = 1L)
        assertEquals(6, r.state.food)
        assertEquals(230, r.state.totalXp)
    }

    @Test
    fun `un reenvio del mismo lote no se aplica dos veces`() {
        val primero = DeviceSyncEngine.apply(ProgressState(food = 5), seq = 7, bites = 3, nowMs = 1L).state
        val reenvio = DeviceSyncEngine.apply(primero, seq = 7, bites = 3, nowMs = 2L)
        assertEquals(0, reenvio.eaten)
        assertEquals(primero.totalXp, reenvio.state.totalXp)
        assertEquals(primero.food, reenvio.state.food)
    }

    @Test
    fun `un reenvio con mas bocados solo aplica la diferencia`() {
        val primero = DeviceSyncEngine.apply(ProgressState(food = 10), seq = 7, bites = 3, nowMs = 1L).state
        val despues = DeviceSyncEngine.apply(primero, seq = 7, bites = 5, nowMs = 2L)
        assertEquals(2, despues.eaten)
        assertEquals(5, despues.state.food)
        assertEquals(5, despues.state.deviceSyncApplied)
    }

    @Test
    fun `un lote nuevo empieza de cero`() {
        val primero = DeviceSyncEngine.apply(ProgressState(food = 10), seq = 7, bites = 3, nowMs = 1L).state
        val nuevo = DeviceSyncEngine.apply(primero, seq = 8, bites = 2, nowMs = 2L)
        assertEquals(2, nuevo.eaten)
        assertEquals(5, nuevo.state.food)
    }

    @Test
    fun `nunca deja el ichu en negativo`() {
        // No deberia pasar (el dispositivo solo come lo que tenia), pero si se
        // reinicio el progreso en el movil, se aplica lo que se pueda.
        val r = DeviceSyncEngine.apply(ProgressState(food = 1), seq = 3, bites = 4, nowMs = 1L)
        assertEquals(1, r.eaten)
        assertEquals(0, r.state.food)
        assertEquals(xp, r.state.totalXp)
    }

    @Test
    fun `los bocados sin movil pueden hacer evolucionar`() {
        val r = DeviceSyncEngine.apply(ProgressState(totalXp = 90, food = 2), seq = 1, bites = 1, nowMs = 1L)
        assertTrue(r.leveledUp)
    }

    @Test
    fun `sincronizar nunca resta XP`() {
        val r = DeviceSyncEngine.apply(ProgressState(totalXp = 500, food = 0), seq = 1, bites = 3, nowMs = 1L)
        assertEquals(500, r.state.totalXp)
        assertFalse(r.leveledUp)
    }
}
