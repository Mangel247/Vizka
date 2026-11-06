package pe.vizka.app.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min

/** Una frase comprimida, lista para el dispositivo. */
class AdpcmClip(val data: ByteArray, val rate: Int, val predictor: Int, val index: Int) {
    val seconds: Float get() = data.size * 2f / rate
}

/**
 * La voz de la mascota en el formato del dispositivo: IMA ADPCM de 4 bits a
 * [RATE] Hz, mono. El firmware la decodifica en `audio_i2s.cpp` con las mismas
 * tablas: si se cambia algo aquí, hay que cambiarlo allí.
 *
 * Funciones puras: de un WAV de la síntesis de voz a los paquetes BLE.
 */
object VoiceCodec {

    /** Muestras por segundo de la voz. La mitad de la salida del dispositivo. */
    const val RATE = 11_025

    /** Lo más que cabe en el dispositivo (`VOICE_MAX_BYTES`): ~7 s. */
    const val MAX_BYTES = 40_960

    private val STEP = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66,
        73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408,
        449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630,
        9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794,
        32767,
    )
    private val INDEX = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8)

    /** Muestras de 16 bits y su frecuencia, sacadas de un WAV PCM. Mezcla a mono. */
    fun parseWav(bytes: ByteArray): Pair<ShortArray, Int>? {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 12 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        var pos = 12
        var channels = 1
        var rate = 0
        var bits = 16
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val size = b.getInt(pos + 4)
            val body = pos + 8
            when (id) {
                "fmt " -> {
                    channels = b.getShort(body + 2).toInt()
                    rate = b.getInt(body + 4)
                    bits = b.getShort(body + 14).toInt()
                }
                "data" -> {
                    if (bits != 16 || rate == 0 || channels < 1) return null
                    val end = min(bytes.size, body + size)
                    val frames = (end - body) / (2 * channels)
                    val out = ShortArray(frames) { f ->
                        var sum = 0
                        for (c in 0 until channels) sum += b.getShort(body + (f * channels + c) * 2)
                        (sum / channels).toShort()
                    }
                    return out to rate
                }
            }
            pos = body + size + (size and 1)
        }
        return null
    }

    /** Cambio de frecuencia por interpolación lineal. Basta para voz. */
    fun resample(input: ShortArray, from: Int, to: Int): ShortArray {
        if (from == to || input.isEmpty()) return input
        val n = (input.size.toLong() * to / from).toInt()
        return ShortArray(n) { i ->
            val pos = i.toDouble() * from / to
            val a = pos.toInt().coerceAtMost(input.lastIndex)
            val b = (a + 1).coerceAtMost(input.lastIndex)
            val t = pos - a
            (input[a] * (1 - t) + input[b] * t).toInt().toShort()
        }
    }

    /**
     * Quita el silencio de los extremos (la síntesis deja ~0,2 s a cada lado,
     * que solo alargan la espera) y sube el volumen hasta casi el máximo.
     */
    fun trimAndNormalize(input: ShortArray, rate: Int): ShortArray {
        val threshold = 600
        val first = input.indexOfFirst { abs(it.toInt()) > threshold }
        if (first < 0) return ShortArray(0)
        val last = input.indexOfLast { abs(it.toInt()) > threshold }
        val pad = rate * 30 / 1000
        val cut = input.copyOfRange((first - pad).coerceAtLeast(0), (last + pad + 1).coerceAtMost(input.size))
        val peak = cut.maxOf { abs(it.toInt()) }.coerceAtLeast(1)
        val gain = 29_000.0 / peak
        return ShortArray(cut.size) { (cut[it] * gain).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** Compresión IMA ADPCM. Dos muestras por byte, la primera en el nibble bajo. */
    fun encode(samples: ShortArray, rate: Int = RATE): AdpcmClip {
        val predictor0 = if (samples.isEmpty()) 0 else samples[0].toInt()
        var pred = predictor0
        var index = 0
        val out = ByteArray((samples.size + 1) / 2)
        samples.forEachIndexed { i, s ->
            var diff = s - pred
            var nib = 0
            if (diff < 0) { nib = 8; diff = -diff }
            var step = STEP[index]
            if (diff >= step) { nib = nib or 4; diff -= step }
            step = step shr 1
            if (diff >= step) { nib = nib or 2; diff -= step }
            step = step shr 1
            if (diff >= step) nib = nib or 1
            // El predictor avanza exactamente como en el decodificador, para
            // que los dos lados no se separen.
            val r = decodeNibble(nib, pred, index)
            pred = r.first
            index = r.second
            out[i / 2] = if (i % 2 == 0) nib.toByte() else (out[i / 2].toInt() or (nib shl 4)).toByte()
        }
        return AdpcmClip(out, rate, predictor0, 0)
    }

    /** El decodificador, igual que el del firmware. Para las pruebas. */
    fun decode(clip: AdpcmClip, samples: Int = clip.data.size * 2): ShortArray {
        var pred = clip.predictor
        var index = clip.index
        return ShortArray(samples) { i ->
            val byte = clip.data[i / 2].toInt() and 0xFF
            val nib = if (i % 2 == 0) byte and 0x0F else byte shr 4
            val r = decodeNibble(nib, pred, index)
            pred = r.first
            index = r.second
            pred.toShort()
        }
    }

    private fun decodeNibble(nib: Int, pred: Int, index: Int): Pair<Int, Int> {
        val step = STEP[index]
        var diff = step shr 3
        if (nib and 4 != 0) diff += step
        if (nib and 2 != 0) diff += step shr 1
        if (nib and 1 != 0) diff += step shr 2
        val p = (if (nib and 8 != 0) pred - diff else pred + diff).coerceIn(-32768, 32767)
        return p to (index + INDEX[nib]).coerceIn(0, 88)
    }

    /** Del WAV de la síntesis de voz a la frase comprimida, o null si no hay voz. */
    fun fromWav(wav: ByteArray): AdpcmClip? {
        val (samples, rate) = parseWav(wav) ?: return null
        var voice = trimAndNormalize(resample(samples, rate, RATE), RATE)
        if (voice.isEmpty()) return null
        // Lo que no cabe en el dispositivo se corta, con una caída corta para
        // que no acabe en un chasquido.
        val max = MAX_BYTES * 2
        if (voice.size > max) {
            voice = voice.copyOf(max)
            val fade = RATE / 20
            for (i in 0 until fade) {
                val j = max - fade + i
                voice[j] = (voice[j] * (fade - i) / fade).toShort()
            }
        }
        return encode(voice)
    }

    /**
     * Los paquetes de la característica Voz (`docs/protocolo-ble.md`):
     * 'S' con la cabecera, 'D' con trozos de [payload] bytes y 'E' al final.
     */
    fun packets(clip: AdpcmClip, payload: Int): List<ByteArray> {
        val start = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN)
            .put('S'.code.toByte())
            .putInt(clip.data.size)
            .putShort(clip.rate.toShort())
            .putShort(clip.predictor.toShort())
            .put(clip.index.toByte())
            .array()
        val chunk = (payload - 1).coerceAtLeast(1)
        val data = (clip.data.indices step chunk).map { from ->
            byteArrayOf('D'.code.toByte()) + clip.data.copyOfRange(from, min(from + chunk, clip.data.size))
        }
        return listOf(start) + data + listOf(byteArrayOf('E'.code.toByte()))
    }
}
