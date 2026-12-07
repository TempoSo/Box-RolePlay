package com.google.ai.edge.gallery.asr

import android.content.Context
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import java.io.File

/**
 * Motor que se usa para pasar voz a texto.
 *
 * [STREAMING] es sherpa-onnx (Kroko): reconoce mientras hablas y cierra el turno al callarte, sin
 * esperar a terminar. [WHISPER] graba el turno entero y lo transcribe al final con Whisper.
 * [PARAKEET] también graba el turno entero, pero lo transcribe con Parakeet TDT 0.6B v3 (25 idiomas)
 * en sherpa-onnx: es el más preciso del catálogo y no necesita descargar un Whisper aparte.
 */
enum class SttEngine {
  STREAMING,
  WHISPER,
  PARAKEET,
}

/** Idioma con el que se le pide la transcripción a Whisper. `auto` deja que lo detecte. */
data class SttLanguage(val code: String, val label: String)

/** Un modelo Whisper de la tarea «Whisper», ya resuelto para la biblioteca de voz. */
data class SttWhisperModel(
  val model: Model,
  val label: String,
  val sizeMb: Long,
  val installed: Boolean,
)

/**
 * Preferencias y catálogo de voz a texto. Los modelos de sherpa (Kroko en streaming y Parakeet por
 * turnos) viven en [AsrModels]; los de Whisper son los de la tarea
 * [com.google.ai.edge.gallery.data.BuiltInTaskId.WHISPER], que ya tienen descarga reanudable, borrado
 * y catálogo desde «Modelos». Aquí solo se elige cuál está activo.
 *
 * El dictado del chat es streaming por defecto (respuesta inmediata); Whisper y Parakeet son
 * opcionales y se eligen en la app «Voz a texto».
 */
object SttModels {
  private const val PREFS = "stt_models"
  private const val KEY_ENGINE = "dictation_engine"
  private const val KEY_LANGUAGE = "language"
  private const val KEY_WHISPER_NAME = "whisper_model_name"
  private const val KEY_WHISPER_FILE = "whisper_model_file"

  /** Versión con la que se descargan los Whisper de la tarea (siempre «main»). */
  private const val WHISPER_VERSION = "main"

  val LANGUAGES =
    listOf(
      SttLanguage("auto", "Detectar idioma"),
      SttLanguage("es", "Español"),
      SttLanguage("en", "Inglés"),
    )

  private fun prefs(context: Context) =
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  fun engine(context: Context): SttEngine {
    val guardado = prefs(context).getString(KEY_ENGINE, null)
    return SttEngine.entries.firstOrNull { it.name == guardado } ?: SttEngine.STREAMING
  }

  fun setEngine(context: Context, engine: SttEngine) {
    prefs(context).edit().putString(KEY_ENGINE, engine.name).apply()
  }

  /** Código de idioma normalizado; cualquier valor raro cae en «auto». Lógica pura. */
  fun normalizeLanguage(code: String?): String {
    val limpio = code?.trim()?.lowercase().orEmpty()
    return LANGUAGES.firstOrNull { it.code == limpio }?.code ?: "auto"
  }

  fun language(context: Context): String =
    normalizeLanguage(prefs(context).getString(KEY_LANGUAGE, null))

  fun setLanguage(context: Context, code: String) {
    prefs(context).edit().putString(KEY_LANGUAGE, normalizeLanguage(code)).apply()
  }

  /**
   * Nombre del Whisper activo: el guardado si sigue disponible; si no, el primero de la lista.
   * Lógica pura para poder probarla sin ficheros.
   */
  fun chooseWhisperName(saved: String?, available: List<String>): String? =
    saved?.takeIf { it in available } ?: available.firstOrNull()

  /** Guarda el Whisper elegido (nombre y archivo) para reconstruirlo sin la tarea a mano. */
  fun setWhisperModel(context: Context, model: Model) {
    prefs(context)
      .edit()
      .putString(KEY_WHISPER_NAME, model.name)
      .putString(KEY_WHISPER_FILE, model.downloadFileName)
      .apply()
  }

  /** Modelos Whisper de la tarea (o del catálogo si no hay tarea), con tamaño y si están instalados. */
  fun whisperModels(context: Context, task: Task?): List<SttWhisperModel> =
    (task?.models ?: WhisperCatalog.models).distinctBy { it.name }.map { model ->
      SttWhisperModel(
        model = model,
        label = model.name,
        sizeMb = (model.sizeInBytes / (1024L * 1024L)).coerceAtLeast(1L),
        installed = installed(context, model),
      )
    }

  /** Ruta absoluta del archivo .bin del modelo. */
  fun path(context: Context, model: Model): File = File(model.getPath(context))

  fun installed(context: Context, model: Model): Boolean = path(context, model).isFile

  /**
   * Whisper activo, solo entre los ya descargados. Si no hay ninguno guardado se usa el primero que
   * esté completo en la tarea (o null si todavía no hay modelos en el teléfono).
   */
  fun activeWhisper(context: Context, task: Task? = null): Model? {
    val name = prefs(context).getString(KEY_WHISPER_NAME, null)
    val file = prefs(context).getString(KEY_WHISPER_FILE, null)
    if (!name.isNullOrBlank() && !file.isNullOrBlank()) {
      // El nombre define la carpeta (normalizedName); la versión y el archivo, el .bin exacto.
      val guardado = Model(name = name, downloadFileName = file, version = WHISPER_VERSION)
      if (installed(context, guardado)) return guardado
    }
    val listos = whisperModels(context, task).filter { it.installed }
    val elegido = chooseWhisperName(name, listos.map { it.label })
    return listos.firstOrNull { it.label == elegido }?.model
  }

  /** Hay modelo de streaming activo y la librería de sherpa está dentro de la app. */
  fun streamingReady(context: Context): Boolean =
    AsrModels.enabled(context) &&
      SherpaStreamingDictation.isLibraryAvailable() &&
      AsrModels.active(context, AsrModelKind.STREAMING)?.complete == true

  /** Hay Parakeet activo y la librería de sherpa con reconocedor por turnos está dentro de la app. */
  fun parakeetReady(context: Context): Boolean =
    AsrModels.enabled(context) &&
      SherpaOffline.isLibraryAvailable() &&
      AsrModels.active(context, AsrModelKind.OFFLINE)?.complete == true

  /** Hay un Whisper instalado y el dictado local está habilitado. */
  fun whisperReady(context: Context, task: Task? = null): Boolean =
    AsrModels.enabled(context) && activeWhisper(context, task) != null

  fun labelOf(engine: SttEngine): String =
    when (engine) {
      SttEngine.STREAMING -> "Streaming (Kroko)"
      SttEngine.WHISPER -> "Whisper por turnos"
      SttEngine.PARAKEET -> "Parakeet TDT 0.6B v3 (25 idiomas)"
    }
}
