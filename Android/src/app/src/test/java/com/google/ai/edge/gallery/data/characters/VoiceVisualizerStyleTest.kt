package com.google.ai.edge.gallery.data.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceVisualizerStyleTest {
    @Test fun cadaEstiloTieneSuIndicacionAdaptada() {
        assertTrue(VoiceVisualizerStyle.ORBE.touchHint.contains("orbe"))
        assertTrue(VoiceVisualizerStyle.BARRAS.touchHint.contains("barras"))
        assertTrue(VoiceVisualizerStyle.ONDA.touchHint.contains("onda"))
        assertTrue(VoiceVisualizerStyle.ANILLO.touchHint.contains("anillo"))
    }

    @Test fun fromIdConValorDesconocidoVuelveAlOrbe() {
        assertEquals(VoiceVisualizerStyle.ORBE, VoiceVisualizerStyle.fromId(null))
        assertEquals(VoiceVisualizerStyle.ORBE, VoiceVisualizerStyle.fromId("otro"))
        assertEquals(VoiceVisualizerStyle.BARRAS, VoiceVisualizerStyle.fromId("bars"))
        assertEquals(VoiceVisualizerStyle.ONDA, VoiceVisualizerStyle.fromId("wave"))
        assertEquals(VoiceVisualizerStyle.ANILLO, VoiceVisualizerStyle.fromId("ring"))
    }
}
