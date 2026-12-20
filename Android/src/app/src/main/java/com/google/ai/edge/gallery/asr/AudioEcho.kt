package com.google.ai.edge.gallery.asr

import android.media.AudioRecord
import android.media.audiofx.AcousticEchoCanceler
import android.util.Log

/**
 * Cancelación de eco del sistema para el dictado local cuando el micrófono sigue escuchando
 * mientras el TTS habla (barge-in del modo llamada). No todos los equipos la ofrecen: si no está
 * disponible se devuelve null y el filtro de texto de [com.google.ai.edge.gallery.data.characters.CallGuard]
 * sigue evitando que la voz del personaje se envíe como turno del usuario.
 */
object AudioEcho {
    private const val TAG = "AGNexoAsr"

    fun enable(record: AudioRecord): AcousticEchoCanceler? {
        if (!AcousticEchoCanceler.isAvailable()) return null
        return runCatching {
                AcousticEchoCanceler.create(record.audioSessionId)?.also { aec ->
                    aec.enabled = true
                    Log.i(TAG, "Cancelación de eco activada (sesión ${record.audioSessionId})")
                }
            }
            .onFailure { Log.w(TAG, "No se pudo activar la cancelación de eco: ${it.message}") }
            .getOrNull()
    }

    fun disable(effect: AcousticEchoCanceler?) {
        if (effect == null) return
        runCatching {
            effect.enabled = false
            effect.release()
        }
    }
}
