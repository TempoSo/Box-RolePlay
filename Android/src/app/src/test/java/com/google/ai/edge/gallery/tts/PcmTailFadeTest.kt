package com.google.ai.edge.gallery.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class PcmTailFadeTest {
    private fun collect(samples: List<FloatArray>): FloatArray {
        val fade = PcmTailFade(1000, ms = 5) // 1 muestra = 1 ms
        val out = ArrayList<Float>()
        for (b in samples) fade.accept(b) { out.addAll(it.asList()) }
        fade.finish { out.addAll(it.asList()) }
        return out.toFloatArray()
    }

    @Test fun conservaTodasLasMuestrasYAplicaRampaAlFinal() {
        val block = FloatArray(20) { 0.4f }
        val out = collect(listOf(block))
        assertEquals(20, out.size)
        assertEquals(0.4f, out[0], 0f)
        assertEquals(0.4f, out[14], 0f) // antes de los últimos 5 ms
        assertEquals(0.24f, out[16], 0.001f)
        assertEquals(0f, out.last(), 0f)
    }

    @Test fun bloquesInternosNoSeAtenuan() {
        val a = FloatArray(10) { 0.25f }
        val b = FloatArray(10) { -0.5f }
        val out = collect(listOf(a, b))
        assertEquals(20, out.size)
        assertEquals(0.25f, out[8], 0f)
        assertEquals(0.25f, out[9], 0f) // la cola pendiente de a sale intacta al llegar b
        assertEquals(-0.5f, out[10], 0f)
        assertEquals(0f, out.last(), 0f)
    }

    @Test fun trozoMasCortoQueElFadeSeAtenuaEntero() {
        val out = collect(listOf(FloatArray(3) { 0.6f }))
        assertEquals(3, out.size)
        assertEquals(0f, out.last(), 0f)
        assertEquals(0.4f, out.first(), 0.001f)
    }
}
