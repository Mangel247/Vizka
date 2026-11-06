package pe.vizka.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast

/**
 * Apertura de pantallas de ajustes del sistema.
 *
 * Lanzar un intent de ajustes **nunca es seguro**: la acción puede no existir
 * en esa versión de Android, o el fabricante puede haberla quitado. Cada
 * fabricante además mueve estas pantallas de sitio. Por eso aquí siempre se
 * prueba una cadena de alternativas y jamás se deja escapar la excepción: que
 * un botón de ayuda cierre la aplicación es peor que no tener el botón.
 */
object PowerSettings {

    /**
     * Lleva al usuario a la exclusión de optimización de batería.
     *
     * Se intentan varias pantallas de más específica a más genérica:
     *  1. La lista de optimización de batería (sin URI: no admite uno).
     *  2. Los ajustes de la propia app, desde donde se puede llegar a mano.
     *  3. Los ajustes generales del sistema.
     */
    fun openBatteryOptimization(context: Context) {
        val candidates = listOf(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", context.packageName, null)),
            Intent(Settings.ACTION_SETTINGS),
        )
        if (!launchFirstAvailable(context, candidates)) {
            Toast.makeText(
                context,
                "Abre Ajustes › Batería y permite que Vizka funcione en segundo plano",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    /** Ajustes de la aplicación, útiles en capas como MIUI para el inicio automático. */
    fun openAppDetails(context: Context) {
        launchFirstAvailable(
            context,
            listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null)),
                Intent(Settings.ACTION_SETTINGS),
            ),
        )
    }

    /** Ajustes de notificaciones de la app, con los ajustes de la app como respaldo. */
    fun openNotificationSettings(context: Context) {
        launchFirstAvailable(
            context,
            listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null)),
                Intent(Settings.ACTION_SETTINGS),
            ),
        )
    }

    private fun launchFirstAvailable(context: Context, intents: List<Intent>): Boolean {
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
                // Esta pantalla no existe aqui: probamos la siguiente.
            } catch (_: SecurityException) {
                // Algunos fabricantes la protegen: idem.
            }
        }
        return false
    }
}
