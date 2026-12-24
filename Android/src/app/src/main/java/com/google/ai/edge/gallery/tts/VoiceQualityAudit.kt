package com.google.ai.edge.gallery.tts

import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Comprobación de señal de una muestra o de una toma: avisa de silencios largos, clipping, saltos
 * de volumen y muestras inválidas **con el tramo exacto**, para poder escucharlo o recortarlo.
 *
 * No puntúa la voz ni intenta medir naturalidad: es una auditoría determinista, como el resto de
 * Voice Studio. Las ventanas son de 100 ms; los avisos de silencio duran al menos 1 s y los de
 * volumen al menos 0,5 s. Se devuelven ordenados por tiempo y como mucho 100.
 */
object VoiceQualityAudit {
  private const val WINDOW_SEC = 0.1f
  private const val SILENCE_DB = -50f
  private const val DEVIATION_DB = 12f
  private const val MIN_SILENCE_SEC = 1.0f
  private const val MIN_DEVIATION_SEC = 0.5f
  private const val MAX_WARNINGS = 100

  enum class Kind(val label: String, @StringRes val labelRes: Int) {
    EMPTY("Audio vacío", R.string.ttsx_audit_empty),
    INVALID("Muestras inválidas", R.string.ttsx_audit_invalid),
    CLIPPING("Clipping", R.string.ttsx_audit_clipping),
    SILENCE("Silencio largo", R.string.ttsx_audit_silence),
    QUIET("Volumen bajo", R.string.ttsx_audit_quiet),
    LOUD("Volumen alto", R.string.ttsx_audit_loud),
  }

  data class Warning(val kind: Kind, val startSec: Float, val endSec: Float)

  data class Report(val durationSec: Float, val warnings: List<Warning>) {
    val clean: Boolean get() = warnings.isEmpty()
  }

  fun analyze(samples: FloatArray, sampleRate: Int): Report {
    if (samples.isEmpty() || sampleRate <= 0) {
      return Report(0f, listOf(Warning(Kind.EMPTY, 0f, 0f)))
    }
    val window = max(1, (sampleRate * WINDOW_SEC).roundToInt())
    val count = (samples.size + window - 1) / window
    val levels = FloatArray(count)
    val clipped = BooleanArray(count)
    val invalid = BooleanArray(count)

    for (w in 0 until count) {
      val from = w * window
      val to = minOf(samples.size, from + window)
      var sum = 0.0
      var valid = 0
      var clips = 0
      var bad = false
      for (i in from until to) {
        val v = samples[i]
        if (!v.isFinite()) {
          bad = true
          continue
        }
        val a = abs(v)
        if (a >= 0.999f) clips++
        sum += v.toDouble() * v
        valid++
      }
      levels[w] = if (valid == 0) -240f else (20.0 * log10(max(sqrt(sum / valid), 1e-12))).toFloat()
      clipped[w] = clips >= 3
      invalid[w] = bad
    }

    val active = levels.filter { it > SILENCE_DB }
    val baseline = if (active.isEmpty()) SILENCE_DB else median(active)
    val silence = BooleanArray(count) { levels[it] <= SILENCE_DB }
    val quiet = BooleanArray(count) {
      !silence[it] && !clipped[it] && !invalid[it] && levels[it] < baseline - DEVIATION_DB
    }
    val loud = BooleanArray(count) {
      !silence[it] && !clipped[it] && !invalid[it] && levels[it] > baseline + DEVIATION_DB
    }

    val warnings = mutableListOf<Warning>()
    addWarnings(warnings, Kind.INVALID, invalid, window, samples.size, sampleRate, 0f)
    addWarnings(warnings, Kind.CLIPPING, clipped, window, samples.size, sampleRate, 0f)
    addWarnings(warnings, Kind.SILENCE, silence, window, samples.size, sampleRate, MIN_SILENCE_SEC)
    addWarnings(warnings, Kind.QUIET, quiet, window, samples.size, sampleRate, MIN_DEVIATION_SEC)
    addWarnings(warnings, Kind.LOUD, loud, window, samples.size, sampleRate, MIN_DEVIATION_SEC)

    return Report(
      samples.size.toFloat() / sampleRate,
      warnings.sortedWith(compareBy({ it.startSec }, { it.kind.ordinal })).take(MAX_WARNINGS),
    )
  }

  private fun addWarnings(
    out: MutableList<Warning>,
    kind: Kind,
    mask: BooleanArray,
    window: Int,
    totalSamples: Int,
    sampleRate: Int,
    minSeconds: Float,
  ) {
    var start = -1
    for (i in 0..mask.size) {
      val on = i < mask.size && mask[i]
      if (on && start < 0) start = i
      if (!on && start >= 0) {
        val startSec = start * window.toFloat() / sampleRate
        val endSec = minOf(totalSamples, i * window).toFloat() / sampleRate
        if (endSec - startSec + 1e-4f >= minSeconds) out += Warning(kind, startSec, endSec)
        start = -1
      }
    }
  }

  private fun median(values: List<Float>): Float {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
  }
}
