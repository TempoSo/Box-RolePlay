package com.google.ai.edge.gallery.tts

import kotlin.math.abs

/**
 * Quita el silencio con el que arrancan casi todos los motores de voz (50-250 ms de nada antes de
 * la primera sílaba). No toca el final del trozo: ese silencio es la pausa natural después de la
 * frase y recortarlo haría que el personaje respirara a destiempo.
 *
 * Si el trozo empieza sin sonido audible, espera como mucho [maxHeadMs] y entrega lo que haya para
 * no retrasar la voz. Lógica pura (sin Android): se puede probar sin motor.
 */
class PcmHeadTrim(sampleRate: Int, private val threshold: Float = 0.01f) {

    private val samplesPerMs = (sampleRate / 1000).coerceAtLeast(1)
    private val preroll = 5 * samplesPerMs
    private val maxHead = MAX_HEAD_MS * samplesPerMs

    /** Muestras del principio retenidas hasta saber si son silencio. */
    private var head = FloatArray(0)
    private var started = false

    /** Entrega [samples] (o lo que quede tras el recorte) a [emit]. */
    fun accept(samples: FloatArray, emit: (FloatArray) -> Unit) {
        if (started) {
            emit(samples)
            return
        }
        if (samples.isEmpty()) return
        head = head + samples
        val first = head.indexOfFirst { abs(it) >= threshold }
        if (first >= 0) {
            started = true
            val from = maxOf(0, first - preroll)
            emit(head.copyOfRange(from, head.size))
            head = FloatArray(0)
        } else if (head.size >= maxHead) {
            started = true
            emit(head)
            head = FloatArray(0)
        }
    }

    /** Fin del trozo: si todo era silencio, se entrega igual (mejor eso que cambiar el ritmo). */
    fun finish(emit: (FloatArray) -> Unit) {
        if (!started && head.isNotEmpty()) emit(head)
        head = FloatArray(0)
        started = true
    }

    private companion object {
        /** Tope de silencio inicial que se espera antes de rendirse y entregarlo tal cual. */
        const val MAX_HEAD_MS = 300
    }
}
