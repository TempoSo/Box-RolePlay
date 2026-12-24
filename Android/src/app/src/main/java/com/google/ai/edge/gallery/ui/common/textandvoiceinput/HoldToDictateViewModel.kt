/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.google.ai.edge.gallery.ui.common.textandvoiceinput

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "AGHTD"

private const val AUDIO_METER_MIN_DB = -2.0f
private const val AUDIO_METER_MAX_DB = 100.0f

/** The UI state of the HoldToDictateViewModel. */
data class HoldToDictateUiState(val recognizing: Boolean = false, val recognizedText: String = "")

@HiltViewModel
class HoldToDictateViewModel @Inject constructor(@ApplicationContext private val context: Context) :
  ViewModel(), RecognitionListener {
  protected val _uiState = MutableStateFlow(HoldToDictateUiState())
  val uiState = _uiState.asStateFlow()

  private val speechRecognizer: SpeechRecognizer
  private val recognizerIntent: Intent
  private var onRecognitionDone: ((String) -> Unit)? = null
  private var onAmplitudeChanged: ((Int) -> Unit)? = null

  // Modo manos libres: el reconocimiento se reinicia solo cuando el turno termina.
  private var handsFree = false
  private var onHandsFreeError: ((String) -> Unit)? = null

  init {
    // Initialize SpeechRecognizer
    speechRecognizer =
      SpeechRecognizer.createSpeechRecognizer(context).apply {
        setRecognitionListener(this@HoldToDictateViewModel)
      }

    // Initialize Intent (used for language/model settings)
    recognizerIntent =
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
      }
  }

  fun startSpeechRecognition(onDone: (String) -> Unit, onAmplitudeChanged: (Int) -> Unit) {
    onRecognitionDone = onDone
    this.onAmplitudeChanged = onAmplitudeChanged

    speechRecognizer.startListening(recognizerIntent)
    setRecognizedText(text = "")
    setRecognizing(recognizing = true)
  }

  fun stopSpeechRecognition() {
    viewModelScope.launch {
      delay(500)
      speechRecognizer.stopListening()
      setRecognizing(recognizing = false)
    }
  }

  fun cancelSpeechRecognition() {
    setRecognizing(recognizing = false)
  }

  /**
   * Inicia el bucle manos libres: escucha, entrega la transcripción y avisa cuando termina el ciclo
   * para que la pantalla decida cuándo volver a escuchar (después de hablar la respuesta).
   */
  fun startHandsFree(
    onDone: (String) -> Unit,
    onAmplitudeChanged: (Int) -> Unit,
    onError: (String) -> Unit,
  ) {
    onRecognitionDone = onDone
    this.onAmplitudeChanged = onAmplitudeChanged
    onHandsFreeError = onError
    handsFree = true
    restartListening()
  }

  /** Vuele a poner el micrófono a la escucha dentro de un ciclo manos libres. */
  fun restartListening() {
    if (!handsFree) return
    try {
      speechRecognizer.startListening(recognizerIntent)
      setRecognizedText(text = "")
      setRecognizing(recognizing = true)
    } catch (e: Exception) {
      android.util.Log.e(TAG, "No se pudo reiniciar la escucha", e)
      onHandsFreeError?.invoke(context.getString(R.string.common_mic_enable_failed, e.message ?: e.javaClass.simpleName))
      stopHandsFree()
    }
  }

  /** Corta el bucle manos libres y libera el reconocedor. */
  fun stopHandsFree() {
    handsFree = false
    onHandsFreeError = null
    try {
      speechRecognizer.cancel()
    } catch (e: Exception) {
      android.util.Log.w(TAG, "Error al cancelar la escucha", e)
    }
    setRecognizing(recognizing = false)
  }

  fun setRecognizing(recognizing: Boolean) {
    _uiState.update { uiState.value.copy(recognizing = recognizing) }
  }

  fun setRecognizedText(text: String) {
    _uiState.update { uiState.value.copy(recognizedText = text) }
  }

  override fun onReadyForSpeech(params: Bundle?) {}

  override fun onBeginningOfSpeech() {}

  override fun onRmsChanged(rmsdB: Float) {
    onAmplitudeChanged?.invoke(convertRmsDbToAmplitude(rmsdB = rmsdB))
  }

  override fun onBufferReceived(buffer: ByteArray?) {}

  override fun onEndOfSpeech() {}

  override fun onError(error: Int) {
    if (!handsFree) return
    // Silencio, "no match" y "reconocedor ocupado" son normales entre turnos: reintentamos.
    if (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
      error == SpeechRecognizer.ERROR_NO_MATCH ||
      error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
      error == SpeechRecognizer.ERROR_CLIENT
    ) {
      viewModelScope.launch {
        delay(500)
        if (handsFree) restartListening()
      }
      return
    }
    setRecognizing(recognizing = false)
    val mensaje = context.getString(R.string.common_speech_recognition_error, error)
    onHandsFreeError?.invoke(mensaje)
    stopHandsFree()
  }

  override fun onResults(results: Bundle?) {
    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
    if (matches != null && matches.size > 0) {
      setRecognizedText(matches.get(0) ?: "")
    } else {
      setRecognizedText("")
    }

    val curOnRecognitionDone = onRecognitionDone
    if (curOnRecognitionDone != null) {
      curOnRecognitionDone(uiState.value.recognizedText)
    }

    setRecognizing(recognizing = false)
  }

  override fun onPartialResults(partialResults: Bundle?) {
    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
    if (matches != null && matches.size > 0) {
      setRecognizedText(matches.get(0) ?: "")
    } else {
      setRecognizedText("")
    }
  }

  override fun onEvent(eventType: Int, params: Bundle?) {}
}

private fun convertRmsDbToAmplitude(rmsdB: Float): Int {
  // Clamp the input value to the defined range
  var clampedRmsdB = Math.max(rmsdB, AUDIO_METER_MIN_DB)
  clampedRmsdB = Math.min(clampedRmsdB, AUDIO_METER_MAX_DB)

  // Linear scaling to a 0-65535 range
  return ((clampedRmsdB - AUDIO_METER_MIN_DB) * 65535f / (AUDIO_METER_MAX_DB - AUDIO_METER_MIN_DB))
    .toInt()
}
