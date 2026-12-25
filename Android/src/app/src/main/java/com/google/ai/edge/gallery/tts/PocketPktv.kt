package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.R
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Formato `PKTV` de las voces laterales de PocketTTS para MediaPipe.
 *
 * Un archivo válido es:
 *   - 4 bytes `"PKTV"`
 *   - un `uint32` little-endian con el número de frames `T`
 *   - `T` frames de KV-cache en bfloat16:
 *     6 capas × 2 (K,V) × 16 cabezas × 64 dim × 2 bytes = 24.576 bytes por frame.
 *
 * MediaPipe carga estos archivos desde `<modelo>/voices/<voiceId>.bin` sin tocar el `.litertlm`.
 * Lógica pura para validar antes de copiar al modelo y poder probarla en JVM.
 */
object PocketPktv {
  const val MAGIC = "PKTV"
  const val HEADER_BYTES = 8
  const val FRAME_BYTES = 24_576
  private const val MAX_FRAMES = 4_096

  /** Motivo (en el idioma de [context]) por el que [bytes] no es un PKTV válido, o null. */
  fun validate(context: Context, bytes: ByteArray): String? {
    if (bytes.size < HEADER_BYTES) return context.getString(R.string.ttsx_pktv_too_small)
    if (String(bytes, 0, 4, Charsets.US_ASCII) != MAGIC) {
      return context.getString(R.string.ttsx_pktv_bad_magic)
    }
    val frames = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
    if (frames <= 0 || frames > MAX_FRAMES) return context.getString(R.string.ttsx_pktv_bad_frames, frames)
    val expected = HEADER_BYTES.toLong() + frames.toLong() * FRAME_BYTES
    if (bytes.size.toLong() != expected) {
      return context.getString(R.string.ttsx_pktv_bad_size, frames, expected, bytes.size)
    }
    return null
  }

  /** Motivo por el que [bytes] no es un PKTV válido, o null si lo es. */
  fun validate(bytes: ByteArray): String? {
    if (bytes.size < HEADER_BYTES) return "El archivo es demasiado pequeño para ser una voz PKTV."
    if (String(bytes, 0, 4, Charsets.US_ASCII) != MAGIC) {
      return "No es una voz PocketTTS (.bin PKTV): falta la cabecera «PKTV»."
    }
    val frames = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
    if (frames <= 0 || frames > MAX_FRAMES) return "La cabecera PKTV declara un número de frames inválido ($frames)."
    val expected = HEADER_BYTES.toLong() + frames.toLong() * FRAME_BYTES
    if (bytes.size.toLong() != expected) {
      return "Tamaño PKTV inválido: $frames frames deberían ocupar $expected bytes y el archivo tiene ${bytes.size}."
    }
    return null
  }

  fun frames(bytes: ByteArray): Int? {
    if (validate(bytes) != null) return null
    return ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
  }

  /** Construye un PKTV mínimo para pruebas (frames indicados, contenido a cero). */
  fun build(frames: Int, fill: Byte = 0): ByteArray {
    val out = ByteArray(HEADER_BYTES + frames * FRAME_BYTES)
    MAGIC.toByteArray(Charsets.US_ASCII).copyInto(out, 0)
    ByteBuffer.wrap(out, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(frames)
    if (fill != 0.toByte()) out.fill(fill, HEADER_BYTES, out.size)
    return out
  }
}
