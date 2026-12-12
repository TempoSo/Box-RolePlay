package com.google.ai.edge.gallery.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SttModelsTest {

  @Test
  fun `idioma desconocido cae en auto`() {
    assertEquals("auto", SttModels.normalizeLanguage(null))
    assertEquals("auto", SttModels.normalizeLanguage("  "))
    assertEquals("auto", SttModels.normalizeLanguage("xx"))
    assertEquals("auto", SttModels.normalizeLanguage("portuguese"))
  }

  @Test
  fun `idioma se normaliza a minusculas y sin espacios`() {
    assertEquals("es", SttModels.normalizeLanguage(" ES "))
    assertEquals("en", SttModels.normalizeLanguage("En"))
    assertEquals("auto", SttModels.normalizeLanguage("AUTO"))
    assertEquals("pt", SttModels.normalizeLanguage(" PT "))
    assertEquals("fr", SttModels.normalizeLanguage("fr"))
  }

  @Test
  fun `el buscador encuentra idiomas fuera de la lista curada`() {
    assertTrue(SttModels.CURATED.any { it.code == "es" })
    assertEquals(SttModels.CURATED, SttModels.searchLanguages(""))
    assertEquals("fi", SttModels.searchLanguages("fines").single().code)
    assertEquals("hu", SttModels.searchLanguages("hungaro").single().code)
    assertTrue(SttModels.searchLanguages("cantones").any { it.code == "yue" })
    assertTrue(SttModels.searchLanguages("zzz").isEmpty())
  }

  @Test
  fun `etiqueta visible del idioma`() {
    assertEquals("Español", SttModels.labelOf("es"))
    assertEquals("Inglés", SttModels.labelOf("EN"))
    assertEquals("Automático", SttModels.labelOf(null))
    assertEquals("Automático", SttModels.labelOf("zzz"))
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
