package pe.vizka.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.VizkaApp
import pe.vizka.app.data.settings.SettingsRepository
import pe.vizka.app.ui.MonitoringSection
import pe.vizka.app.ui.UsageMonitorSection

/**
 * Ajustes: nombre, meta diaria, notificaciones, clasificación de apps, modo demostración y —
 * escondidas tras un desplegable— las herramientas de desarrollo.
 *
 * Los controles de prueba se ocultan a propósito: una pantalla llena de botones
 * de depuración resta credibilidad a un producto que se va a presentar.
 */
@Composable
fun SettingsScreen(
    devTools: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember { VizkaApp.from(context) }
    val nombre by app.settings.petName.collectAsStateWithLifecycle()
    val demo by app.settings.demoMode.collectAsStateWithLifecycle()
    val velocidad by app.settings.demoSpeed.collectAsStateWithLifecycle()

    var meta by remember { mutableFloatStateOf(app.progress.dailyGoalMinutes.toFloat()) }
    var editandoNombre by remember { mutableStateOf(nombre) }
    var mostrarDev by remember { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // ── Nombre ──────────────────────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tu mascota", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = editandoNombre,
                    onValueChange = { editandoNombre = it.take(16) },
                    singleLine = true,
                    label = { Text("Nombre") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { app.settings.setPetName(editandoNombre) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Guardar nombre") }
            }
        }

        // ── Meta diaria ─────────────────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Meta diaria", style = MaterialTheme.typography.titleMedium)
                Text("${meta.toInt()} minutos enfocados al día",
                    style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = meta,
                    onValueChange = { meta = it },
                    onValueChangeFinished = { app.progress.dailyGoalMinutes = meta.toInt() },
                    valueRange = 15f..240f,
                    steps = 14,
                )
            }
        }

        // ── Voz de la mascota ───────────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                VoiceSettingsSection()
            }
        }

        // ── Notificaciones ──────────────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                NotificationSettingsSection()
            }
        }

        // ── Clasificación de apps ───────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                AppClassificationSection()
            }
        }

        // ── Modo demostración ───────────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Modo demostración", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "El tiempo corre ×$velocidad: un minuto real cuenta como " +
                                "${velocidadEnPalabras(velocidad)}. " +
                                "Sirve para enseñar la evolución completa sin esperar días.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = demo, onCheckedChange = { app.settings.setDemoMode(it) })
                }
                if (demo) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsRepository.DEMO_SPEEDS.forEach { v ->
                            FilterChip(
                                selected = v == velocidad,
                                onClick = { app.settings.setDemoSpeed(v) },
                                label = { Text("×$v") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Text(
                        "⚠️ Los datos acumulados en este modo no reflejan tu uso real.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // ── Herramientas de desarrollo ──────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { mostrarDev = !mostrarDev }) {
                    Text(if (mostrarDev) "Ocultar herramientas de desarrollo"
                    else "Herramientas de desarrollo")
                }
                AnimatedVisibility(mostrarDev) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HorizontalDivider()
                        UsageMonitorSection()
                        MonitoringSection()
                        devTools()
                        OutlinedButton(
                            onClick = {
                                app.progress.reset()
                                app.history.reset()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Reiniciar todo el progreso") }
                    }
                }
            }
        }
    }
}

/** Cuánto vale un minuto real a cada velocidad, dicho como lo diría alguien. */
private fun velocidadEnPalabras(velocidad: Int): String = when (velocidad) {
    15 -> "un cuarto de hora"
    60 -> "una hora"
    120 -> "dos horas"
    else -> "$velocidad minutos"
}
