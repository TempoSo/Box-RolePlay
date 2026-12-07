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
}
