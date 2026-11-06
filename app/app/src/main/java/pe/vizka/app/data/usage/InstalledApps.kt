package pe.vizka.app.data.usage

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable

/** Una app instalada, con lo necesario para mostrarla y clasificarla. */
data class InstalledApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
)

/**
 * Lista las aplicaciones que el usuario puede abrir.
 *
 * Se filtran por el intent LAUNCHER en lugar de listar todos los paquetes: al
 * usuario no le sirve de nada clasificar servicios del sistema que nunca ve.
 */
class InstalledApps(private val context: Context) {

    fun list(excludeSelf: Boolean = true): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        return pm.queryIntentActivities(intent, 0)
            .asSequence()
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filterNot { excludeSelf && it.packageName == context.packageName }
            .map {
                InstalledApp(
                    packageName = it.packageName,
                    label = runCatching { pm.getApplicationLabel(it).toString() }
                        .getOrDefault(it.packageName),
                    icon = runCatching { pm.getApplicationIcon(it) }.getOrNull(),
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }
}
