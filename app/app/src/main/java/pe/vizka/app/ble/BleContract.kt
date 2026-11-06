package pe.vizka.app.ble

import pe.vizka.app.domain.model.PetEvent
import pe.vizka.app.domain.model.PetState
import java.util.UUID

/**
 * Contrato BLE con el dispositivo Vizka.
 *
 * Estos valores DEBEN coincidir con `firmware/include/config.h` y con
 * `docs/protocolo-ble.md`, que es la fuente única de verdad.
 */
object BleContract {
    const val DEVICE_NAME = "Vizka"

    val SERVICE_UUID: UUID = UUID.fromString("8e7a1000-0b1c-4f2a-9c3d-1a2b3c4d5e6f")
    val CHAR_STATE_UUID: UUID = UUID.fromString("8e7a1001-0b1c-4f2a-9c3d-1a2b3c4d5e6f")
    val CHAR_EVENT_UUID: UUID = UUID.fromString("8e7a1002-0b1c-4f2a-9c3d-1a2b3c4d5e6f")
    /** Voz de la mascota (WRITE sin respuesta). Solo con altavoz: la OLED no la tiene. */
    val CHAR_VOICE_UUID: UUID = UUID.fromString("8e7a1003-0b1c-4f2a-9c3d-1a2b3c4d5e6f")
}

/**
 * Mensaje que la app envía al dispositivo.
 *
 * Los tipos vienen del dominio (`domain.model`): así el compilador impide
 * enviar un estado o un evento que el firmware no reconozca.
 */
data class StateMessage(
    val state: PetState,
    val level: Int? = null,
    val xp: Int? = null,
    val event: PetEvent? = null,
    /** Comida guardada, para el contador del dispositivo. */
    val food: Int? = null,
    /** Tiene hambre: el dispositivo lo muestra con un indicador. */
    val hungry: Boolean? = null,
    /** Confirma que se guardó el lote de bocados sin móvil con este número. */
    val ackSeq: Long? = null,
    /** Cuántos bocados de ese lote quedan guardados. */
    val ackBites: Int? = null,
    /** Salud: 0 bien, 1 débil, 2 muy débil (ver [pe.vizka.app.domain.engine.Health]). */
    val health: Int? = null,
) {
    /**
     * Serializa a JSON a mano: el mensaje tiene pocos campos planos y así
     * evitamos arrastrar una librería de serialización en el módulo BLE.
     */
    fun toJson(): String = buildString {
        append("{\"state\":\"").append(state.wire).append('"')
        level?.let { append(",\"level\":").append(it) }
        xp?.let { append(",\"xp\":").append(it) }
        event?.let { append(",\"event\":\"").append(it.wire).append('"') }
        food?.let { append(",\"food\":").append(it) }
        hungry?.let { append(",\"hungry\":").append(it) }
        ackSeq?.let { append(",\"ack_seq\":").append(it) }
        ackBites?.let { append(",\"ack_bites\":").append(it) }
        health?.let { append(",\"health\":").append(it) }
        append('}')
    }
}

/**
 * Lo que el dispositivo avisa a la app por la característica Evento.
 *
 * Lo desconocido se ignora en vez de fallar: un firmware más nuevo puede traer
 * eventos que esta versión de la app todavía no sabe manejar.
 */
sealed class DeviceEvent {
    /** Un bocado: se pulsó (o se mantiene) el botón de alimentar. */
    data object Feed : DeviceEvent()

    /**
     * Una caricia en el sensor táctil. Una por caricia, no por toque: con el
     * dedo apoyado no se repite. No da XP ni comida; la app solo la cuenta.
     */
    data object Pet : DeviceEvent()

    /**
     * Bocados dados sin móvil que la app debe guardar. [seq] es el lote: el
     * dispositivo lo reenvía hasta que se confirme, con [bites] acumulados.
     */
    data class Sync(val seq: Long, val bites: Int) : DeviceEvent()

    companion object {
        private val EVENT = Regex("\"event\"\\s*:\\s*\"([a-z_]+)\"")
        private val SEQ = Regex("\"seq\"\\s*:\\s*(\\d+)")
        private val BITES = Regex("\"bites\"\\s*:\\s*(\\d+)")

        /** Interpreta `{"event":"feed"}`, `{"event":"pet"}` o `{"event":"sync",...}`; `null` si no se reconoce. */
        fun parse(json: String): DeviceEvent? =
            when (EVENT.find(json)?.groupValues?.get(1)) {
                "feed" -> Feed
                "pet" -> Pet
                "sync" -> {
                    val seq = SEQ.find(json)?.groupValues?.get(1)?.toLongOrNull()
                    val bites = BITES.find(json)?.groupValues?.get(1)?.toIntOrNull()
                    if (seq != null && bites != null) Sync(seq, bites) else null
                }
                else -> null
            }
    }
}
