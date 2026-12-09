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
    const val MAX_CHARS = 600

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
    private val XML_KEYS = listOf("description", "concept", "personality", "second_life", "appearance")

    /**
     * Devuelve el resumen de una ficha. [description] y [personality] son los campos tal cual los
     * guarda la app; [name]/[user] se usan para resolver `{{char}}`/`{{user}}`.
     */
    fun of(description: String, personality: String, name: String, user: String = "the player"): String {
        val charName = name.trim().ifEmpty { "Character" }
        val userName = user.trim().ifEmpty { "the player" }
        fun resolve(text: String): String =
            CharacterPromptBuilder.applyMacros(text, charName, userName).trim()

        val desc = resolve(description)
        val pers = resolve(personality)
        val (format, sections) = parse(desc)
        val body =
            when (format) {
                Format.LABELED -> labeledBody(sections)
                Format.XML -> xmlBody(sections)
                Format.WPP -> wppBody(sections)
                Format.PROSE -> cut(sections.firstOrNull()?.second.orEmpty(), MAX_CHARS)
            }
        val extra = personalityPart(body, pers)
        return cut((body + extra).trim(), MAX_CHARS).replace(Regex("…+"), "…")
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
            Regex("""[A-Za-z_]\w*\s*\(\s*\"""").containsMatchIn(text)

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
            if (key != "character" && quoted.isNotEmpty()) {
                // La descripción son frases; la personalidad, etiquetas.
                val separator = if (key == "description") ". " else ", "
                var value = quoted.joinToString(separator)
                if (key == "description" && value.isNotEmpty() && value.last() !in ".!?") value += "."
                out += key to clean(value)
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
    private fun labeledBody(sections: List<Pair<String, String>>): String {
        val primary =
            listOf("description", "concept", "personality", "appearance")
                .firstOrNull { key -> sections.any { it.first == key && it.second.length > 60 } }
        val main =
            sections.firstOrNull { it.first == primary }?.second
                ?: sections.maxByOrNull { it.second.length }?.second
                ?: return ""
        val buffer = StringBuilder()
        addPiece(buffer, cut(main, MAX_CHARS * 7 / 10))
        for (key in listOf("personality", "appearance")) {
            if (key == primary) continue
            val text = sections.firstOrNull { it.first == key }?.second ?: continue
            val label = if (key == "personality") "Personality: " else "Appearance: "
            val room = MAX_CHARS - buffer.length - 1 - label.length
            if (room > 40) addPiece(buffer, label + cut(text, room))
        }
        return buffer.toString()
    }

    /**
     * Tarjetas XML: una frase de cada sección importante (concepto, personalidad, doble vida,
     * apariencia). Así Katya conserva a la vez su identidad, su carácter y su lado de asesina,
     * en vez de gastar los 600 caracteres en `<concept>`.
     */
    private fun xmlBody(sections: List<Pair<String, String>>): String {
        val ordered =
            sections.filter { it.first in XML_KEYS }.sortedBy { XML_KEYS.indexOf(it.first) }
                .ifEmpty { sections }
        val buffer = StringBuilder()
        val seen = mutableSetOf<String>()
        for ((_, text) in ordered) {
            if (buffer.length >= MAX_CHARS - 20) break
            val sentence = firstSentence(text, 200)
            if (sentence.isNotEmpty() && seen.add(normalize(sentence))) addPiece(buffer, sentence)
        }
        for ((_, text) in ordered) {
            if (buffer.length >= MAX_CHARS - 20) break
            val first = firstSentence(text, 200)
            val rest = text.trim().removePrefix(first).trim()
            if (rest.isEmpty()) continue
            val room = MAX_CHARS - buffer.length - 1
            if (room > 40) addPiece(buffer, cut(rest, room))
        }
        return buffer.toString()
    }

    /** W++: descripción y personalidad; cuerpo, ropa y gustos solo gastan contexto. */
    private fun wppBody(sections: List<Pair<String, String>>): String {
        val buffer = StringBuilder()
        sections.firstOrNull { it.first == "description" }?.second?.let {
            addPiece(buffer, cut(it, MAX_CHARS - 80))
        }
        sections.firstOrNull { it.first == "personality" }?.second?.let {
            val label = "Personality: "
            val room = MAX_CHARS - buffer.length - 1 - label.length
            if (room > 40) addPiece(buffer, label + cut(it, room))
        }
        if (buffer.isEmpty()) {
            sections.firstOrNull { it.first == "body" }?.second?.let {
                addPiece(buffer, cut(it, MAX_CHARS))
            }
        }
        return buffer.toString()
    }

    // --- Utilidades ----------------------------------------------------------------------------

    private fun personalityPart(body: String, personality: String): String {
        val p = clean(personality)
        if (p.isEmpty()) return ""
        val bodyNorm = normalize(body)
        val tags = p.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val already =
            bodyNorm.contains(normalize(p)) ||
                (tags.size > 1 && tags.all { bodyNorm.contains(normalize(it)) })
        if (already) return ""
        return " Personality: " + cut(p, PERSONALITY_CHARS)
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
