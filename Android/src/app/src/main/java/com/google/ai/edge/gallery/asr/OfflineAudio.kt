package com.google.ai.edge.gallery.asr

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Utilidades de audio para los modelos por turnos (Parakeet). Son funciones puras para poder
 * probarlas sin micrófono ni modelos.
 *
 * Parakeet v3 empeora mucho con audios largos (el README del export recomienda cortar por silencios
 * en trozos de 15-20 s, nunca ventanas fijas) y es sensible a las grabaciones muy bajas, así que
 * antes de decodificar se normaliza la ganancia y se parte el audio en la pausa más silenciosa.
 */
object OfflineAudio {
  /** Ventana con la que se mide el volumen para buscar pausas. */
  const val FRAME_MS = 50

  /** Por debajo de este RMS se considera silencio (voces normales rondan 0,03-0,15). */
  const val SILENCE_RMS = 0.006f

  const val TARGET_CHUNK_MS = 15_000
  const val MAX_CHUNK_MS = 20_000

  /** Un resto más corto que esto se pega al trozo anterior en vez de decodificarse solo. */
  private const val MIN_TAIL_MS = 500

  /** Margen antes del objetivo donde ya se puede cortar (12 s con objetivo de 15 s). */
  private const val SEARCH_MARGIN_MS = 3_000

  /**
   * Sube el volumen de grabaciones flojas hasta [targetPeak] sin pasarse de [maxGain]. Si ya está
   * alta (o es silencio) devuelve las mismas muestras: no conviene amplificar el ruido de fondo.
   */
  fun normalizeGain(
    samples: FloatArray,
    targetPeak: Float = 0.9f,
    maxGain: Float = 8f,
  ): FloatArray {
    if (samples.isEmpty()) return samples
    var pico = 0f
    for (v in samples) {
      val a = abs(v)
      if (a > pico) pico = a
    }
    if (pico <= 0f || pico >= targetPeak) return samples
    val ganancia = (targetPeak / pico).coerceAtMost(maxGain)
    return FloatArray(samples.size) { (samples[it] * ganancia).coerceIn(-1f, 1f) }
  }

  /**
   * Parte [samples] en trozos de unos [targetMs] cortando en la zona más silenciosa cercana, sin
   * pasar de [maxMs]. El último trozo puede ser más corto; si es un suspiro, se une al anterior.
   */
  fun splitAtSilence(
    samples: FloatArray,
    sampleRate: Int,
    targetMs: Int = TARGET_CHUNK_MS,
    maxMs: Int = MAX_CHUNK_MS,
    silenceRms: Float = SILENCE_RMS,
  ): List<FloatArray> {
    if (samples.isEmpty()) return emptyList()
    val frame = (sampleRate * FRAME_MS / 1_000).coerceAtLeast(1)
    val maxSamples = (sampleRate.toLong() * maxMs / 1_000).toInt().coerceAtLeast(frame)
    if (samples.size <= maxSamples) return listOf(samples.copyOf())

    val minSamples = (sampleRate.toLong() * (targetMs - SEARCH_MARGIN_MS) / 1_000).toInt()
    val trozos = mutableListOf<FloatArray>()
    var inicio = 0
    while (samples.size - inicio > maxSamples) {
      val hasta = (inicio + maxSamples).coerceAtMost(samples.size - frame)
      val desde = (inicio + minSamples.coerceAtLeast(frame)).coerceAtMost(hasta)

      var mejor = desde
      var mejorRms = Float.MAX_VALUE
      var silencio = -1
      var silencioRms = Float.MAX_VALUE
      var f = desde
      while (f <= hasta) {
        val r = rms(samples, f, frame)
        if (r < mejorRms) {
          mejorRms = r
          mejor = f
        }
        if (r <= silenceRms && r < silencioRms) {
          silencioRms = r
          silencio = f
        }
        f += frame
      }
      // Se prefiere una pausa real; si no la hay, el punto más flojo es el menos malo para cortar.
      val corte = ((if (silencio >= 0) silencio else mejor) + frame / 2)
        .coerceIn(inicio + frame, samples.size)
      trozos += samples.copyOfRange(inicio, corte)
      inicio = corte
    }

    val resto = samples.copyOfRange(inicio, samples.size)
    if (resto.isNotEmpty()) {
      val minTail = sampleRate * MIN_TAIL_MS / 1_000
      if (trozos.isNotEmpty() && resto.size < minTail) {
        trozos[trozos.lastIndex] = trozos.last() + resto
      } else {
        trozos += resto
      }
    }
    return trozos
  }

  private fun rms(samples: FloatArray, desde: Int, cuantas: Int): Float {
    val fin = (desde + cuantas).coerceAtMost(samples.size)
    if (fin <= desde) return 0f
    var suma = 0.0
    for (i in desde until fin) {
      val v = samples[i]
      suma += v.toDouble() * v
    }
    return sqrt(suma / (fin - desde)).toFloat()
  }
}
