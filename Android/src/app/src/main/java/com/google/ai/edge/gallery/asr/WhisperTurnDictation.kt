package com.google.ai.edge.gallery.asr

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import com.google.ai.edge.gallery.R
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking

/**
 * Dictado por turnos con Whisper: graba del micrófono hasta que [SpeechGate] detecta el silencio de
 * cola y entonces transcribe el turno completo. No hay parciales (Whisper no reconoce en streaming);
 * a cambio suele acertar más con ruido y acentos. Es el respaldo opcional del dictado en streaming.
 *
 * En modo llamada (`continuo = true`) el micrófono no se cierra entre turnos: tras cerrar una frase
 * se copia el audio a la cola de transcripción (hilo aparte) y se sigue escuchando, de modo que se
 * puede interrumpir al personaje en cualquier momento igual que con el dictado en streaming. Los
 * avisos [Listener.onSpeechStarted] permiten el barge-in temprano antes de que Whisper transcriba.
 */
class WhisperTurnDictation(
  context: Context,
  private val transcriber: WhisperTranscriber,
) {
  private val appContext = context.applicationContext
  private val lock = Any()

  interface Listener {
    fun onStatus(message: String)
    fun onResult(resultado: Result<String>)
    fun onAmplitude(level: Int) {}

    /**
     * Aviso temprano (antes de transcribir) de que el micrófono lleva oyendo voz suficiente. El
     * modo llamada lo usa para cortar al personaje en cuanto el usuario empieza a hablar.
     */
    fun onSpeechStarted(aecActive: Boolean, level: Float) {}
  }

  @Volatile private var running = false
  @Volatile private var worker: Thread? = null
  /** Cada turno tiene su token: un worker viejo no debe entregar su resultado al turno nuevo. */
  private var token = 0
  @Volatile private var listener: Listener? = null
  @Volatile private var modelAtual: com.google.ai.edge.gallery.data.Model? = null
  @Volatile private var languageAtual: String = "auto"

  /** Hilo único de transcripción: la captura sigue abierta mientras Whisper transcribe. */
  private var tx: ExecutorService? = null

  /**
   * Si es true, al cerrar un turno el micrófono sigue abierto y se encolan las frases siguientes
   * en vez de detener la captura. Se usa en el modo llamada para barge-in continuo.
   */
  @Volatile var continuo: Boolean = false

  /** true mientras hay un turno grabándose o transcribiéndose. */
  val isRunning: Boolean
    get() = running

  /**
   * Empieza a escuchar. Si ya estaba activo (modo continuo) solo actualiza el listener/modelo; el
   * micrófono no se suelta.
   */
  fun start(model: com.google.ai.edge.gallery.data.Model, language: String, newListener: Listener) {
    synchronized(lock) {
      listener = newListener
      modelAtual = model
      languageAtual = language
      if (running) return
      running = true
      val myToken = ++token
      worker = Thread({ grabar(myToken) }, "nexo-whisper").apply { start() }
    }
  }

  /** Cancela el turno en curso. No entrega resultado. */
  fun stop() {
    val t =
      synchronized(lock) {
        running = false
        token++
        worker
      }
    if (t != null && t !== Thread.currentThread()) runCatching { t.join(1_500) }
  }

  /** Corta y libera el ejecutor de transcripción (el modelo lo gestiona [WhisperTranscriber]). */
  fun release() {
    stop()
    val ex =
      synchronized(lock) {
        tx.also { tx = null }
      }
    ex?.shutdown()
  }

  private fun txExecutor(): ExecutorService =
    synchronized(lock) {
      tx
        ?: Executors.newSingleThreadExecutor { r ->
            Thread(r, "nexo-whisper-tx").apply { isDaemon = true }
          }
          .also { tx = it }
    }

  @SuppressLint("MissingPermission")
  private fun grabar(myToken: Int) {
    if (!tienePermiso()) {
      terminar(Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_mic_permission))), myToken)
      return
    }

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
        terminar(Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_mic_open, msg(e)))), myToken)
        return
      }
    if (record.state != AudioRecord.STATE_INITIALIZED) {
      runCatching { record.release() }
      terminar(Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_mic_unavailable))), myToken)
      return
    }

    val shorts = ShortArray(CHUNK_SAMPLES)
    // 35 s de margen: SpeechGate cierra a los 30 s como mucho.
    val buffer = FloatArray(SAMPLE_RATE * 35)
    var fill = 0
    var gate = SpeechGate()
    var listo = false
    var audioFinal: MonoAudio? = null
    var modeloFinal: com.google.ai.edge.gallery.data.Model? = null
    var idiomaFinal = languageAtual
    val aec = AudioEcho.enable(record)
    val aecActivo = aec != null
    /** Se avisa una sola vez por turno, cuando ya hay voz sostenida (no un golpe ni una tos). */
    var speechNotified = false
    var lastLevel = 0f

    try {
      Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
      record.startRecording()
      while (running && myToken == token) {
        val aviso = listener ?: break
        val n = record.read(shorts, 0, shorts.size)
        if (n < 0) {
          terminar(Result.failure(IllegalStateException(appContext.getString(R.string.asr_err_mic_read, n))), myToken)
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
        lastLevel = (rms * 8f).coerceIn(0f, 1f)
        aviso.onAmplitude((lastLevel * 65_535f).toInt())
        val decision = gate.onChunk(chunkMs = n * 1_000 / SAMPLE_RATE, rms = rms)
        // Se avisa con ~400 ms de voz sostenida (no con el mínimo de 250 ms): así una tos o un
        // golpe no cortan al personaje, pero una frase real lo interrumpe casi al empezar.
        if (!speechNotified && gate.voicedMs >= SPEECH_NOTIFY_MS && gate.hasEnoughSpeech()) {
          speechNotified = true
          aviso.onSpeechStarted(aecActivo, lastLevel)
        }
        when (decision) {
          SpeechGate.Decision.END_TURN ->
            if (gate.hasEnoughSpeech()) {
              val audio = MonoAudio(samples = buffer.copyOf(fill), sampleRate = SAMPLE_RATE)
              val modelo = modelAtual
              val idioma = languageAtual
              if (continuo && modelo != null) {
                // El micrófono sigue abierto: se transcribe el segmento en otro hilo.
                encolar(audio, myToken, modelo, idioma)
                fill = 0
                gate = SpeechGate()
                speechNotified = false
              } else {
                listo = true
                audioFinal = audio
                modeloFinal = modelo
                idiomaFinal = idioma
                break
              }
            } else {
              // Un golpe, una tos o una palabra suelta: se descarta y se sigue escuchando.
              if (!continuo) aviso.onStatus(appContext.getString(R.string.asr_status_heard_little))
              fill = 0
              gate = SpeechGate()
              speechNotified = false
            }
          SpeechGate.Decision.NO_SPEECH -> {
            // Silencio largo: se reinicia la ventana sin cerrar el micrófono.
            if (!continuo) aviso.onStatus(appContext.getString(R.string.asr_status_heard_nothing))
            fill = 0
            gate = SpeechGate()
            speechNotified = false
          }
          SpeechGate.Decision.LISTENING -> Unit
        }
      }
    } catch (e: Throwable) {
      if (running && myToken == token) {
        Log.e(TAG, "Fallo grabando el turno de Whisper", e)
        terminar(Result.failure(e), myToken)
      }
      return
    } finally {
      AudioEcho.disable(aec)
      runCatching { record.stop() }
      runCatching { record.release() }
    }

    // En modo continuo la captura termina solo al parar (o por error): no hay transcripción final.
    if (continuo) {
      if (myToken == token) {
        synchronized(lock) {
          if (myToken == token) {
            running = false
            worker = null
          }
        }
      }
      return
    }

    // stop() o un turno nuevo durante la grabación: este turno se descarta sin transcribir.
    val audio = audioFinal
    val modelo = modeloFinal
    if (!running || myToken != token || !listo || audio == null || modelo == null) {
      synchronized(lock) { if (myToken == token) running = false }
      return
    }

    listener?.onStatus(appContext.getString(R.string.asr_status_transcribing_whisper))
    val resultado = runBlocking { transcriber.transcribe(modelo, audio, idiomaFinal) }
    // Si el usuario canceló o empezó otro turno mientras se transcribía, el resultado ya no interesa.
    if (running && myToken == token) terminar(resultado, myToken)
  }

  private fun encolar(
    audio: MonoAudio,
    myToken: Int,
    model: com.google.ai.edge.gallery.data.Model,
    language: String,
  ) {
    txExecutor().execute {
      synchronized(lock) { if (!running || myToken != token) return@execute }
      listener?.onStatus(appContext.getString(R.string.asr_status_transcribing_whisper))
      val resultado =
        try {
          runBlocking { transcriber.transcribe(model, audio, language) }
        } catch (e: Throwable) {
          Result.failure(e)
        }
      synchronized(lock) { if (!running || myToken != token) return@execute }
      listener?.onStatus("")
      listener?.onResult(resultado)
    }
  }

  private fun terminar(resultado: Result<String>, myToken: Int) {
    synchronized(lock) {
      if (myToken != token) return
      running = false
      worker = null
    }
    listener?.onResult(resultado)
  }

  private fun tienePermiso(): Boolean =
    appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  private fun msg(e: Throwable): String =
    e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

  private companion object {
    const val TAG = "AGNexoAsr"
    const val SAMPLE_RATE = 16_000
    const val CHUNK_SAMPLES = 1_600 // 100 ms
    const val SPEECH_NOTIFY_MS = 400
  }
}
