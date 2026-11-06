package pe.vizka.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

private const val TAG = "VizkaBle"
private const val SCAN_TIMEOUT_MS = 15_000L

/**
 * Margen entre detener el escaneo y abrir la conexion. Sin el, la pila BLE de
 * Android devuelve el famoso status 133 con mucha frecuencia: el escaner sigue
 * ocupando la radio cuando ya se le pide conectar.
 */
private const val SETTLE_BEFORE_CONNECT_MS = 350L

/** Si el GATT no se establece en este tiempo, se cierra y se libera. */
private const val CONNECT_TIMEOUT_MS = 12_000L

/**
 * MTU que se pide al conectar. El mensaje más largo del dispositivo (la
 * sincronización de bocados sin móvil) ronda los 60 bytes; 185 deja margen y
 * lo aceptan todos los Android con BLE 4.2 o superior.
 */
private const val REQUESTED_MTU = 185

/**
 * Si el dispositivo no confirma una escritura en este tiempo, la cola sigue:
 * una confirmación perdida no debe dejar la conexión muda para siempre.
 */
private const val WRITE_TIMEOUT_MS = 1_000L

/** Tras una frase, cuánto se mantiene la conexión rápida antes de volver a la normal. */
private const val FAST_LINK_HOLD_MS = 5_000L

/** Descriptor estándar con el que se activan las notificaciones (CCCD). */
private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

enum class BleStatus { IDLE, SCANNING, CONNECTING, CONNECTED, ERROR }

/**
 * Cliente BLE que localiza el dispositivo Vizka y le envía el estado.
 *
 * Toda la API de BluetoothGatt es asíncrona y sus callbacks llegan en un hilo
 * interno, así que el estado se publica como [StateFlow] para que la UI de
 * Compose lo observe sin preocuparse por hilos.
 *
 * Los permisos NO se piden aquí: la pantalla es quien los solicita antes de
 * llamar a [connect]. Por eso los @SuppressLint("MissingPermission").
 */
class VizkaBleClient(private val context: Context) {

    private val _status = MutableStateFlow(BleStatus.IDLE)
    val status: StateFlow<BleStatus> = _status.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    /** Lo que avisa el dispositivo: el botón de comer, la caricia y la sincronización. */
    private val _events = MutableSharedFlow<DeviceEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<DeviceEvent> = _events.asSharedFlow()

    /**
     * Cuándo salió la última escritura aceptada. El dispositivo corta un enlace
     * que lleva 90 s mudo (lo da por huérfano): quien mantiene la conexión
     * mira esto para saber si le toca mandar algo.
     */
    @Volatile
    var lastSentAtMs = 0L
        private set

    private var gatt: BluetoothGatt? = null
    private var stateChar: BluetoothGattCharacteristic? = null
    private var voiceChar: BluetoothGattCharacteristic? = null
    @Volatile private var mtu = 23

    /**
     * Cola de escrituras. El GATT de Android solo admite una operación a la
     * vez: con la voz llegan cientos de paquetes seguidos, y un estado escrito
     * en medio fallaría. Todo pasa por aquí, uno detrás de otro, y el siguiente
     * sale cuando Android confirma el anterior (también en las escrituras sin
     * respuesta: es su forma de decir que hay sitio).
     */
    private class PendingWrite(val ch: BluetoothGattCharacteristic, val bytes: ByteArray,
                               val type: Int, val voice: Boolean)
    private val queue = ArrayDeque<PendingWrite>()
    private var writing = false
    private val writeTimeout = Runnable { synchronized(queue) { writing = false }; pump() }

    /** ¿Puede hablar por el altavoz del dispositivo? (Firmware con altavoz y conectado.) */
    val hasVoice: Boolean get() = voiceChar != null && _status.value == BleStatus.CONNECTED
    private var servicesRequested = false
    private val handler = Handler(Looper.getMainLooper())

    private val adapter: BluetoothAdapter?
        get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun isBluetoothOn(): Boolean = adapter?.isEnabled == true

    private fun logLine(msg: String) {
        Log.d(TAG, msg)
        _log.value = (_log.value + msg).takeLast(30)
    }

    // ── Escaneo ─────────────────────────────────────────────────────────────

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            if (_status.value != BleStatus.SCANNING) return   // ya estamos a lo nuestro
            logLine("Encontrado: ${device.address}")
            stopScan()
            _status.value = BleStatus.CONNECTING
            // Conectar en el mismo instante en que se detiene el escaneo es la
            // causa mas comun del status 133 en Android: se deja respirar.
            handler.postDelayed({ connectTo(device) }, SETTLE_BEFORE_CONNECT_MS)
        }

        override fun onScanFailed(errorCode: Int) {
            logLine("Fallo de escaneo (codigo $errorCode)")
            _status.value = BleStatus.ERROR
        }
    }

    @SuppressLint("MissingPermission")
    fun connect() {
        if (!isBluetoothOn()) {
            logLine("El Bluetooth esta apagado")
            _status.value = BleStatus.ERROR
            return
        }
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            logLine("No hay escaner BLE disponible")
            _status.value = BleStatus.ERROR
            return
        }

        disconnect()
        _status.value = BleStatus.SCANNING
        logLine("Buscando ${BleContract.DEVICE_NAME}...")

        // Filtramos por UUID de servicio: es mas fiable que por nombre, porque
        // el nombre no siempre viaja en el paquete de anuncio.
        val filter = ScanFilter.Builder()
            .setServiceUuid(android.os.ParcelUuid(BleContract.SERVICE_UUID))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner.startScan(listOf(filter), settings, scanCallback)

        handler.postDelayed({
            if (_status.value == BleStatus.SCANNING) {
                stopScan()
                logLine("No se encontro el dispositivo (timeout)")
                _status.value = BleStatus.ERROR
            }
        }, SCAN_TIMEOUT_MS)
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    // ── Conexión GATT ───────────────────────────────────────────────────────

    @SuppressLint("MissingPermission")
    private fun connectTo(device: BluetoothDevice) {
        _status.value = BleStatus.CONNECTING
        logLine("Conectando...")
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)

        // Si el intento se queda colgado hay que CERRAR el cliente GATT: Android
        // solo admite un numero limitado de ellos, y dejarlos abiertos hace que
        // los siguientes intentos fallen sin decir nada.
        handler.postDelayed({
            if (_status.value == BleStatus.CONNECTING) {
                logLine("La conexion no respondio: cerrando y liberando")
                closeGatt()
                _status.value = BleStatus.ERROR
            }
        }, CONNECT_TIMEOUT_MS)
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
        stateChar = null
        voiceChar = null
        synchronized(queue) {
            queue.clear()
            writing = false
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            // status != 0 indica fallo del enlace. El 133 (GATT_ERROR) es un
            // cajon de sastre de Android: casi siempre significa "reintenta".
            if (status != BluetoothGatt.GATT_SUCCESS) {
                logLine("Fallo de conexion (status=$status)" +
                    if (status == 133) " - reintenta o reinicia el Bluetooth" else "")
                closeGatt()
                _status.value = BleStatus.ERROR
                return
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    // Antes que nada, paquetes grandes. Con el MTU por defecto
                    // (23) cada notificación del dispositivo llega recortada a
                    // 20 bytes: {"event":"feed"} cabía, pero la sincronización
                    // de bocados sin móvil llegaba como {"event":"sync","seq
                    // y se descartaba en silencio. Los servicios se buscan al
                    // responder el dispositivo (onMtuChanged).
                    logLine("Conectado, negociando MTU...")
                    servicesRequested = false
                    if (!g.requestMtu(REQUESTED_MTU)) discoverOnce(g)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    logLine("Desconectado")
                    closeGatt()
                    _status.value = BleStatus.IDLE
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            logLine("MTU $mtu" + if (status != BluetoothGatt.GATT_SUCCESS) " (fallo $status)" else "")
            if (status == BluetoothGatt.GATT_SUCCESS) this@VizkaBleClient.mtu = mtu
            // Con o sin éxito, se sigue: sin MTU grande funciona todo salvo la
            // sincronización, que es mejor que no conectar.
            discoverOnce(g)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val service = g.getService(BleContract.SERVICE_UUID)
            if (service == null) {
                logLine("El servicio Vizka no aparece en el dispositivo")
                _status.value = BleStatus.ERROR
                return
            }
            stateChar = service.getCharacteristic(BleContract.CHAR_STATE_UUID)
            if (stateChar == null) {
                logLine("Falta la caracteristica de estado")
                _status.value = BleStatus.ERROR
                return
            }
            // Sin altavoz (OLED) o con un firmware anterior no hay Voz: la
            // mascota habla por el móvil.
            voiceChar = service.getCharacteristic(BleContract.CHAR_VOICE_UUID)
            // Un firmware anterior al boton de comer no tiene Evento: se
            // conecta igual, solo que no se entera de las pulsaciones.
            val eventChar = service.getCharacteristic(BleContract.CHAR_EVENT_UUID)
            if (eventChar == null || !subscribe(g, eventChar)) {
                logLine("Sin canal de eventos: el boton de comer no llegara")
                markReady()
            }
            // Si hay suscripcion, se marca listo en onDescriptorWrite: el GATT
            // de Android solo admite una operacion a la vez, y escribir el
            // estado mientras se activa la notificacion fallaria.
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (d.uuid != CCCD_UUID) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                logLine("No se pudo activar el canal de eventos ($status)")
            }
            markReady()
        }

        // Android 13+ entrega el valor como parámetro...
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) = onEvent(characteristic, value)

        // ...y antes solo en la característica. Por debajo de 33 es el único
        // que llega; por encima, sobrescribir el nuevo evita que llame a este.
        @Deprecated("Necesario para API < 33")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                onEvent(characteristic, characteristic.value ?: return)
            }
        }

        @Deprecated("Necesario para API < 33")
        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) logLine("Fallo al escribir ($status)")
            handler.removeCallbacks(writeTimeout)
            synchronized(queue) { writing = false }
            pump()
        }
    }

    /**
     * Busca los servicios una sola vez por conexión: algunas pilas avisan del
     * MTU más de una vez, y una segunda búsqueda a mitad de la suscripción la
     * rompería (el GATT de Android solo admite una operación a la vez).
     */
    @SuppressLint("MissingPermission")
    private fun discoverOnce(g: BluetoothGatt) {
        if (servicesRequested) return
        servicesRequested = true
        logLine("Buscando servicios...")
        g.discoverServices()
    }

    private fun markReady() {
        logLine("Listo para enviar")
        _status.value = BleStatus.CONNECTED
    }

    @SuppressLint("MissingPermission")
    private fun subscribe(g: BluetoothGatt, ch: BluetoothGattCharacteristic): Boolean {
        if (!g.setCharacteristicNotification(ch, true)) return false
        val cccd = ch.getDescriptor(CCCD_UUID) ?: return false
        val on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(cccd, on) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                cccd.value = on
                g.writeDescriptor(cccd)
            }
        }
    }

    private fun onEvent(ch: BluetoothGattCharacteristic, value: ByteArray) {
        if (ch.uuid != BleContract.CHAR_EVENT_UUID) return
        val json = value.toString(Charsets.UTF_8)
        logLine("<- $json")
        DeviceEvent.parse(json)?.let { _events.tryEmit(it) }
    }

    // ── Envío ───────────────────────────────────────────────────────────────

    fun send(message: StateMessage): Boolean {
        val ch = stateChar
        if (gatt == null || ch == null) {
            logLine("No conectado: no se envia nada")
            return false
        }
        logLine("-> ${message.toJson()}")
        enqueue(listOf(PendingWrite(ch, message.toJson().toByteArray(Charsets.UTF_8),
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, voice = false)))
        lastSentAtMs = System.currentTimeMillis()
        return true
    }

    /**
     * Una frase para el altavoz del dispositivo. Si aún estaba enviando otra,
     * lo que quedaba de ella se descarta: habla la nueva.
     */
    @SuppressLint("MissingPermission")
    fun sendVoice(clip: AdpcmClip): Boolean {
        val g = gatt
        val ch = voiceChar
        if (g == null || ch == null || _status.value != BleStatus.CONNECTED) return false
        // Conexión rápida mientras dura: con la normal, una frase de 3 s
        // tardaba más en llegar que en sonar.
        g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        val packets = VoiceCodec.packets(clip, payload = mtu - 3)
        logLine("-> voz: %.1f s, %d bytes, %d paquetes".format(clip.seconds, clip.data.size, packets.size))
        synchronized(queue) { queue.removeAll { it.voice } }
        enqueue(packets.map {
            PendingWrite(ch, it, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE, voice = true)
        })
        handler.removeCallbacks(relaxLink)
        handler.postDelayed(relaxLink, FAST_LINK_HOLD_MS)
        lastSentAtMs = System.currentTimeMillis()
        return true
    }

    @SuppressLint("MissingPermission")
    private val relaxLink = Runnable {
        gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
    }

    private fun enqueue(writes: List<PendingWrite>) {
        synchronized(queue) { queue.addAll(writes) }
        pump()
    }

    /** Saca la siguiente escritura si no hay otra en vuelo. */
    @SuppressLint("MissingPermission")
    private fun pump() {
        val g = gatt ?: return
        val next: PendingWrite
        synchronized(queue) {
            if (writing) return
            next = queue.removeFirstOrNull() ?: return
            writing = true
        }
        // La API de escritura cambio en Android 13 (API 33): la antigua quedo
        // obsoleta pero sigue siendo la unica valida por debajo.
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(next.ch, next.bytes, next.type) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                next.ch.value = next.bytes
                next.ch.writeType = next.type
                g.writeCharacteristic(next.ch)
            }
        }
        if (ok) {
            handler.postDelayed(writeTimeout, WRITE_TIMEOUT_MS)
        } else {
            // Ocupado (el búfer de la radio está lleno): se reintenta enseguida.
            synchronized(queue) {
                queue.addFirst(next)
                writing = false
            }
            handler.postDelayed({ pump() }, 15)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        stopScan()
        handler.removeCallbacksAndMessages(null)   // cancela timeouts pendientes
        closeGatt()
        _status.value = BleStatus.IDLE
    }
}
