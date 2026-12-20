package com.google.ai.edge.gallery.data.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechPolishTest {
    @Test fun emojiRemoved() =
        assertEquals("Hola mundo", SpeechText.stripFormatting("Hola 😀 mundo ❤️").replace("  ", " ").trim())

    @Test fun repeatedPunctuation() {
        assertEquals("No! Vamos?", SpeechText.stripFormatting("No!!! Vamos???"))
        assertEquals("Bien...", SpeechText.stripFormatting("Bien......"))
    }

    @Test fun shortSentencesMerge() {
        val c = SpeechText.chunks("Hola. Sí. Claro que sí, amigo mío. Adiós.")
        assertEquals(1, c.size)
    }

    @Test fun tinyChunkMergesWithItsNeighbour() {
        // «Sí.» suelto cuesta hasta ~1,3 s de relleno del motor en Supertonic.
        assertEquals(
            listOf("Sí. Claro que sí, amigo mío."),
            SpeechText.mergeTiny(listOf("Sí.", "Claro que sí, amigo mío.")),
        )
        assertEquals(
            listOf("Ya lo creo que sí, es verdad. Sí."),
            SpeechText.mergeTiny(listOf("Ya lo creo que sí, es verdad.", "Sí.")),
        )
        assertTrue(SpeechText.isTiny("Sí."))
        assertTrue(SpeechText.isTiny("No, no."))
        assertFalse(SpeechText.isTiny("Claro que sí, amigo mío."))
    }

    @Test fun miniAppLeeMencionesSueltasDeMarkdown() {
        val texto = "Gemma sigue enviando Markdown (**, ##, listas)."
        val chat = SpeechText.extract(texto, SpeechScope.ALL)
        assertFalse(chat.contains("asterisco"))
        assertFalse(chat.contains("numeral"))
        val mini = SpeechText.extract(texto, SpeechScope.ALL, speakMarkdownMarks = true)
        assertTrue(mini.contains("doble asterisco"))
        assertTrue(mini.contains("doble numeral"))
        assertTrue(mini.contains("listas"))
    }

    @Test fun miniAppNoConvierteElFormatoRealEnPalabras() {
        val texto = "## Título\n**Hola** mundo\n* punto uno"
        val mini = SpeechText.extract(texto, SpeechScope.ALL, speakMarkdownMarks = true)
        assertTrue(mini.contains("Título"))
        assertTrue(mini.contains("Hola mundo"))
        assertTrue(mini.contains("punto uno"))
        assertFalse(mini.contains("numeral"))
        assertFalse(mini.contains("asterisco"))
    }

    @Test fun markdownDeGeminiSeLimpiaAntesDelTts() {
        val raw =
            "## ¿Qué son las Metas?\n" +
                "**Metas**: logros que una persona o grupo se propone alcanzar.\n" +
                "---\n" +
                "1. **Específica**: deben ser claras y **definibles**.\n" +
                "2. **Medible**: por ejemplo, 42.195 km."
        val limpio = SpeechText.extract(raw, SpeechScope.ALL)
        assertFalse(limpio.contains("*"))
        assertFalse(limpio.contains("#"))
        assertTrue(limpio.contains("¿Qué son las Metas?"))
        assertTrue(limpio.contains("Metas: logros"))
        assertFalse("los números de lista no deben leerse: $limpio", limpio.contains("1. "))
        assertTrue(limpio.contains("Específica: deben ser claras y definibles."))
        assertTrue(limpio.contains("42.195 km"))
        val chunks = SpeechText.chunks(limpio)
        assertTrue("ningún trozo debe ser solo un número de lista: $chunks", chunks.none { it.trim().matches(Regex("""\d+[.)]""")) })
    }

    @Test fun decimalNoSeParteEnElPunto() {
        val texto = "El maratón mide 42.195 km y es una distancia oficial."
        val s = SpeechStreamer(SpeechScope.ALL, maxLiveChars = 220, sentenceOnly = true)
        val out = mutableListOf<String>()
        for (i in 1..texto.length) out += s.push(texto.substring(0, i))
        out += s.finish(texto)
        assertEquals(listOf(texto), out)
    }

    @Test fun listaNumeradaSeUneConSuFrase() {
        val texto = "1. **Específica**: deben ser claras y definibles.\n2. **Medible**: por ejemplo, 42.195 km."
        val limpio = SpeechText.extract(texto, SpeechScope.ALL)
        val chunks = SpeechText.chunks(limpio)
        assertTrue(chunks.isNotEmpty())
        assertTrue("ningún trozo debe ser solo un número de lista: $chunks", chunks.none { it.trim().matches(Regex("""\d+[.)]""")) })
        assertTrue(chunks.any { it.contains("Específica") })
        assertTrue(chunks.any { it.contains("42.195 km") })
    }

    @Test fun longStaysSplit() {
        val long = (1..10).joinToString(" ") { "Esta es una frase bastante larga número $it para probar." }
        val c = SpeechText.chunks(long)
        assertTrue(c.size > 1)
        assertTrue(c.all { it.length <= 220 })
        assertFalse(c.any { it.isBlank() })
    }
}
