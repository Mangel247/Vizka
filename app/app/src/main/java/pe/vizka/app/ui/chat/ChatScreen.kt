package pe.vizka.app.ui.chat

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.VizkaApp
import pe.vizka.app.ble.BleStatus

/** Frases de ejemplo: enseñan qué entiende sin tener que leer instrucciones. */
private val SUGERENCIAS = listOf(
    "¿Cómo estás?", "¿Tienes hambre?", "¿Cuánto he estudiado?", "¿Cuánto te falta para crecer?",
    "Vamos a pasear", "Te quiero", "Estoy cansado",
)

/**
 * Hablar con la mascota, por escrito o con la voz.
 *
 * La voz entra por el reconocedor de Android (se le pide que funcione sin
 * conexión si el móvil puede) y la respuesta sale con la voz de la mascota
 * ([pe.vizka.app.service.PetVoice]): por el altavoz de la placa si está
 * conectada, o por el del móvil. Lo que se dice no sale del teléfono por nuestra parte: la respuesta
 * la arma [pe.vizka.app.domain.engine.ChatEngine] aquí mismo.
 */
@Composable
fun ChatScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = remember { VizkaApp.from(context) }
    val lines by app.chat.lines.collectAsStateWithLifecycle()
    val nombre = app.settings.displayName()

    var texto by rememberSaveable { mutableStateOf("") }
    var voz by rememberSaveable { mutableStateOf(true) }
    var aviso by remember { mutableStateOf<String?>(null) }

    // ── Voz ─────────────────────────────────────────────────────────────────
    // Por el altavoz de la placa si está conectada y lo tiene; si no, por el
    // del móvil. El interruptor «Por Vizka» deja elegir el móvil igualmente.
    val ble by app.ble.status.collectAsStateWithLifecycle()
    var porVizka by rememberSaveable { mutableStateOf(true) }
    val placaHabla = ble == BleStatus.CONNECTED && app.ble.hasVoice
    DisposableEffect(Unit) { onDispose { app.voice.stop() } }

    fun say(text: String) {
        if (voz) app.voice.say(text, onDevice = porVizka)
    }

    fun enviar(frase: String) {
        val reply = app.chat.send(frase) ?: return
        texto = ""
        say(reply.text)
    }

    // ── Reconocimiento de voz ───────────────────────────────────────────────
    // Dentro de la app, con SpeechRecognizer, y no con el diálogo de Google:
    // en el Xiaomi del proyecto ese diálogo decía «La búsqueda por voz no está
    // disponible» al pedirle español de Perú sin conexión, sin dar opción a
    // nada más. Aquí se prueban varias combinaciones hasta que una funcione.
    var escuchando by remember { mutableStateOf(false) }
    val reconocedor = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context)
        else null
    }
    DisposableEffect(reconocedor) { onDispose { reconocedor?.destroy() } }

    // Primero sin conexión (lo dicho no sale del móvil); si el idioma no está
    // descargado, con conexión; y si español de Perú no existe, el genérico.
    val intentos = listOf("es-PE" to true, "es-PE" to false, "es-419" to false, "es-ES" to false)
    var intento by remember { mutableStateOf(0) }

    fun escucharIntento(n: Int) {
        val r = reconocedor ?: return
        intento = n
        val (idioma, sinConexion) = intentos[n]
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, idioma)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, sinConexion)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        })
        escuchando = true
    }

    DisposableEffect(reconocedor) {
        reconocedor?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                escuchando = false
                val oido = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (oido.isNullOrBlank()) aviso = "No te oí bien. Prueba otra vez." else enviar(oido)
            }

            override fun onError(error: Int) {
                escuchando = false
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        aviso = "No te oí bien. Prueba otra vez."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        aviso = "Falta el permiso del micrófono."
                    SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                        aviso = "El reconocedor está ocupado. Prueba otra vez."
                    // Idioma no descargado, sin red, servidor…: siguiente combinación.
                    else -> if (intento + 1 < intentos.size) {
                        escucharIntento(intento + 1)
                    } else {
                        aviso = "No pude usar el reconocimiento de voz (error $error). Puedes escribirle."
                    }
                }
            }

            override fun onReadyForSpeech(params: Bundle?) { aviso = null }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose { }
    }

    // Sin reconocedor propio, el diálogo de Google como último recurso.
    val dialogoGoogle = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val oido = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (oido.isNullOrBlank()) aviso = "No te oí bien. Prueba otra vez." else enviar(oido)
    }

    val permisoMicro = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) escucharIntento(0) else aviso = "Sin permiso del micrófono no puedo oírte. Puedes escribirle."
    }

    fun hablar() {
        aviso = null
        app.voice.stop()   // que no se oiga a sí misma
        if (escuchando) {
            reconocedor?.stopListening()
            return
        }
        if (reconocedor == null) {
            try {
                dialogoGoogle.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PE")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con $nombre")
                })
            } catch (_: ActivityNotFoundException) {
                aviso = "Este móvil no tiene reconocimiento de voz. Puedes escribirle."
            }
            return
        }
        val concedido = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (concedido) escucharIntento(0) else permisoMicro.launch(Manifest.permission.RECORD_AUDIO)
    }

    // ── Pantalla ────────────────────────────────────────────────────────────
    val lista = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) lista.animateScrollToItem(lines.lastIndex) }

    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Habla con $nombre", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Text("Voz ", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = voz, onCheckedChange = { voz = it; if (!it) app.voice.stop() })
        }
        if (voz && placaHabla) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (porVizka) "Habla por el altavoz de $nombre" else "Habla por el móvil",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = porVizka, onCheckedChange = { porVizka = it })
            }
        }

        LazyColumn(
            state = lista,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(lines) { _, line -> Burbuja(line.fromPet, line.text) }
        }

        if (escuchando) {
            Text("Te escucho…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        aviso?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SUGERENCIAS.forEach { s -> AssistChip(onClick = { enviar(s) }, label = { Text(s) }) }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it },
                placeholder = { Text("Escríbele algo…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = { enviar(texto) }, enabled = texto.isNotBlank()) { Text("➤") }
            FilledTonalButton(onClick = { hablar() }) { Text(if (escuchando) "⏹" else "🎤") }
        }
    }
}

@Composable
private fun Burbuja(fromPet: Boolean, text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (fromPet) Alignment.CenterStart else Alignment.CenterEnd) {
        Text(
            text,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .background(
                    if (fromPet) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(14.dp),
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
