package com.google.ai.edge.gallery.asr

import android.content.Context
import com.google.ai.edge.gallery.R
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Transcripción de archivos con Parakeet (sherpa-onnx `OfflineRecognizer`). Mantiene el modelo
 * cargado mientras se usa el mismo (son ~670 MB y cargarlo tarda varios segundos) y lo libera al
 * cambiar de modelo o al salir de la pantalla.
 *
 * Parakeet empeora con audios largos, así que el audio se parte en la pausa más silenciosa cercana
 * a 15 s ([OfflineAudio.splitAtSilence]) en vez de usar ventanas fijas. Cada trozo se normaliza y se
 * decodifica; el texto se une con espacios.
 *
 * Cargar, decodificar y liberar están serializados con [lock]: el `OfflineRecognizer` nativo no es
 * seguro entre hilos y liberarlo mientras decodifica puede tumbar la app. Por eso [close] espera al
 * trabajo en curso en un hilo aparte, sin bloquear la interfaz.
 */
class SherpaOfflineTranscriber(private val context: Context) {
  private val lock = Any()
  @Volatile private var recognizer: Any? = null
  @Volatile private var key: String? = null
  @Volatile private var busy = false
  private val threads = SherpaOffline.defaultThreads()

  /** Ruta del modelo que está cargado ahora mismo ("" si no hay ninguno). */
  val loadedPath: String
    get() = key.orEmpty()

  suspend fun transcribe(
    model: AsrModelInfo,
    audio: MonoAudio,
    onProgress: (Float) -> Unit = {},
  ): Result<String> = withContext(Dispatchers.Default) {
    if (audio.samples.isEmpty()) {
      return@withContext Result.failure(AsrEmptyTranscriptionException(context.getString(R.string.asr_err_empty_audio)))
    }

    val trozos =
      OfflineAudio.splitAtSilence(
        audio.samples,
        audio.sampleRate,
        targetMs = OfflineAudio.TARGET_CHUNK_MS,
        maxMs = OfflineAudio.MAX_CHUNK_MS,
      )

    synchronized(lock) {
      busy = true
      try {
        val motor =
          try {
            ensure(model)
          } catch (e: Throwable) {
            Log.e(TAG, "No se pudo cargar Parakeet", e)
            null
          }
        if (motor == null) {
          return@synchronized Result.failure(
            IllegalStateException(context.getString(R.string.asr_err_load_parakeet_models))
          )
        }

        val texto = StringBuilder()
        trozos.forEachIndexed { i, trozo ->
          // El README del export avisa de que las grabaciones bajas fallan: se normaliza cada trozo.
          val parte =
            SherpaOffline.transcribe(motor, OfflineAudio.normalizeGain(trozo), audio.sampleRate, context)
          if (parte.isNotEmpty()) {
            if (texto.isNotEmpty()) texto.append(' ')
            texto.append(parte)
          }
          onProgress((i + 1).toFloat() / trozos.size)
        }

        val salida = texto.toString().trim()
        if (salida.isEmpty()) {
          Result.failure(AsrEmptyTranscriptionException(context.getString(R.string.asr_err_empty_audio_result)))
        } else {
          Result.success(salida)
        }
      } catch (e: Throwable) {
        Log.e(TAG, "Fallo al transcribir con Parakeet", e)
        Result.failure(e)
      } finally {
        busy = false
      }
    }
  }

  /** Decodifica el archivo y lo transcribe. */
  suspend fun transcribeUri(
    model: AsrModelInfo,
    uri: Uri,
    onProgress: (Float) -> Unit = {},
  ): Result<String> {
    val audio =
      withContext(Dispatchers.IO) { WhisperAudio.decodeTo16k(context, uri) }
        ?: return Result.failure(
          IllegalStateException(context.getString(R.string.asr_err_open_audio))
        )
    return transcribe(model, audio, onProgress)
  }

  /** Carga el modelo si no está ya cargado. Se llama con [lock] tomado. */
  private fun ensure(model: AsrModelInfo): Any? {
    val dir = model.dir
    if (!model.complete) return null
    recognizer?.let {
      if (key == dir.absolutePath) return it
      SherpaOffline.release(it)
    }
    recognizer = null
    key = null
    return SherpaOffline.load(dir, threads, context).also {
      recognizer = it
      key = dir.absolutePath
    }
  }

  /**
   * Libera el motor. Se llama al salir de la pantalla para no dejar cientos de MB ocupados. Si hay
   * una transcripción en curso, se espera en segundo plano a que termine antes de liberar.
   */
  fun close() {
    if (recognizer == null) return
    val trabajo =
      Thread(
        {
          synchronized(lock) {
            recognizer?.let { SherpaOffline.release(it) }
            recognizer = null
            key = null
          }
        },
        "nexo-parakeet-close",
      )
    trabajo.isDaemon = true
    trabajo.start()
    if (!busy) return
    Log.i(TAG, "Parakeet se liberará al terminar la transcripción en curso")
  }

  private companion object {
    const val TAG = "AGNexoAsr"
  }
}
