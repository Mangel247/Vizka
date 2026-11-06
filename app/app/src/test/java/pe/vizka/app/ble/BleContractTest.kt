package pe.vizka.app.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pe.vizka.app.domain.model.PetEvent
import pe.vizka.app.domain.model.PetState

class BleContractTest {

    @Test
    fun `el mensaje lleva la comida y el hambre`() {
        val json = StateMessage(
            state = PetState.IDLE, level = 1, xp = 120,
            event = PetEvent.FED, food = 3, hungry = true,
        ).toJson()
        assertEquals(
            """{"state":"idle","level":1,"xp":120,"event":"fed","food":3,"hungry":true}""",
            json,
        )
    }

    @Test
    fun `los campos opcionales ausentes no se envian`() {
        assertEquals("""{"state":"happy"}""", StateMessage(PetState.HAPPY).toJson())
    }

    @Test
    fun `se reconoce la pulsacion del boton de comer`() {
        assertEquals(DeviceEvent.Feed, DeviceEvent.parse("""{"event":"feed"}"""))
        assertEquals(DeviceEvent.Feed, DeviceEvent.parse("""{ "event" : "feed" }"""))
    }

    @Test
    fun `se reconoce la caricia`() {
        assertEquals(DeviceEvent.Pet, DeviceEvent.parse("""{"event":"pet"}"""))
    }

    @Test
    fun `se reconocen los bocados dados sin movil`() {
        assertEquals(
            DeviceEvent.Sync(seq = 3_000_000_000L, bites = 12),
            DeviceEvent.parse("""{"event":"sync","seq":3000000000,"bites":12}"""),
        )
    }

    @Test
    fun `una sincronizacion incompleta se ignora`() {
        assertNull(DeviceEvent.parse("""{"event":"sync","bites":12}"""))
    }

    @Test
    fun `la confirmacion viaja en el mensaje de estado`() {
        val json = StateMessage(PetState.IDLE, food = 6, ackSeq = 7, ackBites = 3).toJson()
        assertEquals("""{"state":"idle","food":6,"ack_seq":7,"ack_bites":3}""", json)
    }

    @Test
    fun `un evento desconocido se ignora`() {
        assertNull(DeviceEvent.parse("""{"event":"dance"}"""))
        assertNull(DeviceEvent.parse("basura"))
    }
}
