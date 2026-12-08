package com.google.ai.edge.gallery.data.characters

import org.junit.Assert.assertEquals
import org.junit.Test

class RecommendedContextTest {
  @Test
  fun recomendadoPorRam() {
    assertEquals(2048, RecommendedContext.forDevice(4))
    assertEquals(3072, RecommendedContext.forDevice(6))
    assertEquals(4096, RecommendedContext.forDevice(8))
    assertEquals(8192, RecommendedContext.forDevice(12))
    assertEquals(10240, RecommendedContext.forDevice(24))
  }

  @Test
  fun modeloGrandeBajaYPequeñoSube() {
    assertEquals(3072, RecommendedContext.forDevice(8, 4_000_000_000L))
    assertEquals(6144, RecommendedContext.forDevice(8, 800_000_000L))
    assertEquals(4096, RecommendedContext.forDevice(8))
  }

  @Test
  fun textoRespetaLimitesAbsolutos() {
    assertEquals(512, RecommendedContext.clampText(0))
    assertEquals(512, RecommendedContext.clampText(-1))
    assertEquals(512, RecommendedContext.clampText(1))
    assertEquals(512, RecommendedContext.clampText(511))
    assertEquals(32768, RecommendedContext.clampText(32769))
    assertEquals(32768, RecommendedContext.clampText(999_999_999))
    assertEquals(4096, RecommendedContext.clampText(4096))
  }

  @Test
  fun sliderSeQuedaEnSuRango() {
    assertEquals(1024, RecommendedContext.sliderValue(512))
    assertEquals(1024, RecommendedContext.sliderValue(1024))
    assertEquals(10240, RecommendedContext.sliderValue(32768))
    assertEquals(4096, RecommendedContext.sliderValue(4096))
  }
}
