package com.google.ai.edge.gallery.asr

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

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
          )
          .also { dictation = it }
    motor.start(model, SttModels.language(context))
    return true
  }

  /** Corta el turno en curso sin transcribirlo. */
  fun detener() {
    dictation?.stop()
  }

  override fun onCleared() {
    dictation?.stop()
    dictation = null
    transcriber.close()
    super.onCleared()
  }
}
