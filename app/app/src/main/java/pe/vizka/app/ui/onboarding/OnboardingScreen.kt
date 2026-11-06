package pe.vizka.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pe.vizka.app.VizkaApp
import pe.vizka.app.data.usage.UsageAccess
import pe.vizka.app.domain.model.PetState
import pe.vizka.app.ui.HabitatScene

/**
 * Bienvenida en tres pasos: qué es, qué permiso necesita y cómo se llama.
 *
 * El paso de permisos explica **qué se lee y qué no** antes de pedir nada. No
 * es cortesía: el proyecto se sostiene sobre leer el uso del teléfono, y esa
 * transparencia es parte de la propuesta, no un trámite.
 */
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { VizkaApp.from(context).settings }
    val usage = remember { UsageAccess(context) }

    var paso by remember { mutableIntStateOf(0) }
    var nombre by remember { mutableStateOf("") }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                // safeDrawingPadding deja libre la barra de estado y la de
                // navegacion: sin esto los botones quedan debajo del sistema
                // y no se pueden pulsar.
                .safeDrawingPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
            HabitatScene(
                // La mascota crece a lo largo de la bienvenida: se ve la
                // evolucion antes incluso de empezar.
                state = if (paso == 0) PetState.SLEEPY else PetState.HAPPY,
                level = paso + 1,
            )

            Indicador(paso = paso, total = 3)

            when (paso) {
                0 -> Paso(
                    titulo = "Una vizcacha en tu escritorio",
                    cuerpo = "Vizka es una mascota que reacciona a cómo estudias de verdad. " +
                        "Si te concentras, crece contigo. Si te distraes, lo nota — pero " +
                        "nunca te castiga: el progreso se frena, nunca retrocede.",
                )

                1 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Paso(
                        titulo = "Necesita saber qué app usas",
                        cuerpo = "Para saber si estudias, Vizka consulta qué aplicación tienes " +
                            "en pantalla. Android exige que concedas ese acceso a mano.",
                    )
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Qué se lee", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "• El nombre del paquete de la app en primer plano\n" +
                                    "• Cuánto tiempo lleva ahí",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text("Qué NO se lee", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "• El contenido de ninguna app\n" +
                                    "• Mensajes, fotos, contraseñas ni ubicación\n" +
                                    "• Nada sale de tu teléfono: no hay servidor",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Button(
                        onClick = { context.startActivity(usage.settingsIntent()) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Conceder acceso en Ajustes") }
                }

                2 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Paso(
                        titulo = "¿Cómo se va a llamar?",
                        cuerpo = "Ponle nombre a tu vizcacha. Puedes cambiarlo cuando quieras.",
                    )
                    OutlinedTextField(
                        value = nombre,
                        onValueChange = { nombre = it.take(16) },
                        singleLine = true,
                        label = { Text("Nombre") },
                        placeholder = { Text("Vizka") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            }

            Spacer(Modifier.padding(8.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (paso > 0) {
                    TextButton(onClick = { paso-- }) { Text("Atrás") }
                } else {
                    Spacer(Modifier.size(1.dp))
                }
                Button(onClick = {
                    if (paso < 2) {
                        paso++
                    } else {
                        settings.setPetName(nombre)
                        settings.onboardingDone = true
                        onFinish()
                    }
                }) { Text(if (paso < 2) "Siguiente" else "Empezar") }
            }
        }
    }
}

@Composable
private fun Paso(titulo: String, cuerpo: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(titulo, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(cuerpo, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Indicador(paso: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(total) { i ->
            val activo = i == paso
            Surface(
                color = if (activo) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                modifier = Modifier
                    .size(if (activo) 10.dp else 8.dp)
                    .clip(CircleShape),
            ) { Spacer(Modifier.size(1.dp).clip(CircleShape).let { Modifier }) }
        }
    }
}
