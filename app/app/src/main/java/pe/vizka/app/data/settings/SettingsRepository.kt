package pe.vizka.app.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pe.vizka.app.domain.engine.NotificationPrefs
import pe.vizka.app.domain.model.AppCategory

private const val PREFS = "vizka_settings"

/**
 * Preferencias del usuario: nombre de la mascota, clasificación de aplicaciones
 * y opciones de demostración.
 *
 * La clasificación se guarda como texto plano `paquete=CATEGORIA;…`. Es
 * suficiente para unas decenas de aplicaciones y evita arrastrar una librería
 * de serialización; cuando entre Room con el historial de sesiones, esta tabla
 * se moverá allí.
 */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _overrides = MutableStateFlow(loadOverrides())
    val overrides: StateFlow<Map<String, AppCategory>> = _overrides.asStateFlow()

    private val _petName = MutableStateFlow(prefs.getString(KEY_NAME, "").orEmpty())
    val petName: StateFlow<String> = _petName.asStateFlow()

    private val _demoMode = MutableStateFlow(prefs.getBoolean(KEY_DEMO, false))
    val demoMode: StateFlow<Boolean> = _demoMode.asStateFlow()

    private val _demoSpeed = MutableStateFlow(
        prefs.getInt(KEY_DEMO_SPEED, DEFAULT_DEMO_SPEED).takeIf { it in DEMO_SPEEDS }
            ?: DEFAULT_DEMO_SPEED
    )
    val demoSpeed: StateFlow<Int> = _demoSpeed.asStateFlow()

    // ── Onboarding ──────────────────────────────────────────────────────────

    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING, false)
        set(v) = prefs.edit().putBoolean(KEY_ONBOARDING, v).apply()

    /** Autorización explícita para compartir métricas agregadas y anónimas. */
    var analyticsConsent: Boolean
        get() = prefs.getBoolean(KEY_CONSENT, false)
        set(v) = prefs.edit().putBoolean(KEY_CONSENT, v).apply()

    // ── Nombre de la mascota ────────────────────────────────────────────────

    fun setPetName(name: String) {
        val clean = name.trim().take(16).ifEmpty { "Vizka" }
        prefs.edit().putString(KEY_NAME, clean).apply()
        _petName.value = clean
    }

    /** Nombre a mostrar; si no se ha puesto ninguno, el del proyecto. */
    fun displayName(): String = _petName.value.ifEmpty { "Vizka" }

    // ── Modo demostración ───────────────────────────────────────────────────

    /**
     * Acelera el tiempo por [demoSpeed]: a ×60, un minuto real cuenta como una
     * hora. Sirve para enseñar la evolución completa ante el jurado sin esperar
     * días; ×15 deja ver cada paso con calma y ×120 recorre todo en minutos.
     */
    fun setDemoMode(on: Boolean) {
        prefs.edit().putBoolean(KEY_DEMO, on).apply()
        _demoMode.value = on
    }

    fun setDemoSpeed(speed: Int) {
        if (speed !in DEMO_SPEEDS) return
        prefs.edit().putInt(KEY_DEMO_SPEED, speed).apply()
        _demoSpeed.value = speed
    }

    val timeScale: Int get() = if (_demoMode.value) _demoSpeed.value else 1

    // ── Notificaciones ──────────────────────────────────────────────────────

    private val _notificationPrefs = MutableStateFlow(
        NotificationPrefs(
            achievements = prefs.getBoolean(KEY_NOTIFY_ACHIEVEMENTS, true),
            distraction = prefs.getBoolean(KEY_NOTIFY_DISTRACTION, true),
            streakReminder = prefs.getBoolean(KEY_NOTIFY_STREAK, true),
        )
    )
    val notificationPrefs: StateFlow<NotificationPrefs> = _notificationPrefs.asStateFlow()

    fun setNotificationPrefs(p: NotificationPrefs) {
        prefs.edit()
            .putBoolean(KEY_NOTIFY_ACHIEVEMENTS, p.achievements)
            .putBoolean(KEY_NOTIFY_DISTRACTION, p.distraction)
            .putBoolean(KEY_NOTIFY_STREAK, p.streakReminder)
            .apply()
        _notificationPrefs.value = p
    }

    // ── Voz de la mascota ───────────────────────────────────────────────────

    /**
     * Cómo habla: tono (1 = el de la voz original), velocidad y qué voz del
     * motor de síntesis usar ("" = la predeterminada del idioma).
     */
    data class VoicePrefs(val pitch: Float, val rate: Float, val voiceName: String)

    private val _voice = MutableStateFlow(
        VoicePrefs(
            pitch = prefs.getFloat(KEY_VOICE_PITCH, VOICE_CHILD.pitch),
            rate = prefs.getFloat(KEY_VOICE_RATE, VOICE_CHILD.rate),
            voiceName = prefs.getString(KEY_VOICE_NAME, "").orEmpty(),
        )
    )
    val voice: StateFlow<VoicePrefs> = _voice.asStateFlow()

    fun setVoice(v: VoicePrefs) {
        prefs.edit()
            .putFloat(KEY_VOICE_PITCH, v.pitch)
            .putFloat(KEY_VOICE_RATE, v.rate)
            .putString(KEY_VOICE_NAME, v.voiceName)
            .apply()
        _voice.value = v
    }

    // ── Clasificación de aplicaciones ───────────────────────────────────────

    fun setCategory(packageName: String, category: AppCategory?) {
        val map = _overrides.value.toMutableMap()
        if (category == null) map.remove(packageName) else map[packageName] = category
        saveOverrides(map)
        _overrides.value = map
    }

    private fun loadOverrides(): Map<String, AppCategory> {
        val raw = prefs.getString(KEY_APPS, "").orEmpty()
        if (raw.isEmpty()) return emptyMap()
        return raw.split(';').mapNotNull { entry ->
            val parts = entry.split('=')
            if (parts.size != 2) return@mapNotNull null
            val cat = runCatching { AppCategory.valueOf(parts[1]) }.getOrNull()
            cat?.let { parts[0] to it }
        }.toMap()
    }

    private fun saveOverrides(map: Map<String, AppCategory>) {
        val raw = map.entries.joinToString(";") { "${it.key}=${it.value.name}" }
        prefs.edit().putString(KEY_APPS, raw).apply()
    }

    companion object {
        /** Velocidades que ofrece el modo demostración. */
        val DEMO_SPEEDS = listOf(15, 60, 120)
        private const val DEFAULT_DEMO_SPEED = 60

        private const val KEY_NAME = "pet_name"
        private const val KEY_VOICE_PITCH = "voice_pitch"
        private const val KEY_VOICE_RATE = "voice_rate"
        private const val KEY_VOICE_NAME = "voice_name"

        /** Voz de niño: bastante más aguda y algo más viva que una persona. */
        val VOICE_CHILD = VoicePrefs(pitch = 1.9f, rate = 1.05f, voiceName = "")
        /** La de antes: aguda y pausada. */
        val VOICE_TENDER = VoicePrefs(pitch = 1.6f, rate = 0.95f, voiceName = "")
        /** Sin retocar: sirve para comparar. */
        val VOICE_PLAIN = VoicePrefs(pitch = 1.0f, rate = 1.0f, voiceName = "")
        private const val KEY_ONBOARDING = "onboarding_done"
        private const val KEY_CONSENT = "analytics_consent"
        private const val KEY_DEMO = "demo_mode"
        private const val KEY_DEMO_SPEED = "demo_speed"
        private const val KEY_APPS = "app_overrides"
        private const val KEY_NOTIFY_ACHIEVEMENTS = "notify_achievements"
        private const val KEY_NOTIFY_DISTRACTION = "notify_distraction"
        private const val KEY_NOTIFY_STREAK = "notify_streak"
    }
}
