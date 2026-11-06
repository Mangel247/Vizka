package pe.vizka.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.VizkaApp
import pe.vizka.app.domain.engine.NotificationPolicy
import pe.vizka.app.service.VizkaNotifier
import pe.vizka.app.ui.PowerSettings

/**
 * Qué avisos puntuales quiere recibir el usuario.
 *
 * Si el sistema tiene bloqueadas las notificaciones de la app, los interruptores
 * no sirven de nada: se avisa y se ofrece el atajo a los ajustes del sistema.
 * El estado se vuelve a leer al regresar a la app, por si el usuario lo cambió.
 */
@Composable
fun NotificationSettingsSection() {
    val context = LocalContext.current
    val settings = remember { VizkaApp.from(context).settings }
    val prefs by settings.notificationPrefs.collectAsStateWithLifecycle()

    var systemEnabled by remember { mutableStateOf(VizkaNotifier.enabled(context)) }
    LifecycleResumeEffect(Unit) {
        systemEnabled = VizkaNotifier.enabled(context)
        onPauseOrDispose { }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Notificaciones", style = MaterialTheme.typography.titleMedium)

        if (!systemEnabled) {
            Text(
                "Las notificaciones de Vizka están desactivadas en el sistema.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
                onClick = { PowerSettings.openNotificationSettings(context) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Activarlas en Ajustes") }
        }

        ToggleRow(
            title = "Logros",
            detail = "Evoluciones, meta diaria cumplida y rachas.",
            checked = prefs.achievements,
        ) { settings.setNotificationPrefs(prefs.copy(achievements = it)) }

        ToggleRow(
            title = "Distracción prolongada",
            detail = "Un solo aviso tras ${NotificationPolicy.NUDGE_MINUTES} min seguidos " +
                "en apps de distracción. Se retira solo cuando las dejas.",
            checked = prefs.distraction,
        ) { settings.setNotificationPrefs(prefs.copy(distraction = it)) }

        ToggleRow(
            title = "Recordatorio de racha",
            detail = "Desde las ${NotificationPolicy.STREAK_REMINDER_HOUR}:00, si tienes " +
                "una racha y aún no has cumplido la meta. Como mucho uno al día.",
            checked = prefs.streakReminder,
        ) { settings.setNotificationPrefs(prefs.copy(streakReminder = it)) }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
