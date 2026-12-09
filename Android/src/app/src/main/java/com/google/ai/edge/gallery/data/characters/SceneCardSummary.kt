package com.google.ai.edge.gallery.data.characters

/**
 * Resumen compacto de una ficha de personaje para las escenas de roleplay.
 *
 * Las tarjetas reales (chub, SillyTavern, CAI…) guardan la ficha entera dentro de `description` en
 * formatos muy distintos: líneas `Clave: valor`, XML (`<concept>…</concept>`), W++ (`[Character(…)]`)
 * o prosa. Meterla tal cual en el prompt de escena gasta miles de tokens y además le enseña al
 * modelo esos formatos (de ahí los `Name:` sueltos). Esto no traduce ni reescribe la tarjeta: solo
 * lee, detecta el formato y devuelve un resumen estable de [MAX_CHARS] caracteres como mucho.
 *
 * Es lógica pura y determinista (sin Android, sin aleatoriedad): el mismo texto da el mismo
 * resumen, así que la caché de prefijo de llama.cpp sigue siendo válida entre turnos.
 */
object SceneCardSummary {
    /** Tope del resumen por personaje (~150 tokens). */
    const val MAX_CHARS = 900

    /** Presupuesto total para todas las fichas de una escena: con muchos personajes se reparte. */
    const val TOTAL_CHARS = 5_500

    /** Cuánto puede ocupar cada ficha en una escena de [count] personajes. */
    fun budgetFor(count: Int): Int =
        if (count <= 0) MAX_CHARS else (TOTAL_CHARS / count).coerceIn(300, MAX_CHARS)

    /** Tope del campo `personality` cuando se añade aparte. */
    private const val PERSONALITY_CHARS = 150

    private enum class Format { LABELED, XML, WPP, PROSE }

    private val XML = Regex("""<([a-zA-Z_][\w-]*)>(.*?)</\1>""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val LABEL =
        Regex("""^\s*\**\s*([\p{L}][\p{L}\p{N} '’_/-]{0,30}?)\s*\**\s*:\s*(.*)$""")
    private val QUOTED = Regex("""\"((?:[^\"\\]|\\.)*)\"""")
    private val IDENT = Regex("""[A-Za-z_]\w*""")
    private val TAGS = Regex("""<[^>]+>""")
    private val NAME_LABEL = Regex("""(?im)^\s*(Name|Nombre)\s*:\s*""")
    private val SPACES = Regex("""\s+""")

    /** Etiquetas que se reconocen como secciones (sin esto, una frase con dos puntos se rompería). */
    private val KNOWN_LABELS =
        setOf(
            "name",
            "gender",
            "orientation",
            "age",
            "appearance",
            "features",
            "occupation",
            "personality",
            "description",
            "quote",
            "body",
            "clothes",
            "likes",
            "dislikes",
            "species",
            "source",
            "concept",
            "second_life",
            "additional_lore",
            "background",
            "scenario",
        )

    /** Secciones que aportan identidad a una escena; el resto (ropa, género, notas) se descarta. */
    private val XML_KEYS =
        listOf(
            "description",
            "concept",
            "personality",
            "second_life",
            "appearance",
            "background",
            "additional_lore",
        )

    /**
     * Devuelve el resumen de una ficha. [description] y [personality] son los campos tal cual los
     * guarda la app; [name]/[user] se usan para resolver `{{char}}`/`{{user}}`.
     */
    fun of(
        description: String,
        personality: String,
        name: String,
        user: String = "the player",
        maxChars: Int = MAX_CHARS,
    ): String {
        val charName = name.trim().ifEmpty { "Character" }
        val userName = user.trim().ifEmpty { "the player" }
        fun resolve(text: String): String =
            CharacterPromptBuilder.applyMacros(text, charName, userName).trim()

        val desc = resolve(description)
        val pers = resolve(personality)
        val (format, sections) = parse(desc)
        val body =
            when (format) {
                Format.LABELED -> labeledBody(sections, maxChars)
                Format.XML -> xmlBody(sections, maxChars)
                Format.WPP -> wppBody(sections, maxChars)
                Format.PROSE -> cut(sections.firstOrNull()?.second.orEmpty(), maxChars)
            }
        val extra = personalityPart(body, pers, maxChars)
        return cut((body + extra).trim(), maxChars).replace(Regex("…+"), "…")
    }

    // --- Detección y extracción de secciones ---------------------------------------------------

    private fun parse(text: String): Pair<Format, List<Pair<String, String>>> {
        if (text.isBlank()) return Format.PROSE to emptyList()
        if (isWpp(text)) {
            wppSections(text).takeIf { it.isNotEmpty() }?.let { return Format.WPP to it }
        }
        if (XML.containsMatchIn(text)) {
            xmlSections(text).takeIf { it.isNotEmpty() }?.let { return Format.XML to it }
        }
        labeledSections(text).takeIf { it.isNotEmpty() }?.let { return Format.LABELED to it }
        return Format.PROSE to listOf("description" to text)
    }

    private fun isWpp(text: String): Boolean =
        text.contains("[Character(", ignoreCase = true) ||
            // Sin espacio antes del paréntesis: evita confundir prosa como "is (" o "time (".
            Regex("""[A-Za-z_]\w*\(""").findAll(text).count() >= 3

    private fun xmlSections(text: String): List<Pair<String, String>> =
        XML.findAll(text)
            .map { clean(it.groupValues[1].lowercase()) to clean(it.groupValues[2]) }
            .filter { it.second.isNotEmpty() }
            .toList()

    private fun labeledSections(text: String): List<Pair<String, String>> {
        val lines = text.replace("\r\n", "\n").split('\n')
        val out = mutableListOf<Pair<String, String>>()
        var key: String? = null
        var labels = 0
        val buffer = StringBuilder()
        fun flush() {
            val current = key ?: return
            val value = clean(buffer.toString())
            if (value.isNotEmpty()) out += current to value
            buffer.setLength(0)
        }
        for (line in lines) {
            val match = LABEL.matchEntire(line.trim())
            val label = match?.groupValues?.get(1)?.trim()?.lowercase()
            if (match != null && label != null && label in KNOWN_LABELS) {
                flush()
                key = label
                buffer.append(match.groupValues[2])
                labels++
            } else if (key != null) {
                if (buffer.isNotEmpty()) buffer.append(' ')
                buffer.append(line.trim())
            }
        }
        flush()
        // Sin ninguna etiqueta conocida no es una ficha etiquetada: se trata como prosa.
        return if (labels >= 1) out else emptyList()
    }

    private fun wppSections(text: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        var index = 0
        while (index < text.length) {
            val ident = IDENT.find(text, index) ?: break
            var cursor = ident.range.last + 1
            while (cursor < text.length && text[cursor].isWhitespace()) cursor++
            if (cursor >= text.length || text[cursor] != '(') {
                index = ident.range.last + 1
                continue
            }
            var depth = 0
            var inQuote = false
            var escaped = false
            var end = -1
            var i = cursor
            while (i < text.length) {
                val c = text[i]
                if (inQuote) {
                    if (escaped) escaped = false
                    else if (c == '\\') escaped = true
                    else if (c == '"') inQuote = false
                } else {
                    when (c) {
                        '"' -> inQuote = true
                        '(' -> depth++
                        ')' -> {
                            depth--
                            if (depth == 0) {
                                end = i
                                break
                            }
                        }
                    }
                }
                i++
            }
            if (end < 0) break
            val inner = text.substring(cursor + 1, end)
            val quoted = QUOTED.findAll(inner).map { it.groupValues[1] }.toList()
            val key = ident.value.lowercase()
            if (key != "character") {
                // W++ con comillas (`"a" + "b"`) o sin ellas (`a + b`), como muchas tarjetas de chub.
                val separator = if (key == "description") ". " else ", "
                val pieces = if (quoted.isNotEmpty()) quoted else inner.split("+").map { it.trim() }
                var value =
                    pieces
                        .filter { it.isNotEmpty() }
                        .map { it.replaceFirstChar { c -> if (c.isLowerCase()) c.uppercase() else c.toString() } }
                        .joinToString(separator)
                if (key == "description" && value.isNotEmpty() && value.last() !in ".!?") value += "."
                if (value.isNotBlank()) out += key to clean(value)
            }
            index = end + 1
        }
        return out
    }

    // --- Composición por formato ---------------------------------------------------------------

    /**
     * Tarjetas etiquetadas (`Description:`, `Personality:`…): manda la prosa de `Description` y solo
     * se añaden personalidad y apariencia si queda sitio. Género, ropa, ocupación o `Quote` no
     * aportan identidad y solo gastan contexto.
     */
    private fun labeledBody(sections: List<Pair<String, String>>, maxChars: Int): String {
        val primary =
            listOf("description", "concept", "personality", "appearance")
                .firstOrNull { key -> sections.any { it.first == key && it.second.length > 60 } }
        val main =
            sections.firstOrNull { it.first == primary }?.second
                ?: sections.maxByOrNull { it.second.length }?.second
                ?: return ""
        val buffer = StringBuilder()
        // Más de la mitad para la prosa principal; el resto se reparte entre carácter, aspecto,
        // rasgos y la cita (si la hay), que es lo que da voz al personaje.
        addPiece(buffer, cut(main, maxChars * 55 / 100))
        for (key in listOf("personality", "appearance", "features", "quote")) {
            if (key == primary) continue
            val text = sections.firstOrNull { it.first == key }?.second ?: continue
            val label =
                when (key) {
                    "personality" -> "Personality: "
                    "appearance" -> "Appearance: "
                    "features" -> "Features: "
                    else -> "Quote: "
                }
            val room = maxChars - buffer.length - 1 - label.length
            if (room > 40) addPiece(buffer, label + cut(text, room))
        }
        return buffer.toString()
    }

    /**
     * Tarjetas XML: una frase de cada sección importante (concepto, personalidad, doble vida,
     * apariencia). Así Katya conserva a la vez su identidad, su carácter y su lado de asesina,
     * en vez de gastar los 600 caracteres en `<concept>`.
     */
    private fun xmlBody(sections: List<Pair<String, String>>, maxChars: Int): String {
        val ordered =
            sections.filter { it.first in XML_KEYS }.sortedBy { XML_KEYS.indexOf(it.first) }
                .ifEmpty { sections }
        val buffer = StringBuilder()
        val seen = mutableSetOf<String>()
        for ((_, text) in ordered) {
            if (buffer.length >= maxChars - 20) break
            val sentence = firstSentence(text, 200)
            if (sentence.isNotEmpty() && seen.add(normalize(sentence))) addPiece(buffer, sentence)
        }
        for ((_, text) in ordered) {
            if (buffer.length >= maxChars - 20) break
            val first = firstSentence(text, 200)
            val rest = text.trim().removePrefix(first).trim()
            if (rest.isEmpty()) continue
            val room = maxChars - buffer.length - 1
            if (room > 40) addPiece(buffer, cut(rest, room))
        }
        return buffer.toString()
    }

    /** W++: descripción y personalidad; cuerpo, ropa y gustos solo gastan contexto. */
    private fun wppBody(sections: List<Pair<String, String>>, maxChars: Int): String {
        val buffer = StringBuilder()
        sections.firstOrNull { it.first == "description" }?.second?.let {
            addPiece(buffer, cut(it, maxChars - 80))
        }
        for (key in listOf("personality", "appearance", "body", "clothes")) {
            val text = sections.firstOrNull { it.first == key }?.second ?: continue
            val label =
                when (key) {
                    "personality" -> "Personality: "
                    "appearance" -> "Appearance: "
                    "body" -> "Appearance: "
                    else -> "Clothes: "
                }
            val room = maxChars - buffer.length - 1 - label.length
            if (room > 40) addPiece(buffer, label + cut(text, room))
        }
        if (buffer.isEmpty()) {
            sections.firstOrNull { it.first == "body" }?.second?.let {
                addPiece(buffer, cut(it, maxChars))
            }
        }
        return buffer.toString()
    }

    // --- Utilidades ----------------------------------------------------------------------------

    private fun personalityPart(body: String, personality: String, maxChars: Int): String {
        val p = clean(personality)
        if (p.isEmpty()) return ""
        val bodyNorm = normalize(body)
        val tags = p.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val already =
            bodyNorm.contains(normalize(p)) ||
                (tags.size > 1 && tags.all { bodyNorm.contains(normalize(it)) })
        if (already) return ""
        return " Personality: " + cut(p, minOf(PERSONALITY_CHARS, maxChars / 6))
    }

    private fun firstSentence(text: String, limit: Int): String {
        val t = clean(text)
        if (t.isEmpty()) return ""
        var end = -1
        for (i in 0 until minOf(t.length, limit)) {
            if (t[i] in ".!?…") {
                end = i + 1
                break
            }
        }
        return if (end > 0) t.substring(0, end).trim() else cut(t, limit)
    }

    private fun cut(text: String, max: Int): String {
        val t = clean(text)
        if (t.length <= max) return t
        val slice = t.substring(0, max)
        val boundary = maxOf(slice.lastIndexOf('.'), slice.lastIndexOf('!'), slice.lastIndexOf('?'))
        // Solo se corta en frase si el punto está cerca del final; si no, una lista de etiquetas
        // sin puntos se perdería entera.
        if (boundary >= max * 8 / 10) return slice.substring(0, boundary + 1).trim()
        val space = slice.lastIndexOf(' ')
        val cutAt = if (space > max * 6 / 10) space else max
        return slice.substring(0, cutAt).trim().trimEnd(',', ';', ':', ' ') + "…"
    }

    private fun clean(text: String): String =
        text.replace(TAGS, " ")
            .replace(NAME_LABEL, "")
            .replace(SPACES, " ")
            .trim()

    private fun normalize(text: String): String =
        text.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

    private fun addPiece(buffer: StringBuilder, piece: String) {
        val p = clean(piece).trimEnd(',', ';', ':')
        if (p.isEmpty()) return
        if (buffer.isNotEmpty() && !buffer.endsWith(" ")) buffer.append(' ')
        buffer.append(p)
    }
}
