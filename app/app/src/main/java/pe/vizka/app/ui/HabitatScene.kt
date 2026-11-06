package pe.vizka.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pe.vizka.app.domain.model.PetState
import pe.vizka.app.ui.theme.CieloClaro
import pe.vizka.app.ui.theme.CieloPuna
import pe.vizka.app.ui.theme.IchuDorado
import pe.vizka.app.ui.theme.NocheAndina
import pe.vizka.app.ui.theme.NocheProfunda
import pe.vizka.app.ui.theme.PiedraGris
import pe.vizka.app.ui.theme.RocaClara
import pe.vizka.app.ui.theme.RocaTerracota
import kotlin.math.sin

/**
 * Escena del hábitat: la vizcacha sobre los roquedales de la puna.
 *
 * Todo se dibuja con Canvas en lugar de usar imágenes: pesa nada, escala a
 * cualquier densidad de pantalla y permite que el paisaje **reaccione al estado
 * de la mascota** —de día cuando estudia, de noche cuando duerme—, que es lo
 * que convierte un fondo bonito en parte del lenguaje del producto.
 */
@Composable
fun HabitatScene(
    state: PetState,
    level: Int,
    modifier: Modifier = Modifier,
) {
    val esDeNoche = state == PetState.SLEEPY || state == PetState.DISCONNECTED

    // Un único reloj para todo lo que se mueve en la escena.
    val transicion = rememberInfiniteTransition(label = "habitat")
    val t by transicion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ciclo",
    )

    Box(
        modifier
            .fillMaxWidth()
            .height(240.dp)
            .clip(RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            dibujarCielo(esDeNoche)
            if (esDeNoche) dibujarEstrellas(t) else dibujarSol(t)
            dibujarCordillera(esDeNoche)
            dibujarRoquedal(esDeNoche)
            dibujarIchu(t, esDeNoche)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 28.dp),
        ) {
            PetSprite(
                state = state,
                level = level,
                bounce = t,
            )
        }

        Text(
            text = etiquetaEstado(state),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (esDeNoche) Color(0xFFEDE0D8) else Color(0xFF2A1A12),
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
}

/**
 * La mascota, con los MISMOS dibujos que muestra el dispositivo.
 *
 * Cada etapa y estado es un sprite ya compuesto y en color, así que no hay que
 * superponer la cara ni teñir nada: antes los sprites eran monocromos y se
 * coloreaban aquí según fuera de día o de noche.
 *
 * `FilterQuality.None` es imprescindible: sin ello Android suaviza el escalado
 * y el pixel art se convierte en un borrón.
 */
@Composable
private fun PetSprite(
    state: PetState,
    level: Int,
    bounce: Float,
) {
    // x1.6 sobre 72 px deja la mascota del mismo tamaño en pantalla que con los
    // sprites antiguos de 48 px a x2.4.
    val lado = (PetSprites.SPRITE_PX * 1.6f).dp
    val salto = (sin(bounce * Math.PI).toFloat() * 5f).dp

    Image(
        bitmap = ImageBitmap.imageResource(PetSprites.spriteFor(level, state)),
        contentDescription = null,
        filterQuality = FilterQuality.None,
        modifier = Modifier
            .size(lado)
            .offset(y = -salto),
    )
}

private fun etiquetaEstado(state: PetState): String = when (state) {
    PetState.IDLE -> "Tranquila en la madriguera"
    PetState.HAPPY -> "Contenta: estás estudiando"
    PetState.WORRIED -> "Se está preocupando…"
    PetState.SAD -> "Te echa de menos"
    PetState.EXCITED -> "¡Meta cumplida!"
    PetState.LEVEL_UP -> "¡Ha evolucionado!"
    PetState.SLEEPY -> "Durmiendo en la puna"
    PetState.DISCONNECTED -> "Sin conexión con el dispositivo"
}

// ── Piezas del paisaje ─────────────────────────────────────────────────────

private fun DrawScope.dibujarCielo(noche: Boolean) {
    val colores = if (noche) {
        listOf(NocheProfunda, NocheAndina, Color(0xFF2A2438))
    } else {
        listOf(CieloPuna, CieloClaro, Color(0xFFF3D9B8))
    }
    drawRect(Brush.verticalGradient(colores))
}

private fun DrawScope.dibujarSol(t: Float) {
    val cx = size.width * 0.78f
    val cy = size.height * (0.22f + t * 0.02f)
    drawCircle(Color(0x33FFF3C4), radius = size.height * 0.16f, center = Offset(cx, cy))
    drawCircle(Color(0xFFFFE9A8), radius = size.height * 0.075f, center = Offset(cx, cy))
}

private fun DrawScope.dibujarEstrellas(t: Float) {
    // Posiciones fijas y parpadeo desfasado: aleatorio de verdad daria ruido.
    val estrellas = listOf(
        0.12f to 0.16f, 0.28f to 0.09f, 0.42f to 0.20f, 0.58f to 0.11f,
        0.71f to 0.23f, 0.86f to 0.14f, 0.20f to 0.30f, 0.64f to 0.33f,
    )
    estrellas.forEachIndexed { i, (fx, fy) ->
        val brillo = 0.4f + 0.6f * kotlin.math.abs(sin((t + i * 0.3f) * Math.PI).toFloat())
        drawCircle(
            Color.White.copy(alpha = brillo * 0.9f),
            radius = if (i % 3 == 0) 2.2f else 1.4f,
            center = Offset(size.width * fx, size.height * fy),
        )
    }
    // Luna
    val cx = size.width * 0.8f
    drawCircle(Color(0xFFE8E4D8), radius = size.height * 0.06f, center = Offset(cx, size.height * 0.2f))
    drawCircle(
        Color(0xFF141B2B),
        radius = size.height * 0.05f,
        center = Offset(cx - size.height * 0.028f, size.height * 0.185f),
    )
}

/** Cordillera lejana: siluetas superpuestas dan sensación de profundidad. */
private fun DrawScope.dibujarCordillera(noche: Boolean) {
    val lejana = if (noche) Color(0xFF232B3E) else Color(0xFF7D93A8)
    val cercana = if (noche) Color(0xFF1A2030) else Color(0xFF5E7488)

    val base = size.height * 0.62f
    drawPath(
        Path().apply {
            moveTo(0f, base)
            lineTo(size.width * 0.14f, size.height * 0.38f)
            lineTo(size.width * 0.26f, base)
            lineTo(size.width * 0.44f, size.height * 0.30f)
            lineTo(size.width * 0.62f, base)
            lineTo(size.width * 0.78f, size.height * 0.40f)
            lineTo(size.width, base)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        },
        lejana,
    )
    drawPath(
        Path().apply {
            moveTo(0f, size.height * 0.72f)
            lineTo(size.width * 0.22f, size.height * 0.52f)
            lineTo(size.width * 0.40f, size.height * 0.72f)
            lineTo(size.width * 0.66f, size.height * 0.48f)
            lineTo(size.width * 0.88f, size.height * 0.72f)
            lineTo(size.width, size.height * 0.66f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        },
        cercana,
    )
}

/** Roquedal: donde vive de verdad la vizcacha. */
private fun DrawScope.dibujarRoquedal(noche: Boolean) {
    val roca = if (noche) Color(0xFF2E2620) else RocaTerracota
    val rocaAlta = if (noche) Color(0xFF3A2F27) else RocaClara

    drawRect(roca, topLeft = Offset(0f, size.height * 0.82f), size = size.copy(height = size.height * 0.18f))

    // Bloques sueltos, para que el borde no sea una linea recta.
    val bloques = listOf(
        Triple(0.04f, 0.78f, 0.13f), Triple(0.24f, 0.80f, 0.10f),
        Triple(0.62f, 0.79f, 0.12f), Triple(0.84f, 0.77f, 0.14f),
    )
    bloques.forEach { (fx, fy, fw) ->
        drawRoundRectangle(
            color = rocaAlta,
            x = size.width * fx,
            y = size.height * fy,
            w = size.width * fw,
            h = size.height * 0.09f,
        )
    }
}

private fun DrawScope.drawRoundRectangle(color: Color, x: Float, y: Float, w: Float, h: Float) {
    drawPath(
        Path().apply {
            moveTo(x, y + h)
            lineTo(x + w * 0.12f, y + h * 0.25f)
            lineTo(x + w * 0.45f, y)
            lineTo(x + w * 0.80f, y + h * 0.3f)
            lineTo(x + w, y + h)
            close()
        },
        color,
    )
}

/** Pajonal de ichu meciéndose con el viento de altura. */
private fun DrawScope.dibujarIchu(t: Float, noche: Boolean) {
    val color = if (noche) Color(0xFF4A4433) else IchuDorado
    val baseY = size.height * 0.95f
    val n = 26
    for (i in 0 until n) {
        val x = size.width * (i + 0.5f) / n
        val alto = size.height * (0.05f + 0.035f * ((i * 37) % 7) / 7f)
        val viento = sin((t * 2 + i * 0.4f) * Math.PI).toFloat() * 4f
        drawLine(
            color = color.copy(alpha = 0.85f),
            start = Offset(x, baseY),
            end = Offset(x + viento, baseY - alto),
            strokeWidth = 2.2f,
        )
    }
}
