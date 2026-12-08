package com.google.ai.edge.gallery.tts

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceQualityAuditTest {
  private val rate = 24_000

  private fun tone(seconds: Float, amplitude: Float = 0.2f, freq: Float = 220f): FloatArray =
    FloatArray((seconds * rate).toInt()) { i -> (amplitude * sin(2.0 * PI * freq * i / rate)).toFloat() }

  private fun FloatArray.concat(vararg more: FloatArray): FloatArray {
    val out = FloatArray(size + more.sumOf { it.size })
    copyInto(out)
    var at = size
    more.forEach { it.copyInto(out, at); at += it.size }
    return out
  }

  @Test
  fun tonoEstableNoGeneraAvisos() {
    val report = VoiceQualityAudit.analyze(tone(2f), rate)
    assertTrue(report.warnings.toString(), report.clean)
    assertEquals(2f, report.durationSec, 0.01f)
  }

  @Test
  fun detectaSilencioLargoConSuTramo() {
    val samples = tone(0.5f).concat(FloatArray((1.5f * rate).toInt()), tone(0.5f))
    val report = VoiceQualityAudit.analyze(samples, rate)
    val silence = report.warnings.filter { it.kind == VoiceQualityAudit.Kind.SILENCE }
    assertEquals(1, silence.size)
    assertTrue(silence[0].startSec in 0.4f..0.7f)
    assertTrue(silence[0].endSec - silence[0].startSec >= 1.0f)
  }

  @Test
  fun detectaClipping() {
    val samples = tone(0.5f).concat(FloatArray((0.3f * rate).toInt()) { 1f }, tone(0.5f))
    val report = VoiceQualityAudit.analyze(samples, rate)
    val clipping = report.warnings.filter { it.kind == VoiceQualityAudit.Kind.CLIPPING }
    assertEquals(1, clipping.size)
    assertTrue(clipping[0].startSec in 0.4f..0.7f)
  }

  @Test
  fun detectaMuestrasInvalidas() {
    val samples = tone(1f)
    samples[1000] = Float.NaN
    val report = VoiceQualityAudit.analyze(samples, rate)
    assertTrue(report.warnings.any { it.kind == VoiceQualityAudit.Kind.INVALID })
  }

  @Test
  fun detectaVolumenBajoFrenteAlResto() {
    val samples = tone(1f, 0.2f).concat(tone(1f, 0.006f), tone(1f, 0.2f))
    val report = VoiceQualityAudit.analyze(samples, rate)
    assertTrue(report.warnings.toString(), report.warnings.any { it.kind == VoiceQualityAudit.Kind.QUIET })
  }

  @Test
  fun audioVacioSeAvisaSinRomper() {
    val report = VoiceQualityAudit.analyze(FloatArray(0), rate)
    assertEquals(VoiceQualityAudit.Kind.EMPTY, report.warnings.single().kind)
  }

  @Test
  fun admiteTasaInvalidaSinRomper() {
    val report = VoiceQualityAudit.analyze(FloatArray(10), 0)
    assertEquals(VoiceQualityAudit.Kind.EMPTY, report.warnings.single().kind)
  }
}
