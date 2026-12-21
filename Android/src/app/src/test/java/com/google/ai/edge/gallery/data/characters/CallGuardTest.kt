package com.google.ai.edge.gallery.data.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallGuardTest {
    @Test fun promptDeLlamadaEsBreveYConReglasConcretas() {
        val palabras = CallMode.SYSTEM_PROMPT.trim().split(Regex("\\s+")).size
        assertTrue("el prompt debe ser corto para un 4B: $palabras palabras", palabras in 60..155)
        val p = CallMode.SYSTEM_PROMPT
        assertTrue(p.contains("tres a cinco frases"))
        assertTrue(p.contains("datos concretos"))
        assertTrue(p.contains("termina la última frase"))
        assertTrue(p.contains("sin listas"))
        assertTrue(p.contains("sin markdown"))
        assertTrue(p.contains("mismo idioma"))
        assertTrue(p.contains("en inglés"))
        assertTrue(p.contains("resumen de todos"))
        assertTrue(p.contains("por cuál empezamos"))
        assertFalse(p.contains("Responde en español"))
        assertEquals("sin tope de tokens en llamada", 0, CallMode.MAX_RESPONSE_TOKENS)
        assertEquals("sin tope de caracteres en llamada", 0, CallMode.MAX_RESPONSE_CHARS)
        assertFalse(CallGuard.exceedsLimit("x".repeat(5000)))
    }

    @Test fun appendToNoTocaElChatNormalYAñadeAlFinalEnLlamada() {
        val base = "Eres Layla."
        assertEquals(base, CallMode.appendTo(base, callMode = false))
        val llamada = CallMode.appendTo(base, callMode = true)
        assertTrue(llamada.startsWith(base))
        assertTrue(llamada.endsWith(CallMode.SYSTEM_PROMPT))
        assertEquals(CallMode.SYSTEM_PROMPT, CallMode.appendTo("", callMode = true))
    }

    @Test fun filtraMuletillasPeroNoRespuestasValidas() {
        assertTrue(CallGuard.isNoiseTranscript(""))
        assertTrue(CallGuard.isNoiseTranscript("   "))
        assertTrue(CallGuard.isNoiseTranscript("mm"))
        assertTrue(CallGuard.isNoiseTranscript("Mm-hmm"))
        assertTrue(CallGuard.isNoiseTranscript("mmm..."))
        assertTrue(CallGuard.isNoiseTranscript("eh"))
        assertTrue(CallGuard.isNoiseTranscript("Ajá"))
        assertFalse(CallGuard.isNoiseTranscript("Sí"))
        assertFalse(CallGuard.isNoiseTranscript("No"))
        assertFalse(CallGuard.isNoiseTranscript("ok"))
        assertFalse(CallGuard.isNoiseTranscript("Hola, ¿qué tal?"))
        // Alucinaciones típicas de Whisper con silencio o ruido de fondo.
        assertTrue(CallGuard.isNoiseTranscript("Subtítulos realizados por la comunidad de Amara.org"))
        assertTrue(CallGuard.isNoiseTranscript("¡Gracias por ver el vídeo!"))
        assertFalse(CallGuard.isNoiseTranscript("Cuéntame más sobre las estrellas"))
    }

    @Test fun detectaEcoDelTtsPeroNoUnaPreguntaNueva() {
        val tts = listOf("Claro que sí, estoy aquí para escucharte y ayudarte con lo que necesites.")
        assertTrue(CallGuard.isEchoTranscript("estoy aquí para escucharte", tts))
        assertTrue(CallGuard.isEchoTranscript("claro que sí", tts))
        assertTrue(CallGuard.isEchoTranscript("sí", tts))
        assertFalse(CallGuard.isEchoTranscript("¿Qué hora es?", tts))
        assertFalse(CallGuard.isEchoTranscript("espera, cambia de tema", tts))
        assertFalse(CallGuard.isEchoTranscript("hola", emptyList()))
    }

    @Test fun detectaOracionRepetidaYRecortaLaSegunda() {
        val texto =
            "Vamos a verificar las bobinas internas. Vamos a verificar las bobinas internas."
        val loop = CallGuard.firstLoop(texto)
        assertNotNull(loop)
        assertEquals("Vamos a verificar las bobinas internas.", CallGuard.trimLoop(texto))
        // Un punto tras un número también cierra frase (no se confunde con un decimal).
        assertNotNull(CallGuard.firstLoop("El año pasado fue 2024. El año pasado fue 2024."))
    }

    @Test fun detectaRepeticionDeSeisPalabrasSinPuntuacion() {
        val texto =
            "vamos a verificar las bobinas internas ahora mismo " +
                "vamos a verificar las bobinas internas otra vez"
        assertNotNull(CallGuard.firstLoop(texto))
        val recortado = CallGuard.trimLoop(texto)
        assertTrue(recortado.startsWith("vamos a verificar las bobinas internas"))
        assertFalse(recortado.contains("otra vez"))
    }

    @Test fun noConfundePreguntasParecidasConUnBucle() {
        val texto = "¿Me puedes decir qué hora es? ¿Me puedes decir qué día es?"
        assertNull(CallGuard.firstLoop(texto))
    }

    @Test fun topeDeCaracteresCortaEnFraseONoSePasa() {
        val largo = "Primera frase corta. " + "palabra ".repeat(60)
        assertTrue(CallGuard.exceedsLimit(largo, maxChars = 60))
        assertEquals("Primera frase corta.", CallGuard.trimToLimit(largo, maxChars = 60))
        val sinPuntos = "palabra ".repeat(60)
        val cortado = CallGuard.trimToLimit(sinPuntos, maxChars = 60)
        assertTrue(cortado.length <= 61)
        assertTrue(cortado.endsWith("…"))
        val normal = "Hola, ¿qué tal?"
        assertEquals(normal, CallGuard.trimToLimit(normal))
        assertFalse(CallGuard.exceedsLimit(normal))
    }

    @Test fun noCortaLaUltimaFraseQueCruceElTope() {
        val frase = "Esta explicación de los planetas termina aquí."
        val texto = "Primero va Marte y Júpiter. " + frase
        val tope = 45
        // Aún no termina la frase que cruza el tope: no se corta todavía si cabe en el margen.
        val parcial = "Primero va Marte y Júpiter. Esta explicación de los"
        assertTrue(parcial.length > tope)
        assertFalse(CallGuard.shouldCutForLimit(parcial, maxChars = tope))
        // Cuando la frase termina dentro del margen, se corta tras ella sin perderla.
        assertTrue(CallGuard.shouldCutForLimit(texto, maxChars = tope))
        assertEquals(texto, CallGuard.trimToLimit(texto, maxChars = tope))
        // Pasado el margen, se corta aunque siga a medias para que no se convierta en un monólogo.
        val infinito = "Primera frase. " + "palabra ".repeat(80)
        assertTrue(CallGuard.shouldCutForLimit(infinito, maxChars = tope, graceChars = 30))
    }
}
