package pe.vizka.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.ble.BleStatus
import pe.vizka.app.ble.StateMessage
import pe.vizka.app.ble.VizkaBleClient
import pe.vizka.app.domain.model.PetState
import pe.vizka.app.ui.PetSprites

/**
 * Visor de etapas y estados, para desarrollo y para demostraciones.
 *
 * Sirve para dos cosas: ver de un vistazo las cinco etapas de evolución sin
 * esperar semanas de uso real, y —con el dispositivo conectado— reflejar lo
 * que se elija aquí en la pantalla física, que es lo que se necesita para
 * grabar o enseñar el proyecto.
 *
 * Solo cambia lo que se MUESTRA. No toca la experiencia ni el progreso
 * guardados: la regla del proyecto es que el avance salga del uso real.
 */
@Composable
fun PetPreviewSection(ble: VizkaBleClient, modifier: Modifier = Modifier) {
    val status by ble.status.collectAsStateWithLifecycle()
    val conectado = status == BleStatus.CONNECTED

    var level by remember { mutableIntStateOf(PetSprites.maxLevel) }
    var state by remember { mutableStateOf(PetState.IDLE) }
    var reflejar by remember { mutableStateOf(true) }

    fun enviar() = ble.send(StateMessage(state = state, level = level, xp = XP_DEMO[level]))

    // Con el dispositivo conectado, tocar un botón cambia también la pantalla
    // física. Es lo que convierte esto en una herramienta de demostración.
    LaunchedEffect(level, state, reflejar, conectado) {
        if (reflejar && conectado) enviar()
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Ver las etapas", style = MaterialTheme.typography.titleMedium)

        // Fondo circular oscuro: se parece a la pantalla redonda del aparato.
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(180.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF141821)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = ImageBitmap.imageResource(PetSprites.spriteFor(level, state)),
                    contentDescription = "${PetSprites.stageName(level)}, ${etiqueta(state)}",
                    // Sin esto Android suaviza el escalado y el pixel art se
                    // convierte en un borrón.
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size((PetSprites.SPRITE_PX * 2).dp),
                )
            }
        }

        Text(
            "${PetSprites.stageName(level)} · ${etiqueta(state)}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 4.dp),
        )

        // Repartidos en filas de tres y de dos, no todos seguidos: con cinco
        // etapas en una fila la última se salía de la pantalla, y con tres
        // estados por fila los nombres largos se partían ("Preocupad a").
        Text("Etapa", style = MaterialTheme.typography.labelLarge)
        (0..PetSprites.maxLevel).chunked(3).forEach { fila ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                fila.forEach { l ->
                    FilterChip(
                        selected = l == level,
                        onClick = { level = l },
                        label = { Text(PetSprites.stageName(l), maxLines = 1) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - fila.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Text("Estado", style = MaterialTheme.typography.labelLarge)
        PetState.entries.chunked(2).forEach { fila ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                fila.forEach { st ->
                    FilterChip(
                        selected = st == state,
                        onClick = { state = st },
                        label = { Text(etiqueta(st), maxLines = 1) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Switch(checked = reflejar, onCheckedChange = { reflejar = it }, enabled = conectado)
            Text(
                if (conectado) "Reflejar en el dispositivo"
                else "Conecta el dispositivo para reflejarlo",
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Button(onClick = { enviar() }, enabled = conectado) { Text("Enviar ahora") }
    }
}

/**
 * XP con la que se manda cada etapa: un valor a media altura de su tramo, para
 * que el anillo de progreso del dispositivo se vea a medio llenar.
 */
private val XP_DEMO = listOf(50, 250, 900, 3500, 7000)

private fun etiqueta(state: PetState): String = when (state) {
    PetState.IDLE -> "Normal"
    PetState.HAPPY -> "Contenta"
    PetState.WORRIED -> "Preocupada"
    PetState.SAD -> "Triste"
    PetState.EXCITED -> "Emocionada"
    PetState.LEVEL_UP -> "Sube nivel"
    PetState.SLEEPY -> "Dormida"
    PetState.DISCONNECTED -> "Sin enlace"
}
