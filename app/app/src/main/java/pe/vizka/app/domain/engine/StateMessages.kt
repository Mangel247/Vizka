package pe.vizka.app.domain.engine

import pe.vizka.app.domain.model.PetState

/**
 * Traduce un estado a una frase con contexto real.
 *
 * "worried" no le dice nada a nadie; "Llevas 6 minutos en TikTok" sí. El
 * proyecto se apoya en el vínculo afectivo, y ese vínculo se construye con
 * lenguaje, no con etiquetas técnicas.
 *
 * Es una función pura: recibe los datos ya calculados y devuelve texto.
 */
object StateMessages {

    fun title(state: PetState, petName: String): String = when (state) {
        PetState.IDLE -> "$petName está tranquila"
        PetState.HAPPY -> "$petName está contenta"
        PetState.WORRIED -> "$petName se está preocupando"
        PetState.SAD -> "$petName te echa de menos"
        PetState.EXCITED -> "¡$petName está feliz!"
        PetState.LEVEL_UP -> "¡$petName ha evolucionado!"
        PetState.SLEEPY -> "$petName duerme en la puna"
        PetState.DISCONNECTED -> "$petName no te encuentra"
    }

    /**
     * Explicación concreta de por qué está así.
     *
     * @param appLabel nombre visible de la app en primer plano, si se conoce.
     * @param distractionMinutes minutos seguidos de distracción.
     * @param focusedMinutes minutos enfocados hoy.
     * @param goalMinutes meta diaria configurada.
     */
    fun detail(
        state: PetState,
        appLabel: String?,
        distractionMinutes: Int,
        focusedMinutes: Int,
        goalMinutes: Int,
    ): String = when (state) {
        PetState.HAPPY ->
            if (appLabel != null) "Estás en $appLabel · $focusedMinutes min enfocado hoy"
            else "$focusedMinutes min enfocado hoy"

        PetState.WORRIED ->
            if (appLabel != null) "Llevas $distractionMinutes min en $appLabel"
            else "Llevas $distractionMinutes min distraído"

        PetState.SAD ->
            if (appLabel != null) "$distractionMinutes min seguidos en $appLabel"
            else "$distractionMinutes min seguidos de distracción"

        PetState.EXCITED ->
            "Meta cumplida: $focusedMinutes de $goalMinutes min"

        PetState.LEVEL_UP ->
            "Tu constancia la hizo crecer"

        PetState.SLEEPY ->
            "Fuera de tu horario de estudio"

        PetState.DISCONNECTED ->
            "Revisa que el dispositivo esté encendido"

        PetState.IDLE ->
            if (focusedMinutes > 0) "$focusedMinutes de $goalMinutes min hoy"
            else "Mientras no te distraigas, el paseo suma"
    }

    /** Aviso suave cuando la distracción se alarga. Nunca reprocha. */
    fun nudge(distractionMinutes: Int, petName: String): String? = when {
        distractionMinutes >= 15 -> "$petName lleva un rato esperándote"
        distractionMinutes >= 5 -> "¿Volvemos a lo tuyo?"
        else -> null
    }
}
