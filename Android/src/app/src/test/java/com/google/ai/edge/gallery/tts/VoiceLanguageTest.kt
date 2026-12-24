package com.google.ai.edge.gallery.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceLanguageTest {
  @Test
  fun `normaliza codigos de idioma`() {
    assertEquals("es", VoiceLibrary.cleanLanguage("es-ES"))
    assertEquals("pt", VoiceLibrary.cleanLanguage("pt_BR"))
    assertEquals("en", VoiceLibrary.cleanLanguage(" EN "))
    assertEquals("", VoiceLibrary.cleanLanguage(""))
    assertEquals("", VoiceLibrary.cleanLanguage("12"))
  }

  @Test
  fun `la voz conserva su etiqueta de idioma al guardarse`() {
    val voices =
      listOf(
        Voice(
          id = "v1",
          name = "HSEPA",
          tags = listOf("mujer"),
          engine = Voice.ENGINE_POCKET,
          language = "es",
        )
      )
    val decoded = VoiceLibrary.decode(VoiceLibrary.encode(voices))
    assertEquals(1, decoded.size)
    assertEquals("es", decoded.first().language)
    assertEquals("Español", decoded.first().languageLabel())
  }

  @Test
  fun `los modelos antiguos sin idioma se decodifican con etiqueta vacia`() {
    val json = """[{"id":"v1","name":"Voz"}]"""
    val decoded = VoiceLibrary.decode(json)
    assertEquals("", decoded.single().language)
    assertEquals("", decoded.single().languageLabel())
  }

  @Test
  fun `deduce el idioma de etiquetas de modelos descargados`() {
    assertEquals("es", TtsModels.languageFromText("Español (24l) · pocket-tts-onnx"))
    assertEquals("en", TtsModels.languageFromText("English (24l) · pocket-tts-onnx"))
    assertEquals("fr", TtsModels.languageFromText("Français (24l)"))
    assertEquals("es", TtsModels.languageFromText("pocket_tts_es_int8"))
    assertNull(TtsModels.languageFromText("Modelo anterior"))
  }

  @Test
  fun `las voces se filtran por compatibilidad de idioma`() {
    val list =
      listOf(
        Voice(id = "v1", name = "Española", language = "es"),
        Voice(id = "v2", name = "Inglesa", language = "en"),
        Voice(id = "v3", name = "Sin idioma", language = ""),
      )
    val es = list.filter { it.language == "es" }
    assertEquals(listOf("v1"), es.map { it.id })
  }
}
