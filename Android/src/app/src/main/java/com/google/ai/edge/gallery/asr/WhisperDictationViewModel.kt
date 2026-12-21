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
    /** Aviso temprano de voz detectada: (AEC activa, nivel 0..1). Para barge-in inmediato. */
    onSpeechStarted: (aecActive: Boolean, level: Float) -> Unit = { _, _ -> },
  ): Boolean {
    if (!disponible()) return false
    val model = SttModels.activeWhisper(context) ?: return false
    // Se crea un objeto por turno (es ligero; el modelo pesado vive en [transcriber]) para que los
    // callbacks de esta escucha sean siempre los actuales y no queden capturados de un turno viejo.
    val motor =
      WhisperTurnDictation(
          context = context,
          transcriber = transcriber,
          // Ya no se cambia «Transcribiendo…» por un «Cargando el modelo…» permanente: el
          // modelo se precarga al abrir el chat y el estado se limpia al terminar cada turno.
          onStatus = { mensaje -> main.post { onStatus(mensaje) } },
          onResult = { resultado ->
            main.post {
              onStatus("")
              resultado
                .onSuccess { texto ->
                  // También se avisa del texto vacío: el botón manos libres lo trata como ruido
                  // y vuelve a escuchar en vez de quedarse parado sin micrófono abierto.
                  onUtterance(texto)
                }
                .onFailure { e ->
                  onError(e.message ?: "No se pudo transcribir el turno.")
                }
            }
          },
          onAmplitude = { level -> main.post { onAmplitude(level) } },
          onSpeechStarted = { aec, level -> main.post { onSpeechStarted(aec, level) } },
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
