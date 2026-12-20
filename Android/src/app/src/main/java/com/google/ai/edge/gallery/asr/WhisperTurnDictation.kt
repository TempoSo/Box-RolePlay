package com.google.ai.edge.gallery.asr

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking

/**
 * Dictado por turnos con Whisper: graba del micrófono hasta que [SpeechGate] detecta el silencio de
 * cola y entonces transcribe el turno completo. No hay parciales (Whisper no reconoce en streaming);
 * a cambio suele acertar más con ruido y acentos. Es el respaldo opcional del dictado en streaming.
 *
 * Graba en un hilo propio y usa [WhisperTranscriber], que mantiene el modelo cargado entre turnos.
 */
class WhisperTurnDictation(
  context: Context,
  private val transcriber: WhisperTranscriber,
  private val onStatus: (String) -> Unit,
  private val onResult: (Result<String>) -> Unit,
  private val onAmplitude: (Int) -> Unit = {},
) {
  private val appContext = context.applicationContext
  private val lock = Any()

  @Volatile private var running = false
  @Volatile private var worker: Thread? = null
  /** Cada turno tiene su token: un worker viejo no debe entregar su resultado al turno nuevo. */
  private var token = 0

  /** true mientras hay un turno grabándose o transcribiéndose. */
  val isRunning: Boolean
    get() = running

  /** Empieza un turno. Si ya había uno activo no hace nada. */
  fun start(model: com.google.ai.edge.gallery.data.Model, language: String) {
    synchronized(lock) {
      if (running) return
      running = true
      val myToken = ++token
      worker = Thread({ grabar(model, language, myToken) }, "nexo-whisper").apply { start() }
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

  @SuppressLint("MissingPermission")
  private fun grabar(model: com.google.ai.edge.gallery.data.Model, language: String, myToken: Int) {
    if (!tienePermiso()) {
      terminar(Result.failure(IllegalStateException("Falta el permiso de micrófono.")), myToken)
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
        terminar(Result.failure(IllegalStateException("No se pudo abrir el micrófono: ${msg(e)}")), myToken)
        return
      }
    if (record.state != AudioRecord.STATE_INITIALIZED) {
      runCatching { record.release() }
      terminar(Result.failure(IllegalStateException("El micrófono no está disponible.")), myToken)
      return
    }

    val shorts = ShortArray(CHUNK_SAMPLES)
    // 35 s de margen: SpeechGate cierra a los 30 s como mucho.
    val buffer = FloatArray(SAMPLE_RATE * 35)
    var fill = 0
    var gate = SpeechGate()
    var listo = false
    val aec = AudioEcho.enable(record)

    try {
      Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
      record.startRecording()
      while (running && myToken == token) {
        val n = record.read(shorts, 0, shorts.size)
        if (n < 0) {
          terminar(Result.failure(IllegalStateException("No se pudo leer del micrófono ($n).")), myToken)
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
        onAmplitude(((rms * 8f).coerceIn(0f, 1f) * 65_535f).toInt())
        when (gate.onChunk(chunkMs = n * 1_000 / SAMPLE_RATE, rms = rms)) {
          SpeechGate.Decision.END_TURN ->
            if (gate.hasEnoughSpeech()) {
              listo = true
              break
            } else {
              // Un golpe, una tos o una palabra suelta: se descarta y se sigue escuchando.
              onStatus("Se oyó muy poco; sigo escuchando…")
              fill = 0
              gate = SpeechGate()
            }
          SpeechGate.Decision.NO_SPEECH -> {
            // Silencio largo: antes se cerraba el dictado; ahora se reintenta el turno.
            onStatus("No se oyó nada; sigo escuchando…")
            fill = 0
            gate = SpeechGate()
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

    // stop() o un turno nuevo durante la grabación: este turno se descarta sin transcribir.
    if (!running || myToken != token || !listo) {
      synchronized(lock) { if (myToken == token) running = false }
      return
    }

    onStatus("Transcribiendo el turno con Whisper…")
    val audio = MonoAudio(samples = buffer.copyOf(fill), sampleRate = SAMPLE_RATE)
    val resultado = runBlocking { transcriber.transcribe(model, audio, language) }
    // Si el usuario canceló o empezó otro turno mientras se transcribía, el resultado ya no interesa.
    if (running && myToken == token) terminar(resultado, myToken)
  }

  private fun terminar(resultado: Result<String>, myToken: Int) {
    synchronized(lock) {
      if (myToken != token) return
      running = false
      worker = null
    }
    onResult(resultado)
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
  }
}
