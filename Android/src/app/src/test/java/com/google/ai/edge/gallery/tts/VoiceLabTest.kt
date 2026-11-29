package com.google.ai.edge.gallery.tts

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLabTest {
  private val sr = 24000

  @Test fun formaDeOndaRespetaElNumeroDeBarras() {
    val peaks = VoiceLab.waveform(FloatArray(1000) { 0.5f }, 40)
    assertEquals(40, peaks.size)
    assertTrue(peaks.all { it in 0f..1f })
    assertEquals(0.5f, peaks.first(), 0.01f)
  }

  @Test fun recorteRespetaLosSegundosYLosExtremos() {
    val x = FloatArray(sr * 5) { it.toFloat() }
    val cut = VoiceLab.slice(x, sr, 1f, 3f)
    assertEquals(sr * 2, cut.size)
    assertEquals(sr.toFloat(), cut.first(), 1f)
    assertEquals((5 * sr).toFloat(), VoiceLab.slice(x, sr, -4f, 99f).size.toFloat(), 1f)
    assertTrue(VoiceLab.slice(x, sr, 4.99f, 5.01f).size >= 100)
  }

  @Test fun normalizaPicoYQuitaElNivelContinuo() {
    val x = FloatArray(sr) { 0.2f + 0.1f * sin(2 * PI * 200 * it / sr).toFloat() }
    val out = VoiceLab.normalizePeak(x, 0.9f)
    assertEquals(0.9f, out.maxOrNull()!!, 0.02f)
    assertEquals(-0.9f, out.minOrNull()!!, 0.02f)
    assertTrue(out.indices.all { abs(out[it] - 0.2f) > 0.01f })
  }

  @Test fun elRefuerzoOpcionalRespetaElPicoSeguro() {
    val x = FloatArray(sr) { (0.3 * sin(2 * PI * 180 * it / sr)).toFloat() }
    val out = VoiceLab.normalizePeak(x, 0.55f)
    assertEquals(0.55f, out.maxOrNull()!!, 0.02f)
    assertTrue(out.all { abs(it) <= 0.56f })
  }

  @Test fun metricasDeSilencioSonFinitas() {
    val m = VoiceLab.metrics(FloatArray(sr), sr)
    assertEquals(-120f, m.peakDb, 0.01f)
    assertEquals(0f, m.clippedPct, 0.01f)
    assertEquals(1f, m.seconds, 0.01f)
    assertTrue(VoiceLab.metrics(floatArrayOf(1f, -1f), sr).clippedPct > 0f)
  }

  @Test fun estimaElTonoDeUnTonoPuro() {
    val x = FloatArray(sr) { (0.4 * sin(2 * PI * 180 * it / sr)).toFloat() }
    val hz = VoiceLab.pitch(x, sr)
    assertNotNull(hz)
    assertTrue("Tono estimado: $hz", hz!! in 150f..210f)
    assertNull(VoiceLab.pitch(FloatArray(sr), sr))
  }

  @Test fun leeLosDatosDelContenedorWav() {
    val wav = WavWriter.pcm16Mono(FloatArray(sr * 2), sr)
    val info = VoiceLab.info(wav)
    assertNotNull(info)
    assertEquals(sr, info!!.sampleRate)
    assertEquals(1, info.channels)
    assertEquals(16, info.bits)
    assertEquals(2f, info.seconds, 0.05f)
    assertNull(VoiceLab.info("no es wav".toByteArray()))
  }
}
