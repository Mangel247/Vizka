package pe.vizka.app.service

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import pe.vizka.app.VizkaApp
import pe.vizka.app.ble.VoiceCodec
import pe.vizka.app.data.settings.SettingsRepository
import pe.vizka.app.domain.engine.ChatEngine
import java.io.File
import java.util.Locale

private const val TAG = "VizkaVoz"
private const val DEVICE_PREFIX = "placa-"

/**
 * La voz de la mascota: la síntesis de voz del móvil, con el tono y la
 * velocidad de Ajustes (por defecto, voz de niño).
 *
 * Con el dispositivo conectado (y con altavoz) la frase no suena en el móvil:
 * se genera a un WAV, se comprime ([VoiceCodec]) y se envía por BLE para que
 * hable la placa. Si algo de eso falla, habla el móvil: mejor por el móvil que
 * quedarse callada.
 */
class PetVoice(private val app: VizkaApp) {

    @Volatile private var ready = false
    private var counter = 0
    private val tts: TextToSpeech = TextToSpeech(app) { status ->
        if (status == TextToSpeech.SUCCESS) configure()
    }

    private fun configure() {
        apply(app.settings.voice.value)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId?.startsWith(DEVICE_PREFIX) == true) sendToDevice(utteranceId)
            }
            @Deprecated("Necesario hasta API 21")
            override fun onError(utteranceId: String?) {
                Log.w(TAG, "la síntesis falló ($utteranceId)")
            }
        })
        ready = true
    }

    /** Aplica tono, velocidad y voz. Se puede llamar en caliente desde Ajustes. */
    fun apply(v: SettingsRepository.VoicePrefs) {
        val chosen = v.voiceName.takeIf { it.isNotEmpty() }?.let { n -> runCatching { tts.voices }.getOrNull()?.find { it.name == n } }
        if (chosen != null) {
            tts.voice = chosen
        } else if (tts.setLanguage(Locale("es", "PE")) < TextToSpeech.LANG_AVAILABLE) {
            tts.setLanguage(Locale("es"))
        }
        tts.setPitch(v.pitch)
        tts.setSpeechRate(v.rate)
    }

    /** Las voces en español que trae el móvil, las que no necesitan internet primero. */
    fun spanishVoices(): List<Voice> =
        if (!ready) emptyList()
        else runCatching { tts.voices }.getOrNull().orEmpty()
            .filter { it.locale.language == "es" }
            .sortedWith(compareBy<Voice>({ it.isNetworkConnectionRequired }, { it.locale.country }, { it.name }))

    /**
     * Dice [text]. Con [onDevice] y el dispositivo conectado, por su altavoz;
     * si no, por el del móvil.
     */
    fun say(text: String, onDevice: Boolean) {
        if (!ready) return
        val clean = ChatEngine.spoken(text)
        if (clean.isEmpty()) return
        tts.stop()
        if (onDevice && app.ble.hasVoice) {
            val id = "$DEVICE_PREFIX${counter++}"
            pendingText[id] = clean
            tts.synthesizeToFile(clean, Bundle(), file(id), id)
        } else {
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "movil")
        }
    }

    fun stop() {
        if (ready) tts.stop()
    }

    private val pendingText = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun file(id: String) = File(app.cacheDir, "$id.wav")

    private fun sendToDevice(id: String) {
        val f = file(id)
        val text = pendingText.remove(id)
        val clip = runCatching { VoiceCodec.fromWav(f.readBytes()) }.getOrNull()
        f.delete()
        val sent = clip != null && app.ble.sendVoice(clip)
        Log.d(TAG, "frase a la placa: ${clip?.seconds ?: 0f} s, enviada=$sent")
        if (!sent && text != null) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "movil")
    }
}
