package pe.vizka.app.domain.engine

import pe.vizka.app.domain.model.AppCategory

/**
 * Clasificación por defecto de aplicaciones conocidas.
 *
 * Es solo un punto de partida para que la app sea útil desde el primer minuto:
 * **la clasificación del usuario siempre manda**. Muchas apps son ambiguas
 * (WhatsApp puede ser el grupo de la clase o la fuga de la tarde), por eso todo
 * esto es reconfigurable y en Fase 5 se persistirá en Room.
 */
object DefaultAppCatalog {

    val STUDY: Set<String> = setOf(
        "com.google.android.apps.classroom",
        "com.google.android.apps.docs",             // Drive
        "com.google.android.apps.docs.editors.docs",
        "com.google.android.apps.docs.editors.slides",
        "com.google.android.keep",
        "com.notion.id",
        "com.microsoft.office.word",
        "com.microsoft.office.onenote",
        "com.adobe.reader",
        "com.coursera.android",
        "org.khanacademy.android",
        "com.duolingo",
        "com.anydo",
        "com.todoist",
        "com.wolfram.android.alpha",
        "com.github.android",
    )

    val DISTRACTION: Set<String> = setOf(
        "com.zhiliaoapp.musically",                 // TikTok
        "com.ss.android.ugc.trill",                 // TikTok (otras regiones)
        "com.instagram.android",
        "com.facebook.katana",
        "com.facebook.lite",
        "com.twitter.android",
        "com.x.android",
        "com.snapchat.android",
        "com.reddit.frontpage",
        "com.google.android.youtube",
        "com.netflix.mediaclient",
        "com.spotify.music",
        "com.whatsapp",                             // ambiguo: revisable por el usuario
        "com.discord",
        "com.pinterest",
        "com.roblox.client",
        "com.supercell.clashofclans",
        "com.mojang.minecraftpe",
    )
}

/**
 * Decide a qué categoría pertenece una aplicación.
 *
 * Es **lógica pura y testeable**: no toca el sistema operativo. El paquete llega
 * ya leído desde fuera.
 *
 * @param overrides clasificación explícita del usuario. Tiene prioridad
 *   absoluta sobre el catálogo por defecto.
 * @param ownPackage el propio paquete de Vizka, que nunca debe contar como
 *   distracción: mirar la app de la mascota no es procrastinar.
 */
class AppClassifier(
    private val overrides: Map<String, AppCategory> = emptyMap(),
    private val ownPackage: String? = null,
) {

    fun categorize(packageName: String): AppCategory {
        overrides[packageName]?.let { return it }

        return when {
            packageName == ownPackage -> AppCategory.NEUTRAL
            packageName in DefaultAppCatalog.STUDY -> AppCategory.STUDY
            packageName in DefaultAppCatalog.DISTRACTION -> AppCategory.DISTRACTION
            // Lo desconocido es neutro a propósito: ante la duda, no penalizar.
            else -> AppCategory.NEUTRAL
        }
    }
}
