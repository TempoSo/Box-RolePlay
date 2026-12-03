package com.google.ai.edge.gallery.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechGateTest {

  private fun SpeechGate.alimentar(ms: Int, rms: Float, paso: Int = 100): SpeechGate.Decision {
    var ultima = SpeechGate.Decision.LISTENING
    repeat(ms / paso) { ultima = onChunk(paso, rms) }
    return ultima
  }

  @Test
  fun `silencio total acaba en no speech`() {
    val gate = SpeechGate(maxWaitMs = 2_000)
    val decision = gate.alimentar(2_000, 0f)
    assertEquals(SpeechGate.Decision.NO_SPEECH, decision)
    assertFalse(gate.hasEnoughSpeech())
  }

  @Test
  fun `habla corta y silencio de cola cierra el turno`() {
    val gate = SpeechGate(trailingSilenceMs = 500)
    assertEquals(SpeechGate.Decision.LISTENING, gate.alimentar(600, 0.05f))
    val decision = gate.alimentar(600, 0f)
    assertEquals(SpeechGate.Decision.END_TURN, decision)
    assertTrue(gate.hasEnoughSpeech())
  }

  @Test
  fun `un golpe muy corto no cuenta como habla`() {
    val gate = SpeechGate(minSpeechMs = 250, trailingSilenceMs = 300)
    gate.alimentar(100, 0.05f)
    gate.alimentar(400, 0f)
    assertFalse(gate.hasEnoughSpeech())
  }

  @Test
  fun `una frase larga se corta por tiempo maximo`() {
    val gate = SpeechGate(maxSpeechMs = 1_000)
    val decision = gate.alimentar(1_200, 0.05f)
    assertEquals(SpeechGate.Decision.END_TURN, decision)
  }
}
