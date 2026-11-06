package pe.vizka.app.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.VizkaApp
import pe.vizka.app.domain.engine.XpEngine
import java.time.format.TextStyle
import java.util.Locale

/**
 * Estadísticas: semana enfocada, racha y evoluciones.
 *
 * Es la pantalla que da sensación de recorrido. Sin ella el usuario solo ve el
 * presente, y la gamificación pierde la mitad de su efecto.
 */
@Composable
fun StatsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = remember { VizkaApp.from(context) }
    val progreso by app.progress.state.collectAsStateWithLifecycle()
    val evoluciones by app.history.levels.collectAsStateWithLifecycle()
    val recuerdos by app.history.memorials.collectAsStateWithLifecycle()
    app.history.days.collectAsStateWithLifecycle()          // recomponer al cambiar
    app.history.pets.collectAsStateWithLifecycle()

    val semana = app.history.lastDays(7)
    val nivel = XpEngine.levelFor(progreso.totalXp)

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Metrica("Racha", "${progreso.streakDays}", "días seguidos", Modifier.weight(1f))
            Metrica("Hoy", "${progreso.focusedMinutesToday}", "min enfocado", Modifier.weight(1f))
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Metrica("Nivel", XpEngine.LEVEL_NAMES[nivel], "${progreso.totalXp} XP", Modifier.weight(1f))
            Metrica(
                "Semana",
                "${semana.sumOf { it.focusedMinutes }}",
                "min en 7 días",
                Modifier.weight(1f),
            )
        }
        // Las caricias no dan XP: están para que se vea que tocarla también
        // cuenta como cuidarla.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Metrica("Caricias", "${app.history.petsInLast(1)}", "hoy", Modifier.weight(1f))
            Metrica("Caricias", "${app.history.petsInLast(7)}", "en 7 días", Modifier.weight(1f))
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Últimos 7 días", style = MaterialTheme.typography.titleMedium)
                GraficoSemanal(
                    valores = semana.map { it.focusedMinutes },
                    etiquetas = semana.map {
                        it.date.dayOfWeek
                            .getDisplayName(TextStyle.SHORT, Locale("es"))
                            .take(2)
                            .replaceFirstChar { c -> c.uppercase() }
                    },
                    meta = app.progress.dailyGoalMinutes,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Evolución", style = MaterialTheme.typography.titleMedium)
                if (evoluciones.isEmpty()) {
                    Text(
                        "Aún no ha evolucionado. Acumula ${XpEngine.levelRange(nivel).last + 1 - progreso.totalXp} XP más.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    evoluciones.forEach { ev ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "Pasó a ${XpEngine.LEVEL_NAMES[ev.level]}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                "${ev.date.dayOfMonth}/${ev.date.monthValue}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }

        // ── Las que se fueron ───────────────────────────────────────────────
        // Murieron de abandono (cuatro días sin comer). Se las recuerda con su
        // nombre y hasta dónde llegaron: perder el progreso duele menos si lo
        // vivido no desaparece del todo.
        if (recuerdos.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recuerdos", style = MaterialTheme.typography.titleMedium)
                    recuerdos.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${m.name} · ${XpEngine.LEVEL_NAMES[m.level.coerceIn(0, XpEngine.LEVEL_NAMES.lastIndex)]}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                if (m.daysLived == 1) "1 día" else "${m.daysLived} días",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun Metrica(titulo: String, valor: String, pie: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(titulo, style = MaterialTheme.typography.labelLarge)
            Text(valor, style = MaterialTheme.typography.headlineMedium)
            Text(pie, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * Barras de minutos enfocados por día, con la meta marcada.
 *
 * Se dibuja con Canvas en lugar de importar una librería de gráficos: son siete
 * barras y una línea, y una dependencia externa por esto no se justifica.
 */
@Composable
private fun GraficoSemanal(valores: List<Int>, etiquetas: List<String>, meta: Int) {
    val colorBarra = MaterialTheme.colorScheme.primary
    val colorHoy = MaterialTheme.colorScheme.tertiary
    val colorMeta = MaterialTheme.colorScheme.secondary
    val tope = maxOf(valores.maxOrNull() ?: 0, meta, 1)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(140.dp),
        ) {
            Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                val n = valores.size
                val hueco = size.width / n
                val ancho = hueco * 0.55f

                // Línea de la meta diaria: da referencia a las barras.
                if (meta > 0) {
                    val y = size.height * (1f - meta.toFloat() / tope)
                    drawLine(
                        color = colorMeta,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 2f,
                    )
                }

                valores.forEachIndexed { i, v ->
                    val alto = size.height * (v.toFloat() / tope)
                    val x = hueco * i + (hueco - ancho) / 2
                    drawRoundRect(
                        color = if (i == n - 1) colorHoy else colorBarra,
                        topLeft = Offset(x, size.height - alto),
                        size = Size(ancho, alto.coerceAtLeast(2f)),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            etiquetas.forEach {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            "Línea = meta diaria (${meta} min)",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
