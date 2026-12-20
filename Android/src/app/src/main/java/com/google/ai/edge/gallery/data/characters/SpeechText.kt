package com.google.ai.edge.gallery.data.characters

/** Qué parte de un mensaje de roleplay se lee en voz alta. */
enum class SpeechScope {
    /** Todo el texto, sin los símbolos de formato. */
    ALL,

    /** Solo lo dicho entre comillas ("..." “...” «...»); las acciones (*...*) se omiten. */
    DIALOGUE_ONLY,

    /** Diálogo y narración, sin los asteriscos (igual que ALL, pero separa por bloques). */
    NARRATION_AND_DIALOGUE,
}

/**
 * Prepara un mensaje de roleplay para un motor de voz (TTS): elige qué se lee, quita el formato
 * markdown y lo parte en frases cortas para empezar a hablar mientras se sigue generando. Lógica
 * pura: no depende de Android ni de ningún motor concreto.
 */
object SpeechText {
    private val quoted = Regex("\"([^\"]+)\"|“([^”]+)”|«([^»]+)»")

    /** Texto que se debe leer según el alcance elegido (puede ser vacío). */
    fun extract(
        message: String,
        scope: SpeechScope,
        /** Mini app / documentos: lee las marcas sueltas de Markdown (`**`, `##`…) como palabras. */
        speakMarkdownMarks: Boolean = false,
    ): String {
        val text = message.replace("\r\n", "\n")
        val picked =
            when (scope) {
                SpeechScope.DIALOGUE_ONLY ->
                    quoted.findAll(text).joinToString(" ") { m ->
                        m.groupValues.drop(1).first { it.isNotEmpty() }
                    }
                SpeechScope.ALL, SpeechScope.NARRATION_AND_DIALOGUE -> text
            }
        return stripFormatting(picked, speakMarkdownMarks)
    }

    /**
     * Quita *, _, #, `, [], <...>, URLs, guiones largos y espacios repetidos, y expande símbolos y
     * unidades frecuentes a palabras que el motor de voz pronuncia bien (°C, %, Ω, μF, dB…).
     */
    fun stripFormatting(s: String, speakMarkdownMarks: Boolean = false): String =
        stripEmoji(s)
            .let { if (speakMarkdownMarks) speakMarkdownMarks(it) else it }
            .replace(Regex("<[^>]{1,40}>"), " ") // <|channel>, <channel|>, etiquetas
            .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1") // [texto](url) -> texto
            .replace(Regex("(?i)\\b(?:https?://|www\\.)\\S+"), " ") // URLs sueltas no se leen
            .replace(Regex("[*_`#~]+"), "")
            .replace(Regex("([!?])\\1{1,}"), "$1") // !!! -> !
            .replace(Regex("\\.{4,}"), "...") // ...... -> ...
            .let { normalizeSpeechSymbols(it) }
            .let { normalizeChars(it) }
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

    /**
     * Convierte las marcas de Markdown que aparecen como símbolos sueltos (por ejemplo
     * «Gemma sigue enviando Markdown (**, ##, listas)») en palabras, sin tocar el formato real
     * (`**negrita**`, `## Título` o viñetas al inicio de línea se siguen limpiando después).
     */
    private fun speakMarkdownMarks(s: String): String {
        val mention =
            Regex("""(?<![\p{L}\p{N}*#_`~])(\*{1,3}|#{1,6}|_{1,3}|`{1,3})(?![\p{L}\p{N}*#_`~])""")
        return s.lineSequence().joinToString("\n") { line ->
            val structural = Regex("""^(\s*)(#{1,6}|[*+-])(\s+)""").find(line)
            if (structural != null) {
                val prefix = structural.groupValues[1]
                val rest = line.substring(structural.range.last + 1)
                prefix + mention.replace(rest) { m -> " " + spokenMark(m.groupValues[1]) + " " }
            } else {
                mention.replace(line) { m -> " " + spokenMark(m.groupValues[1]) + " " }
            }
        }
    }

    private fun spokenMark(token: String): String {
        val base =
            when (token.first()) {
                '*' -> "asterisco"
                '#' -> "numeral"
                '_' -> "guion bajo"
                else -> "comilla invertida"
            }
        return when (token.length) {
            1 -> base
            2 -> "doble $base"
            3 -> "triple $base"
            else -> "$base ${token.length} veces"
        }
    }

    /** Unidades habituales tras un número («110 V», «43 %», «100 μF», «3 km»...). */
    private val UNIT_WORDS =
        mapOf(
            "kHz" to "kilohercios", "MHz" to "megahercios", "Hz" to "hercios",
            "kΩ" to "kiloohmios", "MΩ" to "megaohmios", "Ω" to "ohmios",
            "μF" to "microfaradios", "µF" to "microfaradios", "uF" to "microfaradios",
            "nF" to "nanofaradios", "pF" to "picofaradios", "mF" to "milifaradios",
            "kV" to "kilovoltios", "mV" to "milivoltios", "V" to "voltios",
            "kA" to "kiloamperios", "mA" to "miliamperios", "μA" to "microamperios",
            "µA" to "microamperios", "uA" to "microamperios", "A" to "amperios",
            "kW" to "kilovatios", "MW" to "megavatios", "mW" to "milivatios", "W" to "vatios",
            "km" to "kilómetros", "cm" to "centímetros", "mm" to "milímetros", "m" to "metros",
            "kg" to "kilogramos", "mg" to "miligramos", "g" to "gramos",
            "mL" to "mililitros", "ml" to "mililitros", "L" to "litros",
            "dB" to "decibelios", "ms" to "milisegundos", "min" to "minutos",
            "s" to "segundos", "h" to "horas",
        )

    private val UNIT_AFTER_NUMBER =
        Regex(
            """(?<=\d)\s*(kHz|MHz|Hz|kΩ|MΩ|Ω|μF|µF|uF|nF|pF|mF|kV|mV|V|kA|mA|μA|µA|uA|A|kW|MW|mW|W|km|cm|mm|kg|mg|mL|ml|dB|ms|min|h|m|s|g|L)(?![\p{L}\p{N}])"""
        )

    /**
     * Normalizador léxico previo al TTS: pasa a palabras los símbolos que los motores leen como
     * ruido o en otro idioma («%», «°C», «Ω», «μF», «dB», guiones largos, flechas, «1x»...).
     * No toca números ni decimales: el prompt de llamada ya pide escribirlos como se pronuncian.
     */
    private fun normalizeSpeechSymbols(input: String): String {
        var t = input
        // Rangos «20–35» -> «20 a 35»; después guiones largos/reglas usados como pausa -> coma.
        t = t.replace(Regex("(?<=\\d)\\s*[–—]\\s*(?=\\d)"), " a ")
        t = t.replace(Regex("\\s*(?:-{2,}|[–—]+)\\s*"), ", ")
        // Temperaturas y grados.
        t = t.replace(Regex("(?i)\\s*(?:°|º)\\s*C\\b"), " grados Celsius")
        t = t.replace(Regex("(?i)\\s*(?:°|º)\\s*F\\b"), " grados Fahrenheit")
        t = t.replace(Regex("\\s*°(?=\\s|$|[.,;:])"), " grados")
        // Porcentajes: «43%» -> «43 por ciento».
        t = t.replace(Regex("(\\d)\\s*%")) { m -> m.groupValues[1] + " por ciento" }
        t = t.replace("%", " por ciento")
        // Unidades tras un número.
        t = t.replace(UNIT_AFTER_NUMBER) { m -> " " + (UNIT_WORDS[m.groupValues[1]] ?: m.groupValues[1]) }
        // «1x» -> «una vez», «2x» -> «2 veces».
        t =
            t.replace(Regex("(?<![\\p{L}\\d])(\\d+)\\s*[xX]\\b")) { m ->
                val n = m.groupValues[1]
                if (n == "1") "una vez" else "$n veces"
            }
        // Símbolos matemáticos y técnicos frecuentes.
        t =
            t.replace(Regex("\\s*(?:->|=>|→)\\s*"), " a ")
                .replace("±", " más o menos ")
                .replace("×", " por ")
                .replace("÷", " entre ")
                .replace("²", " al cuadrado ")
                .replace("³", " al cubo ")
                .replace("€", " euros ")
                .replace("μ", " micro ")
                .replace("µ", " micro ")
                .replace("+", " más ")
        return t.replace(Regex("[ \\t]+"), " ")
    }

    /**
     * Deja solo caracteres que los motores de voz entienden: espacios raros -> espacio, invisibles fuera,
     * comillas tipográficas -> ' o nada, paréntesis/corchetes/barras -> espacio (no pausa: convertirlos
     * en coma metía pausas donde no había puntuación), viñetas fuera.
     */
    fun normalizeChars(s: String): String =
        s.replace(Regex("[\\u00A0\\u2000-\\u200A\\u202F\\u205F\\u3000\\t]"), " ")
            .replace(Regex("[\\u200B-\\u200F\\u2060\\uFEFF\\u00AD\\u202A-\\u202E]"), "")
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]"), "")
            .replace(Regex("[’‘´ʼ]"), "'")
            .replace(Regex("[\"“”„‟«»]"), "")
            .replace(Regex("(?m)^\\s*[-•·▪●○◦►▶>]+\\s+"), "") // viñetas y citas al inicio de línea
            .replace(Regex("(?m)((?:^|[.!?…,;:])\\s*)\\d+[.)]\\s+"), "$1") // numeración de lista: no leer «uno.»
            .replace(Regex("[()\\[\\]{}]"), " ")
            .replace(Regex("[|\\\\^=+/<>@]+"), " ")
            .replace("&", " y ")
            .replace(Regex("\\s*,(\\s*,)+"), ",") // ", ," -> ","
            .replace(Regex("\\s+([,.;:!?])"), "$1") // "hola ," -> "hola,"
            .replace(Regex("^[,\\s]+"), "")

    /** Quita emojis y símbolos gráficos: el motor de voz los lee mal o se atasca con ellos. */
    fun stripEmoji(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            val emoji =
                cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF ||
                    cp == 0xFE0F || cp == 0x200D || cp in 0x1F1E6..0x1F1FF
            if (!emoji) sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    /** Une frases muy cortas con la siguiente (menos cortes y menos arranques del motor de voz). */
    fun mergeShort(chunks: List<String>, maxLen: Int = 220, minLen: Int = 60): List<String> {
        val out = mutableListOf<String>()
        for (c in chunks) {
            val last = out.lastOrNull()
            if (last != null && last.length < minLen && last.length + 1 + c.length <= maxLen) {
                out[out.lastIndex] = "$last $c"
            } else out.add(c)
        }
        return out
    }

    /**
     * Carácter que cerraría la última comilla abierta, o `null` si está todo cerrado. Sirve para
     * distinguir un diálogo que aún se está escribiendo (hay que esperar su cierre) de un bloque
     * sin nada que decir (narración con alcance «solo diálogo», que se descarta y no debe bloquear
     * lo que venga después).
     */
    fun openQuoteClose(s: String): Char? {
        var open: Char? = null
        for (c in s) {
            when (c) {
                '"' -> open = if (open == '"') null else '"'
                '“' -> open = '”'
                '”' -> if (open == '”') open = null
                '«' -> open = '»'
                '»' -> if (open == '»') open = null
            }
        }
        return open
    }

    /** ¿Queda alguna comilla abierta? */
    fun hasOpenQuote(s: String): Boolean = openQuoteClose(s) != null

    /** Palabras de [s]: secuencias de caracteres sin espacios. */
    fun wordCount(s: String): Int = Regex("""\S+""").findAll(s).count()

    /**
     * Trozo demasiado corto para sintetizarlo solo. Cada arranque del motor paga un relleno fijo
     * (en Supertonic, un «Sí.» suelto genera hasta ~1,3 s de audio casi todo silencio), así que
     * estos trozos conviene decirlos junto a su vecino.
     */
    fun isTiny(s: String): Boolean = s.count { it.isLetterOrDigit() } < 8 || wordCount(s) < 3

    /**
     * Une los trozos minúsculos con el vecino (anterior si cabe; si no, se quedan para la unión
     * con el siguiente) sin pasar de [maxLen]. Menos arranques del motor y menos pausas falsas.
     */
    fun mergeTiny(chunks: List<String>, maxLen: Int = 220): List<String> {
        val out = mutableListOf<String>()
        for (c in chunks) {
            val last = out.lastOrNull()
            if (last != null && (isTiny(c) || isTiny(last)) && last.length + 1 + c.length <= maxLen) {
                out[out.lastIndex] = "$last $c"
            } else out.add(c)
        }
        return out
    }

    /**
     * Parte el texto en frases de a lo sumo [maxLen] caracteres, cortando en . ! ? … o salto de
     * línea; si una frase es demasiado larga se corta en la coma o el espacio más cercano.
     */
    fun chunks(text: String, maxLen: Int = 220): List<String> {
        val limit = maxLen.coerceAtLeast(20)
        val out = mutableListOf<String>()
        val sentence = StringBuilder()
        fun flush() {
            val s = sentence.toString().trim()
            sentence.clear()
            if (s.isEmpty()) return
            var rest = s
            while (rest.length > limit) {
                var cut = rest.lastIndexOfAny(charArrayOf(',', ';', ':'), limit - 1)
                if (cut < limit / 3) cut = rest.lastIndexOf(' ', limit - 1)
                if (cut <= 0) cut = limit - 1
                out.add(rest.substring(0, cut + 1).trim())
                rest = rest.substring(cut + 1).trim()
            }
            if (rest.isNotEmpty()) out.add(rest)
        }
        for ((i, ch) in text.withIndex()) {
            sentence.append(ch)
            // Un punto pegado a una letra o cifra (3.5, p.ej., www.x) no termina la frase; tampoco los de "...".
            val glued = ch == '.' && i + 1 < text.length && (text[i + 1].isLetterOrDigit() || text[i + 1] == '.')
            if (!glued && (ch == '.' || ch == '!' || ch == '?' || ch == '…' || ch == '\n')) flush()
        }
        flush()
        return mergeShort(out.filter { s -> s.any { it.isLetterOrDigit() } }, limit)
    }
}
