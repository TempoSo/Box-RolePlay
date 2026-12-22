package com.google.ai.edge.gallery.tts

/**
 * Política de colchón de arranque/reanudación del TTS.
 *
 * En vez de esperar siempre a N frases fijas, mide cuánto tarda el motor en sintetizar y cuánto
 * audio tiene ya en cola: arranca con una frase si su audio cubre el tiempo que falta para que
 * termine la frase siguiente; si no, espera a la segunda (con tope de [MAX_CHUNKS] frases). Así los
 * motores rápidos (Supertonic) arrancan antes y los lentos (Pocket/Kokoro/MediaPipe) no tartamudean.
 */
internal object PreRollPolicy {
  /** Tope de frases completas antes de arrancar sí o sí. */
  const val MAX_CHUNKS = 2

  /** Margen de seguridad sobre el tiempo estimado de la siguiente frase. */
  const val SAFETY_PERCENT = 20
  const val SAFETY_MS = 250L

  data class Snapshot(
    val chunksReady: Int,
    val queuedAudioMs: Long,
    /** Mínimo de audio antes de arrancar (o reanudar). */
    val minAudioMs: Long,
    val producerDone: Boolean,
    val synthInProgress: Boolean,
    val synthStartedAtMs: Long,
    val estimatedSynthMs: Long,
    val lastSynthMs: Long,
    val nowMs: Long,
  )

  /** Tiempo que falta (estimado) para que el productor deje otra frase en la cola. */
  fun remainingSynthMs(s: Snapshot): Long =
    if (s.synthInProgress) {
      val transcurrido = (s.nowMs - s.synthStartedAtMs).coerceAtLeast(0L)
      (s.estimatedSynthMs - transcurrido).coerceAtLeast(0L)
    } else {
      s.lastSynthMs.coerceAtLeast(0L)
    }

  /** Audio mínimo en cola para arrancar/reanudar sin quedarse en silencio mientras llega la siguiente. */
  fun targetCushionMs(s: Snapshot): Long {
    val restante = remainingSynthMs(s)
    val margen = restante * SAFETY_PERCENT / 100 + SAFETY_MS
    return maxOf(s.minAudioMs, restante + margen)
  }

  /**
   * ¿Se puede empezar a reproducir ya?
   *
   * Con una sola frase no se arranca mientras el productor esté esperando texto del LLM
   * (`synthInProgress = false`): ahí el hueco real puede ser el tiempo de escritura de la frase
   * siguiente, no el de síntesis. Se arranca en cuanto la segunda frase ya se está sintetizando y
   * el audio de la primera cubre lo que queda de esa síntesis, o al llegar a dos frases / fin.
   */
  fun shouldStart(s: Snapshot): Boolean {
    if (s.producerDone) return true
    if (s.chunksReady <= 0) return false
    if (s.chunksReady >= MAX_CHUNKS) return true
    if (!s.synthInProgress) return false
    return s.queuedAudioMs >= targetCushionMs(s)
  }

  /** Tras una pausa por colchón bajo: ¿ya hay suficiente cola para reanudar? */
  fun shouldResume(s: Snapshot): Boolean {
    if (s.producerDone) return true
    if (!s.synthInProgress) return false
    return s.queuedAudioMs >= targetCushionMs(s)
  }
}

/**
 * Estado compartido entre el hilo productor (síntesis) y el reproductor: cuánto tarda cada frase y
 * cuánto se estima que tardará la que está en curso. Todos los campos son volátiles para leerlos
 * desde el hilo del reproductor sin bloquear la síntesis.
 */
internal class SynthTiming {
  @Volatile var synthInProgress: Boolean = false
    private set
  @Volatile var synthStartedAtMs: Long = 0L
    private set
  @Volatile var estimatedSynthMs: Long = 0L
    private set
  @Volatile var lastSynthMs: Long = 0L
    private set
  @Volatile private var msPerChar: Double = 0.0

  /** El productor va a sintetizar una frase de [chars] caracteres desde [nowMs]. */
  @Synchronized
  fun onStart(chars: Int, nowMs: Long) {
    val estimate =
      if (msPerChar > 0.0 && chars > 0) (msPerChar * chars).toLong() else lastSynthMs
    synthInProgress = true
    synthStartedAtMs = nowMs
    estimatedSynthMs = estimate.coerceAtLeast(0L)
  }

  /** El productor terminó una frase: actualiza la media de tiempo por carácter. */
  @Synchronized
  fun onDone(chars: Int, synthMs: Long) {
    synthInProgress = false
    lastSynthMs = synthMs.coerceAtLeast(0L)
    val rate = synthMs.toDouble() / chars.coerceAtLeast(1)
    msPerChar = if (msPerChar <= 0.0) rate else msPerChar * 0.5 + rate * 0.5
  }

  fun snapshot(
    nowMs: Long,
    queuedAudioMs: Long,
    minAudioMs: Long,
    chunksReady: Int,
    producerDone: Boolean,
  ): PreRollPolicy.Snapshot =
    PreRollPolicy.Snapshot(
      chunksReady = chunksReady,
      queuedAudioMs = queuedAudioMs,
      minAudioMs = minAudioMs,
      producerDone = producerDone,
      synthInProgress = synthInProgress,
      synthStartedAtMs = synthStartedAtMs,
      estimatedSynthMs = estimatedSynthMs,
      lastSynthMs = lastSynthMs,
      nowMs = nowMs,
    )
}
