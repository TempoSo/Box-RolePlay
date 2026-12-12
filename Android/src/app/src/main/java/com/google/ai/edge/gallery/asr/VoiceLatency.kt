package com.google.ai.edge.gallery.asr

import android.os.SystemClock
import android.util.Log

/**
 * Marcas del turno de voz para el log `AGLlamaPerf`: fin de voz → envío → primer audio del TTS.
 *
 * Sirve para comparar precargas y tiempos de cierre sin adivinar. No depende de Android más que de
 * [SystemClock], así que no afecta a los tests de lógica pura.
 */
object VoiceLatency {
  private const val TAG = "AGLlamaPerf"

  /** Momento en que el dictado cerró el turno (0 = no hay turno pendiente). */
  @Volatile private var finVoz = 0L

  /** El dictado cerró el turno y ya hay texto definitivo. */
  fun vozTerminada() {
    finVoz = SystemClock.elapsedRealtime()
  }

  /** El texto salió hacia el modelo de chat. */
  fun enviado() {
    val ahora = SystemClock.elapsedRealtime()
    if (finVoz > 0) Log.i(TAG, "voz→envío ${ahora - finVoz} ms")
  }

  /** El TTS empieza a sonar (primer bloque escrito en AudioTrack). */
  fun primerAudio() {
    val ahora = SystemClock.elapsedRealtime()
    if (finVoz > 0) {
      Log.i(TAG, "voz→primer audio ${ahora - finVoz} ms")
      finVoz = 0L
    }
  }

  /** Se descarta el turno sin enviarlo (dictado normal, edición en el campo). */
  fun descartar() {
    finVoz = 0L
  }
}
