package com.google.ai.edge.gallery.asr

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import com.google.ai.edge.gallery.R
import android.content.res.AssetManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import kotlin.math.sqrt

/**
 * Dictado local en streaming sobre sherpa-onnx: micrófono a 16 kHz → OnlineRecognizer (Zipformer)
 * con endpointing + detector de voz Silero opcional. Los parciales se avisan en cada bloque para
 * verlos en el campo de texto y el turno se cierra solo al callar.
 *
 * Se usa reflexión a propósito, igual que [com.google.ai.edge.gallery.tts.SherpaKokoroEngine]: la
 * app compila aunque el AAR de sherpa-onnx no esté, y si falta el motor se avisa con un mensaje
 * claro en vez de romper la compilación. El modelo se carga una sola vez y se conserva entre turnos:
 * cargar el encoder tarda más que transcribir una frase.
 */
class SherpaStreamingDictation(
  context: Context,
  private val model: AsrModelInfo,
  private val threads: Int = 2,
) {
  private val appContext = context.applicationContext
  interface Listener {
    fun onPartial(text: String)

    fun onAmplitude(level: Int)

    fun onUtterance(text: String)

    fun onError(message: String)

    /** Aviso breve para la interfaz (por ejemplo, mientras se carga el modelo). */
    fun onStatus(message: String) {}

    /**
     * Voz sostenida detectada antes de cerrar el turno (barge-in temprano en modo llamada).
     * Recibe si la cancelación de eco está activa y el nivel normalizado (0..1).
     */
    fun onSpeechStarted(aecActive: Boolean, level: Float) {}
  }

  companion object {
    private const val TAG = "AGNexoAsr"
    private const val PKG = "com.k2fsa.sherpa.onnx."
    private const val SAMPLE_RATE = 16_000
    private const val CHUNK_SAMPLES = 1_600 // 100 ms
    private const val MAX_CHUNKS_PER_DECODE = 50
    private const val VAD_WINDOW = 512
    /** Voz sostenida necesaria para avisar del barge-in antes de cerrar el turno. */
    private const val SPEECH_NOTIFY_MS = 400

    /** true si el AAR de sherpa-onnx con reconocimiento en streaming está dentro de la app. */
    private val libraryAvailable: Boolean by lazy {
      runCatching {
          Class.forName(PKG + "OnlineRecognizer")
          Class.forName(PKG + "Vad")
          true
        }
        .getOrDefault(false)
    }

    fun isLibraryAvailable(): Boolean = libraryAvailable

    private fun cls(name: String): Class<*> = Class.forName(PKG + name)

    private fun newInstance(name: String, types: List<Class<*>>, args: List<Any?>): Any =
      cls(name).getConstructor(*types.toTypedArray()).newInstance(*args.toTypedArray())

    private fun msg(e: Throwable): String =
      e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
  }

  private val lock = Any()
  @Volatile private var recognizer: Any? = null
  @Volatile private var vad: Any? = null
  @Volatile private var stream: Any? = null

  /** Ventana del detector de voz: Silero trabaja con bloques fijos de 512 muestras a 16 kHz. */
  private val vadBuffer = FloatArray(VAD_WINDOW)
  private var vadFill = 0

  @Volatile private var running = false
  @Volatile private var listener: Listener? = null
  @Volatile private var worker: Thread? = null
  /** Hilo de precarga (sin micrófono); [release] lo espera antes de soltar el modelo. */
  @Volatile private var preload: Thread? = null
  private val loadLock = Any()

  /** Generación del hilo de escucha: evita que un hilo viejo siga grabando tras reiniciar. */
  @Volatile private var generation = 0

  /** true mientras hay un hilo escuchando. */
  val isRunning: Boolean
    get() = running

  /**
   * Si es true, al cerrar un turno el motor sigue escuchando sin soltar el micrófono. Se usa en la
   * app «Voz a texto» y en el modo llamada: así no se pierden las primeras palabras de una
   * interrupción mientras el personaje se está deteniendo ni entre frases seguidas del usuario.
   */
  @Volatile var continuo: Boolean = false

  /**
   * Carga el modelo sin abrir el micrófono, para que el primer dictado no espere. Devuelve false si
   * ya estaba cargado (o cargándose). Los avisos llegan desde el hilo de precarga.
   */
  fun precargar(onStatus: (String) -> Unit = {}, onError: (String) -> Unit = {}): Boolean {
    if (recognizer != null || preload?.isAlive == true) return false
    val t =
      Thread(
        {
          onStatus(appContext.getString(R.string.asr_status_loading_local))
          try {
            cargar()
            onStatus("")
          } catch (e: Throwable) {
            Log.e(TAG, "No se pudo precargar el modelo de dictado", e)
            onError(appContext.getString(R.string.asr_err_load_dictation, msg(e)))
          }
        },
        "nexo-asr-preload",
      )
    preload = t
    t.start()
    return true
  }

  /** Empieza a escuchar. Si ya estaba activo solo actualiza los callbacks. */
  fun start(newListener: Listener) {
    synchronized(lock) {
      listener = newListener
      if (running) return
      running = true
      generation++
      val myGen = generation
      worker =
        Thread({ escuchar(myGen) }, "nexo-asr").apply {
          priority = Thread.NORM_PRIORITY
          start()
        }
    }
  }

  /** Deja de escuchar pero mantiene el modelo cargado para el siguiente turno. */
  fun stop() {
    val t =
      synchronized(lock) {
        running = false
        generation++
        worker
      }
    // Si lo pide el propio hilo de dictado (al cerrar el turno), no se espera a sí mismo.
    if (t != null && t !== Thread.currentThread()) runCatching { t.join(1_500) }
  }

  /** Corta y libera el modelo. La instancia no se puede reutilizar sin volver a cargarlo. */
  fun release() {
    stop()
    // Si hay una precarga en curso, no se suelta el modelo mientras se está cargando.
    preload?.let { if (it !== Thread.currentThread()) runCatching { it.join(1_500) } }
    if (preload?.isAlive == true) {
      Log.w(TAG, "La precarga sigue en curso; se conserva el modelo cargado")
      return
    }
    preload = null
    val t = worker
    if (t != null && t !== Thread.currentThread() && t.isAlive) runCatching { t.join(3_000) }
    if (t != null && t.isAlive && t !== Thread.currentThread()) {
      // No se libera lo que aún se está usando: es peor un fallo nativo que dejar memoria ocupada.
      Log.w(TAG, "El hilo de dictado sigue vivo; se conserva el modelo cargado")
      return
    }
    runCatching { stream?.let { invocar("release", it) } }
    runCatching { vad?.let { invocar("release", it) } }
    runCatching { recognizer?.let { invocar("release", it) } }
    stream = null
    vad = null
    recognizer = null
    listener = null
    worker = null
  }

  @SuppressLint("MissingPermission")
  private fun escuchar(myGen: Int) {
    var aviso = listener ?: return
    if (!tienePermiso()) {
      aviso.onError(appContext.getString(R.string.asr_err_mic_permission_local))
      if (myGen == generation) running = false
      return
    }
    if (recognizer == null) aviso.onStatus(appContext.getString(R.string.asr_status_loading_local))
    try {
      cargar()
    } catch (e: Throwable) {
      Log.e(TAG, "No se pudo cargar el modelo de dictado", e)
      aviso.onError(appContext.getString(R.string.asr_err_load_dictation, msg(e)))
      if (myGen == generation) running = false
      return
    }
    if (myGen != generation) return
    aviso.onStatus("")

    val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    val bufBytes = maxOf(minBuf, CHUNK_SAMPLES * 2 * 3)
    val record =
      try {
        AudioRecord(
          MediaRecorder.AudioSource.VOICE_RECOGNITION,
          SAMPLE_RATE,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          bufBytes,
        )
      } catch (e: Throwable) {
        aviso.onError(appContext.getString(R.string.asr_err_mic_open, msg(e)))
        if (myGen == generation) running = false
        return
      }
    if (record.state != AudioRecord.STATE_INITIALIZED) {
      record.release()
      aviso.onError(appContext.getString(R.string.asr_err_mic_unavailable_local))
      if (myGen == generation) running = false
      return
    }

    val shorts = ShortArray(CHUNK_SAMPLES)
    val tracker = UtteranceTracker()
    var ultimoParcial = ""
    var speechMs = 0
    var speechNotified = false
    val aec = AudioEcho.enable(record)
    val aecActivo = aec != null

    try {
      Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
      record.startRecording()
      while (running && myGen == generation) {
        // Si otro turno actualizó los callbacks mientras el motor seguía escuchando, usarlos ya.
        listener?.let { aviso = it }
        val n = record.read(shorts, 0, shorts.size)
        if (n < 0) {
          aviso.onError(appContext.getString(R.string.asr_err_mic_read_code, n))
          break
        }
        if (n == 0) continue

        val samples = FloatArray(n) { shorts[it] / 32_768f }
        val nivelInt = nivel(samples)
        val nivelNorm = nivelInt / 65_535f
        aviso.onAmplitude(nivelInt)

        val habla = if (vad != null) vadHabla(samples) else nivelNorm >= 0.08f
        val chunkMs = n * 1_000 / SAMPLE_RATE
        if (habla) speechMs += chunkMs else speechMs = 0
        if (!speechNotified && speechMs >= SPEECH_NOTIFY_MS) {
          speechNotified = true
          aviso.onSpeechStarted(aecActivo, nivelNorm)
        }

        invocar("acceptWaveform", stream!!, samples, SAMPLE_RATE)
        var guard = 0
        while ((invocar("isReady", recognizer!!, stream!!) as Boolean) && guard++ < MAX_CHUNKS_PER_DECODE) {
          invocar("decode", recognizer!!, stream!!)
        }
        val resultado = invocar("getResult", recognizer!!, stream!!)!!
        val texto = resultado.javaClass.getMethod("getText").invoke(resultado) as String
        val endpoint = invocar("isEndpoint", recognizer!!, stream!!) as Boolean

        val decision =
          tracker.onChunk(
            chunkMs = chunkMs,
            speech = habla,
            text = texto,
            recognizerEndpoint = endpoint,
          )

        if (decision.partial != ultimoParcial) {
          ultimoParcial = decision.partial
          aviso.onPartial(decision.partial)
        }
        if (decision.finalText != null) {
          ultimoParcial = ""
          speechMs = 0
          speechNotified = false
          aviso.onPartial("")
          aviso.onUtterance(decision.finalText)
          // Se cierra el turno. En modo continuo se sigue escuchando con el micrófono abierto;
          // si no, se deja de grabar para que el micrófono no capture la respuesta.
          invocar("reset", recognizer!!, stream!!)
          if (vad != null) invocar("reset", vad!!)
          vadFill = 0
          tracker.reset()
          if (!continuo) break
        }
        if (endpoint) {
          invocar("reset", recognizer!!, stream!!)
          if (vad != null) invocar("reset", vad!!)
          vadFill = 0
          tracker.reset()
          speechMs = 0
          speechNotified = false
        }
      }
    } catch (e: Throwable) {
      if (running) {
        Log.e(TAG, "Error en el bucle de dictado", e)
        aviso.onError(appContext.getString(R.string.asr_err_dictation_local, msg(e)))
      }
    } finally {
      AudioEcho.disable(aec)
      runCatching { record.stop() }
      runCatching { record.release() }
      if (myGen == generation) running = false
      if (worker === Thread.currentThread()) worker = null
    }
  }

  private fun cargar() {
    // La precarga y el hilo de dictado pueden coincidir: solo uno carga y el otro espera.
    synchronized(loadLock) {
      if (recognizer != null) return
      cargarLocked()
    }
  }

  private fun cargarLocked() {
    val encoder = File(model.dir, "encoder.onnx")
    val decoder = File(model.dir, "decoder.onnx")
    val joiner = File(model.dir, "joiner.onnx")
    val tokens = File(model.dir, "tokens.txt")
    for (f in listOf(encoder, decoder, joiner, tokens)) {
      if (!f.isFile) throw IllegalStateException(appContext.getString(R.string.asr_err_missing_file, f.name))
    }

    val t0 = SystemClock.elapsedRealtime()
    val float = Float::class.javaPrimitiveType!!
    val int = Int::class.javaPrimitiveType!!
    val bool = Boolean::class.javaPrimitiveType!!
    val text = String::class.java
    val asset = AssetManager::class.java
    val qnnCls = cls("QnnConfig")
    val transducerCls = cls("OnlineTransducerModelConfig")
    val paraformerCls = cls("OnlineParaformerModelConfig")
    val zipCtcCls = cls("OnlineZipformer2CtcModelConfig")
    val nemoCls = cls("OnlineNeMoCtcModelConfig")
    val toneCls = cls("OnlineToneCtcModelConfig")
    val featureCls = cls("FeatureConfig")
    val modelCls = cls("OnlineModelConfig")
    val lmCls = cls("OnlineLMConfig")
    val ctcCls = cls("OnlineCtcFstDecoderConfig")
    val hrCls = cls("HomophoneReplacerConfig")
    val ruleCls = cls("EndpointRule")
    val endpointCls = cls("EndpointConfig")
    val configCls = cls("OnlineRecognizerConfig")

    val feature = newInstance("FeatureConfig", listOf(int, int, float), listOf(SAMPLE_RATE, 80, 0f))
    val qnn = newInstance("QnnConfig", listOf(text, text, text), listOf("", "", ""))
    val transducer =
      newInstance(
        "OnlineTransducerModelConfig",
        listOf(text, text, text, qnnCls),
        listOf(encoder.path, decoder.path, joiner.path, qnn),
      )
    val paraformer = newInstance("OnlineParaformerModelConfig", listOf(text, text), listOf("", ""))
    val zipCtc = newInstance("OnlineZipformer2CtcModelConfig", listOf(text), listOf(""))
    val nemo = newInstance("OnlineNeMoCtcModelConfig", listOf(text), listOf(""))
    val tone = newInstance("OnlineToneCtcModelConfig", listOf(text), listOf(""))
    val modelConfig =
      newInstance(
        "OnlineModelConfig",
        listOf(transducerCls, paraformerCls, zipCtcCls, nemoCls, toneCls, text, int, bool, text, text, text, text),
        // modelType explícito: el encoder declara «zipformer2» en sus metadatos y así sherpa no lo
        // abre dos veces para detectarlo (con 148 MB, la primera carga tarda bastante más).
        listOf(transducer, paraformer, zipCtc, nemo, tone, tokens.path, threads, false, "cpu", "zipformer2", "", ""),
      )
    // Silencio de cola de 1,4 s: deja respirar pausas cortas a mitad de una frase larga sin partir
    // el turno en varios mensajes (antes 0,8 s). Máximo de frase, 30 s para monólogos del usuario.
    val rule1 = newInstance("EndpointRule", listOf(bool, float, float), listOf(false, 2.4f, 0f))
    val rule2 = newInstance("EndpointRule", listOf(bool, float, float), listOf(true, 1.4f, 0f))
    val rule3 = newInstance("EndpointRule", listOf(bool, float, float), listOf(false, 0f, 30f))
    val endpoint = newInstance("EndpointConfig", listOf(ruleCls, ruleCls, ruleCls), listOf(rule1, rule2, rule3))
    val lm = newInstance("OnlineLMConfig", listOf(text, float), listOf("", 0f))
    val ctc = newInstance("OnlineCtcFstDecoderConfig", listOf(text, int), listOf("", 0))
    val hr = newInstance("HomophoneReplacerConfig", listOf(text, text, text), listOf("", "", ""))

    val config =
      newInstance(
        "OnlineRecognizerConfig",
        listOf(featureCls, modelCls, lmCls, ctcCls, hrCls, endpointCls, bool, text, int, text, float, text, text, float),
        listOf(feature, modelConfig, lm, ctc, hr, endpoint, true, "greedy_search", 4, "", 1.0f, "", "", 0f),
      )
    recognizer = newInstance("OnlineRecognizer", listOf(asset, configCls), listOf(null, config))
    stream = invocar("createStream", recognizer!!, "")

    val vadFile = File(model.dir, AsrModels.VAD_FILE)
    if (vadFile.isFile) {
      runCatching {
          val sileroCls = cls("SileroVadModelConfig")
          val tenCls = cls("TenVadModelConfig")
          val vadConfigCls = cls("VadModelConfig")
          val silero =
            newInstance(
              "SileroVadModelConfig",
              listOf(text, float, float, float, int, float),
              listOf(vadFile.path, 0.5f, 0.5f, 0.25f, 512, 20f),
            )
          val ten =
            newInstance(
              "TenVadModelConfig",
              listOf(text, float, float, float, int, float),
              listOf("", 0.5f, 0.5f, 0.25f, 256, 20f),
            )
          val vadConfig =
            newInstance(
              "VadModelConfig",
              listOf(sileroCls, tenCls, int, int, text, bool),
              listOf(silero, ten, SAMPLE_RATE, 1, "cpu", false),
            )
          vad = newInstance("Vad", listOf(asset, vadConfigCls), listOf(null, vadConfig))
        }
        .onFailure { Log.w(TAG, "Sin VAD (se usará solo el endpointing): ${msg(it)}") }
    }

    Log.i(
      TAG,
      "Modelo ASR cargado en ${SystemClock.elapsedRealtime() - t0} ms (VAD=${vad != null}, hilos=$threads)",
    )
  }

  private fun invocar(nombre: String, destino: Any, vararg args: Any?): Any? {
    val metodo =
      destino.javaClass.methods.firstOrNull { it.name == nombre && it.parameterCount == args.size }
        ?: error("sherpa-onnx: no existe $nombre/${args.size} en ${destino.javaClass.simpleName}")
    return metodo.invoke(destino, *args)
  }

  /**
   * Alimenta el detector de voz en ventanas exactas de [VAD_WINDOW] muestras (lo que espera Silero),
   * acumulando lo que sobra entre bloques. Devuelve true si alguna ventana del bloque tiene voz.
   */
  private fun vadHabla(samples: FloatArray): Boolean {
    val v = vad ?: return true
    var hay = false
    var i = 0
    while (i < samples.size) {
      val n = minOf(VAD_WINDOW - vadFill, samples.size - i)
      System.arraycopy(samples, i, vadBuffer, vadFill, n)
      vadFill += n
      i += n
      if (vadFill == VAD_WINDOW) {
        invocar("acceptWaveform", v, vadBuffer)
        if (invocar("isSpeechDetected", v) as Boolean) hay = true
        vadFill = 0
      }
    }
    // Solo interesa «hay voz ahora»; los segmentos cerrados no se usan.
    if (!(invocar("empty", v) as Boolean)) invocar("clear", v)
    return hay
  }

  private fun nivel(samples: FloatArray): Int {
    var suma = 0.0
    for (v in samples) suma += v.toDouble() * v
    val rms = sqrt(suma / samples.size).toFloat()
    return ((rms * 8f).coerceIn(0f, 1f) * 65_535f).toInt()
  }

  private fun tienePermiso(): Boolean =
    android.content.pm.PackageManager.PERMISSION_GRANTED ==
      appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
}
