package com.google.ai.edge.gallery.asr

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
}
