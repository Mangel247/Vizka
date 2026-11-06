package pe.vizka.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import pe.vizka.app.VizkaApp
import pe.vizka.app.ble.StateMessage
import pe.vizka.app.domain.engine.CareEngine
import pe.vizka.app.domain.engine.CareNotices
import pe.vizka.app.domain.engine.DeathResult
import pe.vizka.app.domain.engine.Health
import pe.vizka.app.domain.engine.ProgressState
import pe.vizka.app.domain.model.PetEvent
import pe.vizka.app.domain.model.PetState
import java.time.LocalDate

private const val TAG = "VizkaCare"
private const val PREFS = "vizka_care"
private const val KEY_SINCE = "warned_since"
private const val KEY_STAGE = "warned_stage"

/**
 * Salud y muerte por abandono ([CareEngine]) en el mundo real: guarda la
 * muerte, avisa y programa el siguiente aviso.
 *
 * Se evalúa en cada ocasión que hay: al abrir la app, en cada vuelta del
 * paseo, al comer o sincronizar con el dispositivo, y con una alarma en el
 * instante exacto en que empeora. La alarma es la importante: quien la está
 * descuidando probablemente no abre la app, y sin ella la muerte llegaría sin
 * aviso.
 */
class CareController(private val app: VizkaApp) {

    private val notifier = VizkaNotifier(app).apply { createChannels() }
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Evalúa la salud ahora, procesa la muerte si toca, y devuelve la salud. */
    @Synchronized
    fun evaluate(now: Long = System.currentTimeMillis()): Health {
        val scale = app.settings.timeScale
        var death: DeathResult? = null
        val state = app.progress.update { prev ->
            val withClocks = CareEngine.ensureClocks(prev, now)
            CareEngine.checkDeath(
                withClocks, now, scale, app.settings.displayName(), LocalDate.now().toString(),
            ).also { death = it }?.state ?: withClocks
        }

        death?.let { d ->
            Log.d(TAG, "murio: ${d.memorial}")
            app.history.recordDeath(d.memorial)
            notifier.post(CareNotices.died(d.memorial))
            prefs.edit().clear().apply()
            // Despedida en el dispositivo y, con el mismo mensaje, el huevo nuevo.
            app.ble.send(
                StateMessage(
                    state = PetState.IDLE, level = 0, xp = 0, event = PetEvent.DIED,
                    food = 0, hungry = false, health = Health.OK.wire,
                )
            )
            schedule(state, now, scale)
            return Health.OK
        }

        val health = CareEngine.health(state, now, scale)
        warnIfWorse(state, health)
        schedule(state, now, scale)
        return health
    }

    /** Un aviso por etapa y por periodo sin comer; comer abre un periodo nuevo. */
    private fun warnIfWorse(state: ProgressState, health: Health) {
        val since = CareEngine.careSince(state) ?: -1L
        var warned = prefs.getInt(KEY_STAGE, 0)
        if (prefs.getLong(KEY_SINCE, -2L) != since) {
            // Ha comido (o acaba de nacer): el aviso anterior ya no es verdad.
            if (warned > 0) notifier.cancelCare()
            warned = 0
            prefs.edit().putLong(KEY_SINCE, since).putInt(KEY_STAGE, 0).apply()
        }
        if (health.ordinal > warned) {
            CareNotices.forStage(health, app.settings.displayName())?.let(notifier::post)
            prefs.edit().putInt(KEY_STAGE, health.ordinal).apply()
        }
    }

    /** Alarma en el próximo empeoramiento; ninguna si no puede empeorar. */
    private fun schedule(state: ProgressState, now: Long, scale: Int) {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            app, 0, Intent(app, CareAlarmReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val at = CareEngine.nextChangeAt(state, now, scale)
        if (at == null) {
            am.cancel(pi)
            return
        }
        // Inexacta a propósito: no pide permisos especiales, y unos minutos de
        // retraso en un aviso de días no importan. «WhileIdle» la hace sonar
        // también con el móvil en reposo profundo.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}

/** Despierta a [CareController] cuando la salud empeora, con la app cerrada. */
class CareAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        VizkaApp.from(context).care.evaluate()
    }
}
