package com.google.ai.edge.gallery.tts

import kotlin.math.sqrt

/**
 * Nivel de voz (0..1) a partir de las muestras PCM que ya se están reproduciendo, para que el
 * visualizador de llamada reaccione a la voz real del personaje (TTS) y no solo al micrófono.
 * Lógica pura para poder probarla sin AudioTrack.
 */
object VoiceLevel {
    /** RMS mínimo audible: por debajo se considera silencio y no mueve el visualizador. */
    const val SILENCE_RMS = 0.003f

    /** Ganancia aplicada al RMS antes de la raíz (una voz TTS normal ronda 0.05-0.25). */
    const val DEFAULT_GAIN = 4f

    fun rmsLevel(
        samples: FloatArray,
        start: Int = 0,
        end: Int = samples.size,
        gain: Float = DEFAULT_GAIN,
    ): Float {
        val from = start.coerceIn(0, samples.size)
        val to = end.coerceIn(from, samples.size)
        if (to <= from) return 0f
        var sum = 0.0
        for (i in from until to) {
            val v = samples[i].toDouble()
            sum += v * v
        }
        val rms = sqrt(sum / (to - from)).toFloat()
        if (rms < SILENCE_RMS) return 0f
        return sqrt((rms * gain).coerceIn(0f, 1f))
    }
}
