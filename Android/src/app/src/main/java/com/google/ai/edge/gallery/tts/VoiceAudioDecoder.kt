package com.google.ai.edge.gallery.tts

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Convierte cualquier audio que el propio Android sepa decodificar (mp3, m4a/aac, ogg, flac, wav…)
 * a WAV PCM16 mono a 24 kHz, que es lo que consume el estudio. Usa exclusivamente los códecs del
 * sistema: no hay librerías nuevas y el APK no crece.
 *
 * El WAV sigue entrando por `WavReader` (ruta rápida y sin pérdidas); esto es el respaldo para los
 * archivos comprimidos que bajan los descargadores.
 */
object VoiceAudioDecoder {
  const val TARGET_RATE = 24000

  private const val TIMEOUT_US = 20_000L
  private const val MAX_SECONDS = 60f
  private const val MAX_WAIT_MS = 45_000L

  /** `null` si el archivo no es audio o el móvil no tiene códec para él. */
  fun decode(context: Context, uri: Uri): ByteArray? {
    var afd: AssetFileDescriptor? = null
    var extractor: MediaExtractor? = null
    var codec: MediaCodec? = null
    try {
      afd = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return null
      val ex = MediaExtractor()
      extractor = ex
      ex.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)

      var track = -1
      var mime = ""
      for (i in 0 until ex.trackCount) {
        val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
        if (m.startsWith("audio/")) {
          track = i
          mime = m
          break
        }
      }
      if (track < 0 || mime.isEmpty()) return null

      val format = ex.getTrackFormat(track)
      ex.selectTrack(track)
      var rate =
        if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
      var channels =
        if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
          max(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        } else 1
      var encoding =
        if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
          format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else AudioFormat.ENCODING_PCM_16BIT

      val dec = MediaCodec.createDecoderByType(mime)
      codec = dec
      dec.configure(format, null, null, 0)
      dec.start()

      var pcm = ShortArray(4096)
      var count = 0

      fun append(sample: Short) {
        if (count == pcm.size) pcm = pcm.copyOf(pcm.size * 2)
        pcm[count++] = sample
      }

      fun monoLimit(): Int = (MAX_SECONDS * (if (rate > 0) rate else TARGET_RATE)).toInt()

      val info = MediaCodec.BufferInfo()
      var inputDone = false
      var outputDone = false
      val deadline = System.currentTimeMillis() + MAX_WAIT_MS

      while (!outputDone && System.currentTimeMillis() < deadline) {
        if (!inputDone) {
          when (val inIndex = dec.dequeueInputBuffer(TIMEOUT_US)) {
            MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
            else ->
              if (inIndex >= 0) {
                val input = dec.getInputBuffer(inIndex)
                if (input == null) {
                  inputDone = true
                } else {
                  input.clear()
                  val read = ex.readSampleData(input, 0)
                  if (read < 0) {
                    dec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                  } else {
                    val timeUs = ex.sampleTime
                    dec.queueInputBuffer(inIndex, 0, read, timeUs, 0)
                    ex.advance()
                  }
                }
              }
          }
        }

        when (val outIndex = dec.dequeueOutputBuffer(info, TIMEOUT_US)) {
          MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            val out = dec.outputFormat
            rate =
              if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) out.getInteger(MediaFormat.KEY_SAMPLE_RATE) else rate
            channels =
              if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                max(1, out.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
              } else channels
            encoding =
              if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                out.getInteger(MediaFormat.KEY_PCM_ENCODING)
              } else encoding
          }
          MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
          else ->
            if (outIndex >= 0) {
              val buf = dec.getOutputBuffer(outIndex)
              if (buf != null && info.size > 0) {
                buf.order(ByteOrder.nativeOrder())
                buf.position(info.offset)
                buf.limit(info.offset + info.size)
                val limit = monoLimit()
                if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                  val floats = buf.asFloatBuffer()
                  while (floats.hasRemaining() && count < limit) {
                    append((floats.get() * 32767f).toInt().toShort())
                  }
                } else {
                  val shorts = buf.asShortBuffer()
                  val total = shorts.remaining()
                  var i = 0
                  while (i + channels <= total && count < limit) {
                    var sum = 0
                    repeat(channels) { sum += shorts.get() }
                    append((sum / channels).toShort())
                    i += channels
                  }
                }
              }
              dec.releaseOutputBuffer(outIndex, false)
              if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
            }
        }
      }

      if (count <= 0) return null
      val mono = FloatArray(count) { pcm[it] / 32768f }
      val sr = if (rate > 0) rate else TARGET_RATE
      val at24k = VoiceCleaner.resample(mono, sr, TARGET_RATE)
      return WavWriter.pcm16Mono(at24k, TARGET_RATE)
    } catch (e: Exception) {
      return null
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor?.release() }
      runCatching { afd?.close() }
    }
  }
}
