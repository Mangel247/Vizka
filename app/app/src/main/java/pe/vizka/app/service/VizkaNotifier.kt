package pe.vizka.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import pe.vizka.app.MainActivity
import pe.vizka.app.domain.engine.NotifierMemory
import pe.vizka.app.domain.model.VizkaNotice

private const val CHANNEL_ACHIEVEMENTS = "vizka_logros"
private const val CHANNEL_NUDGES = "vizka_avisos"

// El 1 lo usa la notificación fija del servicio.
private const val ID_LEVEL_UP = 10
private const val ID_GOAL = 11
private const val ID_STREAK = 12
private const val ID_DISTRACTION = 20
private const val ID_STREAK_REMINDER = 21
private const val ID_CARE = 22

private const val PREFS = "vizka_notifier"
private const val KEY_NUDGED = "distraction_nudged"
private const val KEY_REMINDER_DAY = "streak_reminder_day"

/**
 * Publica los avisos puntuales que decide
 * [pe.vizka.app.domain.engine.NotificationPolicy].
 *
 * Usa dos canales, aparte del de la notificación fija del servicio, para que el
 * usuario pueda silenciar los avisos desde el sistema sin perder las
 * celebraciones, o al revés. Cada tipo tiene su propio identificador: una
 * evolución no debe tapar la meta cumplida en la misma vuelta.
 *
 * La memoria de la política se guarda en disco: si el sistema reinicia el
 * servicio, no debe repetir el recordatorio de racha del mismo día.
 */
class VizkaNotifier(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun createChannels() {
        manager?.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_ACHIEVEMENTS,
                    "Logros",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "Evoluciones, meta diaria cumplida y rachas" },
                NotificationChannel(
                    CHANNEL_NUDGES,
                    "Avisos",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "Distracción prolongada y racha pendiente" },
            )
        )
    }

    var memory: NotifierMemory
        get() = NotifierMemory(
            distractionNudged = prefs.getBoolean(KEY_NUDGED, false),
            streakReminderDay = prefs.getString(KEY_REMINDER_DAY, "").orEmpty(),
        )
        set(m) = prefs.edit()
            .putBoolean(KEY_NUDGED, m.distractionNudged)
            .putString(KEY_REMINDER_DAY, m.streakReminderDay)
            .apply()

    fun post(notice: VizkaNotice) {
        val (channel, id) = when (notice) {
            is VizkaNotice.LevelUp -> CHANNEL_ACHIEVEMENTS to ID_LEVEL_UP
            is VizkaNotice.GoalReached -> CHANNEL_ACHIEVEMENTS to ID_GOAL
            is VizkaNotice.Streak -> CHANNEL_ACHIEVEMENTS to ID_STREAK
            is VizkaNotice.Distraction -> CHANNEL_NUDGES to ID_DISTRACTION
            is VizkaNotice.StreakReminder -> CHANNEL_NUDGES to ID_STREAK_REMINDER
            // Un solo identificador: cada etapa sustituye a la anterior.
            is VizkaNotice.Care -> CHANNEL_NUDGES to ID_CARE
        }
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, channel)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Sin el permiso POST_NOTIFICATIONS (Android 13+) el sistema la
        // descarta en silencio; aquí no hay nada más que hacer.
        runCatching { manager?.notify(id, notification) }
    }

    /** Retira el aviso de salud: ya ha comido. */
    fun cancelCare() {
        manager?.cancel(ID_CARE)
    }

    /** Retira el aviso de distracción: el usuario ya volvió a estudiar. */
    fun cancelDistraction() {
        manager?.cancel(ID_DISTRACTION)
    }

    companion object {
        /** ¿El sistema deja mostrar notificaciones a la app? */
        fun enabled(context: Context): Boolean =
            context.getSystemService(NotificationManager::class.java)
                ?.areNotificationsEnabled() == true
    }
}
