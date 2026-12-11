package com.google.ai.edge.gallery.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** El catálogo es la fuente única para la tarea Whisper y para el dictado. */
class WhisperCatalogTest {
  @Test
  fun nombresYArchivosNoSeRepiten() {
    val nombres = WhisperCatalog.models.map { it.name }
    val archivos = WhisperCatalog.models.map { it.downloadFileName }
    assertEquals(nombres.size, nombres.distinct().size)
    assertEquals(archivos.size, archivos.distinct().size)
  }

  @Test
  fun incluyeSmallMultilingueYLosGrandes() {
    val archivos = WhisperCatalog.models.map { it.downloadFileName }.toSet()
    assertTrue("ggml-small.bin" in archivos)
    assertTrue("ggml-medium.bin" in archivos)
    assertTrue("ggml-large-v3-turbo.bin" in archivos)
    assertTrue("ggml-large-v3-turbo-q5_0.bin" in archivos)
    assertTrue("ggml-large-v3.bin" in archivos)
  }

  @Test
  fun tamanosYUrlsSonCoherentes() {
    WhisperCatalog.models.forEach { model ->
      assertTrue(model.name, model.sizeInBytes > 1_000_000L)
      assertTrue(model.name, model.url.startsWith("https://huggingface.co/ggerganov/whisper.cpp/"))
      assertTrue(model.name, model.url.contains(model.downloadFileName))
    }
  }

  @Test
  fun q8_0DisponibleEnTinyBaseYSmall() {
    val archivos = WhisperCatalog.models.map { it.downloadFileName }.toSet()
    assertTrue("ggml-tiny-q8_0.bin" in archivos)
    assertTrue("ggml-base-q8_0.bin" in archivos)
    assertTrue("ggml-small-q8_0.bin" in archivos)
    assertTrue("ggml-medium-q8_0.bin" in archivos)
    assertTrue("ggml-large-v3-turbo-q8_0.bin" in archivos)
    val small = WhisperCatalog.models.first { it.downloadFileName == "ggml-small-q8_0.bin" }
    assertEquals("Small", WhisperCatalog.familyOf(small))
    assertEquals("q8_0", WhisperCatalog.variantOf(small))
    assertEquals("Calidad", WhisperCatalog.qualityLabel(small))
  }

  @Test
  fun recomendadoSegunRamYsinIngles() {
    assertEquals(
      "Whisper Base (q5_1)",
      WhisperCatalog.recommendedFor(4, WhisperCatalog.models)?.name,
    )
    assertEquals(
      "Whisper Small (q5_1)",
      WhisperCatalog.recommendedFor(8, WhisperCatalog.models)?.name,
    )
    assertEquals(
      "Whisper Small (q8_0)",
      WhisperCatalog.recommendedFor(12, WhisperCatalog.models)?.name,
    )
    assertEquals(
      "Whisper Medium (q8_0)",
      WhisperCatalog.recommendedFor(16, WhisperCatalog.models)?.name,
    )
    WhisperCatalog.models.forEach { model ->
      if (WhisperCatalog.isEnglish(model)) {
        assertTrue(WhisperCatalog.recommendedFor(12, WhisperCatalog.models)?.name != model.name)
      }
    }
  }
}
