package pe.vizka.app.domain.engine

/**
 * Recuerda cuál es la app en primer plano entre lecturas.
 *
 * Hace falta porque `UsageStatsManager` informa de **transiciones**, no de
 * estado: al abrir TikTok se emite un evento y nada más. Si el usuario se queda
 * media hora ahí, las consultas posteriores no devuelven ningún evento —y
 * concluir "no está usando nada" sería exactamente lo contrario de la verdad.
 *
 * Regla: una lectura sin novedades **no cambia nada**; solo un evento nuevo
 * mueve el estado.
 */
class ForegroundTracker {

    var lastKnown: String? = null
        private set

    /**
     * @param detected paquete recién detectado, o `null` si no hubo eventos.
     * @return la app que debe considerarse en primer plano ahora.
     */
    fun update(detected: String?): String? {
        if (detected != null) lastKnown = detected
        return lastKnown
    }

    /** Olvida la app actual (pantalla apagada, sesión terminada). */
    fun clear() {
        lastKnown = null
    }
}
