package pe.vizka.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pe.vizka.app.data.usage.UsageAccess
import pe.vizka.app.domain.engine.AppClassifier
import pe.vizka.app.domain.model.AppCategory

/** Lo que se pinta de cada app detectada. */
private data class DetectedApp(
    val label: String,
    val packageName: String,
    val category: AppCategory,
    val minutesAgo: Long,
)

private fun AppCategory.icon(): String = when (this) {
    AppCategory.STUDY -> "📚"
    AppCategory.DISTRACTION -> "📱"
    AppCategory.NEUTRAL -> "➖"
}

private fun AppCategory.label(): String = when (this) {
    AppCategory.STUDY -> "Estudio"
    AppCategory.DISTRACTION -> "Distracción"
    AppCategory.NEUTRAL -> "Neutra"
}

/**
 * Muestra en vivo qué aplicaciones detecta Vizka y cómo las clasifica.
 *
 * Sirve para comprobar que el acceso a estadísticas de uso funciona y para
 * demostrar el diferenciador del proyecto: el sistema observa el comportamiento
 * real en lugar de preguntar.
 *
 * El historial se muestra porque una sola app no basta para verificar nada:
 * viendo la secuencia se entiende qué está leyendo el sistema.
 */
@Composable
fun UsageMonitorSection() {
    val context = LocalContext.current
    val usage = remember { UsageAccess(context) }
    val classifier = remember { AppClassifier(ownPackage = context.packageName) }

    var hasPermission by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<DetectedApp>>(emptyList()) }

    // Sondeo cada 2 s. En la app final esto lo hará el foreground service; aquí
    // solo alimenta la pantalla mientras está abierta.
    LaunchedEffect(Unit) {
        while (true) {
            hasPermission = usage.hasPermission()
            if (hasPermission) {
                val now = System.currentTimeMillis()
                apps = usage.recentForegroundEvents(ignore = usage.defaultIgnoreSet())
                    .map { ev ->
                        DetectedApp(
                            label = usage.appLabel(ev.packageName),
                            packageName = ev.packageName,
                            category = classifier.categorize(ev.packageName),
                            minutesAgo = (now - ev.timestampMs) / 60_000,
                        )
                    }
            }
            delay(2_000)
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Detección de uso", style = MaterialTheme.typography.titleMedium)

            if (!hasPermission) {
                Text(
                    "Vizka necesita acceso a estadísticas de uso para saber si estás " +
                        "estudiando. Se concede en Ajustes; nada sale de tu teléfono.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = { context.startActivity(usage.settingsIntent()) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Conceder acceso en Ajustes") }
                return@Column
            }

            if (apps.isEmpty()) {
                Text(
                    "Sin actividad reciente. Abre otra app unos segundos y vuelve.",
                    style = MaterialTheme.typography.bodySmall,
                )
                return@Column
            }

            val current = apps.first()
            Text("Última app usada:", style = MaterialTheme.typography.bodySmall)
            Text(
                "${current.category.icon()} ${current.label}",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                current.category.label(),
                style = MaterialTheme.typography.titleMedium,
            )

            HorizontalDivider(Modifier.padding(vertical = 4.dp))

            Text("Últimos 10 minutos:", style = MaterialTheme.typography.bodySmall)
            apps.forEach { app ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "${app.category.icon()} ${app.label}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        if (app.minutesAgo < 1) "ahora" else "hace ${app.minutesAgo} min",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
