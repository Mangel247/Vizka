package pe.vizka.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import pe.vizka.app.VizkaApp
import pe.vizka.app.domain.engine.FoodRules
import pe.vizka.app.domain.engine.XpEngine

/**
 * Muestra el nivel, la experiencia y la racha.
 *
 * Es la ventana al sistema de progresión: sin esto, el usuario no ve por qué
 * su mascota evoluciona, y la gamificación pierde todo su efecto.
 */
@Composable
fun ProgressSection() {
    val context = LocalContext.current
    val repo = remember { VizkaApp.from(context).progress }
    val state by repo.state.collectAsStateWithLifecycle()

    val level = XpEngine.levelFor(state.totalXp)
    val range = XpEngine.levelRange(level)
    val progress = XpEngine.levelProgress(state.totalXp)

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Progreso", style = MaterialTheme.typography.titleMedium)

            Text(
                XpEngine.LEVEL_NAMES[level],
                style = MaterialTheme.typography.headlineSmall,
            )

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "${state.totalXp} XP" +
                    if (level < XpEngine.LEVEL_NAMES.lastIndex) {
                        " · faltan ${(range.last + 1 - state.totalXp).coerceAtLeast(0)} " +
                            "para ${XpEngine.LEVEL_NAMES[level + 1]}"
                    } else " · nivel máximo",
                style = MaterialTheme.typography.bodySmall,
            )

            HorizontalDivider(Modifier.padding(vertical = 4.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Hoy: ${state.focusedMinutesToday} min enfocado",
                    style = MaterialTheme.typography.bodyMedium)
                Text("🔥 ${state.streakDays} días",
                    style = MaterialTheme.typography.bodyMedium)
            }

            Text(
                "Meta diaria: ${repo.dailyGoalMinutes} min" +
                    if (state.goalAwardedToday) " ✓ cumplida" else "",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "1 manojo de ${FoodRules.NAME} cada ${FoodRules.MINUTES_PER_FOOD} min · +${FoodRules.XP_PER_FOOD} XP al comerlo · " +
                    "+${XpEngine.GOAL_BONUS} por la meta · +${XpEngine.STREAK_BONUS} por racha",
                style = MaterialTheme.typography.bodySmall,
            )

            // Solo para desarrollo: permite volver a ver la evolucion desde cero.
            OutlinedButton(
                onClick = { repo.reset() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Reiniciar progreso (pruebas)") }
        }
    }
}
