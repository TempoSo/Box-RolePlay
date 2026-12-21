package com.google.ai.edge.gallery.asr

/** Resultado de procesar un bloque de audio dentro de un turno de dictado. */
data class UtteranceDecision(
  /** Texto parcial que debe verse en el campo mientras se habla ("" si aún no hay nada). */
  val partial: String,
  /** Texto definitivo del turno cuando hay que enviarlo; null si el turno sigue abierto. */
  val finalText: String? = null,
)

/**
 * Decide cuándo termina un turno de voz. Es lógica pura para poder probarla sin micrófono ni ONNX.
 *
 * El turno se cierra cuando el decodificador marca «endpoint» (silencio de cola) o, si hay detector
 * de voz, cuando lleva [trailingSilenceMs] sin voz después de haber hablado. Los ruidos muy cortos
 * ([minSpeechMs]) se descartan para que una tos o un golpe no envíen un mensaje.
 */
class UtteranceTracker(
  private val minSpeechMs: Int = 250,
  /**
   * Pausa de silencio que cierra el turno. 1,4 s: deja respirar pausas cortas a mitad de una
   * frase sin partirla en dos mensajes (antes 0,9 s, se cerraba en cada respiración).
   */
  private val trailingSilenceMs: Int = 1400,
) {
  private var speechMs = 0
  private var silenceMs = 0
  private var speechSeen = false

  fun onChunk(
    chunkMs: Int,
    speech: Boolean,
    text: String,
    recognizerEndpoint: Boolean,
  ): UtteranceDecision {
    if (speech) {
      speechMs += chunkMs
      silenceMs = 0
      speechSeen = true
    } else if (speechSeen) {
      silenceMs += chunkMs
    }

    val partial = text.trim()
    val endOfTurn =
      recognizerEndpoint || (speechSeen && silenceMs >= trailingSilenceMs)

    if (endOfTurn) {
      // Sin voz suficiente (ruido) o sin texto no hay nada que enviar: se descarta el intento.
      val finalText = if (speechMs >= minSpeechMs && partial.isNotEmpty()) partial else null
      reset()
      return UtteranceDecision(partial = if (finalText != null) partial else "", finalText = finalText)
    }

    return UtteranceDecision(partial = partial)
  }

  fun reset() {
    speechMs = 0
    silenceMs = 0
    speechSeen = false
  }
}
