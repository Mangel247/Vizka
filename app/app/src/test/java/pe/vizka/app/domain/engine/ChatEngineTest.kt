package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.vizka.app.domain.model.PetState

class ChatEngineTest {

    private val pet = PetSnapshot(
        name = "Vizka",
        state = PetState.IDLE,
        level = 2,
        xp = 500,
        food = 3,
        hungry = false,
        health = Health.OK,
        focusedToday = 20,
        goalMinutes = 60,
        streakDays = 4,
        walking = false,
        distractionMinutes = 0,
        hour = 16,
    )

    @Test
    fun `entiende frases con tildes, signos y mayusculas`() {
        assertEquals(ChatIntent.COMO_ESTAS, ChatEngine.classify("¿Cómo ESTÁS?"))
        assertEquals(ChatIntent.COMIDA, ChatEngine.classify("¿Tienes hambre?"))
        assertEquals(ChatIntent.ESTUDIO_HOY, ChatEngine.classify("¿Cuánto he estudiado?"))
        assertEquals(ChatIntent.NIVEL, ChatEngine.classify("¿Cuánto te falta para crecer?"))
        assertEquals(ChatIntent.CARINO, ChatEngine.classify("te quiero mucho"))
        assertEquals(ChatIntent.PASEO, ChatEngine.classify("Vamos a pasear"))
    }

    @Test
    fun `el orden resuelve las frases que encajan en dos`() {
        // «buenas» es saludo, pero «buenas noches» es despedida para dormir.
        assertEquals(ChatIntent.BUENAS_NOCHES, ChatEngine.classify("Buenas noches Vizka"))
        assertEquals(ChatIntent.SALUDO, ChatEngine.classify("Buenas"))
        // Con saludo delante, lo que importa es la pregunta.
        assertEquals(ChatIntent.COMO_ESTAS, ChatEngine.classify("hola, ¿qué tal?"))
    }

    @Test
    fun `lo que no entiende se dice, sin inventar`() {
        assertEquals(ChatIntent.DESCONOCIDO, ChatEngine.classify("la integral de x al cuadrado"))
        assertEquals(ChatIntent.DESCONOCIDO, ChatEngine.classify("   "))
    }

    @Test
    fun `contesta con los datos reales`() {
        val r = ChatEngine.respond(ChatIntent.ESTUDIO_HOY, pet, 0)
        assertTrue(r.text, r.text.contains("20 de 60") && r.text.contains("40"))
        val n = ChatEngine.respond(ChatIntent.NIVEL, pet, 0)
        assertTrue(n.text, n.text.contains("Joven") && n.text.contains("Adulto"))
    }

    @Test
    fun `con hambre y comida guardada pide el boton`() {
        val r = ChatEngine.respond(ChatIntent.COMO_ESTAS, pet.copy(hungry = true), 0)
        assertTrue(r.text, r.text.contains("botón"))
        assertEquals(PetState.WORRIED, r.mood)
    }

    @Test
    fun `debil, cualquier pregunta lleva a darle de comer`() {
        val r = ChatEngine.respond(ChatIntent.RACHA, pet.copy(health = Health.WEAK), 0)
        assertTrue(r.text, r.text.contains("débil"))
        assertEquals(PetState.SAD, r.mood)
    }

    @Test
    fun `el huevo no habla`() {
        val r = ChatEngine.respond(ChatIntent.COMO_ESTAS, pet.copy(level = 0, xp = 30), 0)
        assertTrue(r.text, r.text.startsWith("("))
    }

    @Test
    fun `pedir un paseo lo empieza solo si no esta en marcha`() {
        assertEquals(ChatAction.START_WALK, ChatEngine.respond(ChatIntent.PASEO, pet, 0).action)
        assertEquals(ChatAction.NONE, ChatEngine.respond(ChatIntent.PASEO, pet.copy(walking = true), 0).action)
    }

    @Test
    fun `distraido no regana`() {
        val r = ChatEngine.respond(
            ChatIntent.COMO_ESTAS,
            pet.copy(walking = true, state = PetState.SAD, distractionMinutes = 25),
            0,
        )
        assertTrue(r.text, r.text.contains("echo de menos"))
        listOf("mal", "deberías", "castig", "pierdes").forEach { assertTrue(r.text, !r.text.lowercase().contains(it)) }
    }

    @Test
    fun `en voz alta no se deletrea nada`() {
        assertEquals("Ay, me pones muy contenta.", ChatEngine.spoken("Aww… me pones muy contenta."))
        assertEquals("Buenas noches, mañana seguimos juntos.", ChatEngine.spoken("Buenas noches… mañana seguimos juntos. Zzz"))
        assertEquals("¡Sí! Vamos de paseo.", ChatEngine.spoken("¡Sííí! Vamos de paseo."))
        assertEquals("¡Yo también te quiero!", ChatEngine.spoken("¡Yo también te quiero! ♥"))
        assertEquals("Tengo 120 puntos.", ChatEngine.spoken("Tengo 120 XP."))
        // Lo que hace el huevo no se dice: no habla.
        assertEquals("", ChatEngine.spoken("(El huevo se balancea, contento)"))
    }

    @Test
    fun `todas las variantes existen`() {
        ChatIntent.entries.forEach { intent ->
            (0..5).forEach { v -> assertTrue(ChatEngine.respond(intent, pet, v).text.isNotBlank()) }
        }
    }
}
