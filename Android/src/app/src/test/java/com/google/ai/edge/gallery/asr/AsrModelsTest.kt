package com.google.ai.edge.gallery.asr

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class AsrModelsTest {

  @Test
  fun `slug limpia acentos y simbolos`() {
    assertEquals("kroko_espanol_streaming", AsrModels.slug("Kroko español (streaming)"))
    assertEquals("modelo", AsrModels.slug("¡!¿?"))
  }

  @Test
  fun `slug recorta nombres muy largos`() {
    val s = AsrModels.slug("a".repeat(100))
    assertEquals(40, s.length)
  }

  @Test
  fun `uniqueId anade sufijo si ya existe`() {
    assertEquals("es", AsrModels.uniqueId("es", emptySet()))
    assertEquals("es_2", AsrModels.uniqueId("es", setOf("es")))
    assertEquals("es_3", AsrModels.uniqueId("es", setOf("es", "es_2")))
  }

  @Test
  fun `una carpeta sin kind se considera streaming`() {
    val dir = Files.createTempDirectory("asr-kind").toFile()
    try {
      assertEquals(AsrModelKind.STREAMING, AsrModels.kindOf(dir))
      File(dir, "kind.txt").writeText("offline\n")
      assertEquals(AsrModelKind.OFFLINE, AsrModels.kindOf(dir))
      File(dir, "kind.txt").writeText("cualquier cosa")
      assertEquals(AsrModelKind.STREAMING, AsrModels.kindOf(dir))
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun `faltan los archivos que no estan`() {
    val dir = Files.createTempDirectory("asr-files").toFile()
    try {
      assertEquals(AsrModels.REQUIRED_FILES, AsrModels.missingFiles(dir))
      File(dir, "tokens.txt").writeText("a 0")
      assertEquals(listOf("encoder.onnx", "decoder.onnx", "joiner.onnx"), AsrModels.missingFiles(dir))
    } finally {
      dir.deleteRecursively()
    }
  }
}
