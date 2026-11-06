package pe.vizka.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pe.vizka.app.MainActivity
import pe.vizka.app.VizkaApp
import pe.vizka.app.ble.StateMessage
import pe.vizka.app.data.progress.ProgressRepository
import pe.vizka.app.domain.engine.StateMessages
import java.time.LocalDate
import java.time.LocalTime
import pe.vizka.app.data.usage.UsageAccess
import pe.vizka.app.domain.engine.AppClassifier
import pe.vizka.app.domain.engine.FoodRules
import pe.vizka.app.domain.engine.Health
import pe.vizka.app.domain.engine.ForegroundTracker
import pe.vizka.app.domain.engine.ProgressUpdate
import pe.vizka.app.domain.engine.NotificationInput
import pe.vizka.app.domain.engine.NotificationPolicy
import pe.vizka.app.domain.engine.SessionAccumulator
import pe.vizka.app.domain.engine.ProgressEngine
import pe.vizka.app.domain.engine.SessionSnapshot
import pe.vizka.app.domain.engine.StateEngine
import pe.vizka.app.domain.engine.XpEngine
import pe.vizka.app.domain.model.AppCategory
import pe.vizka.app.domain.model.PetState
import pe.vizka.app.widget.VizkaWidget

private const val TAG = "VizkaMonitor"
private const val CHANNEL_ID = "vizka_monitoring"
private const val NOTIFICATION_ID = 1

/** Cada cuánto se consulta qué app está en primer plano. */
private const val SAMPLE_INTERVAL_MS = 15_000L

/** Latido: aunque el estado no cambie, se reenvía cada 30 s (ver protocolo). */
private const val HEARTBEAT_MS = 30_000L

/** Ventana para la primera lectura: hay que averiguar en qué app estamos ya. */
private const val INITIAL_LOOKBACK_MS = 4 * 60 * 60_000L

/** Ventana en lecturas sucesivas: basta con detectar cambios recientes. */
private const val RECENT_LOOKBACK_MS = 2 * 60_000L

/**
 * Servicio que observa el uso del teléfono y mantiene informada a la mascota.
 *
 * Es un *foreground service* porque Android no permite muestrear en segundo
 * plano de forma continua sin una notificación visible: el usuario tiene
 * derecho a saber que algo está observando su actividad, y en este proyecto
 * esa transparencia es además un requisito de diseño.
 *
 * Ciclo de trabajo, cada [SAMPLE_INTERVAL_MS]:
 *  1. Leer la app en primer plano y clasificarla.
 *  2. Acumular tiempo sin distracción / distraído.
 *  3. Pedir una decisión al [StateEngine] (función pura).
 *  4. Enviar por BLE si el estado cambió o si toca latido.
 */
class MonitoringService : Service() {

    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var usage: UsageAccess
    private lateinit var notifier: VizkaNotifier
    private val accumulator = SessionAccumulator(maxGapMs = SAMPLE_INTERVAL_MS * 4)
    private val tracker = ForegroundTracker()

    private var lastSent: StateMessage? = null
    private var lastSentAtMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        usage = UsageAccess(applicationContext)
        notifier = VizkaNotifier(applicationContext)
        createChannel()
        notifier.createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification("Iniciando…"))
        if (job == null) job = scope.launch { monitorLoop() }

        // START_STICKY: si el sistema mata el servicio por memoria, que lo
        // reinicie. En MIUI no siempre se respeta; ver docs/servicio-segundo-plano.md
        return START_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        job = null
        scope.cancel()
        _running.value = false
        super.onDestroy()
    }

    // ── Bucle de muestreo ───────────────────────────────────────────────────

    private suspend fun monitorLoop() {
        _running.value = true
        val app = VizkaApp.from(applicationContext)
        val ble = app.ble
        val progress = app.progress
        val history = app.history
        val settings = app.settings
        val power = getSystemService(PowerManager::class.java)
        var firstSample = true

        // Los minutos de hoy viven en disco: si el servicio se reinicia a mitad
        // del día (actualización, el sistema lo mata), se retoman donde iban.
        var currentDay = ProgressRepository.today()
        if (progress.state.value.lastDay == currentDay) {
            accumulator.restore(progress.state.value.focusedMinutesToday)
        }

        while (true) {
            val now = System.currentTimeMillis()
            val screenOn = power?.isInteractive != false

            // No se filtra nada aquí a propósito: queremos la app REAL en
            // primer plano. Si es el lanzador o la propia Vizka, el
            // clasificador ya las trata como neutras, que es lo correcto.
            val currentPackage = when {
                !usage.hasPermission() -> null
                !screenOn -> {
                    // Pantalla apagada: no está usando nada. El teléfono
                    // olvidado sobre la mesa no es procrastinar.
                    tracker.clear()
                    null
                }
                else -> {
                    // Ventana amplia en la primera muestra para saber ya en qué
                    // app estamos; luego corta, porque el tracker recuerda.
                    val window = if (firstSample) INITIAL_LOOKBACK_MS else RECENT_LOOKBACK_MS
                    tracker.update(usage.lastForegroundPackage(lookbackMs = window))
                }
            }
            firstSample = false

            // El clasificador se reconstruye en cada vuelta porque el usuario
            // puede recategorizar una app en cualquier momento desde Ajustes.
            val classifier = AppClassifier(
                overrides = settings.overrides.value,
                ownPackage = packageName,
            )
            val category = currentPackage
                ?.let { classifier.categorize(it) }
                ?: AppCategory.NEUTRAL

            // A medianoche el paseo sigue, pero el día empieza de cero. Sin
            // esto, el progreso recibía los minutos de ayer como de hoy y los
            // volvía a premiar.
            val today = ProgressRepository.today()
            if (today != currentDay) {
                accumulator.resetDaily()
                currentDay = today
            }

            // Modo demostración: el tiempo corre ×15, ×60 o ×120 para enseñar la
            // evolución completa ante el jurado sin esperar días.
            accumulator.sample(category, now, screenOn, settings.timeScale)

            // El progreso decide comida, bonus, nivel y eventos; el motor de
            // estado solo traduce la situacion a una emocion. La escritura es
            // atomica: el boton de alimentar puede estar escribiendo a la vez.
            var computed: ProgressUpdate? = null
            progress.update { prev ->
                ProgressEngine.update(
                    previous = prev,
                    focusedMinutesToday = accumulator.focusedMinutes,
                    dailyGoalMinutes = progress.dailyGoalMinutes,
                    today = today,
                    nowMs = now,
                    // En demo los dias no se aceleran: con tope, la evolucion
                    // completa seria imposible de ensenar.
                    dailyFoodCap = if (settings.timeScale > 1) null else FoodRules.DAILY_CAP,
                ).also { computed = it }.state
            }
            val update = computed!!
            // Salud y muerte por abandono: si ha muerto, el progreso ya es el
            // del huevo nuevo y hay que releerlo.
            val health = app.care.evaluate(now)
            val progressNow = progress.state.value
            val level = XpEngine.levelFor(progressNow.totalXp)
            val hungry = FoodRules.isHungry(progressNow, now, settings.timeScale)

            val hoy = LocalDate.now()
            history.recordDay(hoy, update.state.focusedMinutesToday)
            if (update.leveledUp) history.recordLevel(level, hoy)

            val snapshot = SessionSnapshot(
                // La sesión es "activa" mientras el servicio corre. El horario
                // configurable llega con la pantalla de ajustes (Fase 5).
                sessionActive = true,
                foregroundCategory = category,
                continuousDistractionMinutes = accumulator.continuousDistractionMinutes,
                focusedMinutesToday = accumulator.focusedMinutes,
                dailyGoalMinutes = progress.dailyGoalMinutes,
                // La celebracion la controla el progreso, que es quien sabe si
                // la meta de HOY ya se premio.
                goalAlreadyCelebrated = update.state.goalAwardedToday && !update.goalJustReached,
                streakPending = update.streakJustAwarded,
                leveledUp = update.leveledUp,
            )

            val raw = StateEngine.decide(snapshot)
            val decision = raw.copy(
                state = StateEngine.withHealth(StateEngine.withHunger(raw.state, hungry), health),
            )

            // Avisos puntuales: la política decide, el notificador publica.
            val notices = NotificationPolicy.decide(
                input = NotificationInput(
                    petName = settings.displayName(),
                    leveledUp = update.leveledUp,
                    level = level,
                    goalJustReached = update.goalJustReached,
                    goalReachedToday = update.state.goalAwardedToday,
                    streakJustAwarded = update.streakJustAwarded,
                    streakDays = update.state.streakDays,
                    focusedMinutesToday = update.state.focusedMinutesToday,
                    dailyGoalMinutes = progress.dailyGoalMinutes,
                    continuousDistractionMinutes = accumulator.continuousDistractionMinutes,
                    hourOfDay = LocalTime.now().hour,
                    today = hoy.toString(),
                ),
                memory = notifier.memory,
                prefs = settings.notificationPrefs.value,
            )
            notices.post.forEach(notifier::post)
            if (notices.cancelDistraction) notifier.cancelDistraction()
            notifier.memory = notices.memory

            val message = StateMessage(
                state = decision.state,
                level = level,
                xp = progressNow.totalXp,
                event = decision.event,
                food = progressNow.food,
                hungry = hungry,
                health = health.wire,
            )
            // Tambien cuenta como cambio que entre comida o llegue el hambre:
            // el contador del dispositivo no puede esperar al latido.
            val changed = message.copy(event = null) != lastSent?.copy(event = null)
            val heartbeatDue = now - lastSentAtMs >= HEARTBEAT_MS

            if (changed || heartbeatDue) {
                val sent = ble.send(message)
                Log.d(TAG, "estado=${decision.state} app=$currentPackage cat=$category " +
                    "enf=${accumulator.focusedMinutes}m dist=${accumulator.continuousDistractionMinutes}m " +
                    "comida=${progressNow.food} salud=$health enviado=$sent")
                lastSent = message
                lastSentAtMs = now
            }

            _status.value = MonitorStatus(
                state = decision.state,
                category = category,
                appLabel = currentPackage?.let { usage.appLabel(it) },
                focusedMinutes = accumulator.focusedMinutes,
                distractionMinutes = accumulator.continuousDistractionMinutes,
                level = level,
                totalXp = progressNow.totalXp,
                streakDays = progressNow.streakDays,
                food = progressNow.food,
                hungry = hungry,
                health = health,
            )
            updateNotification(decision.state, accumulator.focusedMinutes, level)
            if (changed) VizkaWidget.refresh(applicationContext)

            delay(SAMPLE_INTERVAL_MS)
        }
    }

    // ── Notificación ────────────────────────────────────────────────────────

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Monitoreo de estudio",
            // BAJA a propósito: informa, no interrumpe. Vizka no debe convertirse
            // en otra fuente de notificaciones molestas.
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Muestra que Vizka está acompañando tu sesión de estudio"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Vizka te acompaña")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(state: PetState, focusedMinutes: Int, level: Int) {
        val nombre = VizkaApp.from(applicationContext).settings.displayName()
        val text = StateMessages.title(state, nombre) +
            " · ${XpEngine.LEVEL_NAMES[level]} · $focusedMinutes min"
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(text))
    }

    companion object {
        const val ACTION_STOP = "pe.vizka.app.STOP_MONITORING"

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        private val _status = MutableStateFlow<MonitorStatus?>(null)
        val status: StateFlow<MonitorStatus?> = _status.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, MonitoringService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, MonitoringService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}

/** Instantánea de lo que el servicio está observando, para pintarla en la UI. */
data class MonitorStatus(
    val state: PetState,
    val category: AppCategory,
    val focusedMinutes: Int,
    val distractionMinutes: Int,
    val level: Int,
    val totalXp: Int,
    val streakDays: Int,
    val appLabel: String? = null,
    val food: Int = 0,
    val hungry: Boolean = false,
    val health: Health = Health.OK,
)
