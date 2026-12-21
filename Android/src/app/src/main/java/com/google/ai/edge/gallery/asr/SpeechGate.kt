package com.google.ai.edge.gallery.asr

/**
 * Decide cuándo empieza y termina un turno de voz a partir del volumen de cada bloque de audio.
 *
 * Whisper no reconoce mientras hablas, así que el corte lo pone el micrófono: primero se espera a
 * que haya voz de verdad (para no grabar la respiración ni el ventilador) y luego se cierra el turno
 * con [trailingSilenceMs] de silencio. Es lógica pura para poder probarla sin micrófono.
 */
class SpeechGate(
  private val speechRms: Float = 0.010f,
  private val minSpeechMs: Int = 250,
  /** Silencio de cola para cerrar el turno; 1,4 s evita cortar en pausas cortas del usuario. */
  private val trailingSilenceMs: Int = 1400,
  private val maxWaitMs: Int = 8_000,
  private val maxSpeechMs: Int = 30_000,
) {
  enum class Decision {
    /** Sigue escuchando. */
    LISTENING,
    /** Hay voz suficiente y el turno terminó: se puede transcribir. */
    END_TURN,
    /** Pasó el tiempo de espera sin oír nada. */
    NO_SPEECH,
  }

  private var speechMs = 0
  private var silenceMs = 0
  private var elapsedMs = 0

  var speechSeen: Boolean = false
    private set

  /** Milisegundos de voz acumulados en este turno. */
  val voicedMs: Int
    get() = speechMs

  fun onChunk(chunkMs: Int, rms: Float): Decision {
    elapsedMs += chunkMs
    if (rms >= speechRms) {
      speechMs += chunkMs
      silenceMs = 0
      speechSeen = true
    } else if (speechSeen) {
      silenceMs += chunkMs
    }

    if (speechSeen && silenceMs >= trailingSilenceMs) return Decision.END_TURN
    if (speechMs >= maxSpeechMs) return Decision.END_TURN
    if (!speechSeen && elapsedMs >= maxWaitMs) return Decision.NO_SPEECH
    return Decision.LISTENING
  }

  /** Un turno tan corto es un golpe o una tos: no merece una transcripción. */
  fun hasEnoughSpeech(): Boolean = speechMs >= minSpeechMs
}
