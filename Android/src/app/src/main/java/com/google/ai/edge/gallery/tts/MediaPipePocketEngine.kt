package com.google.ai.edge.gallery.tts

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.audio.texttospeech.SynthesisOptions
import com.google.mediapipe.tasks.audio.texttospeech.TextToSpeech
import com.google.mediapipe.tasks.audio.texttospeech.TextToSpeechOptions
import com.google.mediapipe.tasks.core.BaseOptions
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

/**
 * Motor de voz PocketTTS sobre MediaPipe Tasks Audio + LiteRT (`pocket_tts_es_int8.litertlm`).
 *
 * A diferencia de Pocket Sherpa, no recibe un WAV de referencia: sintetiza con una voz incluida
 * en el `.litertlm` (`lola`, `alba`) o con una voz lateral `voices/<id>.bin` (PKTV) situada junto
 * al modelo. La selección de voz/locale va en [SynthesisOptions]; el motor se crea una sola vez
 * en el hilo dedicado de TtsManager (MediaPipe no es reentrante).
 */
class MediaPipePocketEngine(
  private val context: Context,
  private val modelPath: File,
  private val defaultVoiceId: String = "lola",
  private val defaultLocale: String = "es-ES",
  private val threads: Int = 2,
) {
  private var tts: TextToSpeech? = null
  var sampleRate: Int = 24_000
    private set

  companion object {
    fun isLibraryAvailable(): Boolean =
      runCatching {
        Class.forName("com.google.mediapipe.tasks.audio.texttospeech.TextToSpeech")
        true
      }.getOrDefault(false)
  }

  @Synchronized
  fun load() {
    if (tts != null) return
    if (!isLibraryAvailable()) {
      error("Falta la librería MediaPipe Tasks Audio en esta compilación.")
    }
    if (!modelPath.isFile) error("No se encontró el modelo Pocket MediaPipe: ${modelPath.name}")
    val cache = File(context.cacheDir, "tts_mediapipe").apply { mkdirs() }
    val base = BaseOptions.builder().setModelAssetPath(modelPath.absolutePath).build()
    val options =
      TextToSpeechOptions(
        baseOptions = base,
        defaultVoiceId = defaultVoiceId,
        defaultLocale = defaultLocale,
        speakingRate = 1f,
        targetBucket = 0,
        cacheDirectory = cache.absolutePath,
      )
    val engine = TextToSpeech.create(options)
    tts = engine
    val rate =
      runCatching { engine.listVoices().firstOrNull { it.sampleRateHz > 0 }?.sampleRateHz }.getOrNull()
    if (rate != null && rate > 0) sampleRate = rate
    Log.i("AGLTts", "Pocket MediaPipe cargado: sr=$sampleRate, voz=$defaultVoiceId, locale=$defaultLocale")
  }

  /**
   * Sintetiza [text] con [voiceId] y [locale]. [onSamples] recibe muestras PCM float y devuelve
   * false para cancelar. Bloquea hasta terminar.
   */
  fun generate(
    text: String,
    voiceId: String,
    locale: String,
    speed: Float,
    onSamples: (FloatArray) -> Boolean,
  ) {
    val engine = tts ?: error("El motor de voz no está cargado")
    val options = SynthesisOptions(voiceId = voiceId.ifBlank { defaultVoiceId }, locale = locale.ifBlank { defaultLocale })
    runCatching {
      runBlocking {
        engine.synthesizeStream(text, options).collect { chunk ->
          val samples = chunk.samples
          if (chunk.sampleRateHz > 0) sampleRate = chunk.sampleRateHz
          if (samples.isNotEmpty() && !onSamples(samples)) {
            throw CancellationException("Lectura cancelada")
          }
        }
      }
    }.onFailure { e ->
      if (e !is CancellationException) throw e
    }
  }

  @Synchronized
  fun release() {
    val engine = tts ?: return
    tts = null
    runCatching { engine.cancel() }
    runCatching { engine.close() }
  }
}
