package com.google.ai.edge.gallery.asr

import android.Manifest
import com.google.ai.edge.gallery.R
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * Dictado por turnos con Parakeet (sherpa-onnx `OfflineRecognizer`): graba hasta que [SpeechGate]
 * detecta el silencio de cola y entonces transcribe el turno completo. No hay parciales porque el
 * modelo no reconoce en streaming; a cambio cubre 25 idiomas con un solo modelo y suele acertar más
 * que el Zipformer con ruido o acentos.
 *
 * En modo llamada (`continuo = true`) el micrófono no se cierra entre turnos: cada frase se copia a
 * la cola de transcripción (hilo aparte) y se sigue escuchando, permitiendo interrumpir al personaje
 * en cualquier momento con el aviso temprano [Listener.onSpeechStarted].
 *
 * El modelo se carga una sola vez y sigue caliente entre turnos; solo se libera al salir de la
 * pantalla. El micrófono y el reconocedor viven en hilos propios, igual que en [WhisperTurnDictation].
 */
class SherpaOfflineDictation(
  context: Context,
  private val model: AsrModelInfo,
  private val threads: Int = SherpaOffline.defaultThreads(),
) {
  private val appContext = context.applicationContext

  interface Listener {
    fun onAmplitude(level: Int)

    fun onUtterance(text: String)

    fun onError(message: String)

    /** Aviso breve para la interfaz (cargando el modelo, transcribiendo…). */
    fun onStatus(message: String) {}

    /**
     * Voz sostenida detectada antes de cerrar el turno: el modo llamada lo usa para barge-in
     * inmediato mientras el personaje piensa o habla.
     */
    fun onSpeechStarted(aecActive: Boolean, level: Float) {}
  }

  private val lock = Any()

  /** Serializa carga, decodificación y liberación del reconocedor (no es seguro entre hilos). */
  private val ioLock = Any()
  @Volatile private var recognizer: Any? = null
  @Volatile private var running = false
  @Volatile private var worker: Thread? = null
  /** Hilo de precarga (sin micrófono); [release] lo espera antes de soltar el modelo. */
  @Volatile private var preload: Thread? = null
  @Volatile private var listener: Listener? = null

  /** Generación del hilo de escucha: evita que un hilo viejo siga grabando tras reiniciar. */
  @Volatile private var generation = 0

  /** Hilo único de transcripción para no cerrar el micrófono mientras Parakeet decodifica. */
  private var tx: ExecutorService? = null

  /**
   * Si es true, al cerrar un turno el micrófono sigue abierto y se encolan las frases siguientes.
   * Se usa en el modo llamada para barge-in continuo; sin él se graba un turno por vez.
   */
  @Volatile var continuo: Boolean = false

  /** true mientras hay un turno grabándose o transcribiéndose. */
  val isRunning: Boolean
    get() = running

  /**
   * Carga el modelo sin abrir el micrófono, para que el primer turno no espere (son ~650 MB).
   * Devuelve false si ya estaba cargado o cargándose.
   */
  fun precargar(onStatus: (String) -> Unit = {}, onError: (String) -> Unit = {}): Boolean {
    if (recognizer != null || preload?.isAlive == true) return false
    val t =
      Thread(
        {
          onStatus(appContext.getString(R.string.asr_status_loading_parakeet))
          try {
            cargar()
            onStatus("")
          } catch (e: Throwable) {
            Log.e(TAG, "No se pudo precargar Parakeet", e)
            onError(appContext.getString(R.string.asr_err_load_parakeet, msg(e)))
          }
        },
        "nexo-parakeet-preload",
      )
    preload = t
    t.start()
    return true
  }

  /**
   * Empieza a escuchar. Si ya estaba activo (modo continuo) solo actualiza el listener; el
   * micrófono no se suelta.
   */
  fun start(newListener: Listener) {
    synchronized(lock) {
      listener = newListener
      if (running) return
      running = true
      generation++
      val myGen = generation
      worker =
        Thread({ grabar(myGen) }, "nexo-parakeet").apply {
          priority = Thread.NORM_PRIORITY
          start()
        }
    }
  }

  /** Cancela el turno en curso (sin transcribir) pero mantiene el modelo cargado. */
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
    // Si una precarga sigue cargando 650 MB, se espera (o se conserva el modelo): soltarlo a mitad
    // de la carga es un fallo nativo, y bloquear la interfaz no es opción.
    val p = preload
    preload = null
    val t = worker
    worker = null
    listener = null
    val ex =
      synchronized(lock) {
        tx.also { tx = null }
      }
    ex?.shutdown()
    val hilosVivos =
      (p != null && p.isAlive && p !== Thread.currentThread()) ||
        (t != null && t.isAlive && t !== Thread.currentThread())
    if (hilosVivos || ex != null) {
      // El hilo todavía puede estar cargando/decodificando o quedan transcripciones en cola: se
      // libera al terminar y sin bloquear la interfaz (el reconocedor nativo no se puede soltar
      // en mitad de un decode).
      Thread(
          {
            p?.let { runCatching { it.join(30_000) } }
            t?.let { runCatching { it.join(30_000) } }
            ex?.let { runCatching { it.awaitTermination(30, TimeUnit.SECONDS) } }
            synchronized(ioLock) {
              recognizer?.let { SherpaOffline.release(it) }
              recognizer = null
            }
          },
          "nexo-parakeet-release",
        )
        .apply { isDaemon = true }
        .start()
      return
    }
    val rec = synchronized(ioLock) { recognizer.also { recognizer = null } }
    rec?.let { SherpaOffline.release(it) }
  }

  private fun txExecutor(): ExecutorService =
    synchronized(lock) {
      tx
        ?: Executors.newSingleThreadExecutor { r ->
            Thread(r, "nexo-parakeet-tx").apply { isDaemon = true }
          }
          .also { tx = it }
    }

  @SuppressLint("MissingPermission")
  private fun grabar(myGen: Int) {
    if (!tienePermiso()) {
      terminar(myGen, Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_mic_permission))))
      return
    }
    val inicial = listener ?: return
    if (recognizer == null) inicial.onStatus(appContext.getString(R.string.asr_status_loading_parakeet))
    try {
      cargar()
    } catch (e: Throwable) {
      Log.e(TAG, "No se pudo cargar Parakeet", e)
      terminar(
        myGen,
        Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_load_parakeet, msg(e)))),
      )
      return
    }
    if (myGen != generation) return
    listener?.onStatus(appContext.getString(R.string.asr_status_listening_offline))

    val minBuf =
      AudioRecord.getMinBufferSize(
        SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    val record =
      try {
        AudioRecord(
          MediaRecorder.AudioSource.VOICE_RECOGNITION,
          SAMPLE_RATE,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          maxOf(minBuf, CHUNK_SAMPLES * 2 * 3),
        )
      } catch (e: Throwable) {
        terminar(
          myGen,
          Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_mic_open, msg(e)))),
        )
        return
      }
    if (record.state != AudioRecord.STATE_INITIALIZED) {
      runCatching { record.release() }
      terminar(myGen, Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_mic_unavailable))))
      return
    }

    val shorts = ShortArray(CHUNK_SAMPLES)
    // 22 s de margen: SpeechGate cierra a los 20 s como mucho (el trozo ideal de Parakeet).
    val buffer = FloatArray(SAMPLE_RATE * 22)
    var fill = 0
    var gate = SpeechGate(maxSpeechMs = MAX_TURN_MS)
    var listo = false
    var audioFinal: FloatArray? = null
    val aec = AudioEcho.enable(record)
    val aecActivo = aec != null
    var speechNotified = false

    try {
      Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
      record.startRecording()
      while (running && myGen == generation) {
        val aviso = listener ?: break
        val n = record.read(shorts, 0, shorts.size)
        if (n < 0) {
          terminar(
            myGen,
            Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_mic_read, n))),
          )
          return
        }
        if (n == 0) continue

        var suma = 0.0
        for (i in 0 until n) {
          val v = shorts[i] / 32_768f
          suma += v.toDouble() * v
          if (fill < buffer.size) buffer[fill++] = v
        }
        val rms = sqrt(suma / n).toFloat()
        val level = (rms * 8f).coerceIn(0f, 1f)
        aviso.onAmplitude(nivel(rms))
        val decision = gate.onChunk(chunkMs = n * 1_000 / SAMPLE_RATE, rms = rms)
        // Aviso con ~400 ms de voz sostenida: barge-in temprano sin confundir toses o golpes.
        if (!speechNotified && gate.voicedMs >= SPEECH_NOTIFY_MS && gate.hasEnoughSpeech()) {
          speechNotified = true
          aviso.onSpeechStarted(aecActivo, level)
        }
        when (decision) {
          SpeechGate.Decision.END_TURN ->
            if (gate.hasEnoughSpeech()) {
              if (continuo) {
                encolar(buffer.copyOf(fill), myGen)
                fill = 0
                gate = SpeechGate(maxSpeechMs = MAX_TURN_MS)
                speechNotified = false
              } else {
                audioFinal = buffer.copyOf(fill)
                listo = true
                break
              }
            } else {
              // Un golpe, una tos o una palabra suelta: se descarta y se sigue escuchando.
              if (!continuo) aviso.onStatus(appContext.getString(R.string.asr_status_heard_little))
              fill = 0
              gate = SpeechGate(maxSpeechMs = MAX_TURN_MS)
              speechNotified = false
            }
          SpeechGate.Decision.NO_SPEECH -> {
            if (!continuo) aviso.onStatus(appContext.getString(R.string.asr_status_heard_nothing))
            fill = 0
            gate = SpeechGate(maxSpeechMs = MAX_TURN_MS)
            speechNotified = false
          }
          SpeechGate.Decision.LISTENING -> Unit
        }
      }
    } catch (e: Throwable) {
      if (running && myGen == generation) {
        Log.e(TAG, "Fallo grabando el turno de Parakeet", e)
        terminar(myGen, Result.failure(e))
      }
      return
    } finally {
      AudioEcho.disable(aec)
      runCatching { record.stop() }
      runCatching { record.release() }
    }

    // En modo continuo la captura termina solo al parar (o por error): no hay transcripción final.
    if (continuo) {
      if (myGen == generation) {
        synchronized(lock) {
          if (myGen == generation) {
            running = false
            worker = null
          }
        }
      }
      return
    }

    // stop() durante la grabación: el turno se descarta sin transcribir.
    val audio = audioFinal
    if (!running || myGen != generation || !listo || audio == null) {
      if (myGen == generation) {
        synchronized(lock) {
          if (myGen == generation) {
            running = false
            worker = null
          }
        }
      }
      return
    }

    listener?.onStatus(appContext.getString(R.string.asr_status_transcribing_parakeet))
    val rec = recognizer
    val resultado =
      try {
        if (rec == null) {
          Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_parakeet_not_loaded)))
        } else {
          // Parakeet es sensible a las grabaciones bajas: se normaliza el pico antes de decodificar.
          val audio = OfflineAudio.normalizeGain(audio)
          val texto = synchronized(ioLock) { SherpaOffline.transcribe(rec, audio, context = appContext) }
          if (texto.isBlank()) {
            Result.failure(AsrEmptyTranscriptionException(appContext.getString(R.string.asr_err_empty_turn)))
          } else {
            Result.success(texto)
          }
        }
      } catch (e: Throwable) {
        Log.e(TAG, "Fallo al transcribir con Parakeet", e)
        Result.failure(e)
      }
    // Si el usuario canceló mientras se transcribía, el turno ya no interesa.
    if (running && myGen == generation) terminar(myGen, resultado)
  }

  private fun encolar(samples: FloatArray, myGen: Int) {
    txExecutor().execute {
      synchronized(lock) { if (!running || myGen != generation) return@execute }
      val rec = recognizer
      val resultado =
        try {
          if (rec == null) {
            Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_parakeet_not_loaded)))
          } else {
            val audio = OfflineAudio.normalizeGain(samples)
            val texto = synchronized(ioLock) { SherpaOffline.transcribe(rec, audio, context = appContext) }
            if (texto.isBlank()) {
              Result.failure(AsrEmptyTranscriptionException(appContext.getString(R.string.asr_err_empty_turn)))
            } else {
              Result.success(texto)
            }
          }
        } catch (e: Throwable) {
          Log.e(TAG, "Fallo al transcribir con Parakeet", e)
          Result.failure(e)
        }
      synchronized(lock) { if (!running || myGen != generation) return@execute }
      val aviso = listener ?: return@execute
      resultado
        .onSuccess { texto -> if (texto.isNotBlank()) aviso.onUtterance(texto) }
        .onFailure { e ->
          val mensaje = e.message ?: appContext.getString(R.string.asr_err_transcribe_turn)
          if (e !is AsrEmptyTranscriptionException) aviso.onError(mensaje)
        }
    }
  }

  private fun terminar(myGen: Int, resultado: Result<String>) {
    synchronized(lock) {
      if (myGen != generation) return
      running = false
      worker = null
    }
    val aviso = listener ?: return
    resultado
      .onSuccess { texto -> if (texto.isNotBlank()) aviso.onUtterance(texto) }
      .onFailure { e ->
        val mensaje = e.message ?: appContext.getString(R.string.asr_err_transcribe_turn)
        if (!(continuo && e is AsrEmptyTranscriptionException)) {
          aviso.onError(mensaje)
        }
      }
  }

  private fun cargar() {
    synchronized(ioLock) {
      if (recognizer == null) recognizer = SherpaOffline.load(model.dir, threads, appContext)
    }
  }

  private fun nivel(rms: Float): Int = ((rms * 8f).coerceIn(0f, 1f) * 65_535f).toInt()

  private fun tienePermiso(): Boolean =
    android.content.pm.PackageManager.PERMISSION_GRANTED ==
      appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO)

  private fun msg(e: Throwable): String =
    e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

  private companion object {
    const val TAG = "AGNexoAsr"
    const val SAMPLE_RATE = 16_000
    const val CHUNK_SAMPLES = 1_600 // 100 ms
    const val MAX_TURN_MS = 20_000
    const val SPEECH_NOTIFY_MS = 400
  }
}
