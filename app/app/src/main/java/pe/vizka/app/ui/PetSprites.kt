package pe.vizka.app.ui

import pe.vizka.app.R
import pe.vizka.app.domain.model.PetState

/**
 * ARCHIVO GENERADO por firmware/tools/export_app_art.py.
 * No editar a mano: se sobrescribe.
 *
 * Los sprites son los MISMOS que muestra el dispositivo: cada combinación de
 * etapa y estado es un dibujo ya compuesto, en color. No hay que superponer
 * cara sobre cuerpo ni teñir nada.
 */
object PetSprites {

    const val SPRITE_PX = 72

    /** Nombres de las cinco etapas de evolución, por nivel. */
    val stageNames = listOf("Huevo", "Cría", "Joven", "Adulto", "Sabio")

    val maxLevel = stageNames.lastIndex

    private val sprites: Map<Int, Map<PetState, Int>> = mapOf(
        0 to mapOf(*PetState.entries.map { it to R.drawable.vizka_0_base }.toTypedArray()),
        1 to mapOf(
            PetState.IDLE to R.drawable.vizka_1_idle,
            PetState.HAPPY to R.drawable.vizka_1_happy,
            PetState.WORRIED to R.drawable.vizka_1_worried,
            PetState.SAD to R.drawable.vizka_1_sad,
            PetState.EXCITED to R.drawable.vizka_1_excited,
            PetState.LEVEL_UP to R.drawable.vizka_1_level_up,
            PetState.SLEEPY to R.drawable.vizka_1_sleepy,
            PetState.DISCONNECTED to R.drawable.vizka_1_disconnected,
        ),
        2 to mapOf(
            PetState.IDLE to R.drawable.vizka_2_idle,
            PetState.HAPPY to R.drawable.vizka_2_happy,
            PetState.WORRIED to R.drawable.vizka_2_worried,
            PetState.SAD to R.drawable.vizka_2_sad,
            PetState.EXCITED to R.drawable.vizka_2_excited,
            PetState.LEVEL_UP to R.drawable.vizka_2_level_up,
            PetState.SLEEPY to R.drawable.vizka_2_sleepy,
            PetState.DISCONNECTED to R.drawable.vizka_2_disconnected,
        ),
        3 to mapOf(
            PetState.IDLE to R.drawable.vizka_3_idle,
            PetState.HAPPY to R.drawable.vizka_3_happy,
            PetState.WORRIED to R.drawable.vizka_3_worried,
            PetState.SAD to R.drawable.vizka_3_sad,
            PetState.EXCITED to R.drawable.vizka_3_excited,
            PetState.LEVEL_UP to R.drawable.vizka_3_level_up,
            PetState.SLEEPY to R.drawable.vizka_3_sleepy,
            PetState.DISCONNECTED to R.drawable.vizka_3_disconnected,
        ),
        4 to mapOf(
            PetState.IDLE to R.drawable.vizka_4_idle,
            PetState.HAPPY to R.drawable.vizka_4_happy,
            PetState.WORRIED to R.drawable.vizka_4_worried,
            PetState.SAD to R.drawable.vizka_4_sad,
            PetState.EXCITED to R.drawable.vizka_4_excited,
            PetState.LEVEL_UP to R.drawable.vizka_4_level_up,
            PetState.SLEEPY to R.drawable.vizka_4_sleepy,
            PetState.DISCONNECTED to R.drawable.vizka_4_disconnected,
        ),
    )

    /** Dibujo de esa etapa con esa cara. El nivel se acota al rango válido. */
    fun spriteFor(level: Int, state: PetState): Int =
        sprites.getValue(level.coerceIn(0, maxLevel)).getValue(state)

    fun stageName(level: Int): String = stageNames[level.coerceIn(0, maxLevel)]
}
