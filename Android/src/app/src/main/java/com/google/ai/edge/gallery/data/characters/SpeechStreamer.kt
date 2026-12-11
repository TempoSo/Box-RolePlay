package com.google.ai.edge.gallery.data.characters

/**
 * Parte un mensaje que todavía se está generando en trozos listos para la voz.
 *
 * La primera entrega es corta para que el TTS empiece cuanto antes: primera cláusula (coma, dos
 * puntos o punto y coma) o, si no hay, unas pocas palabras. Después entrega frases completas; si el
 * modelo escribe un párrafo sin puntuación, corta por cláusulas o por un máximo de palabras para no
 * quedarse esperando al final. Ya no retiene la última frase completa: si hay un punto, se puede
 * decir. Solo se guarda la cola que aún no ha terminado.
 *
 * Lógica pura y determinista.
 */
class SpeechStreamer(private val scope: SpeechScope) {
    /** Caracteres del texto original ya entregados. */
    private var emittedRaw = 0

    private fun chunksOf(text: String): List<String> =
        SpeechText.chunks(SpeechText.extract(text, scope)).filter { it.isNotBlank() }

    /** [fullText]: todo lo generado hasta ahora. Devuelve los trozos nuevos. */
    fun push(fullText: String): List<String> {
        if (fullText.length <= emittedRaw) return emptyList()
        val rest = fullText.substring(emittedRaw)
        val cut = safeCut(rest, first = emittedRaw == 0)
        if (cut <= 0) return emptyList()
        val prefix = rest.substring(0, cut)
        val chunks = chunksOf(prefix)
        // Si no hay texto pronunciable (una comilla aún sin cerrar, solo formato…), no se avanza:
        // el siguiente push lo reintenta con más texto y no se pierde nada.
        if (chunks.isEmpty()) return emptyList()
        emittedRaw += cut
        return chunks
    }

    /** Al terminar: lo que falta de [fullText]. */
    fun finish(fullText: String): List<String> {
        if (fullText.length <= emittedRaw) return emptyList()
        val rest = fullText.substring(emittedRaw)
        emittedRaw = fullText.length
        return chunksOf(rest)
    }

    /**
     * Punto de corte seguro en [text]: frase completa si ya hay alguna; si no, primera cláusula o
     * un máximo de palabras para arrancar; después, cláusulas o un máximo mayor.
     */
    private fun safeCut(text: String, first: Boolean): Int {
        val sentence = text.indexOfLast { it == '.' || it == '!' || it == '?' || it == '…' || it == '\n' }
        if (sentence >= 0) return sentence + 1

        val minWords = if (first) MIN_FIRST_WORDS else MIN_NEXT_WORDS
        clauseCut(text, minWords)?.let { return it }

        val maxWords = if (first) FIRST_MAX_WORDS else MAX_NEXT_WORDS
        return if (countWords(text) >= maxWords) afterWords(text, maxWords) else 0
    }

    /** Primer separador de cláusula que deje al menos [minWords] palabras delante. */
    private fun clauseCut(text: String, minWords: Int): Int? {
        for (i in text.indices) {
            if (text[i] == ',' || text[i] == ';' || text[i] == ':') {
                if (countWords(text.substring(0, i)) >= minWords) return i + 1
            }
        }
        return null
    }

    private fun countWords(text: String): Int = Regex("""\S+""").findAll(text).count()

    /** Índice justo después de la palabra [words] (sin los espacios siguientes). */
    private fun afterWords(text: String, words: Int): Int {
        var count = 0
        var i = 0
        while (i < text.length) {
            while (i < text.length && text[i].isWhitespace()) i++
            if (i >= text.length) break
            count++
            while (i < text.length && !text[i].isWhitespace()) i++
            // No cortar justo al final de un texto que aún se está escribiendo: la última
            // "palabra" puede estar a medias ("m" de "mira"). Se espera al siguiente push.
            if (count >= words) return if (i < text.length) i else 0
        }
        return 0
    }

    private companion object {
        const val MIN_FIRST_WORDS = 2
        const val FIRST_MAX_WORDS = 5
        const val MIN_NEXT_WORDS = 6
        const val MAX_NEXT_WORDS = 12
    }
}
