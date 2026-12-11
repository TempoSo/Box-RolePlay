package com.google.ai.edge.gallery.asr

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Puente entre la interfaz y [WhisperTurnDictation]. Vive con la pantalla, así que el modelo Whisper
 * se carga una vez y sigue caliente entre turnos; solo se libera al salir.
 *
 * Los avisos llegan desde el hilo de grabación y se reenvían al hilo principal, igual que hace
 * [AsrDictationViewModel] con el dictado en streaming.
 */
@HiltViewModel
class WhisperDictationViewModel
@Inject
constructor(@ApplicationContext private val context: Context) : ViewModel() {
  private val main = Handler(Looper.getMainLooper())
  private val transcriber = WhisperTranscriber(context)
  private var dictation: WhisperTurnDictation? = null

  /** La primera transcripción incluye cargar el modelo en memoria: conviene avisarlo. */
  @Volatile private var primeraTranscripcion = true
  @Volatile private var preparadoPath = ""

  /** Hay dictado local activado y un Whisper completo en el teléfono. */
  fun disponible(): Boolean =
    AsrModels.enabled(context) && SttModels.activeWhisper(context) != null

  /**
   * Empieza un turno. Devuelve false si no hay modelo; en ese caso el llamante puede usar el
   * reconocimiento del sistema o el dictado en streaming.
   */
  fun iniciar(
    onUtterance: (String) -> Unit,
    onError: (String) -> Unit,
    onStatus: (String) -> Unit = {},
    onAmplitude: (Int) -> Unit = {},
  ): Boolean {
    if (!disponible()) return false
    val model = SttModels.activeWhisper(context) ?: return false
    val motor =
      dictation
        ?: WhisperTurnDictation(
            context = context,
            transcriber = transcriber,
            onStatus = { mensaje ->
              val aviso =
                if (primeraTranscripcion && mensaje.startsWith("Transcribiendo")) {
                  "Cargando el modelo Whisper (la primera vez tarda)…"
                } else {
                  mensaje
                }
              main.post { onStatus(aviso) }
            },
            onResult = { resultado ->
              main.post {
                primeraTranscripcion = false
                resultado
                  .onSuccess { texto ->
                    if (texto.isNotBlank()) onUtterance(texto)
                  }
                  .onFailure { e ->
                    onError(e.message ?: "No se pudo transcribir el turno.")
                  }
              }
            },
            onAmplitude = { level -> main.post { onAmplitude(level) } },
          )
          .also { dictation = it }
    motor.start(model, SttModels.language(context))
    return true
  }

  /** Corta el turno en curso sin transcribirlo. */
  fun detener() {
    dictation?.stop()
  }

  /**
   * Carga el modelo activo en segundo plano al abrir el chat, para que el primer turno no espere
   * a la carga. Si ya está cargado no hace nada.
   */
  fun preparar(onStatus: (String) -> Unit = {}) {
    val model = SttModels.activeWhisper(context) ?: return
    val path = SttModels.path(context, model).absolutePath
    if (preparadoPath == path) return
    preparadoPath = path
    viewModelScope.launch(Dispatchers.Default) {
      main.post { onStatus("Cargando Whisper…") }
      transcriber.preparar(model)
      main.post { onStatus("") }
    }
  }

  override fun onCleared() {
    dictation?.stop()
    dictation = null
    transcriber.close()
    super.onCleared()
  }
}
