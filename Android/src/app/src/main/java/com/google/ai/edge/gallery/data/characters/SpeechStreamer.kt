package com.google.ai.edge.gallery.data.characters

/**
 * Parte un mensaje que todavía se está generando en trozos listos para la voz.
 *
 * El primer trozo es corto para que el TTS empiece cuanto antes: la primera cláusula (coma, dos
 * puntos o punto y coma) o, si no hay, unas pocas palabras ([FIRST_MAX_WORDS]) tras esperar a la
 * primera coma hasta [FIRST_COMMA_WORDS] palabras para no partirla a la mitad («El amor es un
 * vínculo | profundo de afecto,» suena mal). A partir de ahí se entrega la **frase completa** hasta
 * . ! ? … o salto de línea: la reproducción va por delante (el sintetizador prepara el trozo
 * siguiente mientras suena el actual), así que ya no hace falta cortar por comas; una frase entera
 * amortiza el coste fijo de cada arranque del motor y conserva la entonación de la coma dentro del
 * texto. Si el modelo escribe un párrafo sin puntuación, se corta al llegar a [MAX_CHARS] por la
 * cláusula o el espacio más cercano para no quedarse esperando.
 *
 * Los trozos minúsculos («Sí.») se unen al vecino: sintetizarlos solos cuesta hasta un segundo de
 * relleno del motor. Si el trozo minúsculo queda al final de lo generado, se espera a la frase
 * siguiente (o a [finish]) en vez de mandarlo solo.
 *
 * Lógica pura y determinista.
 */
class SpeechStreamer(private val scope: SpeechScope) {
    /** Caracteres del texto original ya entregados. */
    private var emittedRaw = 0

    private fun chunksOf(text: String): List<String> =
        SpeechText.mergeTiny(SpeechText.chunks(SpeechText.extract(text, scope), MAX_CHARS), MAX_CHARS)
            .filter { it.isNotBlank() }

    /** [fullText]: todo lo generado hasta ahora. Devuelve los trozos nuevos. */
    fun push(fullText: String): List<String> {
        if (fullText.length <= emittedRaw) return emptyList()
        val rest = fullText.substring(emittedRaw)
        val first = emittedRaw == 0
        val cut = safeCut(rest, first)
        if (cut <= 0) return emptyList()
        val chunks = chunksOf(rest.substring(0, cut))
        // Si no hay texto pronunciable (una comilla aún sin cerrar, solo formato…), no se avanza:
        // el siguiente push lo reintenta con más texto y no se pierde nada.
        if (chunks.isEmpty()) return emptyList()
        // Un «Sí.» suelto cuesta ~1 s de relleno del motor: se espera a la frase siguiente. El
        // primer trozo no se retiene nunca: ahí manda la latencia de arranque.
        if (!first && chunks.size == 1 && SpeechText.isTiny(chunks[0])) return emptyList()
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
     * un máximo de palabras para arrancar; después, se espera al final de la frase.
     */
    private fun safeCut(text: String, first: Boolean): Int {
        if (first) {
            // El arranque manda: se corta en la primera cláusula aunque la frase ya esté entera,
            // para que la voz empiece cuanto antes en vez de esperar 4 s de audio.
            clauseCut(text, MIN_FIRST_WORDS)?.takeIf { it <= MAX_CHARS }?.let { return it }
            // Sin cláusula: frase terminada o, si no, se espera a la primera coma hasta
            // FIRST_COMMA_WORDS palabras y se arranca a FIRST_MAX_WORDS para no dejar al TTS mudo.
            val head = if (text.length > MAX_CHARS) text.substring(0, MAX_CHARS) else text
            val sentence = sentenceEnd(head)
            if (sentence > 0) return sentence
            if (text.length >= MAX_CHARS) return boundedCut(text)
            if (SpeechText.wordCount(text) < FIRST_COMMA_WORDS) return 0
            return afterWords(text, FIRST_MAX_WORDS)
        }

        // Solo se busca dentro de una ventana: una frase kilométrica sin punto no puede bloquear
        // el TTS esperando un final que quizá tarde.
        val head = if (text.length > MAX_CHARS) text.substring(0, MAX_CHARS) else text
        val sentence = sentenceEnd(head)
        if (sentence > 0) return sentence
        if (text.length >= MAX_CHARS) return boundedCut(text)
        return 0
    }

    /** Índice justo después del último final de frase real (sin «3.5» ni «...»). */
    private fun sentenceEnd(text: String): Int {
        var end = -1
        for (i in text.indices) {
            when (text[i]) {
                '\n' -> end = i + 1
                '.', '!', '?', '…' -> {
                    val glued =
                        text[i] == '.' && i + 1 < text.length &&
                            (text[i + 1].isLetterOrDigit() || text[i + 1] == '.')
                    if (!glued) end = i + 1
                }
            }
        }
        return end
    }

    /** Corte dentro de [MAX_CHARS]: la cláusula cercana al límite o, si no, el último espacio. */
    private fun boundedCut(text: String): Int {
        val window = text.substring(0, MAX_CHARS)
        val clause = window.indexOfLast { it == ',' || it == ';' || it == ':' }
        if (clause >= MAX_CHARS * 2 / 3) return clause + 1
        val space = window.lastIndexOf(' ')
        return if (space > MAX_CHARS / 3) space + 1 else MAX_CHARS
    }

    /** Primer separador de cláusula que deje al menos [minWords] palabras delante. */
    private fun clauseCut(text: String, minWords: Int): Int? {
        for (i in text.indices) {
            if (text[i] == ',' || text[i] == ';' || text[i] == ':') {
                if (SpeechText.wordCount(text.substring(0, i)) >= minWords) return i + 1
            }
        }
        return null
    }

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
        /** Palabras que se espera la primera coma antes de arrancar sin ella. */
        const val FIRST_COMMA_WORDS = 10
        /** Tope de una frase para la voz (~35-40 palabras): más largo no aporta y un trozo
         *  vacío costaría muchos segundos. */
        const val MAX_CHARS = 220
    }
}
