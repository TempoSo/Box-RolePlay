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
        assertTrue("el prompt debe ser corto para un 4B: $palabras palabras", palabras in 60..120)
        val p = CallMode.SYSTEM_PROMPT
        assertTrue(p.contains("una o dos frases"))
        assertTrue(p.contains("sin listas"))
        assertTrue(p.contains("sin markdown"))
        assertTrue(p.contains("español"))
        assertTrue(p.contains("solo el primero"))
        assertTrue(p.contains("pregunta"))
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
}
