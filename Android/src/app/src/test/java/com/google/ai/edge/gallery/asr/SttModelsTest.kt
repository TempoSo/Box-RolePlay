package com.google.ai.edge.gallery.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SttModelsTest {

  @Test
  fun `idioma desconocido cae en auto`() {
    assertEquals("auto", SttModels.normalizeLanguage(null))
    assertEquals("auto", SttModels.normalizeLanguage("  "))
    assertEquals("auto", SttModels.normalizeLanguage("fr"))
  }

  @Test
  fun `idioma se normaliza a minusculas y sin espacios`() {
    assertEquals("es", SttModels.normalizeLanguage(" ES "))
    assertEquals("en", SttModels.normalizeLanguage("En"))
    assertEquals("auto", SttModels.normalizeLanguage("AUTO"))
  }

  @Test
  fun `whisper guardado se mantiene si sigue disponible`() {
    assertEquals("Whisper Base", SttModels.chooseWhisperName("Whisper Base", listOf("Whisper Tiny", "Whisper Base")))
  }

  @Test
  fun `whisper guardado que ya no existe cae en el primero`() {
    assertEquals("Whisper Tiny", SttModels.chooseWhisperName("Borrado", listOf("Whisper Tiny", "Whisper Base")))
  }

  @Test
  fun `sin modelos devuelve null`() {
    assertNull(SttModels.chooseWhisperName(null, emptyList()))
  }
}
