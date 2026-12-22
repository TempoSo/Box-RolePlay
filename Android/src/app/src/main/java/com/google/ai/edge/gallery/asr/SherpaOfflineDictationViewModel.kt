package com.google.ai.edge.gallery.asr

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Puente entre la interfaz y [SherpaOfflineDictation] (Parakeet). Vive con la pantalla, así que el
 * modelo se carga una vez y sigue caliente entre turnos; solo se libera al salir.
 *
 * Los avisos llegan desde el hilo de grabación/transcripción y se reenvían al hilo principal, igual
 * que hacen [AsrDictationViewModel] y [WhisperDictationViewModel].
 */
@HiltViewModel
class SherpaOfflineDictationViewModel
@Inject
constructor(@ApplicationContext private val context: Context) : ViewModel() {
  private val main = Handler(Looper.getMainLooper())
  private var engine: SherpaOfflineDictation? = null
  private var modelId: String? = null

  /** Hay Parakeet completo, el dictado local está activado y la librería sherpa está en la app. */
  fun disponible(): Boolean =
    SttModels.engine(context) == SttEngine.PARAKEET &&
      AsrModels.enabled(context) &&
      SherpaOffline.isLibraryAvailable() &&
      AsrModels.active(context, AsrModelKind.OFFLINE)?.complete == true

  /**
   * Carga Parakeet en segundo plano (sin micrófono): son ~650 MB y el primer turno los pagaba.
   * Los avisos de carga llegan en el hilo principal.
   */
  fun precargar(onStatus: (String) -> Unit = {}) {
    if (!disponible()) return
    val model = AsrModels.active(context, AsrModelKind.OFFLINE) ?: return
    if (engine != null && modelId != model.id) {
      engine?.release()
      engine = null
    }
    val motor =
      engine ?: SherpaOfflineDictation(context, model).also {
        engine = it
        modelId = model.id
      }
    motor.precargar(
      onStatus = { main.post { onStatus(it) } },
      onError = { main.post { onStatus(it) } },
    )
  }

  /**
   * Empieza a escuchar. Devuelve false si no hay modelo; en ese caso el llamante puede caer al
   * reconocimiento del sistema.
   *
   * Con [continuo] = true (modo llamada) el micrófono sigue abierto entre turnos y permite el
   * barge-in en cualquier momento; si ya estaba escuchando solo se actualizan los callbacks.
   */
  fun iniciar(
    onUtterance: (String) -> Unit,
    onError: (String) -> Unit,
    onStatus: (String) -> Unit = {},
    onAmplitude: (Int) -> Unit = {},
    onSpeechStarted: (aecActive: Boolean, level: Float) -> Unit = { _, _ -> },
    continuo: Boolean = false,
  ): Boolean {
    if (!disponible()) return false
    val model = AsrModels.active(context, AsrModelKind.OFFLINE) ?: return false
    if (engine != null && modelId != model.id) {
      // El modelo activo cambió en Ajustes: se descarga el anterior.
      engine?.release()
      engine = null
    }
    val motor =
      engine ?: SherpaOfflineDictation(context, model).also {
        engine = it
        modelId = model.id
      }
    motor.continuo = continuo
    val nuevo =
      object : SherpaOfflineDictation.Listener {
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
    motor.start(nuevo)
    return true
  }

  /** Corta el turno en curso sin transcribirlo; el modelo sigue cargado. */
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
