package com.google.ai.edge.gallery.data.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechStreamerTest {
    private val text =
        "*Ella sonríe y te mira.* \"Hola, Héctor. Me alegra verte por aquí.\" Hoy es un buen día para empezar algo nuevo. " +
            "Sí. No. Vamos a caminar un rato por el parque, si te parece bien, y luego hablamos de todo lo que pasó ayer en el trabajo… ¿Qué opinas?"

    private fun streamed(scope: SpeechScope, step: Int): List<String> {
        val s = SpeechStreamer(scope)
        val out = mutableListOf<String>()
        var i = 0
        while (i < text.length) { i = minOf(text.length, i + step); out += s.push(text.substring(0, i)) }
        out += s.finish(text)
        return out
    }

    private fun norm(s: String): String = s.replace(Regex("\\s+"), " ").trim()

    @Test fun streamingTextEqualsWholeForAnyStepAndScope() {
        for (scope in SpeechScope.entries) {
            val whole = norm(SpeechText.extract(text, scope))
            for (step in listOf(1, 3, 7, 25, 1000)) {
                assertEquals("scope=$scope step=$step", whole, norm(streamed(scope, step).joinToString(" ")))
            }
        }
    }

    @Test fun startsWithTheFirstClause() {
        val s = SpeechStreamer(SpeechScope.ALL)
        assertEquals(listOf("Hola, un gusto,"), s.push("Hola, un gusto, ayudarte en esto"))
    }

    @Test fun startsAfterAFewWordsWhenThereIsNoPunctuation() {
        val s = SpeechStreamer(SpeechScope.ALL)
        val out = s.push("Hola un gusto ayudarte en esto con lo que sea y más")
        assertTrue(out.isNotEmpty())
        assertEquals("Hola un gusto ayudarte en", out.first())
    }

    @Test fun firstChunkWaitsForTheCommaInsteadOfCuttingAtFiveWords() {
        val s = SpeechStreamer(SpeechScope.ALL)
        // Cinco palabras sin coma: antes el corte de emergencia disparaba aquí y partía la cláusula.
        assertTrue(s.push("El amor es un vínculo").isEmpty())
        assertEquals(
            listOf("El amor es un vínculo profundo de afecto,"),
            s.push("El amor es un vínculo profundo de afecto,"),
        )
    }

    @Test fun aSentenceUpToSixteenWordsIsNotSplit() {
        val s = SpeechStreamer(SpeechScope.ALL)
        val antes = "Hola, un gusto, "
        s.push(antes)
        val frase = "también puede designar a la persona amada o al esmero puesto en una obra"
        // 14 palabras sin punto: antes se partía en 12 + 2 por el máximo viejo.
        assertTrue(s.push(antes + frase).isEmpty())
        assertEquals(listOf("$frase."), s.push("$antes$frase."))
    }

    @Test fun exampleChunksByClausesWithinTheLiveBudget() {
        val texto =
            "El amor es un vínculo profundo de afecto, inclinación o entrega hacia alguien o algo, " +
                "que combina emociones, cuidado, respeto y, a menudo, una decisión sostenida en el " +
                "tiempo. Según el Diccionario de la lengua española de la RAE, también puede " +
                "designar a la persona amada o al esmero puesto en una obra."
        val s = SpeechStreamer(SpeechScope.ALL)
        val out = mutableListOf<String>()
        for (i in 1..texto.length) out += s.push(texto.substring(0, i))
        out += s.finish(texto)
        assertEquals(
            listOf(
                "El amor es un vínculo profundo de afecto,",
                "inclinación o entrega hacia alguien o algo,",
                "que combina emociones, cuidado,",
                "respeto y, a menudo, una decisión sostenida en el tiempo.",
                "Según el Diccionario de la lengua española de la RAE,",
                "también puede designar a la persona amada o al esmero puesto en una obra.",
            ),
            out,
        )
        // La gracia es que ningún trozo supere la ventana en vivo: el modelo escribe despacio
        // y esperar a la frase entera dejaba silencios de 10-30 s.
        assertTrue(out.all { it.length <= 150 })
    }

    @Test fun theWindowReachesTheNextCommaInsteadOfCuttingAtASpace() {
        val s = SpeechStreamer(SpeechScope.ALL)
        s.push("Hola, un gusto, ")
        val larga =
            "hay una frase muy larga sin ninguna pausa hasta que llegamos a la coma que está bastante " +
                "lejos del principio de todo"
        val texto = "Hola, un gusto, $larga, y luego sigue el resto de la frase con más palabras todavía."
        val out = mutableListOf<String>()
        for (i in 40..texto.length) out += s.push(texto.substring(0, i))
        out += s.finish(texto)
        // La coma está más allá de los 90 caracteres: antes se cortaba por espacio a mitad de
        // cláusula; ahora se espera a la coma y la entonación continúa.
        assertEquals("hay una frase muy larga sin ninguna pausa hasta que llegamos a la coma que está bastante lejos del principio de todo,", out.first())
    }

    @Test fun aColonDoesNotCloseTheChunk() {
        val s = SpeechStreamer(SpeechScope.ALL)
        s.push("Hola, un gusto, ")
        val texto =
            "Hola, un gusto, hay dos grupos claros y distintos: los rocosos, que son pequeños, y los gaseosos."
        val out = mutableListOf<String>()
        for (i in 40..texto.length) out += s.push(texto.substring(0, i))
        out += s.finish(texto)
        // Los dos puntos no cierran el trozo (seguiría con caída de punto y luego la lista).
        assertEquals("hay dos grupos claros y distintos: los rocosos,", out.first())
    }

    @Test fun aListNumberIsNotASentenceEnd() {
        val s = SpeechStreamer(SpeechScope.ALL)
        val frase = "1. África es el continente más grande y tiene muchos países."
        // El número de lista no se lee en voz alta: el TTS recibe solo la frase.
        assertEquals(listOf("África es el continente más grande y tiene muchos países."), s.push(frase))
    }

    @Test fun noCortaDejandoUnConectorSueltoAlFinal() {
        val s = SpeechStreamer(SpeechScope.ALL, maxLiveChars = 30)
        s.push("Hola, un gusto, ")
        assertEquals(
            listOf("estoy aquí contigo"),
            s.push("Hola, un gusto, estoy aquí contigo para escucharte"),
        )
    }

    @Test fun pocketRetieneElPrimerTrozoMinusculoHastaLaFraseSiguiente() {
        val s = SpeechStreamer(SpeechScope.ALL, maxLiveChars = 220, sentenceOnly = true, holdTinyFirst = true)
        assertTrue(s.push("¡Hola!").isEmpty())
        assertEquals(listOf("¡Hola! Claro que sí."), s.push("¡Hola! Claro que sí."))
    }

    @Test fun aClauseIsDeliveredBeforeTheSentenceEnds() {
        val s = SpeechStreamer(SpeechScope.ALL)
        s.push("Hola, un gusto, ")
        assertEquals(
            listOf("esto es una cláusula larga de prueba,"),
            s.push("Hola, un gusto, esto es una cláusula larga de prueba, y sigue la frase con más texto"),
        )
    }

    @Test fun firstChunkIsTheClauseEvenWhenTheSentenceIsAlreadyComplete() {
        val s = SpeechStreamer(SpeechScope.ALL)
        // El arranque no debe esperar a que termine la frase entera: manda la latencia.
        assertEquals(
            listOf("El amor es un vínculo profundo de afecto,"),
            s.push("El amor es un vínculo profundo de afecto, inclinación o entrega hacia alguien o algo."),
        )
    }

    @Test fun aTinySentenceWaitsForTheNextOne() {
        val s = SpeechStreamer(SpeechScope.ALL)
        s.push("Hola, un gusto, ")
        // «Sí.» solo pagaría el relleno fijo del motor; se une a la frase siguiente.
        assertTrue(s.push("Hola, un gusto, Sí.").isEmpty())
        assertEquals(listOf("Sí. Claro que sí."), s.push("Hola, un gusto, Sí. Claro que sí."))
    }

    @Test fun aTinyTailIsSaidAtTheEndAnyway() {
        val s = SpeechStreamer(SpeechScope.ALL)
        s.push("Hola, un gusto, ")
        assertTrue(s.push("Hola, un gusto, Sí.").isEmpty())
        assertEquals(listOf("Sí."), s.finish("Hola, un gusto, Sí."))
    }

    @Test fun supertonicRetieneElPrimerTrozoMinusculoHastaLaFraseSiguiente() {
        // Un «Sí.» suelto en Supertonic cuesta ~1,3 s de relleno; se une a la frase que viene.
        val s = SpeechStreamer(SpeechScope.ALL, maxLiveChars = 150, holdTinyFirst = true)
        assertTrue(s.push("Sí.").isEmpty())
        assertEquals(listOf("Sí. Claro que sí."), s.push("Sí. Claro que sí."))
    }

    @Test fun aBlankLineBetweenParagraphsDoesNotStall() {
        // El fallo real del 14/12: tras «…del universo.» venía «\n\n» y el troceador cortaba ahí
        // (2 caracteres sin nada que decir) y se quedaba clavado, reteniendo todo lo demás.
        val texto =
            "¡Hola! Estoy muy bien, gracias por preguntar. ¡Claro que sí! Me encanta hablar de los " +
                "planetas, es uno de los temas más fascinantes del universo.\n\n" +
                "Para empezar, el Sistema Solar es nuestro hogar.\n\n---\n\n" +
                "### ¿Qué es un Planeta?\n\n" +
                "En términos sencillos, un planeta es un cuerpo celeste que orbita una estrella."
        val s = SpeechStreamer(SpeechScope.ALL)
        val out = mutableListOf<String>()
        var trasElSaltoEnVivo = false
        var trasLaReglaEnVivo = false
        for (i in 1..texto.length) {
            val nuevos = s.push(texto.substring(0, i))
            if (nuevos.any { it.startsWith("Para empezar") }) trasElSaltoEnVivo = true
            if (nuevos.any { it.startsWith("¿Qué es") }) trasLaReglaEnVivo = true
            out += nuevos
        }
        out += s.finish(texto)
        assertTrue("el párrafo tras «\\n\\n» debe salir en vivo", trasElSaltoEnVivo)
        assertTrue("la sección tras «---» debe salir en vivo", trasLaReglaEnVivo)
        assertTrue(out.none { it.isBlank() })
    }

    @Test fun dialogueScopeSkipsNarrationInsteadOfStalling() {
        val s = SpeechStreamer(SpeechScope.DIALOGUE_ONLY)
        val saludo = "\"Hola, un gusto, ayudarte en esto.\" "
        assertEquals(listOf("Hola, un gusto, ayudarte en esto."), s.push(saludo))
        // Narración larga sin comillas: no hay nada que decir, pero no puede bloquear el diálogo
        // que venga después (eso dejaba la voz muda hasta el final de la respuesta).
        val narracion = saludo + "*Ella sonríe y se aparta el pelo, mirando por la ventana mientras piensa qué decir.* "
        assertTrue(s.push(narracion).isEmpty())
        assertEquals(
            listOf("Claro que sí, dime."),
            s.push(narracion + "\"Claro que sí, dime.\""),
        )
    }

    @Test fun anOpenQuoteStillWaits() {
        val s = SpeechStreamer(SpeechScope.DIALOGUE_ONLY)
        // La comilla aún no se ha cerrado: se espera, no se avanza.
        assertTrue(s.push("\"Hola, un gusto,").isEmpty())
        assertEquals(listOf("Hola, un gusto, vamos allá."), s.push("\"Hola, un gusto, vamos allá.\""))
    }

    @Test fun aTinySentenceAnchoredAtANewlineIsSaid() {
        // Caso real del 14/12: «sólido).» quedaba como trozo minúsculo con el corte anclado en el
        // salto de línea, y se retenía para siempre aunque la frase siguiente fuese larguísima.
        val s = SpeechStreamer(SpeechScope.ALL)
        s.push("Hola, un gusto, ")
        val texto =
            "Hola, un gusto, sólido).\n" +
                "La superficie de la Tierra está dividida en grandes placas litosféricas que se " +
                "mueven lentamente y cuyo movimiento es responsable de terremotos, volcanes y de " +
                "la formación de cadenas montañosas y dorsales oceánicas en todo el planeta."
        var emitido = false
        for (i in 40..texto.length) {
            if (s.push(texto.substring(0, i)).any { it.contains("sólido") }) emitido = true
        }
        assertTrue("el trozo minúsculo no puede quedarse retenido para siempre", emitido)
    }

    @Test fun shortTextWithoutPunctuationWaits() {
        assertTrue(SpeechStreamer(SpeechScope.ALL).push("Hola").isEmpty())
    }

    @Test fun completeSentencesAreNotHeldBack() {
        val s = SpeechStreamer(SpeechScope.ALL)
        val a = "Esta es una primera frase bastante larga para que no se una con otra cosa. "
        val b = "Esta es la segunda frase, también larga, y por eso se queda separada de la primera. "
        assertEquals(1, s.push(a).size)
        assertEquals(1, s.push(a + b).size)
    }

    @Test fun supertonicEnVivoEsperaAlPuntoYNoCortaPorComa() {
        // Misma configuración que TtsManager para Supertonic: frase completa hasta el punto.
        val s = SpeechStreamer(SpeechScope.ALL, maxLiveChars = 220, sentenceOnly = true, holdTinyFirst = true)
        val frase =
            "Los planetas rocosos son Mercurio, Venus, la Tierra y Marte, y los gaseosos son " +
                "Júpiter, Saturno, Urano y Neptuno. Luego vienen los detalles."
        assertTrue("no debe cortar en la primera coma", s.push(frase.substring(0, 60)).isEmpty())
        assertEquals(
            listOf("Los planetas rocosos son Mercurio, Venus, la Tierra y Marte, y los gaseosos son Júpiter, Saturno, Urano y Neptuno."),
            s.push(frase.substring(0, 128)),
        )
    }

    @Test fun laVentanaCortaDePocketCortaAntesQueLaDeSupertonic() {
        // Ventana general (Supertonic/Kokoro): 70 corta antes de una coma lejana y 150 la espera.
        val texto = "Hola, un gusto, esta frase es muy larga sin ninguna pausa hasta que por fin aparece " +
            "una coma que está bastante lejos del principio, y luego sigue con más texto para terminar."
        fun trozos(max: Int): List<String> {
            val s = SpeechStreamer(SpeechScope.ALL, maxLiveChars = max)
            s.push("Hola, un gusto, ")
            val out = mutableListOf<String>()
            for (i in 40..texto.length) out += s.push(texto.substring(0, i))
            out += s.finish(texto)
            return out
        }
        val corta = trozos(70)
        assertTrue("primer trozo ventana 70: ${corta.first()}", corta.first().length <= 70)
        val supertonic = trozos(150)
        assertTrue("Supertonic debe esperar a la coma", supertonic.first().endsWith("principio,"))
    }

    @Test fun pocketEnVivoEntregaFrasesEnterasYNoCortaPorComaNiPorEspacio() {
        // Reproducción exacta del log 10:24: con la ventana vieja (70) salían siete trozos, dos de
        // ellos cortados a mitad de frase («…tengo sentimientos… listo» / «para ayudarte…»), y
        // Pocket se saltaba palabras. En modo frase debe parecerse a la mini app.
        val texto =
            "¡Hola! Estoy muy bien, gracias por preguntar. Como modelo de lenguaje, no tengo " +
                "sentimientos, pero estoy funcionando perfectamente y listo para ayudarte con lo que " +
                "necesites.\n\n¿Y tú, cómo estás hoy? ¿Hay algo en lo que te pueda asistir?"
        val s = SpeechStreamer(SpeechScope.ALL, maxLiveChars = 220, sentenceOnly = true)
        val out = mutableListOf<String>()
        for (i in 1..texto.length) out += s.push(texto.substring(0, i))
        out += s.finish(texto)
        assertEquals(norm(texto), norm(out.joinToString(" ")))
        assertTrue("ningún trozo puede terminar a mitad de frase: $out", out.all { it.last() in ".!?…\n" })
        assertTrue(
            "la frase larga debe ir entera",
            out.any { it == "Como modelo de lenguaje, no tengo sentimientos, pero estoy funcionando perfectamente y listo para ayudarte con lo que necesites." },
        )
        assertTrue("no deben aparecer los trozos cortados del log anterior: $out", out.none { it == "Como modelo de lenguaje," })
    }

    @Test fun pocketEnVivoCortaUnaFraseLargaAlLlegarAlTope() {
        val frase = "Esta frase se alarga muchísimo sin ningún punto intermedio y con muchas comas, una tras otra, " +
            "para ver que al pasar de doscientos veinte caracteres se corta por una coma o un espacio, nunca a mitad de palabra, " +
            "y que el resto se entrega después sin perder ni una sola letra del texto original."
        val s = SpeechStreamer(SpeechScope.ALL, maxLiveChars = 220, sentenceOnly = true)
        val out = mutableListOf<String>()
        for (i in 1..frase.length) out += s.push(frase.substring(0, i))
        out += s.finish(frase)
        assertEquals(norm(frase), norm(out.joinToString(" ")))
        assertTrue(out.size >= 2)
        assertTrue("no se corta una palabra a la mitad: $out", out.dropLast(1).all { it.last().isWhitespace() || it.last() in ",;:" })
    }
}
