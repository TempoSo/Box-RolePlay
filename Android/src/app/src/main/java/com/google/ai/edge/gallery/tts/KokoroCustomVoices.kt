package com.google.ai.edge.gallery.tts

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Construye un `voices.bin` derivado con las voces Kokoro oficiales del modelo activo más las
 * mezclas propias importadas (`tts/voices/kokoro/<id>.bin`). El `voices.bin` original del modelo no
 * se modifica: el derivado vive en `files/tts/kokoro_custom/<modelo>_voices.bin` y se rehace solo
 * cuando cambia la lista de mezclas.
 */
object KokoroCustomVoices {
  private const val DIR = "tts/kokoro_custom"

  data class Merged(val file: File, val customFiles: List<File>)

  @Synchronized
  fun ensureMerged(context: Context, modelId: String, baseVoices: File): Merged {
    val custom =
      VoiceStore(context)
        .all()
        .filter { it.engine == Voice.ENGINE_KOKORO }
        .mapNotNull { v ->
          TtsVoiceRef.kokoroFilePath(v.ref)?.let(::File)?.takeIf {
            it.isFile && it.length() == KokoroVoiceMix.VOICE_BYTES.toLong()
          }
        }
        .sortedBy { it.absolutePath }
    if (custom.isEmpty()) return Merged(baseVoices, emptyList())

    val dir = File(context.filesDir, DIR).apply { mkdirs() }
    val merged = File(dir, "${TtsModels.slug(modelId)}_voices.bin")
    val expected = baseVoices.length() + custom.size.toLong() * KokoroVoiceMix.VOICE_BYTES
    val signature =
      buildString {
        append(baseVoices.absolutePath).append(':').append(baseVoices.length()).append(':').append(baseVoices.lastModified())
        custom.forEach { f ->
          append('|').append(f.absolutePath).append(':').append(f.length()).append(':').append(f.lastModified())
        }
      }
    val sigFile = File(merged.absolutePath + ".sig")
    if (!merged.isFile || merged.length() != expected || !sigFile.isFile || runCatching { sigFile.readText() }.getOrNull() != signature) {
      componer(baseVoices, custom, merged)
      sigFile.writeText(signature)
    }
    return Merged(merged, custom)
  }

  /** Concatena el `voices.bin` base con los vectores de las mezclas propias. */
  fun componer(baseVoices: File, custom: List<File>, out: File) {
    out.parentFile?.mkdirs()
    val tmp = File(out.parentFile, out.name + ".tmp")
    FileOutputStream(tmp).use { fos ->
      FileInputStream(baseVoices).use { it.copyTo(fos) }
      custom.forEach { f ->
        require(f.length() == KokoroVoiceMix.VOICE_BYTES.toLong()) {
          "La voz Kokoro «${f.name}» no mide ${KokoroVoiceMix.VOICE_BYTES} bytes."
        }
        FileInputStream(f).use { it.copyTo(fos) }
      }
    }
    if (out.exists()) out.delete()
    if (!tmp.renameTo(out)) {
      tmp.copyTo(out, overwrite = true)
      tmp.delete()
    }
  }
}
