package pe.vizka.app.ui.pet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.VizkaApp
import pe.vizka.app.ble.BleStatus
import pe.vizka.app.domain.engine.StateMessages
import pe.vizka.app.domain.engine.CareEngine
import pe.vizka.app.domain.engine.FoodRules
import pe.vizka.app.domain.engine.Health
import pe.vizka.app.domain.engine.XpEngine
import pe.vizka.app.domain.model.PetState
import pe.vizka.app.service.MonitoringService
import pe.vizka.app.ui.HabitatScene

/**
 * Pantalla principal: la mascota en su hábitat, con lo que está pasando ahora.
 *
 * Todo lo técnico —permisos, registros, botones de prueba— vive en Ajustes.
 * Aquí solo hay mascota, estado y progreso, que es lo que le importa al usuario.
 */
@Composable
fun PetScreen(
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember { VizkaApp.from(context) }

    val monitor by MonitoringService.status.collectAsStateWithLifecycle()
    val corriendo by MonitoringService.running.collectAsStateWithLifecycle()
    val ble by app.ble.status.collectAsStateWithLifecycle()
    val progreso by app.progress.state.collectAsStateWithLifecycle()
    val nombre by app.settings.petName.collectAsStateWithLifecycle()

    val visible = nombre.ifEmpty { "Vizka" }
    val estado = monitor?.state ?: PetState.SLEEPY
    val nivel = XpEngine.levelFor(progreso.totalXp)

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HabitatScene(state = estado, level = nivel)

        // ── Qué está pasando, en lenguaje humano ────────────────────────────
        Text(
            StateMessages.title(estado, visible),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            StateMessages.detail(
                state = estado,
                appLabel = monitor?.appLabel,
                distractionMinutes = monitor?.distractionMinutes ?: 0,
                focusedMinutes = monitor?.focusedMinutes ?: progreso.focusedMinutesToday,
                goalMinutes = app.progress.dailyGoalMinutes,
            ),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )

        StateMessages.nudge(monitor?.distractionMinutes ?: 0, visible)?.let { aviso ->
            Card(Modifier.fillMaxWidth()) {
                Text(
                    aviso,
                    Modifier.padding(16.dp).fillMaxWidth(),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // ── Progreso ────────────────────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(XpEngine.LEVEL_NAMES[nivel], style = MaterialTheme.typography.titleMedium)
                    Text("🔥 ${progreso.streakDays} días", style = MaterialTheme.typography.titleMedium)
                }
                LinearProgressIndicator(
                    progress = { XpEngine.levelProgress(progreso.totalXp) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "${progreso.totalXp} XP" +
                        if (nivel < XpEngine.LEVEL_NAMES.lastIndex) {
                            " · faltan ${(XpEngine.levelRange(nivel).last + 1 - progreso.totalXp)
                                .coerceAtLeast(0)} para ${XpEngine.LEVEL_NAMES[nivel + 1]}"
                        } else " · nivel máximo",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Hoy: ${progreso.focusedMinutesToday} de ${app.progress.dailyGoalMinutes} min",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // ── Comida: ichu ────────────────────────────────────────────────────
        // La XP no sube sola: pasear genera ichu y dárselo con el botón del
        // dispositivo es lo que la hace crecer.
        val hambre = monitor?.hungry
            ?: FoodRules.isHungry(progreso, System.currentTimeMillis(), app.settings.timeScale)
        val salud = monitor?.health
            ?: CareEngine.health(progreso, System.currentTimeMillis(), app.settings.timeScale)
        val recuerdos by app.history.memorials.collectAsStateWithLifecycle()
        val ultimo = recuerdos.firstOrNull()

        // ── Salud ───────────────────────────────────────────────────────────
        // Sin rodeos: si no come, morirá. Es lo único que hace perder el
        // progreso, así que nunca debe llegar sin haberlo dicho aquí antes.
        if (salud == Health.WEAK || salud == Health.VERY_WEAK) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (salud == Health.WEAK) "$visible está débil" else "$visible no aguantará mucho más",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        if (salud == Health.WEAK) {
                            "Lleva dos días sin comer. Un solo manojo de ichu la recupera."
                        } else {
                            "Tres días sin comer: si no come hoy, morirá. Un solo bocado la salva."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        } else if (ultimo != null && ultimo.diedDay == java.time.LocalDate.now().toString() &&
            XpEngine.levelFor(progreso.totalXp) == 0
        ) {
            // El día que se va, se dice: si no, el huevo nuevo parecería un fallo.
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${ultimo.name} se ha ido", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tras cuatro días sin comer. Llegó a " +
                            "${XpEngine.LEVEL_NAMES[ultimo.level.coerceIn(0, XpEngine.LEVEL_NAMES.lastIndex)]} " +
                            "y su recuerdo queda en Estadísticas. Este huevo nuevo te espera.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "🌾 ${FoodRules.label(progreso.food)}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    when {
                        hambre -> "$visible tiene hambre. Cada pulsación del botón del " +
                            "dispositivo le da un manojo; mantenlo pulsado para darle varios seguidos"
                        progreso.food > 0 -> "Cada pulsación del botón del dispositivo le da un " +
                            "manojo; mantenlo pulsado para darle varios seguidos"
                        else -> "Cada ${FoodRules.MINUTES_PER_FOOD} min de paseo sin distraerte " +
                            "encuentras un manojo de ${FoodRules.NAME}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hambre) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ── Cuidarla desde aquí ─────────────────────────────────────────────
        // Lo mismo que el botón de comer y el sensor táctil del dispositivo,
        // para cuando no están montados o no se alcanzan.
        var aviso by remember { mutableStateOf<String?>(null) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cuidar a $visible", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val r = app.device.feedFromApp()
                            aviso = when {
                                r == null -> null
                                r.leveledUp -> "¡$visible está evolucionando!"
                                r.eaten > 0 -> "Ñam: un manojo de ${FoodRules.NAME} (+${r.xpGained} XP)"
                                else -> "No queda ${FoodRules.NAME}: sal a pasear para encontrar más"
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("🌾 Dar de comer") }
                    OutlinedButton(
                        onClick = {
                            app.device.petFromApp()
                            aviso = if (ble == BleStatus.CONNECTED) "$visible está feliz ♥"
                            else "$visible está feliz ♥ (sin dispositivo: solo se ve aquí)"
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("🤚 Acariciar") }
                }
                aviso?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ── Acciones ────────────────────────────────────────────────────────
        if (ble != BleStatus.CONNECTED) {
            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when (ble) {
                        BleStatus.SCANNING -> "Buscando dispositivo…"
                        BleStatus.CONNECTING -> "Conectando…"
                        else -> "Conectar con el dispositivo"
                    }
                )
            }
        }

        if (!corriendo) {
            Button(
                onClick = { MonitoringService.start(context) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Salir a pasear") }
        } else {
            OutlinedButton(
                onClick = { MonitoringService.stop(context) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Volver a la madriguera") }
        }
    }
}
