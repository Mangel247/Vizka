package pe.vizka.app.domain.model

/**
 * Estados emocionales de la mascota.
 *
 * Vive en el dominio, no en la capa BLE: es un concepto del producto, y BLE es
 * solo el transporte. [wire] es la representación que viaja en el JSON y DEBE
 * coincidir con los estados válidos del firmware (`docs/protocolo-ble.md`).
 */
enum class PetState(val wire: String) {
    IDLE("idle"),
    HAPPY("happy"),
    WORRIED("worried"),
    SAD("sad"),
    EXCITED("excited"),
    LEVEL_UP("level_up"),
    SLEEPY("sleepy"),
    DISCONNECTED("disconnected"),
}

/** Eventos puntuales que acompañan a un cambio de estado. */
enum class PetEvent(val wire: String) {
    LEVEL_UP("level_up"),
    GOAL_REACHED("goal_reached"),
    STREAK("streak"),
    WAKE("wake"),
    /** Respuesta al botón de alimentar: ha comido. */
    FED("fed"),
    /** Respuesta al botón de alimentar: no había comida guardada. */
    NO_FOOD("no_food"),
    /** Murió de abandono: despedida, y después el huevo nuevo. */
    DIED("died"),
    /** Caricia desde la app: la misma reacción que tocar el sensor. */
    PET("pet"),
}

/** Clasificación que el usuario da a cada aplicación. */
enum class AppCategory {
    STUDY,
    DISTRACTION,
    NEUTRAL,
}

/**
 * Aviso puntual para el usuario. El texto ya viene redactado: la capa Android
 * solo decide canal e identificador, no qué decir.
 */
sealed class VizkaNotice(val title: String, val text: String) {
    class LevelUp(title: String, text: String) : VizkaNotice(title, text)
    class GoalReached(title: String, text: String) : VizkaNotice(title, text)
    class Streak(title: String, text: String) : VizkaNotice(title, text)
    class Distraction(title: String, text: String) : VizkaNotice(title, text)
    class StreakReminder(title: String, text: String) : VizkaNotice(title, text)
    /** Salud: débil, muy débil o ha muerto. No se pueden desactivar. */
    class Care(title: String, text: String) : VizkaNotice(title, text)
}
