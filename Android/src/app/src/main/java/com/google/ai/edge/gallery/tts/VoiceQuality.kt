package com.google.ai.edge.gallery.tts

import android.content.Context
import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R

/**
 * Evalúa la muestra limpia con reglas simples y sin modelos: duración, relación voz/ruido y
 * saturación. Es una guía para decidir si la voz sirve para clonar, no un medidor acústico exacto.
 */
object VoiceQuality {
  enum class Level(val label: String, @StringRes val labelRes: Int) {
    BUENA("Buena", R.string.ttsx_quality_level_good),
    MEJORABLE("Mejorable", R.string.ttsx_quality_level_improve),
    MALA("Mala", R.string.ttsx_quality_level_bad),
  }

  data class Assessment(val score: Int, val level: Level, val tips: List<String>)

  private fun tip(context: Context?, @StringRes resId: Int, fallback: String, vararg args: Any): String =
    if (context != null) context.getString(resId, *args)
    else if (args.isEmpty()) fallback else fallback.format(*args)

  fun assess(report: VoiceCleaner.Report, context: Context? = null): Assessment {
    var score = 100
    val tips = mutableListOf<String>()

    when {
      report.outSeconds < 5f -> {
        score -= 30
        tips.add(
          tip(
            context,
            R.string.ttsx_quality_tip_too_short,
            "Solo quedan %.1f s de voz. Graba entre 5 y 12 s para que el clon tenga suficiente muestra.",
            report.outSeconds,
          ),
        )
      }
      report.outSeconds < 8f -> {
        score -= 10
        tips.add(
          tip(
            context,
            R.string.ttsx_quality_tip_short,
            "La muestra es algo corta (%.1f s); 8-12 s dan más estabilidad.",
            report.outSeconds,
          ),
        )
      }
    }

    val snr = report.snrDb
    when {
      snr == null -> Unit
      snr < 15f -> {
        score -= 25
        tips.add(
          tip(
            context,
            R.string.ttsx_quality_tip_noisy,
            "Había mucho ruido de fondo (%.0f dB). Graba en una habitación silenciosa y prueba la reducción de ruido.",
            snr,
          ),
        )
      }
      snr < 25f -> {
        score -= 8
        tips.add(
          tip(
            context,
            R.string.ttsx_quality_tip_some_noise,
            "Ruido apreciable (%.0f dB). Se ha reducido, pero una toma más silenciosa saldrá mejor.",
            snr,
          ),
        )
      }
    }

    if (report.clippedPct > 0.5f) {
      score -= 25
      tips.add(
        tip(
          context,
          R.string.ttsx_quality_tip_clipped,
          "La original saturó (%.1f %% de muestras). Baja el volumen de entrada o aléjate del micrófono.",
          report.clippedPct,
        ),
      )
    }
    if (report.inSeconds > 20f) {
      score -= 5
      tips.add(
        tip(
          context,
          R.string.ttsx_quality_tip_too_long,
          "Grabaste %.0f s pero el motor usa 12 s: se eligió el tramo con más voz.",
          report.inSeconds,
        ),
      )
    }
    val after = report.snrAfterDb
    if (snr != null && after != null && after - snr >= 4f) score = (score + 5).coerceAtMost(100)
    if (tips.isEmpty()) {
      tips.add(
        tip(
          context,
          R.string.ttsx_quality_tip_good,
          "Duración, nivel y ruido son adecuados: esta muestra sirve para clonar.",
        ),
      )
    }

    val level =
      when {
        score >= 80 -> Level.BUENA
        score >= 55 -> Level.MEJORABLE
        else -> Level.MALA
      }
    return Assessment(score.coerceIn(0, 100), level, tips)
  }
}
