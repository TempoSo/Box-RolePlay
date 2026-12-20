package com.google.ai.edge.gallery.tts

/**
 * Fade-out corto (5 ms) al final de cada trozo para que ningún bloque acabe con un escalón seco
 * que se oiga como clic o empalme duro entre frases. Mantiene [fade] muestras pendientes: las
 * suelta sin tocar cuando llega el siguiente bloque y solo les aplica la rampa en [finish].
 */
class PcmTailFade(sampleRate: Int, ms: Int = 5) {
    private val fade = (sampleRate * ms / 1000).coerceAtLeast(1)
    private var pending = FloatArray(0)

    fun accept(samples: FloatArray, emit: (FloatArray) -> Unit) {
        if (samples.isEmpty()) return
        val all = if (pending.isEmpty()) samples else pending + samples
        if (all.size <= fade) {
            pending = all.copyOf()
            return
        }
        val cut = all.size - fade
        emit(all.copyOfRange(0, cut))
        pending = all.copyOfRange(cut, all.size)
    }

    fun finish(emit: (FloatArray) -> Unit) {
        if (pending.isEmpty()) return
        val out = pending.copyOf()
        val n = out.size
        for (i in 0 until n) {
            // La última muestra queda a 0 y la primera de la rampa casi a 1: sin chasquido al cortar.
            out[n - 1 - i] *= i.toFloat() / n
        }
        emit(out)
        pending = FloatArray(0)
    }
}
