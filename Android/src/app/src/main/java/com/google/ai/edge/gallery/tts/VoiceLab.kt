package com.google.ai.edge.gallery.tts

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Utilidades puras del laboratorio de voz: forma de onda, recorte, ganancia, métricas y tono
 * aproximado. Sin Android y sin modelos nuevos: todo trabaja sobre el `FloatArray` que ya produce
 * [WavReader] y consume [VoiceCleaner].
 */
object VoiceLab {
  data class Metrics(val peakDb: Float, val rmsDb: Float, val clippedPct: Float, val seconds: Float)

  /** Datos del contenedor WAV para el informe del estudio. */
  data class WavInfo(
    val sampleRate: Int,
    val channels: Int,
    val bits: Int,
    val format: String,
    val bytes: Long,
    val seconds: Float,
  )

  private const val SILENCE_DB = -120f

  /** Picos por barra para dibujar la forma de onda; nunca devuelve más de [bars] valores. */
  fun waveform(samples: FloatArray, bars: Int = 180): FloatArray {
    val n = bars.coerceAtLeast(1)
    if (samples.isEmpty()) return FloatArray(n)
    val out = FloatArray(n)
    val per = samples.size.toFloat() / n
    for (b in 0 until n) {
      val from = (b * per).toInt()
      val to = min(samples.size, max(from + 1, ((b + 1) * per).toInt()))
      var peak = 0f
      for (i in from until to) {
        val a = abs(samples[i])
        if (a > peak) peak = a
      }
      out[b] = peak.coerceIn(0f, 1f)
    }
    return out
  }

  /** Recorte en segundos, con los extremos protegidos y un mínimo de 100 ms. */
  fun slice(samples: FloatArray, sampleRate: Int, fromSec: Float, toSec: Float): FloatArray {
    if (samples.isEmpty() || sampleRate <= 0) return samples
    val total = samples.size.toFloat() / sampleRate
    var from = fromSec.coerceIn(0f, total)
    var to = toSec.coerceIn(0f, total)
    if (to - from < 0.1f) {
      from = max(0f, from - 0.05f)
      to = min(total, from + 0.1f)
    }
    val a = (from * sampleRate).toInt().coerceIn(0, samples.size - 1)
    val b = (to * sampleRate).toInt().coerceIn(a + 1, samples.size)
    return samples.copyOfRange(a, b)
  }

  /**
   * Quita el nivel DC y escala al pico objetivo. Es el ajuste que el usuario oye al subir/bajar la
   * ganancia; la limitación suave de [VoiceCleaner.normalize] sigue aplicando después.
   */
  fun normalizePeak(samples: FloatArray, targetPeak: Float = 0.9f): FloatArray {
    if (samples.isEmpty()) return samples
    val mean = samples.average().toFloat()
    var peak = 0f
    for (s in samples) {
      val a = abs(s - mean)
      if (a > peak) peak = a
    }
    if (peak < 1e-6f) return FloatArray(samples.size)
    val gain = targetPeak.coerceIn(0.1f, 1f) / peak
    return FloatArray(samples.size) { ((samples[it] - mean) * gain).coerceIn(-1f, 1f) }
  }

  /** Nivel de pico y RMS en dBFS, porcentaje de saturación y duración. */
  fun metrics(samples: FloatArray, sampleRate: Int): Metrics {
    if (samples.isEmpty() || sampleRate <= 0) return Metrics(SILENCE_DB, SILENCE_DB, 0f, 0f)
    var peak = 0f
    var sum = 0.0
    var clipped = 0
    for (s in samples) {
      val a = abs(s)
      if (a > peak) peak = a
      if (a >= 0.999f) clipped++
      sum += s.toDouble() * s
    }
    val rms = sqrt(sum / samples.size).toFloat()
    return Metrics(
      peakDb = if (peak > 1e-6f) (20f * log10(peak.toDouble())).toFloat() else SILENCE_DB,
      rmsDb = if (rms > 1e-6f) (20f * log10(rms.toDouble())).toFloat() else SILENCE_DB,
      clippedPct = clipped * 100f / samples.size,
      seconds = samples.size.toFloat() / sampleRate,
    )
  }

  /**
   * Tono fundamental aproximado por autocorrelación en una ventana central de 200 ms. Es una guía
   * para elegir la toma, no un afinador: devuelve null si no hay voz periódica clara.
   */
  fun pitch(samples: FloatArray, sampleRate: Int): Float? {
    val window = min(sampleRate / 5, samples.size / 2)
    if (window < sampleRate / 10) return null
    val start = (samples.size - window) / 2
    val x = FloatArray(window) { samples[start + it] }
    val mean = x.average().toFloat()
    for (i in x.indices) x[i] -= mean
    var energy = 0f
    for (v in x) energy += v * v
    if (energy < 1e-6f) return null
    val minLag = max(2, (sampleRate / 400f).toInt())
    val maxLag = min(window / 2, (sampleRate / 80f).toInt())
    var bestLag = -1
    var bestScore = 0f
    for (lag in minLag..maxLag) {
      var dot = 0f
      for (i in 0 until window - lag) dot += x[i] * x[i + lag]
      val score = dot / energy
      if (score > bestScore) {
        bestScore = score
        bestLag = lag
      }
    }
    return if (bestLag > 0 && bestScore > 0.35f) sampleRate / bestLag.toFloat() else null
  }

  /** Lee la cabecera WAV sin decodificar el audio; `null` si no es un WAV reconocible. */
  fun info(bytes: ByteArray): WavInfo? {
    if (bytes.size < 44) return null
    if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" || String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE") return null
    fun u16(o: Int) = (bytes[o].toInt() and 0xFF) or ((bytes[o + 1].toInt() and 0xFF) shl 8)
    fun u32(o: Int) =
      (bytes[o].toLong() and 0xFF) or
        ((bytes[o + 1].toLong() and 0xFF) shl 8) or
        ((bytes[o + 2].toLong() and 0xFF) shl 16) or
        ((bytes[o + 3].toLong() and 0xFF) shl 24)
    var format = 0
    var channels = 0
    var rate = 0
    var bits = 0
    var dataBytes = 0L
    var pos = 12
    while (pos + 8 <= bytes.size) {
      val id = String(bytes, pos, 4, Charsets.US_ASCII)
      val len = u32(pos + 4)
      val body = pos + 8
      if (id == "fmt " && body + 16 <= bytes.size) {
        format = u16(body)
        channels = u16(body + 2)
        rate = u32(body + 4).toInt()
        bits = u16(body + 14)
        if (format == 0xFFFE && len >= 26 && body + 26 <= bytes.size) format = u16(body + 24)
      } else if (id == "data") {
        dataBytes = min(len, (bytes.size - body).toLong())
        break
      }
      val next = body.toLong() + len + (len and 1L)
      if (next <= pos.toLong() || next > bytes.size.toLong()) break
      pos = next.toInt()
    }
    if (channels < 1 || rate <= 0 || bits < 8) return null
    val block = (bits / 8) * channels
    val seconds = if (block > 0) dataBytes.toFloat() / (rate * block) else 0f
    return WavInfo(
      rate,
      channels,
      bits,
      when (format) {
        1 -> "PCM entero"
        3 -> "Float 32"
        0xFFFE -> "Extensible"
        else -> "Formato $format"
      },
      bytes.size.toLong(),
      seconds,
    )
  }
}
