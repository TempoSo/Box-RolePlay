package com.google.ai.edge.gallery.tts

import java.io.File

/** Voz de Pocket MediaPipe: las integradas (`lola`, `alba`) o una lateral en `voices/<id>.bin`. */
data class MediaPipeVoice(val id: String, val label: String, val locale: String = "es-ES", val lateral: Boolean = false)

/**
 * Modelo PocketTTS vía MediaPipe + LiteRT (`pocket_tts_es_int8.litertlm` y variantes). Las voces
 * laterales se guardan como `<dir>/voices/<id>.bin` (formato PKTV); el `.litertlm` no se modifica.
 * Se acepta cualquier `.litertlm` en la carpeta del modelo para no atar el nombre exacto.
 */
object MediaPipePocketModelFiles {
  const val MODEL_FILE = "pocket_tts_es_int8.litertlm"
  const val VOICES_DIR = "voices"
  const val DEFAULT_VOICE = "lola"

  fun isModelFile(name: String): Boolean = name.endsWith(".litertlm", ignoreCase = true)

  fun isPart(name: String): Boolean = isModelFile(name)

  fun modelFile(dir: File): File? {
    val exact = File(dir, MODEL_FILE)
    if (exact.isFile) return exact
    return dir.listFiles { f -> f.isFile && isModelFile(f.name) }?.sortedBy { it.name }?.firstOrNull()
  }

  fun looksLike(dir: File): Boolean = modelFile(dir) != null

  fun missing(dir: File): List<String> = if (modelFile(dir) == null) listOf(MODEL_FILE) else emptyList()

  fun voicesDir(modelDir: File): File = File(modelDir, VOICES_DIR).apply { mkdirs() }

  fun voices(modelDir: File): List<MediaPipeVoice> {
    val laterals =
      voicesDir(modelDir)
        .listFiles { f -> f.isFile && f.name.endsWith(".bin", ignoreCase = true) }
        ?.sortedBy { it.name }
        ?.map { f ->
          val id = f.nameWithoutExtension
          MediaPipeVoice(id, id, "es-ES", lateral = true)
        }
        .orEmpty()
    return builtIn() + laterals
  }

  fun builtIn(): List<MediaPipeVoice> =
    listOf(
      MediaPipeVoice("lola", "Lola (es-ES)"),
      MediaPipeVoice("alba", "Alba (es-ES)"),
    )

  /** Id de voz seguro para nombre de archivo. */
  fun voiceIdFromName(name: String): String {
    val base = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    return if (base.isEmpty()) "voz" else base.take(40)
  }

  /** Copia una voz lateral PKTV al modelo (devuelve su id) o lanza si no es válida. */
  fun importLateral(modelDir: File, bytes: ByteArray, wantedId: String): String {
    PocketPktv.validate(bytes)?.let { error(it) }
    val dir = voicesDir(modelDir)
    val base = voiceIdFromName(wantedId)
    var id = base
    var n = 2
    while (File(dir, "$id.bin").exists()) {
      id = "${base}_$n"
      n++
    }
    File(dir, "$id.bin").writeBytes(bytes)
    return id
  }
}
