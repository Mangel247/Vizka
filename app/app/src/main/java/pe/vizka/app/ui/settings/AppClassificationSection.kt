package pe.vizka.app.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.vizka.app.VizkaApp
import pe.vizka.app.data.usage.InstalledApp
import pe.vizka.app.data.usage.InstalledApps
import pe.vizka.app.domain.engine.AppClassifier
import pe.vizka.app.domain.model.AppCategory

/**
 * Clasificación de aplicaciones.
 *
 * Es la pieza que hace que el sistema funcione para un usuario real: el
 * catálogo por defecto solo conoce una treintena de apps, y sin poder
 * corregirlo alguien podría estudiar dos horas y ver cero minutos enfocados.
 */
@Composable
fun AppClassificationSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember { VizkaApp.from(context).settings }
    val overrides by settings.overrides.collectAsStateWithLifecycle()

    var filtro by remember { mutableStateOf("") }

    // Listar apps con sus iconos es lento: fuera del hilo principal.
    val apps by produceState(initialValue = emptyList<InstalledApp>()) {
        value = withContext(Dispatchers.IO) { InstalledApps(context).list() }
    }

    val clasificador = remember(overrides) {
        AppClassifier(overrides = overrides, ownPackage = context.packageName)
    }

    val visibles = remember(apps, filtro) {
        if (filtro.isBlank()) apps
        else apps.filter { it.label.contains(filtro, ignoreCase = true) }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Clasificar aplicaciones", style = MaterialTheme.typography.titleMedium)
        Text(
            "Vizka ya reconoce las apps más comunes. Corrige aquí las que no acierte: " +
                "tu criterio siempre manda sobre el catálogo.",
            style = MaterialTheme.typography.bodySmall,
        )

        OutlinedTextField(
            value = filtro,
            onValueChange = { filtro = it },
            singleLine = true,
            label = { Text("Buscar app") },
            modifier = Modifier.fillMaxWidth(),
        )

        if (apps.isEmpty()) {
            Text("Cargando aplicaciones…", style = MaterialTheme.typography.bodySmall)
            return@Column
        }

        // Altura fija: va dentro de una pantalla desplazable.
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .height(420.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(visibles, key = { it.packageName }) { app ->
                FilaApp(
                    app = app,
                    actual = clasificador.categorize(app.packageName),
                    esManual = overrides.containsKey(app.packageName),
                    onSelect = { cat -> settings.setCategory(app.packageName, cat) },
                )
            }
        }
    }
}

@Composable
private fun FilaApp(
    app: InstalledApp,
    actual: AppCategory,
    esManual: Boolean,
    onSelect: (AppCategory?) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            app.icon?.let { d ->
                val bmp = remember(app.packageName) { d.toBitmap(48, 48).asImageBitmap() }
                Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(36.dp))
            }

            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.bodyMedium)
                if (!esManual) {
                    Text("por defecto", style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Categoria("📚", AppCategory.STUDY, actual, onSelect)
                Categoria("📱", AppCategory.DISTRACTION, actual, onSelect)
                Categoria("➖", AppCategory.NEUTRAL, actual, onSelect)
            }
        }
    }
}

@Composable
private fun Categoria(
    icono: String,
    categoria: AppCategory,
    actual: AppCategory,
    onSelect: (AppCategory?) -> Unit,
) {
    FilterChip(
        selected = actual == categoria,
        // Volver a pulsar la categoria activa devuelve la app al catalogo.
        onClick = { onSelect(if (actual == categoria) null else categoria) },
        label = { Text(icono) },
    )
}
