package pe.vizka.app.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pe.vizka.app.VizkaApp
import pe.vizka.app.domain.engine.CareEngine
import pe.vizka.app.domain.engine.ChatAction
import pe.vizka.app.domain.engine.ChatEngine
import pe.vizka.app.domain.engine.ChatReply
import pe.vizka.app.domain.engine.FoodRules
import pe.vizka.app.domain.engine.PetSnapshot
import pe.vizka.app.domain.engine.XpEngine
import pe.vizka.app.domain.model.PetState
import java.time.LocalTime
import kotlin.random.Random

/** Una línea de la conversación. */
data class ChatLine(val fromPet: Boolean, val text: String)

/** Cuántas líneas se guardan: es una charla, no un historial. */
private const val MAX_LINES = 60

/**
 * La conversación con la mascota: arma su estado real, le pide la respuesta a
 * [ChatEngine] y hace que el dispositivo reaccione con el ánimo de la frase.
 *
 * Vive con la aplicación para que la charla no se borre al cambiar de pestaña;
 * no se guarda en disco.
 */
class ChatController(private val app: VizkaApp) {

    private val _lines = MutableStateFlow(
        listOf(ChatLine(true, "¡Hola! Pregúntame cómo estoy, si tengo hambre o cuánto has estudiado hoy."))
    )
    val lines: StateFlow<List<ChatLine>> = _lines.asStateFlow()

    fun send(text: String): ChatReply? {
        val clean = text.trim()
        if (clean.isEmpty()) return null

        val reply = ChatEngine.reply(clean, snapshot(), Random.nextInt(1000))
        _lines.value = (_lines.value + ChatLine(false, clean) + ChatLine(true, reply.text)).takeLast(MAX_LINES)

        if (reply.action == ChatAction.START_WALK && !MonitoringService.running.value) {
            MonitoringService.start(app)
        }
        app.device.react(reply.mood)
        return reply
    }

    private fun snapshot(): PetSnapshot {
        val s = app.progress.state.value
        val monitor = MonitoringService.status.value
        val walking = MonitoringService.running.value
        val now = System.currentTimeMillis()
        val scale = app.settings.timeScale
        return PetSnapshot(
            name = app.settings.displayName(),
            state = if (walking) monitor?.state ?: PetState.IDLE else PetState.IDLE,
            level = XpEngine.levelFor(s.totalXp),
            xp = s.totalXp,
            food = s.food,
            hungry = FoodRules.isHungry(s, now, scale),
            health = CareEngine.health(s, now, scale),
            focusedToday = s.focusedMinutesToday,
            goalMinutes = app.progress.dailyGoalMinutes,
            streakDays = s.streakDays,
            walking = walking,
            distractionMinutes = if (walking) monitor?.distractionMinutes ?: 0 else 0,
            hour = LocalTime.now().hour,
        )
    }
}
