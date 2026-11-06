package pe.vizka.app.domain.engine

import pe.vizka.app.domain.model.PetState
import java.text.Normalizer

/** Lo que el usuario le dice a la mascota, ya entendido. */
enum class ChatIntent {
    SALUDO,
    COMO_ESTAS,
    ESTUDIO_HOY,
    COMIDA,
    NIVEL,
    RACHA,
    PASEO,
    BUENAS_NOCHES,
    DESPEDIDA,
    CARINO,
    ANIMO,
    GRACIAS,
    NOMBRE,
    AYUDA,
    DESCONOCIDO,
}

/** Lo que la mascota puede hacer además de contestar. */
enum class ChatAction { NONE, START_WALK }

/**
 * Todo lo que la mascota sabe de sí misma al contestar. Lo arma la capa
 * Android con los datos reales; aquí no se mira ningún reloj ni sensor.
 */
data class PetSnapshot(
    val name: String,
    val state: PetState,
    val level: Int,
    val xp: Int,
    val food: Int,
    val hungry: Boolean,
    val health: Health,
    val focusedToday: Int,
    val goalMinutes: Int,
    val streakDays: Int,
    val walking: Boolean,
    val distractionMinutes: Int,
    /** Hora local (0..23): de noche contesta con sueño. */
    val hour: Int,
)

/**
 * La respuesta, con el ánimo que la acompaña: el dispositivo lo muestra unos
 * segundos (una caricia con palabras la pone contenta).
 */
data class ChatReply(
    val text: String,
    val mood: PetState,
    val action: ChatAction = ChatAction.NONE,
)

/**
 * Conversación con la mascota, sin internet ni IA: reconoce frases comunes y
 * contesta con su estado real. Todo se procesa en el móvil (regla 3).
 *
 * Igual que el resto del producto, nunca regaña: si el usuario se distrae, la
 * mascota lo echa de menos y lo invita a volver, pero no le reprocha nada.
 *
 * Función pura: el texto, el estado y la variante de frase entran como
 * parámetros. La variante la elige quien llama (al azar) para no repetirse.
 */
object ChatEngine {

    /**
     * Palabras clave por intención, ya normalizadas (minúsculas, sin tildes).
     * El ORDEN importa: gana la primera que encaje. «Buenas noches» va antes
     * que el saludo («buenas»), y «¿cómo estás?» antes que «hola».
     */
    private val KEYWORDS: List<Pair<ChatIntent, List<String>>> = listOf(
        ChatIntent.BUENAS_NOCHES to listOf(
            "buenas noches", "a dormir", "me voy a dormir", "hora de dormir", "descansa", "dulces suenos",
        ),
        ChatIntent.ANIMO to listOf(
            "estoy cansad", "no puedo", "estoy triste", "me aburro", "aburrid", "no quiero estudiar",
            "animame", "motivame", "dame animo", "estoy estresad", "estres", "no me concentro",
            "me cuesta", "tengo sueno",
        ),
        ChatIntent.CARINO to listOf(
            "te quiero", "te amo", "eres linda", "eres bonita", "eres hermosa", "que linda", "que bonita",
            "que tierna", "eres la mejor", "mi amor", "preciosa", "te adoro", "carino",
        ),
        ChatIntent.GRACIAS to listOf("gracias", "te agradezco"),
        ChatIntent.NOMBRE to listOf("como te llamas", "tu nombre", "quien eres", "que eres"),
        ChatIntent.AYUDA to listOf(
            "ayuda", "que puedes hacer", "que sabes", "que te puedo decir", "que te pregunto", "comandos",
        ),
        ChatIntent.COMO_ESTAS to listOf(
            "como estas", "que tal", "como te sientes", "como andas", "estas bien", "como te va",
            "como amaneciste", "todo bien",
        ),
        ChatIntent.COMIDA to listOf(
            "hambre", "comida", "ichu", "comer", "comiste", "alimento", "manojo",
        ),
        ChatIntent.NIVEL to listOf(
            "nivel", "xp", "experiencia", "evolucion", "evolucionar", "evolucionas", "crecer",
            "creces", "cuanto te falta", "etapa",
        ),
        ChatIntent.RACHA to listOf("racha", "dias seguidos"),
        ChatIntent.ESTUDIO_HOY to listOf(
            "cuanto he estudiado", "cuanto estudie", "cuanto llevo", "como voy", "mi meta", "meta",
            "minutos", "estudiado hoy", "mi progreso", "progreso",
        ),
        ChatIntent.PASEO to listOf(
            "pasear", "paseo", "vamos a estudiar", "a estudiar", "empecemos", "salgamos", "vamos",
        ),
        ChatIntent.DESPEDIDA to listOf(
            "adios", "chau", "chao", "nos vemos", "hasta luego", "hasta manana", "me voy",
        ),
        ChatIntent.SALUDO to listOf(
            "hola", "holi", "buenas", "buenos dias", "buen dia", "hey", "oye", "saludos", "alo",
        ),
    )

    /** Minúsculas, sin tildes ni signos: «¿Cómo estás?» -> «como estas». */
    fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9ñ ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun classify(text: String): ChatIntent {
        val t = " ${normalize(text)} "
        if (t.isBlank()) return ChatIntent.DESCONOCIDO
        for ((intent, words) in KEYWORDS) {
            // Al principio de palabra: «hola» no debe saltar con «cholamente».
            if (words.any { t.contains(" $it") }) return intent
        }
        return ChatIntent.DESCONOCIDO
    }

    fun reply(text: String, pet: PetSnapshot, variant: Int): ChatReply =
        respond(classify(text), pet, variant)

    fun respond(intent: ChatIntent, pet: PetSnapshot, variant: Int): ChatReply {
        // El huevo todavía no habla: se mueve. Así se entiende por qué no
        // contesta, y cuánto falta para que lo haga.
        if (pet.level == 0) return eggReply(intent, pet, variant)

        // Débil, todo lo demás pasa a segundo plano: es lo único que puede
        // hacerle perder el progreso, y debe decirse en cada respuesta.
        if (pet.health == Health.WEAK || pet.health == Health.VERY_WEAK) {
            if (intent != ChatIntent.COMIDA && intent != ChatIntent.CARINO) return weakReply(pet)
        }

        return when (intent) {
            ChatIntent.SALUDO -> greeting(pet, variant)
            ChatIntent.COMO_ESTAS -> howAreYou(pet, variant)
            ChatIntent.ESTUDIO_HOY -> studyToday(pet)
            ChatIntent.COMIDA -> food(pet)
            ChatIntent.NIVEL -> level(pet)
            ChatIntent.RACHA -> streak(pet)
            ChatIntent.PASEO -> walk(pet)
            ChatIntent.BUENAS_NOCHES -> ChatReply(
                if (pet.walking) "Buenas noches. Antes de dormir, pulsa «Volver a la madriguera» " +
                    "para terminar el paseo. ¡Hoy llevamos ${pet.focusedToday} minutos!"
                else pick(variant, "Buenas noches… mañana seguimos juntos. Zzz", "Que descanses. Yo me acurruco en la madriguera."),
                PetState.SLEEPY,
            )
            ChatIntent.DESPEDIDA -> ChatReply(
                pick(variant, "¡Nos vemos! Te espero en la madriguera.", "Chau, vuelve pronto, ¿sí?"),
                PetState.IDLE,
            )
            ChatIntent.CARINO -> ChatReply(
                pick(variant, "¡Yo también te quiero! ♥", "Ay… me pones muy contenta.", "¡Eres mi humano favorito!"),
                PetState.EXCITED,
            )
            ChatIntent.ANIMO -> encourage(pet, variant)
            ChatIntent.GRACIAS -> ChatReply(
                pick(variant, "¡De nada! Para eso estamos.", "¡Gracias a ti por cuidarme!"),
                PetState.HAPPY,
            )
            ChatIntent.NOMBRE -> ChatReply(
                "Soy ${pet.name}, una vizcacha de la puna. Crezco cuando estudias sin distraerte " +
                    "y como ${FoodRules.NAME}, la paja que encuentras en nuestros paseos.",
                PetState.HAPPY,
            )
            ChatIntent.AYUDA -> ChatReply(
                "Puedes preguntarme cómo estoy, cuánto has estudiado hoy, si tengo hambre, " +
                    "cuánto me falta para crecer o tu racha. También decirme «vamos a pasear», " +
                    "darme ánimos… o un «te quiero».",
                PetState.IDLE,
            )
            ChatIntent.DESCONOCIDO -> ChatReply(
                pick(
                    variant,
                    "No te entendí… soy una vizcacha, ¡no sé tantas palabras! Prueba con «¿cómo estás?».",
                    "¿Mmm? Pregúntame cómo estoy, si tengo hambre o cuánto has estudiado.",
                ),
                PetState.IDLE,
            )
        }
    }

    // ── Respuestas ──────────────────────────────────────────────────────────

    private fun greeting(pet: PetSnapshot, variant: Int): ChatReply {
        val saludo = when (pet.hour) {
            in 5..11 -> "¡Buenos días!"
            in 12..18 -> "¡Buenas tardes!"
            else -> "¡Buenas noches!"
        }
        val extra = when {
            pet.hungry && pet.food > 0 -> " Tengo un poquito de hambre…"
            pet.walking -> " ¡Qué bien que estemos de paseo!"
            else -> pick(variant, " ¿Salimos a pasear?", " ¿Qué hacemos hoy?")
        }
        return ChatReply(saludo + extra, PetState.HAPPY)
    }

    private fun howAreYou(pet: PetSnapshot, variant: Int): ChatReply = when {
        pet.hungry && pet.food > 0 -> ChatReply(
            "Bien, pero con hambre. Tienes ${FoodRules.label(pet.food)}: ¿me das con el botón?",
            PetState.WORRIED,
        )
        pet.hungry -> ChatReply(
            "Con hambre, y no nos queda ${FoodRules.NAME}. Si paseamos un rato sin distraernos, encontramos.",
            PetState.WORRIED,
        )
        pet.state == PetState.WORRIED || pet.state == PetState.SAD -> ChatReply(
            "Te echo de menos… llevas ${pet.distractionMinutes} min distraído. " +
                "Cuando vuelvas a lo tuyo, yo sigo aquí.",
            PetState.SAD,
        )
        pet.state == PetState.EXCITED || pet.focusedToday >= pet.goalMinutes && pet.goalMinutes > 0 -> ChatReply(
            "¡Feliz! Hoy cumpliste la meta: ${pet.focusedToday} minutos. ¡Qué orgullo!",
            PetState.EXCITED,
        )
        pet.walking -> ChatReply(
            pick(
                variant,
                "¡Muy bien! Paseando contigo. Llevamos ${pet.focusedToday} minutos hoy.",
                "Contenta, me encanta pasear contigo mientras estudias.",
            ),
            PetState.HAPPY,
        )
        pet.hour >= 23 || pet.hour < 6 -> ChatReply("Con sueñito… ya es tarde. Zzz", PetState.SLEEPY)
        else -> ChatReply(
            pick(variant, "Tranquila en la madriguera. ¿Salimos a pasear?", "Bien, esperándote. ¿Estudiamos un rato?"),
            PetState.IDLE,
        )
    }

    private fun studyToday(pet: PetSnapshot): ChatReply {
        val faltan = (pet.goalMinutes - pet.focusedToday).coerceAtLeast(0)
        return when {
            pet.focusedToday == 0 -> ChatReply(
                "Hoy aún no hemos paseado. Tu meta son ${pet.goalMinutes} minutos: ¿empezamos?",
                PetState.IDLE,
            )
            faltan == 0 -> ChatReply(
                "¡Llevas ${pet.focusedToday} minutos y la meta era ${pet.goalMinutes}! Cumplida. 🎉",
                PetState.EXCITED,
            )
            else -> ChatReply(
                "Llevas ${pet.focusedToday} de ${pet.goalMinutes} minutos. Te faltan $faltan, ¡tú puedes!",
                PetState.HAPPY,
            )
        }
    }

    private fun food(pet: PetSnapshot): ChatReply = when {
        pet.food > 0 && (pet.hungry || pet.health != Health.OK) -> ChatReply(
            "¡Sí, tengo hambre! Tienes ${FoodRules.label(pet.food)}. Pulsa el botón del dispositivo " +
                "y me como uno.",
            PetState.WORRIED,
        )
        pet.food > 0 -> ChatReply(
            "Ahora estoy bien, pero tenemos ${FoodRules.label(pet.food)}. Cada manojo que me das " +
                "con el botón me hace crecer.",
            PetState.HAPPY,
        )
        else -> ChatReply(
            "No nos queda ${FoodRules.NAME}. Cada ${FoodRules.MINUTES_PER_FOOD} minutos de paseo " +
                "sin distraerte encontramos un manojo.",
            if (pet.hungry) PetState.WORRIED else PetState.IDLE,
        )
    }

    private fun level(pet: PetSnapshot): ChatReply {
        val nombre = XpEngine.LEVEL_NAMES[pet.level.coerceIn(0, XpEngine.LEVEL_NAMES.lastIndex)]
        if (pet.level >= XpEngine.LEVEL_NAMES.lastIndex) {
            return ChatReply("Ya soy $nombre, la etapa más alta. ¡Gracias a ti! (${pet.xp} XP)", PetState.EXCITED)
        }
        val faltan = (XpEngine.levelRange(pet.level).last + 1 - pet.xp).coerceAtLeast(0)
        val manojos = (faltan + FoodRules.XP_PER_FOOD - 1) / FoodRules.XP_PER_FOOD
        return ChatReply(
            "Soy $nombre y tengo ${pet.xp} XP. Me faltan $faltan para ser " +
                "${XpEngine.LEVEL_NAMES[pet.level + 1]}: unos $manojos manojos de ${FoodRules.NAME}.",
            PetState.HAPPY,
        )
    }

    private fun streak(pet: PetSnapshot): ChatReply = when (pet.streakDays) {
        0 -> ChatReply("Aún no tenemos racha. Cumple la meta hoy y empezamos una.", PetState.IDLE)
        1 -> ChatReply("Llevamos 1 día cumpliendo la meta. ¡Mañana, dos!", PetState.HAPPY)
        else -> ChatReply("¡${pet.streakDays} días seguidos cumpliendo la meta! 🔥", PetState.EXCITED)
    }

    private fun walk(pet: PetSnapshot): ChatReply =
        if (pet.walking) {
            ChatReply("¡Ya estamos de paseo! Llevamos ${pet.focusedToday} minutos hoy.", PetState.HAPPY)
        } else {
            ChatReply("¡Sííí! Vamos de paseo. Cuando no te distraes, encontramos ${FoodRules.NAME}.",
                PetState.EXCITED, ChatAction.START_WALK)
        }

    private fun encourage(pet: PetSnapshot, variant: Int): ChatReply {
        val faltan = (pet.goalMinutes - pet.focusedToday).coerceAtLeast(0)
        val base = pick(
            variant,
            "Ánimo, un poquito cada vez. Yo te acompaño.",
            "Respira hondo. Quince minutos y nos ganamos un manojo de ${FoodRules.NAME}.",
            "No pasa nada si cuesta. Lo importante es volver a intentarlo.",
        )
        val extra = when {
            pet.focusedToday > 0 && faltan > 0 -> " Ya llevas ${pet.focusedToday} minutos hoy."
            faltan == 0 && pet.goalMinutes > 0 -> " ¡Y hoy ya cumpliste la meta! Puedes descansar."
            else -> ""
        }
        return ChatReply(base + extra, PetState.HAPPY)
    }

    private fun weakReply(pet: PetSnapshot): ChatReply = ChatReply(
        if (pet.food > 0) {
            "Estoy muy débil… llevo días sin comer. Tienes ${FoodRules.label(pet.food)}: " +
                "pulsa el botón del dispositivo, por favor."
        } else {
            "Estoy muy débil… llevo días sin comer y no nos queda ${FoodRules.NAME}. " +
                "Salgamos a pasear para encontrar."
        },
        PetState.SAD,
    )

    private fun eggReply(intent: ChatIntent, pet: PetSnapshot, variant: Int): ChatReply {
        val faltan = (XpEngine.levelRange(0).last + 1 - pet.xp).coerceAtLeast(0)
        val text = when (intent) {
            ChatIntent.CARINO -> "(El huevo se balancea, contento)"
            ChatIntent.PASEO -> "(El huevo da un saltito: ¡quiere salir de paseo!)"
            ChatIntent.NIVEL, ChatIntent.COMIDA, ChatIntent.AYUDA, ChatIntent.NOMBRE ->
                "(Es un huevo: aún no habla. Le faltan $faltan XP para nacer; dale ${FoodRules.NAME} con el botón)"
            else -> pick(variant, "(El huevo se mueve un poquito…)", "(Se oye un toc, toc dentro del huevo)")
        }
        val action = if (intent == ChatIntent.PASEO && !pet.walking) ChatAction.START_WALK else ChatAction.NONE
        return ChatReply(text, PetState.HAPPY, action)
    }

    /**
     * El texto tal como se dice en voz alta. La síntesis lee lo que no es
     * palabra letra a letra: «Aww» sonaba «a doble u doble» y «Zzz», «zeta
     * zeta zeta». Lo que va entre paréntesis es lo que hace (el huevo no
     * habla): no se dice. Devuelve "" si no queda nada que decir.
     */
    fun spoken(text: String): String =
        text.replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\bZ+z*\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\bA+w+\\b", RegexOption.IGNORE_CASE), "Ay")
            .replace(Regex("([aeiouáéíóú])\\1{2,}", RegexOption.IGNORE_CASE), "$1")   // «Sííí» -> «Sí»; «leer» no se toca
            .replace(Regex("\\bXP\\b"), "puntos")
            .replace(Regex("[^\\p{L}\\p{N}\\p{P}\\s]"), " ")                       // emojis, corazones
            .replace("…", ", ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .let { if (it.any(Char::isLetterOrDigit)) it else "" }

    private fun pick(variant: Int, vararg options: String): String =
        options[Math.floorMod(variant, options.size)]
}
