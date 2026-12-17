package com.google.ai.edge.gallery.tts

import kotlin.math.abs

/**
 * Quita el silencio con el que arrancan casi todos los motores de voz (50-250 ms de nada antes de
 * la primera sílaba) sin comerse el inicio de la voz. No toca el final del trozo: ese silencio es
 * la pausa natural después de la frase y recortarlo haría que el personaje respirara a destiempo.
 *
 * El umbral es bajo (0,002 ≈ −54 dBFS) y deja 20 ms de pre-roll: con el umbral viejo (0,01) y solo
 * 5 ms se cortaban las primeras consonantes suaves de Pocket («2-3 letras»). Los primeros 5 ms se
 * atenúan en rampa para evitar el chasquido del decodificador Mimi al arrancar.
 *
 * Si el trozo empieza sin sonido audible, espera como mucho [maxHeadMs] y entrega lo que haya para
 * no retrasar la voz. Lógica pura (sin Android): se puede probar sin motor.
 */
class PcmHeadTrim(sampleRate: Int, private val threshold: Float = 0.002f) {

    private val samplesPerMs = (sampleRate / 1000).coerceAtLeast(1)
    /** Pre-roll generoso: el arranque de una consonante suave puede tardar en superar el umbral. */
    private val preroll = 20 * samplesPerMs
    private val maxHead = MAX_HEAD_MS * samplesPerMs
    /** Kyutai suaviza los primeros 5 ms de cada bloque: el decodificador Mimi arranca con un escalón. */
    private val fade = (sampleRate / 200).coerceAtLeast(1)

    /** Muestras del principio retenidas hasta saber si son silencio. */
    private var head = FloatArray(0)
    private var started = false
    private var heard = 0

    /** Entrega [samples] (o lo que quede tras el recorte) a [emit]. */
    fun accept(samples: FloatArray, emit: (FloatArray) -> Unit) {
        if (samples.isEmpty()) return
        var s = samples
        if (heard < fade) {
            s = samples.copyOf()
            var i = 0
            while (i < s.size && heard + i < fade) {
                val g = (heard + i).toFloat() / fade
                s[i] *= g
                i++
            }
        }
        heard += samples.size
        if (started) {
            emit(s)
            return
        }
        head = head + s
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
