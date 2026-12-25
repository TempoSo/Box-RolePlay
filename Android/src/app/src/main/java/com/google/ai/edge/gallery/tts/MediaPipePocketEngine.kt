package com.google.ai.edge.gallery.tts

import android.content.Context
import android.util.Log
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.i18n.nexoText
import com.google.mediapipe.tasks.audio.texttospeech.SynthesisOptions
import com.google.mediapipe.tasks.audio.texttospeech.TextToSpeech
import com.google.mediapipe.tasks.audio.texttospeech.TextToSpeechOptions
import com.google.mediapipe.tasks.core.BaseOptions
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Motor de voz PocketTTS sobre MediaPipe Tasks Audio + LiteRT (`pocket_tts_es_int8.litertlm`).
 *
 * A diferencia de Pocket Sherpa, no recibe un WAV de referencia: sintetiza con una voz incluida
 * en el `.litertlm` (las que devuelve `listVoices()`: `lola` en español, `alba`/`marius`/… en
 * inglés, `estelle` en francés…) o con una voz lateral `voices/<id>.bin` (PKTV) situada junto al
 * modelo. La selección de voz/locale va en [SynthesisOptions]; si la voz pedida no está en el
 * bundle ni es lateral, se cae a la voz por defecto del modelo en vez de fallar al sintetizar.
 *
 * Se usa `synthesize()` (una pasada por trozo) en vez de `synthesizeStream()`: con la versión
 * 1.2.0 del AAR, `synthesizeStream()` entraba en un bucle nativo que recargaba el modelo en cada
 * lectura y hacía crecer la memoria hasta provocar LOW_MEMORY. Cada trozo ya es una frase completa
 * del `SpeechStreamer`.
 */
class MediaPipePocketEngine(
  private val context: Context,
  private val modelPath: File,
  private val defaultVoiceId: String = "lola",
  private val defaultLocale: String = "es-ES",
  private val speakingRate: Float = 1f,
  private val threads: Int = 2,
) {
  @Volatile private var tts: TextToSpeech? = null
  @Volatile private var cancelRequested: Boolean = false
  var sampleRate: Int = 24_000
    private set

  /** Voces integradas del bundle según `listVoices()` (id -> locale). */
  private var bundledVoices: Map<String, String> = emptyMap()
  private var effectiveDefaultVoice: String = defaultVoiceId
  private var effectiveDefaultLocale: String = defaultLocale

  /** Un hilo auxiliar por síntesis para poder cortar con `cancel()` si el nativo se atasca. */
  private var worker: ExecutorService = newWorker()

  companion object {
    private const val TAG = "AGLTts"

    fun isLibraryAvailable(): Boolean =
      runCatching {
        Class.forName("com.google.mediapipe.tasks.audio.texttospeech.TextToSpeech")
        true
      }.getOrDefault(false)

    /** Tope de una frase: si el motor no responde, se cancela y se libera en vez de colgar la app. */
    private const val SYNTH_TIMEOUT_MS = 45_000L

    private fun newWorker(): ExecutorService =
      Executors.newSingleThreadExecutor { r -> Thread(r, "nexo-mediapipe-tts").apply { isDaemon = true } }
  }

  @Synchronized
  fun load() {
    if (tts != null) return
    if (!isLibraryAvailable()) {
      error(nexoText(context, R.string.ttsx_err_mediapipe_library, "Falta la librería MediaPipe Tasks Audio en esta compilación."))
    }
    if (!modelPath.isFile) {
      error(
        nexoText(
          context,
          R.string.ttsx_err_mediapipe_model,
          "No se encontró el modelo Pocket MediaPipe: ${modelPath.name}",
          modelPath.name,
        )
      )
    }
    val cache = File(context.cacheDir, "tts_mediapipe").apply { mkdirs() }
    val base = BaseOptions.builder().setModelAssetPath(modelPath.absolutePath).build()
    val options =
      TextToSpeechOptions(
        baseOptions = base,
        defaultVoiceId = defaultVoiceId,
        defaultLocale = defaultLocale,
        speakingRate = speakingRate.coerceIn(0.5f, 2f),
        targetBucket = 0,
        cacheDirectory = cache.absolutePath,
      )
    val engine = TextToSpeech.create(options)
    tts = engine
    val voices = runCatching { engine.listVoices() }.getOrDefault(emptyList())
    bundledVoices = voices.associate { it.voiceId to it.locale }
    // La voz por defecto real es la que reporta el bundle: si la tabla pedía una voz de otro
    // idioma (p. ej. alba en el español) se corrige aquí para no fallar al sintetizar.
    val first =
      voices.firstOrNull { it.voiceId.equals(defaultVoiceId, ignoreCase = true) }
        ?: voices.firstOrNull()
    if (first != null) {
      effectiveDefaultVoice = first.voiceId
      effectiveDefaultLocale = first.locale.ifBlank { defaultLocale }
    }
    val rate = voices.firstOrNull { it.sampleRateHz > 0 }?.sampleRateHz
    if (rate != null && rate > 0) sampleRate = rate
    Log.i(
      TAG,
      "Pocket MediaPipe cargado: sr=$sampleRate, voz=$effectiveDefaultVoice, " +
        "locale=$effectiveDefaultLocale, ritmo=$speakingRate, " +
        "voces=${voices.joinToString(",") { it.voiceId + ":" + it.locale }}",
    )
  }

  /**
   * Aborta la síntesis en curso (p. ej. el usuario interrumpió o empezó otro turno). Es lock-free
   * en MediaPipe y evita que una frase larga siga ocupando el hilo del TTS mientras espera el
   * siguiente turno.
   */
  fun cancel() {
    cancelRequested = true
    val engine = tts ?: return
    runCatching { engine.cancel() }
  }

  /**
   * Sintetiza [text] con [voiceId] y [locale]. [onSamples] recibe las muestras PCM float y devuelve
   * false para descartar el resto. Bloquea hasta terminar o hasta el timeout de seguridad.
   */
  fun generate(
    text: String,
    voiceId: String,
    locale: String,
    speed: Float,
    onSamples: (FloatArray) -> Boolean,
  ) {
    val engine =
      tts
        ?: error(
          nexoText(context, R.string.ttsx_err_not_loaded, "El motor de voz no está cargado")
        )
    cancelRequested = false
    val wanted = voiceId.ifBlank { effectiveDefaultVoice }
    val matched = bundledVoices.entries.firstOrNull { it.key.equals(wanted, ignoreCase = true) }
    val lateral =
      File(modelPath.parentFile, "${MediaPipePocketModelFiles.VOICES_DIR}/$wanted.bin").isFile
    val (resolvedVoice, resolvedLocale) =
      when {
        matched != null ->
          matched.key to matched.value.ifBlank { effectiveDefaultLocale }
        lateral -> wanted to locale.ifBlank { effectiveDefaultLocale }
        else -> {
          Log.w(
            TAG,
            "Voz MediaPipe '$wanted' no está en ${modelPath.name}; se usa '$effectiveDefaultVoice'",
          )
          effectiveDefaultVoice to effectiveDefaultLocale
        }
      }
    val options = SynthesisOptions(voiceId = resolvedVoice, locale = resolvedLocale)
    val future =
      worker.submit<Pair<FloatArray, Int>> {
        try {
          if (cancelRequested) throw IllegalStateException(context.getString(R.string.ttsx_err_mediapipe_cancelled))
          val result = engine.synthesize(text, options)
          result.samples to result.sampleRateHz
        } catch (e: Throwable) {
          if (cancelRequested) {
            Log.i(TAG, "Pocket MediaPipe: síntesis cancelada")
          } else {
            Log.e(
              TAG,
              "Pocket MediaPipe falló al sintetizar (voz=$resolvedVoice, locale=$resolvedLocale): " +
                "${e.message ?: e.javaClass.simpleName}",
              e,
            )
          }
          throw IllegalStateException(
            context.getString(R.string.ttsx_err_mediapipe_synth, resolvedVoice),
            e,
          )
        }
      }
    val result =
      try {
        future.get(SYNTH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
      } catch (e: TimeoutException) {
        runCatching { future.cancel(true) }
        runCatching { engine.cancel() }
        // El hilo auxiliar puede quedar atascado en el nativo: el próximo trozo usa uno nuevo.
        runCatching { worker.shutdownNow() }
        worker = newWorker()
        error(context.getString(R.string.ttsx_err_mediapipe_timeout))
      } catch (e: ExecutionException) {
        val cause = e.cause ?: e
        if (cause is IllegalStateException) throw cause
        throw IllegalStateException(
          context.getString(R.string.ttsx_err_mediapipe_synth, resolvedVoice),
          cause,
        )
      }
    val (samples, rate) = result
    if (cancelRequested) return
    if (rate > 0) sampleRate = rate
    if (samples.isNotEmpty()) onSamples(samples)
  }

  @Synchronized
  fun release() {
    cancelRequested = true
    val engine = tts
    tts = null
    bundledVoices = emptyMap()
    worker.shutdownNow()
    if (engine != null) {
      runCatching { engine.cancel() }
      runCatching { engine.close() }
    }
  }
}
