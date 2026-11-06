package pe.vizka.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import pe.vizka.app.domain.model.AppCategory

class AppClassifierTest {

    private val classifier = AppClassifier(ownPackage = "pe.vizka.app")

    @Test
    fun `una app de estudio conocida se clasifica como estudio`() {
        assertEquals(
            AppCategory.STUDY,
            classifier.categorize("com.google.android.apps.classroom"),
        )
    }

    @Test
    fun `una app de distraccion conocida se clasifica como distraccion`() {
        assertEquals(
            AppCategory.DISTRACTION,
            classifier.categorize("com.zhiliaoapp.musically"),
        )
    }

    @Test
    fun `una app desconocida es neutra`() {
        // Ante la duda no se penaliza: lo desconocido no cuenta como distraccion.
        assertEquals(AppCategory.NEUTRAL, classifier.categorize("com.empresa.appinterna"))
    }

    @Test
    fun `la propia Vizka nunca cuenta como distraccion`() {
        assertEquals(AppCategory.NEUTRAL, classifier.categorize("pe.vizka.app"))
    }

    @Test
    fun `la clasificacion del usuario manda sobre el catalogo`() {
        // Caso real: alguien usa YouTube para ver clases.
        val propio = AppClassifier(
            overrides = mapOf("com.google.android.youtube" to AppCategory.STUDY),
        )
        assertEquals(AppCategory.STUDY, propio.categorize("com.google.android.youtube"))
    }

    @Test
    fun `el usuario puede marcar como distraccion algo del catalogo de estudio`() {
        val propio = AppClassifier(
            overrides = mapOf("com.duolingo" to AppCategory.DISTRACTION),
        )
        assertEquals(AppCategory.DISTRACTION, propio.categorize("com.duolingo"))
    }

    @Test
    fun `el usuario puede clasificar una app desconocida`() {
        val propio = AppClassifier(
            overrides = mapOf("pe.edu.unmsm.aula" to AppCategory.STUDY),
        )
        assertEquals(AppCategory.STUDY, propio.categorize("pe.edu.unmsm.aula"))
    }

    @Test
    fun `sin ownPackage configurado no se rompe nada`() {
        assertEquals(AppCategory.NEUTRAL, AppClassifier().categorize("pe.vizka.app"))
    }
}
