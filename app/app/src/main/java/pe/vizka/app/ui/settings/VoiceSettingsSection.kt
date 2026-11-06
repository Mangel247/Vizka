package pe.vizka.app.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.VizkaApp
import pe.vizka.app.data.settings.SettingsRepository
import pe.vizka.app.data.settings.SettingsRepository.Companion.VOICE_CHILD
import pe.vizka.app.data.settings.SettingsRepository.Companion.VOICE_PLAIN
import pe.vizka.app.data.settings.SettingsRepository.Companion.VOICE_TENDER

/**
 * Cómo suena la mascota: un punto de partida (niño, tierna, normal) y el ajuste
 * fino de tono, velocidad y voz, con un botón para oírla. Se ajusta de oído:
 * cada móvil trae voces distintas.
 */
@Composable
fun VoiceSettingsSection() {
    val context = LocalContext.current
    val app = remember { VizkaApp.from(context) }
    val v by app.settings.voice.collectAsStateWithLifecycle()
    // Las voces se leen al abrir: el motor tarda un momento en arrancar.
    var voces by remember { mutableStateOf(app.voice.spanishVoices()) }

    fun set(nv: SettingsRepository.VoicePrefs) {
        app.settings.setVoice(nv)
        app.voice.apply(nv)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Voz de ${app.settings.displayName()}", style = MaterialTheme.typography.titleMedium)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Niño" to VOICE_CHILD, "Tierna" to VOICE_TENDER, "Normal" to VOICE_PLAIN).forEach { (n, p) ->
                FilterChip(
                    selected = v.pitch == p.pitch && v.rate == p.rate,
                    onClick = { set(p.copy(voiceName = v.voiceName)) },
                    label = { Text(n) },
                )
            }
        }

        Text("Tono: %.2f".format(v.pitch), style = MaterialTheme.typography.bodySmall)
        Slider(value = v.pitch, onValueChange = { set(v.copy(pitch = it)) }, valueRange = 0.8f..2.4f)
        Text("Velocidad: %.2f".format(v.rate), style = MaterialTheme.typography.bodySmall)
        Slider(value = v.rate, onValueChange = { set(v.copy(rate = it)) }, valueRange = 0.7f..1.5f)

        if (voces.isEmpty()) voces = app.voice.spanishVoices()
        if (voces.isNotEmpty()) {
            Text("Voz base (algunas son masculinas: con tono alto suenan más a niño)",
                style = MaterialTheme.typography.bodySmall)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(selected = v.voiceName.isEmpty(), onClick = { set(v.copy(voiceName = "")) },
                    label = { Text("Predeterminada") })
                voces.forEachIndexed { i, voz ->
                    val nube = if (voz.isNetworkConnectionRequired) " ☁" else ""
                    FilterChip(
                        selected = v.voiceName == voz.name,
                        onClick = { set(v.copy(voiceName = voz.name)) },
                        label = { Text("${i + 1} · ${voz.locale.country.ifEmpty { "es" }}$nube") },
                    )
                }
            }
        }

        Button(onClick = {
            app.voice.say("¡Hola! Soy ${app.settings.displayName()}. ¿Salimos a pasear?", onDevice = true)
        }) { Text("Probar") }
        Text(
            "Con el dispositivo conectado suena por su altavoz. Las voces con ☁ necesitan internet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
