package com.google.ai.edge.gallery.asr

import android.content.Context
import java.io.File

/**
 * Un modelo de reconocimiento de voz instalado. De momento todos son Zipformer en streaming de
 * sherpa-onnx (encoder + decoder + joiner + tokens); [hasVad] indica si además trae el detector de
 * voz Silero, que es opcional pero mejora el corte de turno.
 */
data class AsrModelInfo(
  val id: String,
  val label: String,
  val dir: File,
  val complete: Boolean,
  val sizeMb: Long,
  val missing: List<String> = emptyList(),
  val hasVad: Boolean = false,
)

/**
 * Biblioteca de modelos de dictado local. Se pueden tener varios (español, inglés…) y elegir cuál se
 * usa; igual que [com.google.ai.edge.gallery.tts.TtsModels], el activo se guarda en preferencias.
 * Todo vive en `filesDir/asr/models/<id>` para no depender de assets ni de la red al usar la app.
 */
object AsrModels {
  /** Archivos imprescindibles para reconocer en streaming. */
  val REQUIRED_FILES = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")

  /** Detector de voz; si está, se usa para afinar el final de turno. */
  const val VAD_FILE = "silero_vad.onnx"

  private const val LABEL_FILE = "label.txt"
  private const val PREFS = "asr_models"
  private const val KEY_ACTIVE = "active"
  private const val KEY_ENABLED = "enabled"

  /** Id seguro para usar de nombre de carpeta. Lógica pura. */
  fun slug(text: String): String {
    // Quita tildes y diéresis antes de filtrar para que «español» quede como «espanol».
    val plano =
      java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
    val s = plano.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    return if (s.isEmpty()) "modelo" else s.take(40)
  }

  /** [base] si está libre; si no, base_2, base_3… Lógica pura. */
  fun uniqueId(base: String, taken: Set<String>): String {
    if (base !in taken) return base
    var i = 2
    while ("${base}_$i" in taken) i++
    return "${base}_$i"
  }

  fun root(context: Context): File = File(context.filesDir, "asr/models").apply { mkdirs() }

  /** Carpeta temporal donde se descargan los archivos antes de instalar el modelo. */
  fun stagingDir(context: Context): File = File(context.filesDir, "asr/staging").apply { mkdirs() }

  private fun prefs(context: Context) =
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  fun dirOf(context: Context, id: String): File = File(root(context), id)

  fun missingFiles(dir: File): List<String> = REQUIRED_FILES.filter { !File(dir, it).isFile }

  fun list(context: Context): List<AsrModelInfo> =
    root(context).listFiles { f -> f.isDirectory }?.sortedBy { it.name }?.map { dir ->
      info(context, dir.name, dir, dir.name)
    } ?: emptyList()

  private fun info(context: Context, id: String, dir: File, fallback: String): AsrModelInfo {
    val label = runCatching { File(dir, LABEL_FILE).readText().trim() }
      .getOrDefault("")
      .ifEmpty { fallback }
    val size = (dir.listFiles()?.sumOf { it.length() } ?: 0L) shr 20
    val missing = missingFiles(dir)
    return AsrModelInfo(
      id = id,
      label = label,
      dir = dir,
      complete = missing.isEmpty(),
      sizeMb = size,
      missing = missing,
      hasVad = File(dir, VAD_FILE).isFile,
    )
  }

  /** El modelo activo, o el primero completo, o null si no hay ninguno. */
  fun active(context: Context): AsrModelInfo? {
    val models = list(context)
    val saved = prefs(context).getString(KEY_ACTIVE, null)
    return models.firstOrNull { it.id == saved } ?: models.firstOrNull { it.complete }
  }

  fun setActive(context: Context, id: String) {
    prefs(context).edit().putString(KEY_ACTIVE, id).apply()
  }

  /** Si el chat debe usar el dictado local cuando hay modelo (por defecto sí). */
  fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

  fun setEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
  }

  /** Carpeta nueva y vacía para un modelo con este nombre; guarda la etiqueta legible. */
  fun create(context: Context, label: String): AsrModelInfo {
    val taken = list(context).map { it.id }.toSet()
    val id = uniqueId(slug(label), taken)
    val dir = File(root(context), id).apply { mkdirs() }
    File(dir, LABEL_FILE).writeText(label)
    return AsrModelInfo(id = id, label = label, dir = dir, complete = false, sizeMb = 0)
  }

  fun delete(context: Context, id: String): Boolean {
    val ok = dirOf(context, id).deleteRecursively()
    if (ok && prefs(context).getString(KEY_ACTIVE, null) == id) {
      prefs(context).edit().remove(KEY_ACTIVE).apply()
    }
    return ok
  }
}
