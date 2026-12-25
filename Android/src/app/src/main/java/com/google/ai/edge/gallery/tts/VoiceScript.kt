package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.i18n.NexoLocale
import kotlin.math.max

/**
 * Guion opcional de la pestaña «Tomas». Es solo referencia para leer en voz alta: Voice Studio no
 * genera audio a partir de texto. El estimador orienta sobre cuánto durará la toma para acertar con
 * los 5-12 s que aprovecha el limpiador y el clonador.
 */
object VoiceScript {
  /** Unos 10 s hablados con calma: suficiente para la referencia sin llegar al límite de 12 s. */
  const val DEFAULT =
    "Hola, buenos días. Hoy voy a leer este texto con calma para que la voz aprenda mi forma de hablar. " +
      "Me gusta que suene natural, sin prisa y con una pausa breve entre las frases. " +
      "Así podré escuchar el resultado con claridad."

  /** Versión inglesa equivalente (~10-11 s hablados), pensada para la interfaz en inglés. */
  const val DEFAULT_EN =
    "Hello, good morning. Today I am going to read this text slowly so the voice can learn how I speak. " +
      "I like it to sound natural, unhurried, with a short pause between sentences. " +
      "This way I will be able to hear the result clearly."

  /** Guion de ejemplo según el código de idioma de la interfaz (español si no es inglés). */
  fun defaultForLanguage(code: String): String = if (code == "en") DEFAULT_EN else DEFAULT

  /** Guion de ejemplo en el idioma efectivo de Nexo (preferencia o idioma del sistema). */
  fun defaultFor(context: Context): String = defaultForLanguage(NexoLocale.effectiveCode(context))

  enum class Fit { CORTO, IDEAL, LARGO }

  /**
   * Aproximación sencilla: 0,2 s por palabra y pausas por signos de puntuación. Coincide con la
   * referencia práctica (hola ≈ 0,3 s; hola buenos días ≈ 0,6 s; una frase larga ≈ 4-5 s).
   */
  fun estimateSeconds(text: String): Float {
    val words = text.split(Regex("\\s+")).count { it.any { c -> c.isLetterOrDigit() } }
    if (words == 0) return 0f
    var seconds = words * 0.2f
    for (ch in text) {
      seconds +=
        when (ch) {
          ',' -> 0.25f
          ';', ':' -> 0.3f
          '.', '?', '!' -> 0.45f
          else -> 0f
        }
    }
    return max(0.3f, seconds)
  }

  fun fit(seconds: Float): Fit =
    when {
      seconds <= 0f -> Fit.CORTO
      seconds < 5f -> Fit.CORTO
      seconds <= 12f -> Fit.IDEAL
      else -> Fit.LARGO
    }

  /** Texto listo para mostrar con el significado del rango. */
  fun describe(seconds: Float): String =
    when (fit(seconds)) {
      Fit.CORTO -> "≈ %.1f s · demasiado corto (mínimo 5 s)".format(seconds)
      Fit.IDEAL -> "≈ %.1f s · rango ideal (5-12 s)".format(seconds)
      Fit.LARGO -> "≈ %.1f s · demasiado largo (el motor usa 12 s)".format(seconds)
    }

  /** Texto localizado para mostrar en la interfaz. */
  fun describe(context: Context, seconds: Float): String =
    when (fit(seconds)) {
      Fit.CORTO -> context.getString(R.string.ttsx_script_describe_short, seconds)
      Fit.IDEAL -> context.getString(R.string.ttsx_script_describe_ideal, seconds)
      Fit.LARGO -> context.getString(R.string.ttsx_script_describe_long, seconds)
    }
}
