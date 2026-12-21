package com.google.ai.edge.gallery.asr

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Puente entre la interfaz de chat y [SherpaStreamingDictation]. Vive con la pantalla, así que el
 * modelo se carga una sola vez y sigue caliente entre turnos; solo se libera al salir del chat.
 *
 * Los avisos llegan desde el hilo de audio y se reenvían al hilo principal: la interfaz (campo de
 * texto y envío del turno) se toca desde donde toca.
 */
@HiltViewModel
class AsrDictationViewModel @Inject constructor(@ApplicationContext private val context: Context) :
  ViewModel() {
  private val main = Handler(Looper.getMainLooper())
  private var engine: SherpaStreamingDictation? = null
  private var modelId: String? = null

  /** Hay modelo completo, está activado, se eligió streaming y la librería de sherpa está en la app. */
  fun disponible(): Boolean =
    SttModels.engine(context) == SttEngine.STREAMING &&
      AsrModels.enabled(context) &&
      SherpaStreamingDictation.isLibraryAvailable() &&
      AsrModels.active(context, AsrModelKind.STREAMING)?.complete == true

  /**
   * Carga el modelo en segundo plano (sin micrófono) para que el primer dictado no espere.
   * Los avisos de carga llegan en el hilo principal.
   */
  fun precargar(onStatus: (String) -> Unit = {}) {
    if (!disponible()) return
    val model = AsrModels.active(context, AsrModelKind.STREAMING) ?: return
    if (engine != null && modelId != model.id) {
      engine?.release()
      engine = null
    }
    val motor =
      engine ?: SherpaStreamingDictation(context, model).also {
        engine = it
        modelId = model.id
      }
    motor.precargar(
      onStatus = { main.post { onStatus(it) } },
      onError = { main.post { onStatus(it) } },
    )
  }

  /**
   * Empieza a escuchar con el modelo local. Devuelve false si no se puede (sin modelo o sin
   * librería) para que el llamante use el reconocimiento del sistema.
   */
  fun iniciar(
    onPartial: (String) -> Unit,
    onUtterance: (String) -> Unit,
    onError: (String) -> Unit,
    onStatus: (String) -> Unit = {},
    onAmplitude: (Int) -> Unit = {},
    /** Aviso temprano de voz detectada: (AEC activa, nivel 0..1). Para barge-in inmediato. */
    onSpeechStarted: (aecActive: Boolean, level: Float) -> Unit = { _, _ -> },
    continuo: Boolean = false,
  ): Boolean {
    if (!disponible()) return false
    val model = AsrModels.active(context, AsrModelKind.STREAMING) ?: return false
    if (engine != null && modelId != model.id) {
      // El modelo activo cambió en Ajustes: se descarga el anterior.
      engine?.release()
      engine = null
    }
    val motor =
      engine ?: SherpaStreamingDictation(context, model).also {
        engine = it
        modelId = model.id
      }
    val nuevo =
      object : SherpaStreamingDictation.Listener {
        override fun onPartial(text: String) {
          main.post { onPartial(text) }
        }

        override fun onAmplitude(level: Int) {
          main.post { onAmplitude(level) }
        }

        override fun onUtterance(text: String) {
          main.post { onUtterance(text) }
        }

        override fun onError(message: String) {
          main.post { onError(message) }
        }

        override fun onStatus(message: String) {
          main.post { onStatus(message) }
        }

        override fun onSpeechStarted(aecActive: Boolean, level: Float) {
          main.post { onSpeechStarted(aecActive, level) }
        }
      }
    motor.continuo = continuo
    motor.start(nuevo)
    return true
  }

  /** Deja de escuchar sin descargar el modelo (se usa mientras el personaje responde o habla). */
  fun pausar() {
    engine?.stop()
  }

  /** Corta el dictado y olvida los callbacks del turno. */
  fun detener() {
    engine?.stop()
  }

  override fun onCleared() {
    engine?.release()
    engine = null
    modelId = null
    super.onCleared()
  }
}
