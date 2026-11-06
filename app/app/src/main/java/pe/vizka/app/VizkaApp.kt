package pe.vizka.app

import android.app.Application
import pe.vizka.app.ble.VizkaBleClient
import pe.vizka.app.data.progress.HistoryStore
import pe.vizka.app.data.progress.ProgressRepository
import pe.vizka.app.data.settings.SettingsRepository
import pe.vizka.app.service.CareController
import pe.vizka.app.service.ChatController
import pe.vizka.app.service.DeviceController
import pe.vizka.app.service.PetVoice

/**
 * Contenedor de las dependencias de larga vida.
 *
 * El cliente BLE **tiene que ser único**: Bluetooth Low Energy solo admite una
 * conexión con el dispositivo, así que la pantalla y el servicio de monitoreo
 * deben compartir la misma instancia. Si cada uno creara la suya, competirían
 * por la conexión.
 *
 * Cuando entren Room y los repositorios (Fase 5) esto se sustituirá por Hilt;
 * para dos dependencias, un contenedor manual es más claro que la alternativa.
 */
class VizkaApp : Application() {

    val ble: VizkaBleClient by lazy { VizkaBleClient(applicationContext) }

    /** Progreso persistente: lo escribe el servicio y lo lee la pantalla. */
    val progress: ProgressRepository by lazy { ProgressRepository(applicationContext) }

    /** Historial diario y de evoluciones, para el panel de estadísticas. */
    val history: HistoryStore by lazy { HistoryStore(applicationContext) }

    /** Preferencias: nombre, clasificación de apps, modo demostración. */
    val settings: SettingsRepository by lazy { SettingsRepository(applicationContext) }

    /** Salud y muerte por abandono: avisos, alarmas y el recuerdo al morir. */
    val care: CareController by lazy { CareController(this) }

    /** Atiende al dispositivo conectado: botón de comer, sincronización, latido. */
    val device: DeviceController by lazy { DeviceController(this) }

    /** La conversación con la mascota (pestaña Hablar). */
    val chat: ChatController by lazy { ChatController(this) }

    /** Su voz: por el altavoz del dispositivo si está conectado, si no por el móvil. */
    val voice: PetVoice by lazy { PetVoice(this) }

    override fun onCreate() {
        super.onCreate()
        // El dispositivo se atiende con él conectado, haya paseo o no (botón de
        // comer, bocados sin móvil, estado al conectar): desde que arranca la app.
        device.start()
        // Al abrir, lo primero: ¿ha pasado algo mientras la app estaba cerrada?
        care.evaluate()
    }

    companion object {
        fun from(context: android.content.Context): VizkaApp =
            context.applicationContext as VizkaApp
    }
}
