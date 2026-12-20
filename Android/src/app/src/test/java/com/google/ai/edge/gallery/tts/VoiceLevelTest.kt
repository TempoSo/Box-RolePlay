package com.google.ai.edge.gallery.tts

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLevelTest {
    @Test fun silencioDaCero() {
        assertEquals(0f, VoiceLevel.rmsLevel(FloatArray(100)), 0.0001f)
        assertEquals(0f, VoiceLevel.rmsLevel(FloatArray(0)), 0.0001f)
    }

    @Test fun vozConstanteSubeYSatura() {
        val cuarto = FloatArray(100) { 0.25f }
        val nivel = VoiceLevel.rmsLevel(cuarto)
        // rms=0.25, ganancia 4 => 1.0, raíz => 1.0
        assertEquals(1f, nivel, 0.001f)
        val suave = FloatArray(100) { 0.01f }
        val suaveNivel = VoiceLevel.rmsLevel(suave)
        // rms=0.01, *4=0.04, sqrt=0.2
        assertTrue(suaveNivel in 0.19f..0.21f)
    }

    @Test fun ventanaPorRangoNoSeSale() {
        val x = FloatArray(10) { 0.1f }
        assertEquals(0f, VoiceLevel.rmsLevel(x, 5, 5), 0.0001f)
        val todo = VoiceLevel.rmsLevel(x, 0, 10)
        val mitad = VoiceLevel.rmsLevel(x, 0, 5)
        assertEquals(todo, mitad, 0.0001f)
        assertTrue(VoiceLevel.rmsLevel(x, 0, 10) <= sqrt(1f))
    }
}
