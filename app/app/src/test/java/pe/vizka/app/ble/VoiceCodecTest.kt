package pe.vizka.app.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class VoiceCodecTest {

    private fun tone(n: Int, rate: Int, hz: Double = 440.0, amp: Double = 12_000.0) =
        ShortArray(n) { (amp * sin(2 * PI * hz * it / rate)).toInt().toShort() }

    private fun wav(samples: ShortArray, rate: Int): ByteArray {
        val b = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate)
            .putInt(rate * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(samples.size * 2)
        samples.forEach { b.putShort(it) }
        return b.array()
    }

    @Test
    fun `comprimir y descomprimir deja la onda casi igual`() {
        val input = tone(4000, VoiceCodec.RATE)
        val out = VoiceCodec.decode(VoiceCodec.encode(input), input.size)
        // Tras arrancar, el error medio es pequeño frente a la amplitud.
        val err = (500 until input.size).map { abs(input[it] - out[it]) }.average()
        assertTrue("error medio $err", err < 600)
    }

    @Test
    fun `el wav de la sintesis se lee y se pasa a la frecuencia del dispositivo`() {
        val (samples, rate) = VoiceCodec.parseWav(wav(tone(24_000, 24_000), 24_000))!!
        assertEquals(24_000, rate)
        assertEquals(24_000, samples.size)
        assertEquals(11_025, VoiceCodec.resample(samples, 24_000, VoiceCodec.RATE).size)
    }

    @Test
    fun `se recorta el silencio de los extremos`() {
        val silencio = ShortArray(5000)
        val voz = tone(2000, VoiceCodec.RATE)
        val out = VoiceCodec.trimAndNormalize(silencio + voz + silencio, VoiceCodec.RATE)
        assertTrue("quedan ${out.size}", out.size < 2000 + 2 * VoiceCodec.RATE * 40 / 1000)
    }

    @Test
    fun `una frase larga se corta a lo que cabe en el dispositivo`() {
        val clip = VoiceCodec.fromWav(wav(tone(24_000 * 12, 24_000), 24_000))
        assertNotNull(clip)
        assertTrue(clip!!.data.size <= VoiceCodec.MAX_BYTES)
    }

    @Test
    fun `los paquetes llevan la cabecera, todos los datos y el final`() {
        val clip = AdpcmClip(ByteArray(1000) { it.toByte() }, VoiceCodec.RATE, -5, 3)
        val p = VoiceCodec.packets(clip, payload = 182)
        assertEquals('S'.code.toByte(), p.first()[0])
        assertEquals(10, p.first().size)
        val head = ByteBuffer.wrap(p.first()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1000, head.getInt(1))
        assertEquals(VoiceCodec.RATE.toShort(), head.getShort(5))
        assertEquals((-5).toShort(), head.getShort(7))
        assertEquals('E'.code.toByte(), p.last()[0])
        val data = p.drop(1).dropLast(1)
        assertTrue(data.all { it.size <= 182 && it[0] == 'D'.code.toByte() })
        assertArrayEquals(clip.data, data.flatMap { it.drop(1) }.toByteArray())
    }
}
