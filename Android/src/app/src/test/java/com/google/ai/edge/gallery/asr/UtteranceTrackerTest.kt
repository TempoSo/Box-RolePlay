package com.google.ai.edge.gallery.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UtteranceTrackerTest {

  @Test
  fun `sin voz suficiente no cierra el turno`() {
    val t = UtteranceTracker()
    // 100 ms de voz y un endpoint: es un ruido, no una frase.
    val d = t.onChunk(chunkMs = 100, speech = true, text = "hola", recognizerEndpoint = true)
    assertNull(d.finalText)
    assertEquals("", d.partial)
  }

  @Test
  fun `el endpoint del decodificador cierra el turno`() {
    val t = UtteranceTracker()
    repeat(3) { t.onChunk(chunkMs = 100, speech = true, text = "hola", recognizerEndpoint = false) }
    val d = t.onChunk(chunkMs = 100, speech = true, text = "hola", recognizerEndpoint = true)
    assertEquals("hola", d.finalText)
    assertEquals("hola", d.partial)
  }

  @Test
  fun `el endpoint sin texto no envia nada y se reinicia`() {
    val t = UtteranceTracker()
    repeat(3) { t.onChunk(chunkMs = 100, speech = true, text = "", recognizerEndpoint = false) }
    val d = t.onChunk(chunkMs = 100, speech = true, text = "", recognizerEndpoint = true)
    assertNull(d.finalText)
    assertEquals("", d.partial)
  }

  @Test
  fun `el silencio sostenido cierra el turno aunque el decodificador no marque endpoint`() {
    val t = UtteranceTracker(trailingSilenceMs = 900)
    repeat(3) { t.onChunk(chunkMs = 100, speech = true, text = "buenas", recognizerEndpoint = false) }
    var d: UtteranceDecision
    var cerrado: String? = null
    repeat(12) {
      d = t.onChunk(chunkMs = 100, speech = false, text = "buenas", recognizerEndpoint = false)
      if (d.finalText != null) cerrado = d.finalText
    }
    assertEquals("buenas", cerrado)
  }

  @Test
  fun `el silencio antes de hablar no cierra nada`() {
    val t = UtteranceTracker(trailingSilenceMs = 300)
    repeat(20) {
      val d = t.onChunk(chunkMs = 100, speech = false, text = "", recognizerEndpoint = false)
      assertNull(d.finalText)
    }
  }

  @Test
  fun `tras cerrar el turno se puede empezar otro`() {
    val t = UtteranceTracker()
    repeat(3) { t.onChunk(chunkMs = 100, speech = true, text = "uno", recognizerEndpoint = false) }
    assertEquals(
      "uno",
      t.onChunk(chunkMs = 100, speech = true, text = "uno", recognizerEndpoint = true).finalText,
    )
    repeat(3) { t.onChunk(chunkMs = 100, speech = true, text = "dos", recognizerEndpoint = false) }
    assertEquals(
      "dos",
      t.onChunk(chunkMs = 100, speech = true, text = "dos", recognizerEndpoint = true).finalText,
    )
  }

  @Test
  fun `por defecto la pausa corta de 12 segundos no cierra el turno`() {
    val t = UtteranceTracker()
    repeat(3) { t.onChunk(chunkMs = 100, speech = true, text = "buenas", recognizerEndpoint = false) }
    var finalText: String? = null
    repeat(12) {
      val d = t.onChunk(chunkMs = 100, speech = false, text = "buenas", recognizerEndpoint = false)
      if (d.finalText != null) finalText = d.finalText
    }
    assertNull("una pausa de 1,2 s no debe cortar la frase", finalText)
    repeat(3) {
      val d = t.onChunk(chunkMs = 100, speech = false, text = "buenas", recognizerEndpoint = false)
      if (d.finalText != null) finalText = d.finalText
    }
    assertEquals("buenas", finalText)
  }

  @Test
  fun `los parciales se recortan`() {
    val t = UtteranceTracker()
    val d = t.onChunk(chunkMs = 100, speech = true, text = "  hola  ", recognizerEndpoint = false)
    assertEquals("hola", d.partial)
    assertNull(d.finalText)
  }
}
