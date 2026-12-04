package com.google.ai.edge.gallery.asr

import android.content.Context
import java.io.File

/**
 * Familia del modelo de sherpa-onnx, que decide qué motor lo puede cargar.
 *
 * [STREAMING] es un Zipformer con reconocimiento mientras hablas (OnlineRecognizer). [OFFLINE] es un
 * modelo por turnos que transcribe el audio ya grabado (OfflineRecognizer); hoy es Parakeet TDT.
 */
enum class AsrModelKind {
  STREAMING,
  OFFLINE,
}

/**
 * Un modelo de reconocimiento de voz instalado. Todos son transducer de sherpa-onnx (encoder +
 * decoder + joiner + tokens) y se distinguen por [kind]; [hasVad] indica si además trae el detector
 * de voz Silero, que es opcional pero mejora el corte de turno en streaming.
 */
data class AsrModelInfo(
  val id: String,
  val label: String,
  val dir: File,
  val complete: Boolean,
  val sizeMb: Long,
  val missing: List<String> = emptyList(),
  val hasVad: Boolean = false,
  val kind: AsrModelKind = AsrModelKind.STREAMING,
)

/**
 * Biblioteca de modelos de dictado local. Se pueden tener varios (español, inglés, Parakeet…) y
 * elegir cuál se usa; igual que [com.google.ai.edge.gallery.tts.TtsModels], el activo se guarda en
 * preferencias. Hay un activo por familia ([AsrModelKind]), porque el motor de streaming no puede
 * cargar un modelo por turnos ni al revés. Todo vive en `filesDir/asr/models/<id>` para no depender
 * de assets ni de la red al usar la app.
 */
object AsrModels {
  /** Archivos imprescindibles para reconocer (streaming y Parakeet usan los mismos nombres). */
  val REQUIRED_FILES = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")

  /** Detector de voz; si está, se usa para afinar el final de turno. */
  const val VAD_FILE = "silero_vad.onnx"

  private const val LABEL_FILE = "label.txt"
  private const val KIND_FILE = "kind.txt"
  private const val PREFS = "asr_models"
  private const val KEY_ACTIVE = "active" // Legado: el primer activo era siempre streaming.
  private const val KEY_ACTIVE_STREAMING = "active_streaming"
  private const val KEY_ACTIVE_OFFLINE = "active_offline"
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

  private fun File.readTextOrNull(): String? = runCatching { readText() }.getOrNull()

  fun dirOf(context: Context, id: String): File = File(root(context), id)

  fun missingFiles(dir: File): List<String> = REQUIRED_FILES.filter { !File(dir, it).isFile }

  /**
   * Familia del modelo instalado. Los instalados antes de existir Parakeet no tienen `kind.txt` y
   * son streaming; así la biblioteca sigue funcionando sin migración manual.
   */
  fun kindOf(dir: File): AsrModelKind =
    when (File(dir, KIND_FILE).readTextOrNull()?.trim()?.lowercase()) {
      "offline" -> AsrModelKind.OFFLINE
      else -> AsrModelKind.STREAMING
    }

  fun list(context: Context): List<AsrModelInfo> =
    root(context).listFiles { f -> f.isDirectory }?.sortedBy { it.name }?.map { dir ->
      info(context, dir.name, dir, dir.name)
    } ?: emptyList()

  private fun info(context: Context, id: String, dir: File, fallback: String): AsrModelInfo {
    val label = File(dir, LABEL_FILE).readTextOrNull()?.trim().orEmpty().ifEmpty { fallback }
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
      kind = kindOf(dir),
    )
  }

  /**
   * El modelo activo de esa familia: el guardado si sigue disponible; si no, el primero completo.
   * Para streaming se acepta además la clave antigua («active»), que es como se guardaba antes.
   */
  fun active(context: Context, kind: AsrModelKind = AsrModelKind.STREAMING): AsrModelInfo? {
    val models = list(context).filter { it.kind == kind }
    val p = prefs(context)
    val saved =
      when (kind) {
        AsrModelKind.STREAMING -> p.getString(KEY_ACTIVE_STREAMING, null) ?: p.getString(KEY_ACTIVE, null)
        AsrModelKind.OFFLINE -> p.getString(KEY_ACTIVE_OFFLINE, null)
      }
    return models.firstOrNull { it.id == saved } ?: models.firstOrNull { it.complete }
  }

  fun setActive(context: Context, id: String, kind: AsrModelKind = AsrModelKind.STREAMING) {
    val key =
      when (kind) {
        AsrModelKind.STREAMING -> KEY_ACTIVE_STREAMING
        AsrModelKind.OFFLINE -> KEY_ACTIVE_OFFLINE
      }
    prefs(context).edit().putString(key, id).apply()
  }

  /** Si el chat debe usar el dictado local cuando hay modelo (por defecto sí). */
  fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

  fun setEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
  }

  /** Carpeta nueva y vacía para un modelo con este nombre; guarda la etiqueta y la familia. */
  fun create(
    context: Context,
    label: String,
    kind: AsrModelKind = AsrModelKind.STREAMING,
  ): AsrModelInfo {
    val taken = list(context).map { it.id }.toSet()
    val id = uniqueId(slug(label), taken)
    val dir = File(root(context), id).apply { mkdirs() }
    File(dir, LABEL_FILE).writeText(label)
    File(dir, KIND_FILE).writeText(if (kind == AsrModelKind.OFFLINE) "offline" else "streaming")
    return AsrModelInfo(
      id = id,
      label = label,
      dir = dir,
      complete = false,
      sizeMb = 0,
      kind = kind,
    )
  }

  fun delete(context: Context, id: String): Boolean {
    val ok = dirOf(context, id).deleteRecursively()
    if (ok) {
      val p = prefs(context)
      val edit = p.edit()
      if (p.getString(KEY_ACTIVE, null) == id) edit.remove(KEY_ACTIVE)
      if (p.getString(KEY_ACTIVE_STREAMING, null) == id) edit.remove(KEY_ACTIVE_STREAMING)
      if (p.getString(KEY_ACTIVE_OFFLINE, null) == id) edit.remove(KEY_ACTIVE_OFFLINE)
      edit.apply()
    }
    return ok
  }
}
