package pe.vizka.app.service

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pe.vizka.app.VizkaApp
import pe.vizka.app.ble.BleStatus
import pe.vizka.app.ble.DeviceEvent
import pe.vizka.app.ble.StateMessage
import pe.vizka.app.domain.engine.CareEngine
import pe.vizka.app.domain.engine.DeviceSyncEngine
import pe.vizka.app.domain.engine.FeedEngine
import pe.vizka.app.domain.engine.FeedResult
import pe.vizka.app.domain.engine.FoodRules
import pe.vizka.app.domain.engine.SyncResult
import pe.vizka.app.domain.engine.XpEngine
import pe.vizka.app.domain.model.PetEvent
import pe.vizka.app.domain.model.PetState
import java.time.LocalDate

private const val TAG = "VizkaDevice"

/**
 * Tras el último bocado, lo que tarda en volver al estado real. Se cuenta desde
 * el ÚLTIMO: con el botón mantenido llegan varios por segundo y volver entre
 * uno y otro haría parpadear la pantalla.
 */
private const val CELEBRATION_MS = 6_000L

/** Margen tras conectar para que llegue la sincronización antes de juzgar. */
private const val SYNC_GRACE_MS = 1_500L

/**
 * Sin nada que contar, cada cuánto se le recuerda al dispositivo que la app
 * sigue ahí. Él corta el enlace tras 90 s mudo (lo da por huérfano): 30 s deja
 * margen para perder dos.
 */
private const val KEEPALIVE_MS = 30_000L

/**
 * Todo lo que el dispositivo pide a la app, haya paseo o no:
 *
 * - **Al conectarse**, le manda el estado actual. Sin esto, tras reiniciar la
 *   placa solo se ponía al día cuando el paseo mandaba su latido.
 * - **Botón de comer** (`feed`): un bocado; contesta `fed`, `no_food` o
 *   `level_up`. Con los dos últimos el dispositivo deja de repetir.
 * - **Bocados sin móvil** (`sync`): los guarda en el progreso real y confirma
 *   con `ack_seq`/`ack_bites`; hasta entonces el dispositivo los reenvía.
 * - **Caricia** (`pet`): solo se cuenta para Estadísticas. No da XP.
 * - **Latido**: si en 30 s no ha salido nada (sin paseo no sale nada), manda
 *   el estado. El dispositivo corta los enlaces mudos.
 *
 * Vive con la aplicación y no con el paseo: basta con que el dispositivo esté
 * conectado.
 */
class DeviceController(private val app: VizkaApp) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var backToNormal: Job? = null

    fun start() {
        scope.launch {
            // Uno detrás de otro, en orden: con el botón mantenido llegan
            // varios seguidos y cada respuesta debe salir tras la anterior.
            app.ble.events.collect { event ->
                when (event) {
                    DeviceEvent.Feed -> onFeed()
                    DeviceEvent.Pet -> app.history.recordPet(LocalDate.now())
                    is DeviceEvent.Sync -> onSync(event)
                }
            }
        }
        scope.launch {
            app.ble.status.collect { if (it == BleStatus.CONNECTED) sendSnapshot() }
        }
        scope.launch {
            while (true) {
                delay(KEEPALIVE_MS / 3)
                val quiet = System.currentTimeMillis() - app.ble.lastSentAtMs
                if (app.ble.status.value == BleStatus.CONNECTED && quiet >= KEEPALIVE_MS) {
                    app.ble.send(snapshot())
                }
            }
        }
    }

    // ── Estado ──────────────────────────────────────────────────────────────

    private fun realState() = MonitoringService.status.value?.state ?: PetState.IDLE

    /** El estado guardado, listo para el dispositivo. */
    private fun snapshot(state: PetState = realState(), event: PetEvent? = null,
                         ackSeq: Long? = null, ackBites: Int? = null): StateMessage {
        val s = app.progress.state.value
        val now = System.currentTimeMillis()
        return StateMessage(
            state = state,
            level = XpEngine.levelFor(s.totalXp),
            xp = s.totalXp,
            event = event,
            food = s.food,
            hungry = FoodRules.isHungry(s, now, app.settings.timeScale),
            ackSeq = ackSeq,
            ackBites = ackBites,
            health = CareEngine.health(s, now, app.settings.timeScale).wire,
        )
    }

    private suspend fun sendSnapshot() {
        // Un momento antes: nada más suscribirse, el dispositivo manda los
        // bocados que dio sin móvil. Si comió a tiempo, esos bocados deben
        // llegar ANTES de decidir si ha muerto de abandono.
        delay(SYNC_GRACE_MS)
        app.care.evaluate()
        Log.d(TAG, "conectado: se manda el estado actual")
        app.ble.send(snapshot())
    }

    // ── Botones de la app (plan B del botón y del sensor físicos) ──────────

    /**
     * «Dar de comer» desde la app: exactamente lo mismo que una pulsación del
     * botón del dispositivo. Devuelve qué pasó para que la pantalla lo diga.
     */
    fun feedFromApp(): FeedResult? = onFeed()

    /**
     * «Acariciar» desde la app: el dispositivo hace la misma reacción que al
     * tocar su sensor (corazones, balanceo, melodía) y cuenta en
     * Estadísticas. Como la caricia física, no da XP ni comida.
     */
    fun petFromApp() {
        app.history.recordPet(LocalDate.now())
        if (app.ble.status.value != BleStatus.CONNECTED) return
        scope.launch { app.ble.send(snapshot(event = PetEvent.PET)) }
    }

    // ── Botón de comer ──────────────────────────────────────────────────────

    private fun onFeed(): FeedResult? {
        val now = System.currentTimeMillis()
        var result: FeedResult? = null
        app.progress.update { prev -> FeedEngine.feed(prev, now).also { result = it }.state }
        val r = result ?: return null

        if (r.leveledUp) app.history.recordLevel(XpEngine.levelFor(r.state.totalXp), LocalDate.now())
        if (r.eaten > 0) app.care.evaluate(now)   // ha comido: retira avisos, reprograma
        Log.d(TAG, "comio=${r.eaten} xp=${r.state.totalXp} quedan=${r.state.food} evoluciona=${r.leveledUp}")

        when {
            r.leveledUp -> app.ble.send(snapshot(PetState.LEVEL_UP, PetEvent.LEVEL_UP))
            r.eaten > 0 -> app.ble.send(snapshot(PetState.HAPPY, PetEvent.FED))
            else -> {
                app.ble.send(snapshot(event = PetEvent.NO_FOOD))
                return r
            }
        }
        scheduleBackToNormal()
        return r
    }

    // ── Bocados sin móvil ───────────────────────────────────────────────────

    private fun onSync(sync: DeviceEvent.Sync) {
        val now = System.currentTimeMillis()
        var result: SyncResult? = null
        app.progress.update { prev ->
            DeviceSyncEngine.apply(prev, sync.seq, sync.bites, now).also { result = it }.state
        }
        val r = result ?: return
        // La fecha es la de hoy, no la del bocado: el dispositivo no tiene reloj.
        if (r.leveledUp) app.history.recordLevel(XpEngine.levelFor(r.state.totalXp), LocalDate.now())
        app.care.evaluate(now)
        Log.d(TAG, "sin movil: lote=${sync.seq} bocados=${sync.bites} nuevos=${r.eaten} " +
            "xp=${r.state.totalXp} quedan=${r.state.food}")

        // La confirmación lleva el estado de verdad: el dispositivo borra sus
        // pendientes y se queda con lo que dice la app. La evolución, si la
        // hubo, ya la celebró él.
        app.ble.send(snapshot(ackSeq = sync.seq, ackBites = sync.bites))
    }

    /**
     * El ánimo de una respuesta en el chat, unos segundos en el dispositivo:
     * decirle «te quiero» la pone contenta también en la pantalla física.
     */
    fun react(mood: PetState) {
        if (app.ble.status.value != BleStatus.CONNECTED || mood == realState()) return
        scope.launch {
            app.ble.send(snapshot(mood))
            scheduleBackToNormal()
        }
    }

    /**
     * Sin paseo en marcha nadie más le mandaría el estado real: sin esto se
     * quedaría celebrando para siempre.
     */
    private fun scheduleBackToNormal() {
        backToNormal?.cancel()
        backToNormal = scope.launch {
            delay(CELEBRATION_MS)
            app.ble.send(snapshot())
        }
    }
}
