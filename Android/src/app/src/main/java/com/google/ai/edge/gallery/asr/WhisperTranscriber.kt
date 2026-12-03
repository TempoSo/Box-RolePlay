package com.google.ai.edge.gallery.asr

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.whisper.WhisperEngine
import java.io.File
import kotlinx.coroutines.Dispatchers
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
    val motor =
      try {
        ensure(model)
      } catch (e: Throwable) {
        Log.e(TAG, "No se pudo cargar Whisper", e)
        null
      }
    if (motor == null) {
      return@withContext Result.failure(
        IllegalStateException("No se pudo cargar el modelo Whisper. Descárgalo de nuevo en «Modelos».")
      )
    }
    if (audio.samples.isEmpty()) {
      return@withContext Result.failure(IllegalStateException("El audio está vacío."))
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
      return@withContext Result.failure(e)
    }

    val salida = texto.toString().trim()
    if (salida.isEmpty()) {
      Result.failure(IllegalStateException("No se entendió nada en el audio."))
    } else {
      Result.success(salida)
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
          IllegalStateException("No se pudo abrir ese audio. Prueba con un .wav, .mp3 o .m4a.")
        )
    return transcribe(model, audio, language, onProgress)
  }

  private suspend fun ensure(model: Model): WhisperEngine? =
    mutex.withLock {
      val ruta = SttModels.path(context, model)
      if (!ruta.isFile) return@withLock null
      if (engine != null && key == ruta.absolutePath) return@withLock engine

      engine?.let { runCatching { it.freeModel() } }
      engine = null
      key = null

      val nuevo = WhisperEngine()
      if (!nuevo.loadModel(ruta.absolutePath)) {
        runCatching { nuevo.freeModel() }
        return@withLock null
      }
      engine = nuevo
      key = ruta.absolutePath
      Log.i(TAG, "Whisper cargado desde ${File(ruta.absolutePath).name}")
      nuevo
    }

  /** Libera el motor. Se llama al salir de la pantalla para no dejar cientos de MB ocupados. */
  fun close() {
    engine?.let { runCatching { it.freeModel() } }
    engine = null
    key = null
  }

  private companion object {
    const val TAG = "AGNexoAsr"
  }
}
