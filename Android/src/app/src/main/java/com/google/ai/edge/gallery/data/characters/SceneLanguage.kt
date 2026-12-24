package com.google.ai.edge.gallery.data.characters

import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R

/**
 * Idioma de una escena de roleplay. `auto` sigue al jugador (y, si no hay mensajes, al prompt de la
 * escena); un código fijo (`es`, `en`…) fuerza ese idioma en la narración y el diálogo aunque las
 * fichas estén en otro idioma. La detección es una heurística barata, sin modelo.
 */
object SceneLanguage {
    const val AUTO = "auto"

    /** Idiomas que ofrece el editor. Se puede ampliar sin tocar el resto. */
    val choices = listOf(AUTO, "es", "en")

    /** Nombre en inglés para la instrucción del prompt. */
    fun name(code: String): String =
        when (code.lowercase()) {
            "es" -> "Spanish"
            "en" -> "English"
            "pt" -> "Portuguese"
            "fr" -> "French"
            "de" -> "German"
            "it" -> "Italian"
            else -> code
        }

    /** Recurso del nombre visible en la interfaz (null = código sin traducción). */
    @StringRes
    fun labelRes(code: String): Int? =
        when (code.lowercase()) {
            AUTO -> R.string.data_scene_language_auto
            "es" -> R.string.data_scene_language_es
            "en" -> R.string.data_scene_language_en
            "pt" -> R.string.data_scene_language_pt
            "fr" -> R.string.data_scene_language_fr
            else -> null
        }

    /** Devuelve "es", "en" o null si no hay pistas suficientes. */
    fun detect(text: String): String? {
        if (text.isBlank()) return null
        val lower = text.lowercase()
        var spanish = 0
        var english = 0
        // Signos y letras que solo aparecen en español.
        spanish += lower.count { it == '¿' || it == '¡' || it == 'ñ' || it == 'á' || it == 'é' || it == 'í' || it == 'ó' || it == 'ú' }
        val words = Regex("[\\p{L}]+").findAll(lower).map { it.value }.toList()
        for (word in words) {
            if (word in SPANISH_WORDS) spanish++
            if (word in ENGLISH_WORDS) english++
        }
        if (spanish >= 2 && spanish >= english * 1.3) return "es"
        if (english >= 2 && english >= spanish * 1.3) return "en"
        return null
    }

    private val SPANISH_WORDS =
        setOf(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "que", "y", "en",
            "es", "son", "era", "fue", "no", "por", "para", "con", "sin", "se", "su", "sus", "lo",
            "como", "más", "pero", "le", "les", "ya", "o", "este", "esta", "estos", "estas", "sí",
            "porque", "entre", "cuando", "muy", "sobre", "también", "me", "te", "nos", "hasta",
            "hay", "donde", "quien", "quién", "desde", "todo", "todos", "toda", "todas", "uno",
            "ni", "contra", "otro", "otra", "otros", "otras", "ese", "esa", "esos", "esas", "eso",
            "esto", "él", "ella", "ellos", "ellas", "yo", "tú", "mi", "mis", "tu", "tus", "nuestro",
            "nuestra", "ser", "estar", "estoy", "estás", "está", "estamos", "están", "tiene", "tienen",
            "hacer", "hace", "hola", "gracias", "favor", "buenos", "buenas", "cómo", "qué", "tal",
            "quiero", "puedo", "debo", "vamos", "aquí", "allí", "ahora", "después", "antes", "bien",
            "mal", "mucho", "poco", "nada", "algo", "alguien", "nadie", "siempre", "nunca",
        )

    private val ENGLISH_WORDS =
        setOf(
            "the", "and", "you", "is", "are", "was", "were", "to", "of", "that", "this", "these",
            "those", "it", "in", "on", "at", "for", "with", "as", "his", "her", "their", "they",
            "we", "be", "been", "have", "has", "had", "do", "does", "did", "not", "but", "what",
            "some", "can", "could", "will", "would", "should", "out", "other", "all", "there",
            "when", "up", "use", "your", "how", "said", "each", "she", "he", "which", "from", "or",
            "by", "one", "two", "time", "if", "way", "about", "many", "then", "them", "like", "so",
            "long", "make", "thing", "see", "him", "look", "more", "day", "go", "come", "number",
            "sound", "no", "most", "people", "my", "over", "know", "water", "than", "call", "first",
            "who", "may", "down", "side", "now", "find", "hello", "thanks", "please", "want", "need",
            "here", "there", "again", "still", "just", "very", "much", "little", "nothing",
        )
}
