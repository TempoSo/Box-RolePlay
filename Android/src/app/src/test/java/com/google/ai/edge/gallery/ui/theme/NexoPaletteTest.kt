package com.google.ai.edge.gallery.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test

class NexoPaletteTest {

  private val hues = listOf(0f, 30f, 60f, 90f, 120f, 170f, 220f, 270f, 320f, 350f)

  private fun checkScheme(name: String, scheme: ColorScheme) {
    val pairs =
      listOf(
        "primary/onPrimary" to (scheme.primary to scheme.onPrimary),
        "primaryContainer/onPrimaryContainer" to (scheme.primaryContainer to scheme.onPrimaryContainer),
        "secondary/onSecondary" to (scheme.secondary to scheme.onSecondary),
        "secondaryContainer/onSecondaryContainer" to (scheme.secondaryContainer to scheme.onSecondaryContainer),
        "tertiary/onTertiary" to (scheme.tertiary to scheme.onTertiary),
        "tertiaryContainer/onTertiaryContainer" to (scheme.tertiaryContainer to scheme.onTertiaryContainer),
        "error/onError" to (scheme.error to scheme.onError),
        "errorContainer/onErrorContainer" to (scheme.errorContainer to scheme.onErrorContainer),
        "background/onBackground" to (scheme.background to scheme.onBackground),
        "surface/onSurface" to (scheme.surface to scheme.onSurface),
        "surfaceVariant/onSurfaceVariant" to (scheme.surfaceVariant to scheme.onSurfaceVariant),
        "inverseSurface/inverseOnSurface" to (scheme.inverseSurface to scheme.inverseOnSurface),
        "surface/primary" to (scheme.surface to scheme.primary),
        "surface/secondary" to (scheme.surface to scheme.secondary),
        "surface/tertiary" to (scheme.surface to scheme.tertiary),
        "surfaceContainerHigh/onSurface" to (scheme.surfaceContainerHigh to scheme.onSurface),
        "surfaceContainerHighest/onSurface" to (scheme.surfaceContainerHighest to scheme.onSurface),
        "surfaceContainerHigh/onSurfaceVariant" to (scheme.surfaceContainerHigh to scheme.onSurfaceVariant),
      )
    pairs.forEach { (label, pair) ->
      val ratio = NexoPalette.contrastRatio(pair.first, pair.second)
      assertTrue("$name $label ratio=$ratio", ratio >= 4.5)
    }
  }

  @Test
  fun presetsHaveReadableContrast() {
    NexoPaletteMode.entries.forEach { mode ->
      listOf(false, true).forEach { dark ->
        val scheme = NexoPalette.generateFromHue(mode.hue, mode.sat, dark)
        checkScheme("${mode.id}/dark=$dark", scheme)
      }
    }
  }

  @Test
  fun customHuesAreLightAndDarkCorrectly() {
    hues.forEach { hue ->
      val light = NexoPalette.generateFromHue(hue, 0.68f, false)
      val dark = NexoPalette.generateFromHue(hue, 0.68f, true)
      checkScheme("hue=$hue/light", light)
      checkScheme("hue=$hue/dark", dark)
      assertTrue("light surface lum", NexoPalette.relativeLuminance(light.surface) > 0.7)
      assertTrue("dark surface lum", NexoPalette.relativeLuminance(dark.surface) < 0.12)
    }
  }

  @Test
  fun customSaturationRangeWorks() {
    listOf(0.12f, 0.4f, 0.7f, 0.95f).forEach { sat ->
      checkScheme("sat=$sat/light", NexoPalette.generateFromHue(265f, sat, false))
      checkScheme("sat=$sat/dark", NexoPalette.generateFromHue(265f, sat, true))
    }
  }

  @Test
  fun defaultSeedIsReadable() {
    checkScheme("default/light", NexoPalette.generate(NexoPalette.defaultSeed, false))
    checkScheme("default/dark", NexoPalette.generate(NexoPalette.defaultSeed, true))
  }
}
