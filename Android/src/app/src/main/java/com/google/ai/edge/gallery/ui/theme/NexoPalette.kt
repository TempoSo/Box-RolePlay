package com.google.ai.edge.gallery.ui.theme

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.google.ai.edge.gallery.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Paletas de color propias de Nexo.
 *
 * Hacen de sustituto de Material You en dispositivos que no lo tienen (Android 11 o anteriores y
 * algunos Android 12 sin colores dinámicos). A partir de un color semilla generan todos los roles
 * de Material 3 y ajustan los contrastes de texto (WCAG AA, 4.5:1) para que la interfaz siga
 * siendo legible en claro y oscuro.
 */
object NexoPalette {

  /** Color semilla por defecto de Nexo (azul de la marca). */
  val defaultSeed: Color = Color(0xFF0B57D0)

  fun generate(seed: Color, dark: Boolean): ColorScheme {
    val hsl = rgbToHsl(seed)
    return generateFromHsl(hsl.first, hsl.second, dark)
  }

  fun generateFromHue(hue: Float, saturation: Float, dark: Boolean): ColorScheme {
    val h = normalizeHue(hue)
    val s = saturation.coerceIn(0.12f, 0.95f)
    return generateFromHsl(h, s, dark)
  }

  private fun generateFromHsl(hue: Float, seedSat: Float, dark: Boolean): ColorScheme {
    val h = normalizeHue(hue)
    val chroma = seedSat.coerceIn(0.18f, 0.90f)

    // Paletas cromáticas: primaria del tono elegido, secundaria análoga y terciaria en armonía.
    val primaryHue = h
    val secondaryHue = normalizeHue(h + 18f)
    val tertiaryHue = normalizeHue(h + 62f)

    // Paletas neutras con un toque muy leve del tono elegido (efecto Material You).
    val neutralSat = min(chroma * 0.10f, 0.06f)
    val neutralVariantSat = min(chroma * 0.20f, 0.11f)

    return if (dark) {
      val primary = readableOnSurface(Color.hsl(primaryHue, chroma * 0.72f, 0.79f), dark)
      val onPrimary = ensureContrast(Color.hsl(primaryHue, chroma * 0.55f, 0.16f), primary)
      val primaryContainer = Color.hsl(primaryHue, chroma * 0.72f, 0.29f)
      val onPrimaryContainer = ensureContrast(Color.hsl(primaryHue, chroma * 0.35f, 0.90f), primaryContainer)

      val secondary = readableOnSurface(Color.hsl(secondaryHue, chroma * 0.45f, 0.78f), dark)
      val onSecondary = ensureContrast(Color.hsl(secondaryHue, chroma * 0.40f, 0.16f), secondary)
      val secondaryContainer = Color.hsl(secondaryHue, chroma * 0.45f, 0.29f)
      val onSecondaryContainer =
        ensureContrast(Color.hsl(secondaryHue, chroma * 0.28f, 0.90f), secondaryContainer)

      val tertiary = readableOnSurface(Color.hsl(tertiaryHue, chroma * 0.60f, 0.79f), dark)
      val onTertiary = ensureContrast(Color.hsl(tertiaryHue, chroma * 0.45f, 0.16f), tertiary)
      val tertiaryContainer = Color.hsl(tertiaryHue, chroma * 0.55f, 0.29f)
      val onTertiaryContainer =
        ensureContrast(Color.hsl(tertiaryHue, chroma * 0.30f, 0.90f), tertiaryContainer)

      val surface = Color.hsl(h, neutralSat, 0.07f)
      val onSurface = ensureContrast(Color.hsl(h, neutralSat * 1.4f, 0.92f), surface)
      val surfaceVariant = Color.hsl(h, neutralVariantSat, 0.27f)
      val onSurfaceVariant = ensureContrast(Color.hsl(h, neutralVariantSat, 0.80f), surfaceVariant)
      val surfaceLowest = Color.hsl(h, neutralSat, 0.035f)
      val surfaceLow = Color.hsl(h, neutralSat, 0.10f)
      val surfaceContainer = Color.hsl(h, neutralSat, 0.12f)
      val surfaceHigh = Color.hsl(h, neutralSat, 0.16f)
      val surfaceHighest = Color.hsl(h, neutralSat, 0.20f)
      val inverseSurface = Color.hsl(h, neutralSat, 0.90f)
      val inverseOnSurface = ensureContrast(Color.hsl(h, neutralSat * 1.5f, 0.12f), inverseSurface)
      val inversePrimary = ensureContrast(Color.hsl(primaryHue, chroma * 0.65f, 0.42f), inverseSurface)

      darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        error = errorDark,
        onError = onErrorDark,
        errorContainer = errorContainerDark,
        onErrorContainer = onErrorContainerDark,
        background = surface,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        outline = Color.hsl(h, neutralVariantSat, 0.62f),
        outlineVariant = Color.hsl(h, neutralVariantSat, 0.31f),
        scrim = Color.Black,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        inversePrimary = inversePrimary,
        surfaceDim = Color.hsl(h, neutralSat, 0.05f),
        surfaceBright = Color.hsl(h, neutralSat, 0.24f),
        surfaceContainerLowest = surfaceLowest,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHighest,
      )
    } else {
      val primary = readableOnSurface(Color.hsl(primaryHue, chroma, 0.37f), dark)
      val onPrimary = ensureContrast(bestOn(primary), primary)
      val primaryContainer = Color.hsl(primaryHue, chroma * 0.35f, 0.88f)
      val onPrimaryContainer = ensureContrast(Color.hsl(primaryHue, chroma * 0.70f, 0.15f), primaryContainer)

      val secondary = readableOnSurface(Color.hsl(secondaryHue, chroma * 0.62f, 0.38f), dark)
      val onSecondary = ensureContrast(bestOn(secondary), secondary)
      val secondaryContainer = Color.hsl(secondaryHue, chroma * 0.25f, 0.88f)
      val onSecondaryContainer =
        ensureContrast(Color.hsl(secondaryHue, chroma * 0.60f, 0.15f), secondaryContainer)

      val tertiary = readableOnSurface(Color.hsl(tertiaryHue, chroma * 0.78f, 0.38f), dark)
      val onTertiary = ensureContrast(bestOn(tertiary), tertiary)
      val tertiaryContainer = Color.hsl(tertiaryHue, chroma * 0.30f, 0.87f)
      val onTertiaryContainer =
        ensureContrast(Color.hsl(tertiaryHue, chroma * 0.65f, 0.15f), tertiaryContainer)

      val surface = Color.hsl(h, neutralSat, 0.98f)
      val onSurface = ensureContrast(Color.hsl(h, neutralSat * 1.4f, 0.10f), surface)
      val surfaceVariant = Color.hsl(h, neutralVariantSat, 0.90f)
      val onSurfaceVariant = ensureContrast(Color.hsl(h, neutralVariantSat, 0.30f), surfaceVariant)
      val surfaceLowest = Color.hsl(h, neutralSat, 1.0f)
      val surfaceLow = Color.hsl(h, neutralSat, 0.965f)
      val surfaceContainer = Color.hsl(h, neutralSat, 0.945f)
      val surfaceHigh = Color.hsl(h, neutralSat, 0.92f)
      val surfaceHighest = Color.hsl(h, neutralSat, 0.895f)
      val inverseSurface = Color.hsl(h, neutralSat * 1.5f, 0.20f)
      val inverseOnSurface = ensureContrast(Color.hsl(h, neutralSat, 0.95f), inverseSurface)
      val inversePrimary = ensureContrast(Color.hsl(primaryHue, chroma * 0.70f, 0.80f), inverseSurface)

      lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        error = errorLight,
        onError = onErrorLight,
        errorContainer = errorContainerLight,
        onErrorContainer = onErrorContainerLight,
        background = surface,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        outline = Color.hsl(h, neutralVariantSat, 0.48f),
        outlineVariant = Color.hsl(h, neutralVariantSat, 0.78f),
        scrim = Color.Black,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        inversePrimary = inversePrimary,
        surfaceDim = Color.hsl(h, neutralSat, 0.87f),
        surfaceBright = Color.hsl(h, neutralSat, 1.0f),
        surfaceContainerLowest = surfaceLowest,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHighest,
      )
    }
  }

  /** Asegura que el color primario tenga contraste suficiente como texto/icono sobre el fondo. */
  private fun readableOnSurface(color: Color, dark: Boolean): Color {
    val bg = if (dark) Color.hsl(rgbToHsl(color).first, 0.03f, 0.07f) else Color.hsl(rgbToHsl(color).first, 0.02f, 0.98f)
    return ensureContrast(color, bg, 4.5)
  }

  private fun bestOn(bg: Color): Color {
    val white = ensureContrast(Color.White, bg)
    val dark = ensureContrast(Color(0xFF101014), bg)
    return if (contrastRatio(white, bg) >= contrastRatio(dark, bg)) white else dark
  }

  /** Ajusta la luminosidad de [fg] hasta alcanzar [minRatio] frente a [bg]. */
  internal fun ensureContrast(fg: Color, bg: Color, minRatio: Double = 4.5): Color {
    if (contrastRatio(fg, bg) >= minRatio) return fg
    val (h, s, l0) = rgbToHsl(fg)
    val whiteContrast = contrastRatio(Color.White, bg)
    val blackContrast = contrastRatio(Color.Black, bg)
    val towardWhite = whiteContrast >= blackContrast
    var l = l0
    repeat(40) {
      l = if (towardWhite) min(1f, l + 0.025f) else max(0f, l - 0.025f)
      val candidate = Color.hsl(h, s, l)
      if (contrastRatio(candidate, bg) >= minRatio) return candidate
    }
    return if (towardWhite) Color.White else Color.Black
  }

  internal fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val hi = max(la, lb)
    val lo = min(la, lb)
    return (hi + 0.05) / (lo + 0.05)
  }

  internal fun relativeLuminance(c: Color): Double {
    fun channel(v: Float): Double {
      val x = v.toDouble()
      return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
  }

  private fun normalizeHue(h: Float): Float {
    val mod = h % 360f
    return if (mod < 0f) mod + 360f else mod
  }

  private fun rgbToHsl(color: Color): Triple<Float, Float, Float> {
    val r = color.red
    val g = color.green
    val b = color.blue
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val l = (maxC + minC) / 2f
    val d = maxC - minC
    if (d < 1e-6f) return Triple(0f, 0f, l)
    val s = if (l > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
    val h =
      when (maxC) {
        r -> ((g - b) / d + if (g < b) 6f else 0f)
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
      } * 60f
    return Triple(normalizeHue(h), s, l)
  }
}

/** Selección de paleta del usuario, persistida en SharedPreferences propias. */
enum class NexoPaletteMode(
  val id: String,
  val label: String,
  val hue: Float,
  val sat: Float,
  @StringRes val labelRes: Int,
) {
  AUTO("auto", "Automático", 220f, 0.68f, R.string.palette_label_auto),
  MATERIAL_YOU("material_you", "Material You", 220f, 0.68f, 0),
  NEXO("nexo", "Nexo (azul)", 220f, 0.68f, R.string.palette_label_nexo),
  VIOLET("violet", "Violeta", 266f, 0.56f, R.string.palette_label_violet),
  GREEN("green", "Verde", 142f, 0.56f, R.string.palette_label_green),
  ROSE("rose", "Rosa", 338f, 0.62f, R.string.palette_label_rose),
  AMBER("amber", "Ámbar", 36f, 0.72f, R.string.palette_label_amber),
  RED("red", "Rojo", 4f, 0.66f, R.string.palette_label_red),
  CYAN("cyan", "Cian", 190f, 0.64f, R.string.palette_label_cyan),
  TURQUOISE("turquoise", "Turquesa", 172f, 0.56f, R.string.palette_label_turquoise),
  CUSTOM("custom", "Color personalizado", 220f, 0.68f, R.string.palette_label_custom);

  companion object {
    fun fromId(id: String?): NexoPaletteMode =
      entries.firstOrNull { it.id == id } ?: AUTO
  }
}

/** Detección de Material You y resolución de la paleta activa. */
object NexoThemeSupport {
  /** Comprueba que Android exponga los colores dinámicos de Material You. */
  fun hasMaterialYou(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    return try {
      val res = context.resources
      val accent = res.getIdentifier("system_accent1_500", "color", "android")
      val neutral = res.getIdentifier("system_neutral1_900", "color", "android")
      if (accent == 0 || neutral == 0) return false
      val scheme = dynamicLightColorScheme(context)
      // Si el fabricante devolvió colores transparentes o inválidos, no es fiable.
      scheme.primary.alpha > 0f && scheme.surface.alpha > 0f
    } catch (_: Throwable) {
      false
    }
  }

  fun resolveScheme(context: Context, dark: Boolean): ColorScheme {
    val mode = ThemeSettings.paletteMode.value
    val materialAvailable = hasMaterialYou(context)
    return when {
      mode == NexoPaletteMode.MATERIAL_YOU && materialAvailable ->
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      mode == NexoPaletteMode.AUTO && materialAvailable ->
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      mode == NexoPaletteMode.CUSTOM ->
        NexoPalette.generateFromHue(ThemeSettings.customHue.value, ThemeSettings.customSat.value, dark)
      else -> {
        val preset =
          when (mode) {
            NexoPaletteMode.VIOLET -> NexoPaletteMode.VIOLET
            NexoPaletteMode.GREEN -> NexoPaletteMode.GREEN
            NexoPaletteMode.ROSE -> NexoPaletteMode.ROSE
            NexoPaletteMode.AMBER -> NexoPaletteMode.AMBER
            NexoPaletteMode.RED -> NexoPaletteMode.RED
            NexoPaletteMode.CYAN -> NexoPaletteMode.CYAN
            NexoPaletteMode.TURQUOISE -> NexoPaletteMode.TURQUOISE
            else -> NexoPaletteMode.NEXO
          }
        NexoPalette.generateFromHue(preset.hue, preset.sat, dark)
      }
    }
  }
}
