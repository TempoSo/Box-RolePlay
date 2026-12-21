package com.google.ai.edge.gallery.data.characters

/**
 * Guardarraíles deterministas del modo llamada: no se confía solo en el prompt del modelo (~4B).
 *  - [isNoiseTranscript]: ignora muletillas/ruido que el ASR entrega como si fueran un turno.
 *  - [firstLoop]/[trimLoop]: detecta repeticiones de frases o secuencias dentro de la respuesta
 *    en streaming para cortar el bucle antes de que se convierta en un monólogo.
 *  - [exceedsLimit]/[trimToLimit]/[shouldCutForLimit]: tope duro de caracteres para motores que
 *    ignoran el tope de tokens (LiteRT) y para respuestas que se alargan, sin cortar la última
 *    frase a medias cuando el modelo está terminándola.
 *
 * Todo es lógica pura y determinista (sin Android) para poder probarla sin motor ni UI.
 */
object CallGuard {
    /**
     * Tope de caracteres por defecto. **0 = sin tope**: en modo llamada el estilo lo controla el
     * prompt y solo queda activo el anti-bucle; las funciones con un `maxChars` explícito siguen
     * cortando como antes.
     */
    const val MAX_RESPONSE_CHARS = 0

    /** Margen extra para que el modelo termine la frase que cruza el tope antes de cortar. */
    const val LIMIT_GRACE_CHARS = 120

    /** Una repetición debe cubrir al menos esta fracción de la oración repetida. */
    const val LOOP_SIMILARITY = 0.7

    private const val NGRAM = 6
    private const val MIN_SENTENCE_WORDS = 5
    private const val MIN_SHARED_WORDS = 5

    /** Índice donde empieza la repetición y fragmento repetido (solo para el log). */
    data class Loop(val start: Int, val repeated: String)

    private val NOISE =
        Regex("^(?:m+|h?m+|eh*|ah*|oh*|uh*|um+|em+|ejem|aj[aá]|mm?hmm?)$")

    private val WORD = Regex("[\\p{L}\\p{N}]+")

    private data class Word(val norm: String, val start: Int)

    private data class Sentence(val words: List<String>, val start: Int)

    /**
     * Frases que Whisper inventa cuando graba silencio o ruido de fondo (créditos de subtítulos,
     * cierres de vídeo…). Se comparan en letras minúsculas sin acentos ni signos.
     */
    private val HALLUCINATIONS =
        listOf(
            "amaraorg",
            "subtitulosrealizados",
            "subtituloscreados",
            "subtitulospor",
            "graciasporverelvideo",
            "suscribetealcanal",
        )

    /**
     * Transcripción que no aporta nada (vacía, «mm», «mm-hmm», «eh», «ajá»…) o que es una
     * alucinación típica del ASR con silencio. «Sí» y «no» no se filtran: son respuestas válidas.
     */
    fun isNoiseTranscript(text: String): Boolean {
        val compact =
            java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .filter { it.isLetter() }
        if (compact.isEmpty()) return true
        if (NOISE.matches(compact)) return true
        return HALLUCINATIONS.any { compact.contains(it) }
    }

    /** ¿La respuesta ya supera el tope de caracteres del modo llamada? 0 = sin tope. */
    fun exceedsLimit(text: String, maxChars: Int = MAX_RESPONSE_CHARS): Boolean =
        maxChars > 0 && text.length > maxChars

    /** ¿El texto termina en final de frase (ignora comillas o paréntesis de cierre)? */
    fun endsSentence(text: String): Boolean {
        if (text.isBlank()) return false
        val closing = "\"»”)]}'’"
        var end = text.length
        while (end > 0 && (text[end - 1].isWhitespace() || text[end - 1] in closing)) end--
        if (end <= 0) return false
        return text[end - 1] in ".!?…"
    }

    /**
     * Decide si ya toca cortar la generación por longitud. Al pasar el tope se espera a que la
     * frase en curso termine (hasta [LIMIT_GRACE_CHARS]); si no termina, se corta igualmente para
     * que la respuesta no se convierta en un monólogo. Así no se trunca la última frase a medias.
     */
    fun shouldCutForLimit(
        text: String,
        maxChars: Int = MAX_RESPONSE_CHARS,
        graceChars: Int = LIMIT_GRACE_CHARS,
    ): Boolean {
        if (maxChars <= 0) return false
        if (!exceedsLimit(text, maxChars)) return false
        if (text.length > maxChars + graceChars) return true
        return endsSentence(text)
    }

    /**
     * Heurística de eco para el barge-in: mientras el TTS habla, el micrófono también lo oye. Si
     * la transcripción es un subconjunto claro de lo que el personaje acaba de decir (una palabra
     * exacta o ≥75 % de contención en frases más largas), se descarta como eco y no corta la voz.
     * Una pregunta nueva del usuario no comparte ese porcentaje y sí interrumpe.
     */
    fun isEchoTranscript(transcript: String, assistantTexts: List<String>): Boolean {
        val asked = words(transcript).map { it.norm }
        if (asked.isEmpty()) return true
        if (assistantTexts.isEmpty()) return false
        val compactAsked = asked.joinToString("")
        val assistantWords = ArrayList<String>()
        for (t in assistantTexts) {
            if (compactAsked.length >= 4) {
                val compactAssistant = words(t).joinToString("") { it.norm }
                if (compactAssistant.contains(compactAsked)) return true
            }
            assistantWords += words(t).map { it.norm }
        }
        if (assistantWords.isEmpty()) return false
        val counts = HashMap<String, Int>()
        for (w in assistantWords) counts[w] = (counts[w] ?: 0) + 1
        var contained = 0
        for (w in asked) {
            val c = counts[w] ?: continue
            if (c > 0) {
                contained++
                counts[w] = c - 1
            }
        }
        val ratio = contained.toDouble() / asked.size
        val threshold = if (asked.size <= 3) 1.0 else 0.75
        return ratio >= threshold
    }

    /**
     * Busca una repetición dentro de la misma respuesta: una oración con ≥70 % de palabras en
     * común con otra anterior (o la misma frase exacta si es corta), o una secuencia de 6 palabras
     * que vuelve a aparecer. Devuelve la repetición más temprana o null.
     */
    fun firstLoop(text: String): Loop? {
        if (text.isBlank()) return null
        val loops = ArrayList<Loop>()
        val sentences = splitSentences(text)
        for (i in sentences.indices) {
            val actual = sentences[i]
            if (actual.words.size < MIN_SENTENCE_WORDS) continue
            for (j in i - 1 downTo 0) {
                val previa = sentences[j]
                if (previa.words.size < MIN_SENTENCE_WORDS) continue
                val shared = sharedWords(previa.words, actual.words)
                val maxSize = maxOf(previa.words.size, actual.words.size)
                val ratio = shared.toDouble() / maxSize
                val threshold = if (maxSize >= 8) LOOP_SIMILARITY else 0.85
                if (shared >= MIN_SHARED_WORDS && ratio >= threshold) {
                    loops.add(Loop(actual.start, actual.words.joinToString(" ")))
                    break
                }
            }
        }
        val words = words(text)
        val seen = HashMap<List<String>, Int>()
        for (i in 0..words.size - NGRAM) {
            val window = words.subList(i, i + NGRAM).map { it.norm }
            // Ventanas de puro relleno («de la que…») no cuentan; hace falta contenido real.
            if (window.count { it.length >= 4 } < 2) continue
            val prev = seen[window]
            if (prev != null && i - prev >= NGRAM) {
                loops.add(Loop(words[i].start, window.joinToString(" ")))
            } else if (prev == null) {
                seen[window] = i
            }
        }
        return loops.minByOrNull { it.start }
    }

    /** Recorta la respuesta desde el inicio de la repetición detectada (conserva la primera vez). */
    fun trimLoop(text: String): String {
        val loop = firstLoop(text) ?: return text
        val cut = text.substring(0, loop.start).trimEnd().trimEnd(',', ';', ':', ' ')
        return cut.ifEmpty { text.substring(0, loop.start).trim() }
    }

    /**
     * Recorta a [maxChars] intentando conservar la frase entera que cruza el tope (si termina dentro
     * de [graceChars]); si no, cierra en el último final de frase anterior. Solo como último recurso
     * corta por espacio y añade puntos suspensivos.
     */
    fun trimToLimit(
        text: String,
        maxChars: Int = MAX_RESPONSE_CHARS,
        graceChars: Int = LIMIT_GRACE_CHARS,
    ): String {
        if (maxChars <= 0 || text.length <= maxChars) return text
        val limit = maxChars.coerceAtLeast(20)
        val after = firstSentenceEnd(text, limit, minOf(text.length, limit + graceChars))
        if (after > 0) return text.substring(0, after).trim()
        val sentenceEnd = lastSentenceEnd(text, limit)
        if (sentenceEnd > 0 && sentenceEnd >= limit / 3) return text.substring(0, sentenceEnd).trim()
        val space = text.lastIndexOf(' ', limit)
        return if (space > limit / 2) text.substring(0, space).trimEnd() + "…"
        else text.substring(0, limit).trimEnd()
    }

    private fun isSentenceEnd(text: String, i: Int): Boolean {
        val c = text[i]
        if (c != '.' && c != '!' && c != '?' && c != '…') return false
        // Un punto decimal («3.5») o de elipsis seguida no cierra frase.
        if (c == '.' && i + 1 < text.length && (text[i + 1].isDigit() || text[i + 1] == '.')) return false
        return true
    }

    private fun firstSentenceEnd(text: String, from: Int, to: Int): Int {
        for (i in from.coerceAtLeast(0) until to.coerceAtMost(text.length)) {
            if (isSentenceEnd(text, i)) return i + 1
        }
        return -1
    }

    private fun lastSentenceEnd(text: String, to: Int): Int {
        for (i in to.coerceAtMost(text.length) - 1 downTo 0) {
            if (isSentenceEnd(text, i)) return i + 1
        }
        return -1
    }

    private fun words(text: String): List<Word> =
        WORD.findAll(text).map { m -> Word(m.value.lowercase(), m.range.first) }.toList()

    private fun splitSentences(text: String): List<Sentence> {
        val out = ArrayList<Sentence>()
        var start = 0
        fun flush(endExclusive: Int) {
            val part = text.substring(start, endExclusive)
            val ws = words(part)
            if (ws.isNotEmpty()) {
                out.add(Sentence(ws.map { it.norm }, start + ws.first().start))
            }
            start = endExclusive
        }
        for (i in text.indices) {
            val c = text[i]
            val decimal =
                c == '.' &&
                    i + 1 < text.length &&
                    (text[i + 1].isDigit() || text[i + 1] == '.')
            if (c == '\n' || ((c == '.' || c == '!' || c == '?' || c == '…') && !decimal)) {
                flush(i + 1)
            }
        }
        flush(text.length)
        return out
    }

    /** Palabras en común con multiplicidad (una palabra repetida solo cuenta las veces presentes). */
    private fun sharedWords(a: List<String>, b: List<String>): Int {
        val counts = HashMap<String, Int>()
        for (w in a) counts[w] = (counts[w] ?: 0) + 1
        var shared = 0
        for (w in b) {
            val c = counts[w] ?: continue
            if (c > 0) {
                shared++
                counts[w] = c - 1
            }
        }
        return shared
    }
}
