package com.google.ai.edge.gallery.asr

import android.content.Context
import android.net.Uri
import com.google.ai.edge.gallery.tts.VoiceAudioDecoder
import com.google.ai.edge.gallery.tts.VoiceCleaner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/** Audio ya normalizado a mono, listo para un motor de reconocimiento. */
data class MonoAudio(val samples: FloatArray, val sampleRate: Int)

/**
 * Utilidades de audio compartidas por los dos motores de voz a texto.
 *
 * Todo entra por [VoiceAudioDecoder] (mp3, m4a, ogg, flac, wav…) y se convierte a mono flotante;
 * Whisper trabaja a 16 kHz y parte el audio en ventanas de 30 s, que es el tamaño nativo de su
 * codificador. Es lógica sin estado para poder probarla sin códecs ni modelos.
 */
object WhisperAudio {
  const val SAMPLE_RATE = 16_000
  const val WINDOW_SECONDS = 30

  private const val TARGET_CHANNELS = 1

  /** Parte las muestras en bloques de [windowSamples] (el último puede ser más corto). Pura. */
  fun windows(samples: FloatArray, windowSamples: Int = SAMPLE_RATE * WINDOW_SECONDS): List<FloatArray> {
    if (samples.isEmpty()) return emptyList()
    val tam = windowSamples.coerceAtLeast(1)
    val salida = ArrayList<FloatArray>((samples.size + tam - 1) / tam)
    var inicio = 0
    while (inicio < samples.size) {
      val fin = min(samples.size, inicio + tam)
      salida.add(samples.copyOfRange(inicio, fin))
      inicio = fin
    }
    return salida
  }

  /**
   * Lee un WAV PCM (8 o 16 bits) y devuelve mono flotante con su frecuencia real. Pura.
   *
   * `VoiceAudioDecoder` siempre entrega 16 bits mono a 24 kHz, pero se aceptan varios canales y
   * 8 bits porque el mismo lector sirve para archivos que lleguen por otra vía.
   */
  fun readWav(bytes: ByteArray): MonoAudio? {
    if (bytes.size < 44) return null
    var canales = 1
    var frecuencia = 0
    var bits = 16
    var inicioDatos = -1
    var tamDatos = 0
    var i = 12
    while (i + 8 <= bytes.size) {
      val id = String(bytes, i, 4, Charsets.US_ASCII)
      val tam = le32(bytes, i + 4)
      if (id == "fmt " && i + 24 <= bytes.size) {
        canales = le16(bytes, i + 10).coerceAtLeast(1)
        frecuencia = le32(bytes, i + 12)
        bits = le16(bytes, i + 22)
      } else if (id == "data") {
        inicioDatos = i + 8
        tamDatos = min(tam, bytes.size - inicioDatos)
        break
      }
      if (tam <= 0) break
      i += 8 + tam + (tam and 1)
    }
    if (inicioDatos < 0 || tamDatos <= 0 || frecuencia <= 0) return null

    val pcm = ByteBuffer.wrap(bytes, inicioDatos, tamDatos).order(ByteOrder.LITTLE_ENDIAN)
    val muestras: FloatArray =
      when {
        bits == 8 -> FloatArray(tamDatos) { ((bytes[inicioDatos + it].toInt() and 0xFF) - 128) / 128f }
        bits == 32 -> {
          val flotantes = ByteBuffer.wrap(bytes, inicioDatos, tamDatos).order(ByteOrder.LITTLE_ENDIAN)
          val total = tamDatos / 4
          FloatArray(total) { flotantes.getFloat(it * 4) }
        }
        else -> {
          val cortos = pcm.asShortBuffer()
          val total = cortos.remaining()
          FloatArray(total) { cortos.get(it) / 32_768f }
        }
      }

    val mono =
      if (canales <= TARGET_CHANNELS) muestras
      else {
        val total = muestras.size / canales
        FloatArray(total) { n ->
          var suma = 0f
          for (c in 0 until canales) suma += muestras[n * canales + c]
          suma / canales
        }
      }
    return MonoAudio(mono, frecuencia)
  }

  /** Mono a 16 bits little-endian, el formato que espera el reproductor y los motores. */
  fun pcm16(samples: FloatArray): ByteArray {
    val bytes = ByteArray(samples.size * 2)
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    for (s in samples) {
      val v = (s.coerceIn(-1f, 1f) * 32_767f).toInt()
      buffer.putShort(v.toShort())
    }
    return bytes
  }

  /**
   * Decodifica cualquier audio que Android sepa abrir y lo deja a 16 kHz mono.
   * Devuelve `null` si el archivo no es audio o el teléfono no tiene códec para él.
   */
  fun decodeTo16k(context: Context, uri: Uri): MonoAudio? {
    val wav = VoiceAudioDecoder.decode(context, uri) ?: return null
    val leido = readWav(wav) ?: return null
    val muestras =
      if (leido.sampleRate == SAMPLE_RATE) leido.samples
      else VoiceCleaner.resample(leido.samples, leido.sampleRate, SAMPLE_RATE)
    return MonoAudio(muestras, SAMPLE_RATE)
  }

  private fun le16(b: ByteArray, o: Int): Int =
    (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

  private fun le32(b: ByteArray, o: Int): Int =
    (b[o].toInt() and 0xFF) or
      ((b[o + 1].toInt() and 0xFF) shl 8) or
      ((b[o + 2].toInt() and 0xFF) shl 16) or
      ((b[o + 3].toInt() and 0xFF) shl 24)
}
