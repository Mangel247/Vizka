package pe.vizka.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.vizka.app.ble.VizkaBleClient
import pe.vizka.app.ui.chat.ChatScreen
import pe.vizka.app.ui.onboarding.OnboardingScreen
import pe.vizka.app.ui.pet.PetScreen
import pe.vizka.app.ui.settings.PetPreviewSection
import pe.vizka.app.ui.settings.SettingsScreen
import pe.vizka.app.ui.stats.StatsScreen
import pe.vizka.app.ui.theme.VizkaTheme

class MainActivity : ComponentActivity() {

    private lateinit var ble: VizkaBleClient

    /** Permisos en tiempo de ejecución. Cambian bastante entre versiones. */
    private val requiredPermissions: Array<String>
        get() = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            // Sin este permiso el servicio arranca igual, pero su notificación
            // no se ve, y el usuario no sabría que está siendo observado.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            // Basta con los de Bluetooth: si falta el de notificaciones se puede
            // conectar igual, solo se pierde la notificación del servicio.
            val bluetoothOk = granted.filterKeys { it != Manifest.permission.POST_NOTIFICATIONS }
                .values.all { it }
            if (bluetoothOk) ble.connect()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Instancia compartida con el servicio: BLE solo admite una conexion.
        ble = VizkaApp.from(this).ble

        setContent {
            VizkaTheme {
                val settings = remember { VizkaApp.from(this).settings }
                var onboarded by remember { mutableStateOf(settings.onboardingDone) }

                if (!onboarded) {
                    OnboardingScreen(onFinish = { onboarded = true })
                } else {
                    VizkaTabs(
                        ble = ble,
                        onConnect = { permissionLauncher.launch(requiredPermissions) },
                    )
                }
            }
        }
    }

    // Ojo: NO se desconecta el BLE al cerrar la pantalla. El cliente es
    // compartido con MonitoringService, que debe seguir enviando estados
    // aunque la interfaz no esté visible — que es justamente el caso de uso.
    // Para cortar la conexión está el botón "Desconectar".
}

private enum class Pestana(val etiqueta: String, val icono: String) {
    MASCOTA("Mascota", "🦫"),
    HABLAR("Hablar", "💬"),
    ESTADISTICAS("Estadísticas", "📊"),
    AJUSTES("Ajustes", "⚙️"),
}

@Composable
private fun VizkaTabs(ble: VizkaBleClient, onConnect: () -> Unit) {
    var pestana by remember { mutableIntStateOf(0) }
    val pestanas = Pestana.entries

    Scaffold(
        bottomBar = {
            NavigationBar {
                pestanas.forEachIndexed { i, p ->
                    NavigationBarItem(
                        selected = pestana == i,
                        onClick = { pestana = i },
                        icon = { Text(p.icono) },
                        label = { Text(p.etiqueta) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier
            .fillMaxSize()
            .padding(padding)

        when (pestanas[pestana]) {
            Pestana.MASCOTA -> PetScreen(onConnect = onConnect, modifier = modifier)
            Pestana.HABLAR -> ChatScreen(modifier = modifier)
            Pestana.ESTADISTICAS -> StatsScreen(modifier = modifier)
            Pestana.AJUSTES -> SettingsScreen(
                devTools = { BleDevTools(ble) },
                modifier = modifier,
            )
        }
    }
}

/**
 * Envío manual de estados y registro del enlace.
 *
 * Vive escondido en Ajustes: es imprescindible para depurar, pero enseñarlo en
 * la pantalla principal haría parecer el producto una herramienta de pruebas.
 */
@Composable
private fun BleDevTools(ble: VizkaBleClient) {
    val log by ble.log.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Sustituye a la antigua rejilla de botones "enviar estado a mano":
        // hace lo mismo, pero enseñando la mascota y permitiendo elegir etapa.
        PetPreviewSection(ble)

        Text("Registro BLE", style = MaterialTheme.typography.titleMedium)
        Card(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            LazyColumn(Modifier.padding(8.dp)) {
                items(log.reversed()) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}
