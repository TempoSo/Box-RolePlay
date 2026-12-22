package com.google.ai.edge.gallery.data.characters

/**
 * Parte un mensaje que todavía se está generando en trozos listos para la voz.
 *
 * El primer trozo es corto para que el TTS empiece cuanto antes: la primera cláusula (coma, dos
 * puntos o punto y coma) o, si no hay, unas pocas palabras ([FIRST_MAX_WORDS]) tras esperar a la
 * primera coma hasta [FIRST_COMMA_WORDS] palabras para no partirla a la mitad («El amor es un
 * vínculo | profundo de afecto,» suena mal). A partir de ahí se entrega la **frase completa** si
 * termina dentro de la ventana en vivo ([maxLiveChars]) caracteres; si no, se corta en la última **coma o punto y
 * coma** de esa ventana, y solo si no hay ninguna se corta por un espacio. El modelo de chat escribe
 * a 4-6 palabras por segundo y esperar a la frase entera dejaba silencios de 10-30 s; la ventana de
 * 150 caracteres cabe de sobra en el audio del trozo anterior. Cortar en una coma conserva la
 * entonación de continuación; cortar a mitad de cláusula hace que el motor cierre la frase con
 * caída de punto y suene a alguien que no sabe puntuar. Los dos puntos no cierran el trozo (una
 * lista sigue después) y el punto de «1.» no cuenta como final de frase.
 *
 * Los trozos minúsculos («Sí.») se unen al vecino: sintetizarlos solos cuesta hasta un segundo de
 * relleno del motor. Si el trozo minúsculo queda al final de lo generado, se espera a la frase
 * siguiente (o a [finish]) en vez de mandarlo solo.
 *
 * Lógica pura y determinista.
 */
class SpeechStreamer(
    private val scope: SpeechScope,
    /**
     * Ventana en vivo: cuántos caracteres se espera antes de cortar por cláusula o espacio. Depende
     * del motor (TtsManager.liveWindowFor): 220 para todos (frases completas).
     */
    private val maxLiveChars: Int = 150,
    /**
     * true para todos los motores (Pocket, Kokoro, Supertonic y MediaPipe): solo corta en final de
     * frase (o al llegar a [MAX_CHARS]), nunca en una coma ni por espacio a mitad de cláusula. Así
     * la voz espera al punto y lee la frase entera en vez de trozos de 5-10 palabras con entonación
     * de frase terminada.
     */
    private val sentenceOnly: Boolean = false,
    /**
     * true para todos los motores: si el primer trozo es minúsculo («Sí.»), se espera a la frase
     * siguiente y se leen juntos en vez de pagar el relleno fijo del motor y dejar un hueco.
     */
    private val holdTinyFirst: Boolean = false,
) {
    /** Cláusula mínima antes de cortar; se escala con la ventana para no dominarla. */
    private val minLiveChars = minOf(24, maxLiveChars / 3)

    /** Texto mínimo detrás de un trozo minúsculo para unirlo y seguir. */
    private val minMergeChars = minOf(40, maxLiveChars / 2)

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
        val prefix = rest.substring(0, cut)
        var chunks = chunksOf(prefix)
        var usado = cut
        if (chunks.isEmpty()) {
            // Sin texto pronunciable. Si hay una comilla abierta, la frase se está escribiendo: se
            // alarga el corte hasta su cierre para poder decirla entera (si aún no ha llegado, se
            // espera). Si es un bloque que no se va a leer nunca (narración con alcance «solo
            // diálogo», solo formato…), hay que avanzar: si no, el troceador se queda atascado en
            // ese bloque y toda la voz posterior se retiene hasta el final de la respuesta.
            val cierre = SpeechText.openQuoteClose(prefix)
            if (cierre == null) {
                emittedRaw += cut
                return emptyList()
            }
            val fin = rest.indexOf(cierre, cut)
            if (fin < 0) {
                // Una comilla sin cerrar durante cientos de caracteres no es un diálogo: se avanza
                // para que no bloquee el resto de la respuesta.
                if (rest.length - cut > 500) emittedRaw += cut
                return emptyList()
            }
            val cortado = rest.substring(0, fin + 1)
            chunks = chunksOf(cortado)
            if (chunks.isEmpty()) return emptyList()
            usado = fin + 1
        }
        // Un «Sí.» suelto cuesta ~1 s de relleno del motor: se espera a la frase siguiente. El
        // primer trozo no se retiene nunca salvo en motores con [holdTinyFirst]: ahí manda la
        // latencia de arranque, pero un relleno de 1,3 s en Supertonic suena peor que esperar.
        if ((!first || holdTinyFirst) && chunks.size == 1 && SpeechText.isTiny(chunks[0])) {
            // En modo frase (Pocket) no se corta por espacio para unir: se espera a que la frase
            // siguiente esté completa (o a finish) y se unen las dos enteras.
            if (sentenceOnly) return emptyList()
            // Trozo minúsculo («sólido).»): se une con el arranque de la frase siguiente en cuanto
            // hay texto suficiente, aunque la frase no haya terminado. Antes se retenía esperando
            // el final de una frase larga con el corte anclado, y la voz se quedaba muda.
            val detras = rest.length - usado
            if (detras >= minMergeChars) {
                // Solo se corta por un espacio: nunca a mitad de una palabra que el modelo aún
                // está escribiendo («s|i» se oiría «s i»).
                val objetivo = (usado + maxLiveChars).coerceAtMost(rest.length)
                val espacio = rest.lastIndexOf(' ', objetivo)
                if (espacio > usado + minMergeChars) {
                    val unidos = chunksOf(rest.substring(0, espacio + 1))
                    if (unidos.isNotEmpty()) {
                        emittedRaw += espacio + 1
                        return unidos
                    }
                }
            }
            return emptyList()
        }
        emittedRaw += usado
        return chunks
    }

    /** Caracteres de [fullText] que aún no se han entregado (para diagnóstico). */
    fun pending(fullText: String): Int = (fullText.length - emittedRaw).coerceAtLeast(0)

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
        if (sentenceOnly) {
            // Pocket: como la mini app, el motor recibe frases enteras (con su puntuación final) y
            // se evita el corte por coma o por espacio que obligaba a cerrar a la fuerza el trozo
            // con un punto inventado. Hasta MAX_CHARS el máximo coincide con SpeechText.chunks.
            val head = if (text.length > MAX_CHARS) text.substring(0, MAX_CHARS) else text
            val sentence = sentenceEnd(head)
            if (sentence > 0) return sentence
            if (text.length >= MAX_CHARS) return boundedCut(text)
            return 0
        }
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

        // En vivo el modelo escribe a 4-6 palabras por segundo: esperar a la frase entera deja
        // silencios de 10-30 s. Se entrega cada frase o, si no ha terminado, el final de la
        // última cláusula dentro de una ventana de ~150 caracteres. El espacio es el último
        // recurso: cortar a mitad de cláusula hace que el motor cierre la entonación como si
        // hubiera un punto y suena a alguien que no sabe puntuar.
        val head = if (text.length > maxLiveChars) text.substring(0, maxLiveChars) else text
        val sentence = sentenceEnd(head)
        if (sentence > 0) return sentence
        val clause = head.indexOfLast { it == ',' || it == ';' }
        if (clause >= minLiveChars) return clause + 1
        if (text.length >= maxLiveChars) {
            // Sin puntuación en toda la ventana: se corta por el último espacio para no quedarse mudo,
            // pero sin dejar un conector suelto al final («…estoy aquí para» | «escucharte»).
            val space = head.lastIndexOf(' ')
            if (space >= maxLiveChars * 2 / 3) return safeSpaceCut(text, space, minLiveChars)
        }
        if (text.length >= MAX_CHARS) return boundedCut(text)
        return 0
    }

    /**
     * Corte en [space] evitando terminar el trozo con una palabra débil (preposición, artículo,
     * conjunción…) que suena a frase partida. Si el último espacio deja un conector al final,
     * retrocede al espacio anterior siempre que no se baje de [minCut].
     */
    private fun safeSpaceCut(text: String, space: Int, minCut: Int): Int {
        var cut = space
        while (cut > minCut) {
            var start = cut - 1
            while (start >= 0 && !text[start].isWhitespace()) start--
            val word = text.substring(start + 1, cut).lowercase().trim { !it.isLetter() }
            if (word !in WEAK_ENDINGS) break
            if (start < minCut) break
            cut = start
        }
        return cut + 1
    }

    /**
     * Índice justo después del último final de frase real: sin decimales («3.5»), sin puntos
     * suspensivos («...») y sin el punto de una lista («1. África», «### 1. …»).
     */
    private fun sentenceEnd(text: String): Int {
        var end = -1
        for (i in text.indices) {
            when (text[i]) {
                '\n' -> end = i + 1
                '.', '!', '?', '…' -> {
                    if (text[i] == '.' && isListMarkerDot(text, i)) continue
                    // En streaming un punto tras un dígito al final del texto aún puede ser el de
                    // «42.195» («42.» + «195» en el próximo token): se espera a ver el siguiente.
                    if (text[i] == '.' && i == text.length - 1 && i > 0 && text[i - 1].isDigit()) continue
                    val glued =
                        text[i] == '.' && i + 1 < text.length &&
                            (text[i + 1].isLetterOrDigit() || text[i + 1] == '.')
                    if (!glued) end = i + 1
                }
            }
        }
        return end
    }

    /** ¿El punto en [dot] cierra un número de lista («1.», «**2.**», «### 3.»)? */
    private fun isListMarkerDot(text: String, dot: Int): Boolean {
        if (dot == 0 || !text[dot - 1].isDigit()) return false
        var j = dot - 1
        while (j >= 0 && text[j].isDigit()) j--
        var k = j
        while (k >= 0 && text[k] != '\n') {
            val c = text[k]
            if (c != ' ' && c != '\t' && c != '*' && c != '#' && c != '_' && c != '-' && c != '>' && c != '+') return false
            k--
        }
        return true
    }

    /** Corte dentro de [MAX_CHARS]: la cláusula cercana al límite o, si no, el último espacio. */
    private fun boundedCut(text: String): Int {
        val window = text.substring(0, MAX_CHARS)
        val clause = window.indexOfLast { it == ',' || it == ';' }
        if (clause >= MAX_CHARS * 2 / 3) return clause + 1
        val space = window.lastIndexOf(' ')
        return if (space > MAX_CHARS / 3) safeSpaceCut(text, space, MAX_CHARS / 3) else MAX_CHARS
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
        /** Tope duro de un trozo: uno vacío costaría muchos segundos. */
        const val MAX_CHARS = 220
        /** Conectores que no deben quedar como última palabra de un trozo cortado por espacio. */
        val WEAK_ENDINGS = setOf(
            "a", "al", "de", "del", "el", "la", "los", "las", "un", "una", "unos", "unas",
            "y", "e", "o", "u", "que", "para", "por", "con", "sin", "en", "entre", "sobre",
            "hasta", "desde", "mi", "tu", "su", "mis", "tus", "sus", "lo", "le", "les", "se",
            "me", "te", "nos", "os", "si", "no", "muy", "mas", "más", "pero", "sino", "aunque",
            "porque", "cuando", "como", "donde", "quien", "cual", "este", "esta", "estos",
            "estas", "ese", "esa", "esos", "esas", "todo", "toda", "todos", "todas", "otro",
            "otra", "tan", "tanto", "cada", "tambien", "también", "tampoco", "ya", "aun",
            "aún", "ademas", "además", "entonces", "pues", "ni", "mediante", "durante",
            "según", "segun", "contra", "hacia", "tras",
        )
    }
}
