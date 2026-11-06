package pe.vizka.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Paleta inspirada en la puna andina, el hábitat real de la vizcacha:
 * roca de altura, pajonal de ichu y el azul profundo del cielo a 4000 m.
 *
 * No es decoración gratuita: da al producto una identidad peruana coherente
 * con el nombre, que es justo lo que se defiende en el Anexo 1.
 */

// ── Roca y tierra ──────────────────────────────────────────────────────────
val RocaTerracota = Color(0xFFA8442A)
val RocaClara = Color(0xFFD98B6F)
val ArenaPuna = Color(0xFFF7EFE4)
val PiedraGris = Color(0xFF6E6259)

// ── Pajonal de ichu ────────────────────────────────────────────────────────
val IchuDorado = Color(0xFFC9A227)
val IchuSeco = Color(0xFFE8D5A3)

// ── Cielo de altura ────────────────────────────────────────────────────────
val CieloPuna = Color(0xFF2E6F9E)
val CieloClaro = Color(0xFF9FC7E0)
val NocheAndina = Color(0xFF141B2B)
val NocheProfunda = Color(0xFF0B0F18)

private val LightColors = lightColorScheme(
    primary = RocaTerracota,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCF),
    onPrimaryContainer = Color(0xFF3A0B00),

    secondary = IchuDorado,
    onSecondary = Color(0xFF2A2000),
    secondaryContainer = IchuSeco,
    onSecondaryContainer = Color(0xFF3A2E00),

    tertiary = CieloPuna,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDE5F6),
    onTertiaryContainer = Color(0xFF06283C),

    background = ArenaPuna,
    onBackground = Color(0xFF221A15),
    surface = Color(0xFFFFFBF7),
    onSurface = Color(0xFF221A15),
    surfaceVariant = Color(0xFFF1E1D6),
    onSurfaceVariant = Color(0xFF52443C),
    outline = Color(0xFF85746A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB59D),
    onPrimary = Color(0xFF5E1600),
    primaryContainer = Color(0xFF852D14),
    onPrimaryContainer = Color(0xFFFFDBCF),

    secondary = Color(0xFFE5C465),
    onSecondary = Color(0xFF3D2F00),
    secondaryContainer = Color(0xFF584400),
    onSecondaryContainer = Color(0xFFFFE08B),

    tertiary = Color(0xFF9CCBEA),
    onTertiary = Color(0xFF00344E),
    tertiaryContainer = Color(0xFF124B6E),
    onTertiaryContainer = Color(0xFFCDE5F6),

    background = NocheProfunda,
    onBackground = Color(0xFFEDE0D8),
    surface = NocheAndina,
    onSurface = Color(0xFFEDE0D8),
    surfaceVariant = Color(0xFF3A2F29),
    onSurfaceVariant = Color(0xFFD6C4B9),
    outline = Color(0xFF9F8D82),
)

private val VizkaTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.15.sp,
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp,
    ),
)

@Composable
fun VizkaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view)
                .isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography = VizkaTypography,
        content = content,
    )
}
