package pe.vizka.app.ui

import android.os.PowerManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.domain.model.AppCategory
import pe.vizka.app.service.MonitoringService

/**
 * Control del servicio de monitoreo y vista de lo que está observando.
 *
 * Incluye el acceso a la exclusión de optimización de batería: sin ella, los
 * fabricantes con capas agresivas (Xiaomi, Huawei, Oppo) matan el servicio a
 * los pocos minutos y la mascota deja de reaccionar.
 */
@Composable
fun MonitoringSection() {
    val context = LocalContext.current
    val running by MonitoringService.running.collectAsStateWithLifecycle()
    val status by MonitoringService.status.collectAsStateWithLifecycle()

    val power = remember { context.getSystemService(PowerManager::class.java) }
    val batteryExempt = power?.isIgnoringBatteryOptimizations(context.packageName) == true

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Monitoreo automático", style = MaterialTheme.typography.titleMedium)

            Text(
                if (running) "Activo — Vizka reacciona sola"
                else "Detenido — los estados solo cambian con los botones",
                style = MaterialTheme.typography.bodyMedium,
            )

            if (running) {
                OutlinedButton(
                    onClick = { MonitoringService.stop(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Detener monitoreo") }
            } else {
                Button(
                    onClick = { MonitoringService.start(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Iniciar monitoreo") }
            }

            status?.let { s ->
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("Estado enviado: ${s.state.wire}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Ahora: " + when (s.category) {
                        AppCategory.STUDY -> "📚 estudiando"
                        AppCategory.DISTRACTION -> "📱 distraído"
                        AppCategory.NEUTRAL -> "➖ neutro"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Enfocado: ${s.focusedMinutes} min · distracción seguida: ${s.distractionMinutes} min",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            if (!batteryExempt) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text(
                    "⚠️ Tu teléfono puede detener el monitoreo para ahorrar batería.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "En la lista que se abre, busca Vizka y elige «No optimizar» " +
                        "o «Sin restricciones».",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                    onClick = { PowerSettings.openBatteryOptimization(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Ajustes de batería") }

                Text(
                    "En Xiaomi hace falta además, dentro de los ajustes de la app: " +
                        "activar «Inicio automático» y poner el ahorro de batería " +
                        "en «Sin restricciones».",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                    onClick = { PowerSettings.openAppDetails(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Ajustes de la app (Xiaomi)") }
            }
        }
    }
}
