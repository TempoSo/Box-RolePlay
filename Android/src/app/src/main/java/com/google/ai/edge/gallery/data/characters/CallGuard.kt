package com.google.ai.edge.gallery.data.characters

/**
 * Guardarraíles deterministas del modo llamada: no se confía solo en el prompt del modelo (~4B).
 *  - [isNoiseTranscript]: ignora muletillas/ruido que el ASR entrega como si fueran un turno.
 *  - [firstLoop]/[trimLoop]: detecta repeticiones de frases o secuencias dentro de la respuesta
 *    en streaming para cortar el bucle antes de que se convierta en un monólogo.
 *  - [exceedsLimit]/[trimToLimit]: tope duro de caracteres para motores que ignoran el tope de
 *    tokens (LiteRT) y para respuestas que se alargan.
 *
 * Todo es lógica pura y determinista (sin Android) para poder probarla sin motor ni UI.
 */
object CallGuard {
    const val MAX_RESPONSE_CHARS = 360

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
     * Transcripción que no aporta nada (vacía, «mm», «mm-hmm», «eh», «ajá»…). «Sí» y «no» no se
     * filtran: son respuestas válidas.
     */
    fun isNoiseTranscript(text: String): Boolean {
        val compact = text.lowercase().filter { it.isLetter() }
        if (compact.isEmpty()) return true
        return NOISE.matches(compact)
    }

    /** ¿La respuesta ya supera el tope de caracteres del modo llamada? */
    fun exceedsLimit(text: String, maxChars: Int = MAX_RESPONSE_CHARS): Boolean =
        text.length > maxChars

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
     * Recorta a [maxChars] intentando cerrar en el último final de frase; si no hay, corta por
     * espacio y añade puntos suspensivos. El texto nunca sirve para alargar la llamada.
     */
    fun trimToLimit(text: String, maxChars: Int = MAX_RESPONSE_CHARS): String {
        if (text.length <= maxChars) return text
        val limit = maxChars.coerceAtLeast(20)
        var sentenceEnd = -1
        for (i in 0 until minOf(limit, text.length)) {
            val c = text[i]
            if (c != '.' && c != '!' && c != '?' && c != '…') continue
            if (c == '.' && i + 1 < text.length && (text[i + 1].isDigit() || text[i + 1] == '.')) continue
            sentenceEnd = i + 1
        }
        if (sentenceEnd > 0 && sentenceEnd >= limit / 3) return text.substring(0, sentenceEnd).trim()
        val space = text.lastIndexOf(' ', limit)
        return if (space > limit / 2) text.substring(0, space).trimEnd() + "…"
        else text.substring(0, limit).trimEnd()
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
