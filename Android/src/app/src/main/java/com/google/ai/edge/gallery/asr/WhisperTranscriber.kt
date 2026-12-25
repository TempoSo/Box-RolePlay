package com.google.ai.edge.gallery.asr

import android.content.Context
import com.google.ai.edge.gallery.R
import android.net.Uri
import android.util.Log
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.whisper.WhisperEngine
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Transcripción de archivos con Whisper. Mantiene el motor cargado mientras se usa el mismo modelo
 * (cargar 142 MB tarda varios segundos) y lo libera al cambiar de modelo o al salir de la pantalla.
 *
 * El audio se parte en ventanas de 30 s porque es el tamaño con el que trabaja el codificador; se
 * transcriben seguidas y se unen, así un archivo largo no se queda a medias ni pierde el final.
 */
class WhisperTranscriber(private val context: Context) {
  private val mutex = Mutex()
  private var engine: WhisperEngine? = null
  private var key: String? = null

  /** Ruta del modelo que está cargado ahora mismo ("" si no hay ninguno). */
  val loadedPath: String
    get() = key.orEmpty()

  suspend fun transcribe(
    model: Model,
    audio: MonoAudio,
    language: String,
    onProgress: (Float) -> Unit = {},
  ): Result<String> = withContext(Dispatchers.Default) {
    // El mutex cubre TODA la transcripción, no solo la carga: cambiar de modelo mientras un hilo
    // nativo sigue calculando liberaba los pesos en uso (SIGSEGV en ggml_vec_dot_f16).
    mutex.withLock {
      val motor =
        try {
          ensureLocked(model)
        } catch (e: Throwable) {
          Log.e(TAG, "No se pudo cargar Whisper", e)
          null
        }
      if (motor == null) {
        return@withLock Result.failure(
          IllegalStateException(context.getString(R.string.asr_err_load_whisper))
        )
      }
      if (audio.samples.isEmpty()) {
        return@withLock Result.failure(AsrEmptyTranscriptionException(context.getString(R.string.asr_err_empty_audio)))
      }

      val ventanas = WhisperAudio.windows(audio.samples)
      val texto = StringBuilder()
      try {
        ventanas.forEachIndexed { i, ventana ->
          val idioma = SttModels.normalizeLanguage(language)
          val parte = motor.transcribe(ventana, language = idioma).trim()
          if (parte.isNotEmpty()) {
            if (texto.isNotEmpty()) texto.append(' ')
            texto.append(parte)
          }
          onProgress((i + 1).toFloat() / ventanas.size)
        }
      } catch (e: Throwable) {
        Log.e(TAG, "Fallo al transcribir con Whisper", e)
        return@withLock Result.failure(e)
      }

      val salida = texto.toString().trim()
      if (salida.isEmpty()) {
        Result.failure(AsrEmptyTranscriptionException(context.getString(R.string.asr_err_empty_audio_result)))
      } else {
        Result.success(salida)
      }
    }
  }

  /** Decodifica el archivo y lo transcribe. */
  suspend fun transcribeUri(
    model: Model,
    uri: Uri,
    language: String,
    onProgress: (Float) -> Unit = {},
  ): Result<String> {
    val audio =
      withContext(Dispatchers.IO) { WhisperAudio.decodeTo16k(context, uri) }
        ?: return Result.failure(
          IllegalStateException(context.getString(R.string.asr_err_open_audio))
        )
    return transcribe(model, audio, language, onProgress)
  }

  /** Carga (o reutiliza) el motor. El llamante debe tener el mutex. */
  private suspend fun ensureLocked(model: Model): WhisperEngine? {
    val ruta = SttModels.path(context, model)
    if (!ruta.isFile) return null
    if (engine != null && key == ruta.absolutePath) return engine

    engine?.let { runCatching { it.freeModel() } }
    engine = null
    key = null

    val nuevo = WhisperEngine()
    if (!nuevo.loadModel(ruta.absolutePath)) {
      runCatching { nuevo.freeModel() }
      return null
    }
    engine = nuevo
    key = ruta.absolutePath
    Log.i(TAG, "Whisper cargado desde ${File(ruta.absolutePath).name}")
    return nuevo
  }

  /** Carga el modelo sin transcribir nada: así el primer turno no paga la carga. */
  suspend fun preparar(model: Model) {
    mutex.withLock { ensureLocked(model) }
  }

  /**
   * Libera el motor. Si hay una transcripción en curso no se corta en seco: se espera a que termine
   * y se libera en segundo plano, para no repetir el SIGSEGV de cambiar de modelo a mitad.
   */
  fun close() {
    if (mutex.tryLock()) {
      try {
        freeLocked()
      } finally {
        mutex.unlock()
      }
    } else {
      CoroutineScope(Dispatchers.Default).launch {
        mutex.withLock { freeLocked() }
      }
    }
  }

  private fun freeLocked() {
    engine?.let { runCatching { it.freeModel() } }
    engine = null
    key = null
  }

  private companion object {
    const val TAG = "AGNexoAsr"
  }
}
