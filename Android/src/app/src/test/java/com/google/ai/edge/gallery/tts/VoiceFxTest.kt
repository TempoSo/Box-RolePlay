package com.google.ai.edge.gallery.tts

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceFxTest {
  private val sr = 24000

  private fun tone(seconds: Float, amplitude: Float = 0.4f, hz: Float = 180f): FloatArray =
    FloatArray((sr * seconds).toInt()) { (amplitude * sin(2 * PI * hz * it / sr)).toFloat() }

  @Test fun recortaLosSilenciosDeLosBordes() {
    val mid = tone(2f)
    val x = FloatArray(sr + mid.size + sr)
    System.arraycopy(mid, 0, x, sr, mid.size)
    val out = VoiceFx.trim(x, sr)
    assertTrue("Duración recortada: ${out.size.toFloat() / sr}", out.size.toFloat() / sr in 1.9f..2.3f)
  }

  @Test fun laPuertaAtenuaElNivelBajo() {
    val quiet = tone(1f, 0.004f)
    val out = VoiceFx.apply(quiet, sr, VoiceFx.Chain(gateDb = -40f, trimSilence = false, compRatio = 1f))
    val before = quiet.indices.sumOf { abs(quiet[it]).toDouble() } / quiet.size
    val after = out.samples.indices.sumOf { abs(out.samples[it]).toDouble() } / out.samples.size
    assertTrue("Antes=$before, después=$after", after < before * 0.4f)
    assertTrue(out.gateReducedPct > 80f)
  }

  @Test fun laPuertaNoCierraLaSegundaMitadDeUnaTomaConSilencioAlFinal() {
    // Caso real (Lola): voz durante 1 s y 0,5 s de silencio al final. El índice de tramos se salía
    // de la tabla a mitad y la puerta atenuaba la segunda mitad de la voz, que el VAD luego recortaba.
    val voz = tone(1f, 0.4f)
    val x = FloatArray(sr * 3 / 2)
    System.arraycopy(voz, 0, x, 0, voz.size)
    val out = VoiceFx.apply(x, sr, VoiceFx.Chain(gateDb = -45f, compRatio = 1f, trimSilence = false, fadeMs = 0))
    fun rms(a: FloatArray, from: Int, to: Int): Double {
      var acc = 0.0
      for (i in from until to) acc += a[i] * a[i]
      return kotlin.math.sqrt(acc / (to - from))
    }
    val primera = rms(out.samples, sr / 4, sr / 2)
    val segunda = rms(out.samples, sr / 2, sr * 3 / 4)
    assertTrue("Primera mitad=$primera, segunda=$segunda", segunda > primera * 0.8)
    // La puerta solo debe cerrarse en el silencio final (~33 %), no en toda la toma.
    assertTrue("gateReducedPct=${out.gateReducedPct}", out.gateReducedPct in 25f..45f)
  }

  @Test fun elCompresorBajaLosPicos() {
    val loud = tone(1f, 0.95f)
    val out = VoiceFx.apply(loud, sr, VoiceFx.Chain(gateDb = -80f, compThresholdDb = -20f, compRatio = 8f, trimSilence = false))
    assertTrue("Pico comprimido: ${out.samples.maxOrNull()}", out.samples.maxOrNull()!! < 0.8f)
  }

  @Test fun losFundidosLlevanLosBordesACero() {
    val out = VoiceFx.apply(tone(1f), sr, VoiceFx.Chain(gateDb = -80f, compRatio = 1f, fadeMs = 30, trimSilence = false))
    assertEquals(0f, abs(out.samples.first()), 1e-4f)
    assertEquals(0f, abs(out.samples.last()), 1e-4f)
  }

  @Test fun todosLosPresetsProducenAudioFinito() {
    VoiceFx.PRESETS.forEach { (name, chain) ->
      val out = VoiceFx.apply(tone(1f), sr, chain)
      assertTrue("$name sin muestras", out.samples.isNotEmpty())
      assertTrue("$name con NaN o infinity", out.samples.all { !it.isNaN() && !it.isInfinite() && abs(it) <= 1f })
      assertEquals("$name fuera de rango", true, out.gateReducedPct in 0f..100f)
    }
  }
}
