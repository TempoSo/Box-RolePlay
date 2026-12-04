package com.google.ai.edge.gallery.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Comprueba el catálogo de modelos descargables: familia, archivos y tamaños. */
class AsrPresetsTest {

  @Test
  fun `parakeet es por turnos y sin detector de voz`() {
    val p = AsrPresets.PARAKEET_V3
    assertEquals(AsrModelKind.OFFLINE, p.kind)
    assertEquals(4, p.files.size)
    assertTrue(p.files.none { it.localName == AsrModels.VAD_FILE })
  }

  @Test
  fun `parakeet descarga los tres onnx y los tokens con los nombres canonicos`() {
    assertEquals(
      listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt"),
      AsrPresets.PARAKEET_V3.files.map { it.localName },
    )
    assertEquals(
      listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"),
      AsrPresets.PARAKEET_V3.files.map { it.path },
    )
  }

  @Test
  fun `parakeet ronda los 640 MiB`() {
    val mb = AsrPresets.PARAKEET_V3.totalBytes / (1024 * 1024)
    assertTrue("tamaño inesperado: $mb MiB", mb in 620..660)
  }

  @Test
  fun `kroko sigue siendo streaming y lleva el detector de voz`() {
    val p = AsrPresets.KROKO_ES
    assertEquals(AsrModelKind.STREAMING, p.kind)
    assertTrue(p.files.any { it.localName == AsrModels.VAD_FILE })
  }

  @Test
  fun `cada preset usa nombres locales distintos`() {
    AsrPresets.all.forEach { p ->
      val nombres = p.files.map { it.localName }
      assertEquals("nombres repetidos en ${p.label}", nombres.size, nombres.toSet().size)
    }
  }

  @Test
  fun `cada preset incluye los archivos obligatorios`() {
    AsrPresets.all.forEach { p ->
      val nombres = p.files.map { it.localName }
      assertTrue(
        "a ${p.label} le faltan archivos",
        nombres.containsAll(AsrModels.REQUIRED_FILES),
      )
      assertTrue(p.licenseNote.contains("Licencia"))
    }
  }
}
