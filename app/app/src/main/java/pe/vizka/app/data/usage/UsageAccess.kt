package pe.vizka.app.data.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings

/** Una app que pasó a primer plano, con el instante en que ocurrió. */
data class ForegroundEvent(
    val packageName: String,
    val timestampMs: Long,
)

/**
 * Acceso a las estadísticas de uso del sistema.
 *
 * `PACKAGE_USAGE_STATS` **no es un permiso normal**: no se puede pedir con un
 * diálogo. El usuario tiene que concederlo a mano en una pantalla de Ajustes,
 * y la única forma de saber si lo tenemos es preguntar a [AppOpsManager].
 *
 * Toda la interacción con el sistema operativo queda encerrada aquí; la lógica
 * de clasificación y de estado vive en `domain`, sin dependencias de Android.
 */
class UsageAccess(private val context: Context) {

    /**
     * ¿Nos han concedido el acceso a estadísticas de uso?
     *
     * Hay que comprobarlo cada vez: el usuario puede revocarlo en cualquier
     * momento desde Ajustes, sin que la app se entere.
     */
    fun hasPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Pantalla de Ajustes donde el usuario concede el acceso. */
    fun settingsIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Paquetes que actúan como pantalla de inicio.
     *
     * Hay que excluirlos: al salir de una app siempre se pasa por el lanzador,
     * así que sin filtrarlo "la última app usada" sería siempre él y nunca la
     * app que realmente interesa.
     */
    fun launcherPackages(): Set<String> = runCatching {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager
            .queryIntentActivities(home, 0)
            .map { it.activityInfo.packageName }
            .toSet()
    }.getOrDefault(emptySet())

    /** Paquetes que nunca deben contar como "la app que estoy usando". */
    fun defaultIgnoreSet(): Set<String> = launcherPackages() + context.packageName

    /**
     * Eventos de paso a primer plano dentro de la ventana indicada, del más
     * reciente al más antiguo.
     *
     * Android no ofrece un "dime qué hay ahora en pantalla": hay que pedir el
     * flujo de eventos de una ventana temporal y recorrerlo.
     *
     * @param lookbackMs cuánto retroceder.
     * @param ignore paquetes a descartar.
     * @param limit cuántos devolver como máximo.
     */
    fun recentForegroundEvents(
        lookbackMs: Long = 10 * 60_000L,
        ignore: Set<String> = emptySet(),
        limit: Int = 8,
    ): List<ForegroundEvent> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()

        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - lookbackMs, end)
        val event = UsageEvents.Event()
        val collected = mutableListOf<ForegroundEvent>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            // MOVE_TO_FOREGROUND y ACTIVITY_RESUMED son el mismo valor (1);
            // usamos esta constante porque existe desde API 21.
            @Suppress("DEPRECATION")
            if (event.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) continue
            if (event.packageName in ignore) continue
            // Una misma app genera varios eventos seguidos al navegar entre sus
            // pantallas; nos quedamos solo con el cambio real de aplicación.
            if (collected.lastOrNull()?.packageName == event.packageName) continue
            collected += ForegroundEvent(event.packageName, event.timeStamp)
        }
        return collected.asReversed().take(limit)
    }

    /** Última aplicación que estuvo en primer plano, descartando [ignore]. */
    fun lastForegroundPackage(
        lookbackMs: Long = 60_000L,
        ignore: Set<String> = emptySet(),
    ): String? = recentForegroundEvents(lookbackMs, ignore, limit = 1)
        .firstOrNull()?.packageName

    /** Nombre legible de una app, para mostrarlo en la interfaz. */
    fun appLabel(packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)
}
