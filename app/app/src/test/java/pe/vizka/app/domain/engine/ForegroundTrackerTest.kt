package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundTrackerTest {

    @Test
    fun `sin lecturas no hay app conocida`() {
        assertNull(ForegroundTracker().lastKnown)
    }

    @Test
    fun `una deteccion fija la app actual`() {
        val t = ForegroundTracker()
        assertEquals("com.tiktok", t.update("com.tiktok"))
    }

    @Test
    fun `sin eventos nuevos se conserva la ultima app`() {
        // Este es el caso que fallaba: el usuario lleva 10 min en TikTok, no hay
        // eventos nuevos, y concluir "no usa nada" seria justo lo contrario.
        val t = ForegroundTracker()
        t.update("com.tiktok")
        assertEquals("com.tiktok", t.update(null))
        assertEquals("com.tiktok", t.update(null))
        assertEquals("com.tiktok", t.update(null))
    }

    @Test
    fun `un evento nuevo reemplaza a la app anterior`() {
        val t = ForegroundTracker()
        t.update("com.tiktok")
        t.update(null)
        assertEquals("com.google.android.apps.docs", t.update("com.google.android.apps.docs"))
    }

    @Test
    fun `clear olvida la app actual`() {
        val t = ForegroundTracker()
        t.update("com.tiktok")
        t.clear()
        assertNull(t.lastKnown)
        assertNull(t.update(null))
    }
}
