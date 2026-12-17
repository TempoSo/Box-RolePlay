package com.google.ai.edge.gallery.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmHeadTrimTest {
    private fun collect(samples: List<FloatArray>): FloatArray {
        val trim = PcmHeadTrim(1000) // 1 muestra = 1 ms, para que los números se lean
        val out = ArrayList<Float>()
        for (b in samples) trim.accept(b) { out.addAll(it.asList()) }
        trim.finish { out.addAll(it.asList()) }
        return out.toFloatArray()
    }

    @Test fun trimsOnlyTheSilentStart() {
        val block = FloatArray(700)
        for (i in 100 until 600) block[i] = 0.5f
        val out = collect(listOf(block))
        // 100 muestras de silencio -> quedan 20 de pre-roll (antes 5: cortaba el inicio de la voz).
        assertEquals(620, out.size)
        assertEquals(0f, out[0], 0f)
        assertTrue(out.all { it == 0.5f || it == 0f })
        assertEquals(0.5f, out[20], 0f)
        // El final del trozo no se toca: sigue habiendo 100 muestras de silencio.
        assertEquals(0.5f, out[519], 0f)
        assertEquals(0f, out.last(), 0f)
    }

    @Test fun fadeInSuaveEnLosPrimeros5Ms() {
        // 1000 Hz de prueba = 1 ms por muestra; los primeros 5 ms se atenúan en rampa.
        val out = collect(listOf(FloatArray(20) { 0.3f }))
        assertEquals(20, out.size)
        assertEquals(0f, out[0], 0.001f)
        assertEquals(0.15f, out[2], 0.06f)
        assertEquals(0.3f, out[5], 0f)
    }

    @Test fun keepsEverythingWhenThereIsNoSilence() {
        val block = FloatArray(200) { 0.3f }
        assertEquals(200, collect(listOf(block)).size)
    }

    @Test fun waitsUpToTheLimitBeforeGivingUp() {
        // 200 ms de silencio no llegan al tope: se retiene hasta que aparezca la voz.
        val silence = FloatArray(200)
        val voice = FloatArray(100) { 0.4f }
        val out = collect(listOf(silence, voice))
        assertEquals(120, out.size) // 20 de pre-roll + 100 de voz
    }

    @Test fun allSilenceIsDeliveredAnyway() {
        val out = collect(listOf(FloatArray(200)))
        assertEquals(200, out.size)
        assertTrue(out.all { it == 0f })
    }

    @Test fun blocksAfterTheStartPassThroughInOrder() {
        val first = FloatArray(50) { 0.25f }
        val out = collect(listOf(first, FloatArray(10) { 0.5f }, FloatArray(10) { -0.5f }))
        assertEquals(70, out.size)
        assertEquals(0f, out[0], 0.001f) // arranque con fade-in de 5 ms
        assertEquals(0.25f, out[10], 0f)
        assertEquals(0.5f, out[50], 0f)
        assertEquals(-0.5f, out[60], 0f)
    }

    @Test fun noCortaUnaConsonanteSuaveDebajoDelUmbralViejo() {
        // Un inicio a -46 dBFS (0,005) antes se consideraba silencio con el umbral 0,01 y se comía.
        val block = FloatArray(200)
        for (i in 100 until 200) block[i] = 0.005f
        val out = collect(listOf(block))
        assertEquals(120, out.size)
        assertEquals(0.005f, out[20], 0f)
    }
}
