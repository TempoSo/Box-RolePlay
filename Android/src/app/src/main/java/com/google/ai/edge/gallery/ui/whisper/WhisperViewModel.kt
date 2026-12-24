package com.google.ai.edge.gallery.ui.whisper

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.MAX_AUDIO_CLIP_DURATION_SEC
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.whisper.WhisperEngine
import com.google.ai.edge.gallery.whisper.toFloat32
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WhisperUiState(
    val isRecording: Boolean = false,
    val isTranscribing: Boolean = false,
    val transcript: String = "",
    val errorMessage: String? = null,
)

@HiltViewModel
class WhisperViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WhisperUiState())
    val uiState: StateFlow<WhisperUiState> = _uiState.asStateFlow()

    private var recordJob: Job? = null
    private val pcmBuffer = mutableListOf<Short>()
    private var audioRecord: AudioRecord? = null

    /**
     * Empieza a grabar. Si se alcanza el límite de [MAX_AUDIO_CLIP_DURATION_SEC] segundos, se
     * detiene y transcribe solo con [model] (la ventana nativa de Whisper son 30 s).
     */
    fun startRecording(model: Model? = null) {
        if (_uiState.value.isRecording) return
        _uiState.value = _uiState.value.copy(
            isRecording = true,
            isTranscribing = false,
            errorMessage = null,
        )
        pcmBuffer.clear()

        recordJob = viewModelScope.launch(Dispatchers.IO) {
            val bufferSize = AudioRecord.getMinBufferSize(
                WhisperEngine.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                WhisperEngine.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
            audioRecord = recorder
            val chunk = ShortArray(bufferSize / 2)
            val maxSamples = WhisperEngine.SAMPLE_RATE * MAX_AUDIO_CLIP_DURATION_SEC
            var total = 0
            recorder.startRecording()

            while (_uiState.value.isRecording) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read > 0) {
                    synchronized(pcmBuffer) {
                        for (i in 0 until read) pcmBuffer.add(chunk[i])
                    }
                    total += read
                }
                if (total >= maxSamples) {
                    // Tope de 30 s: se deja de grabar y se transcribe lo capturado.
                    _uiState.value = _uiState.value.copy(
                        isRecording = false,
                        errorMessage = context.getString(
                            R.string.misc2_whisper_max_duration,
                            MAX_AUDIO_CLIP_DURATION_SEC,
                        ),
                    )
                    break
                }
            }
            recorder.stop()
            recorder.release()
            audioRecord = null

            if (total >= maxSamples && model != null) {
                _uiState.value = _uiState.value.copy(isTranscribing = true)
                transcribir(model)
            }
        }
    }

    fun stopRecordingAndTranscribe(model: Model) {
        if (!_uiState.value.isRecording) return
        _uiState.value = _uiState.value.copy(isRecording = false, isTranscribing = true)

        viewModelScope.launch(Dispatchers.Default) {
            recordJob?.join()
            transcribir(model)
        }
    }

    /** Transcribe lo grabado. Debe llamarse cuando la grabación ya terminó. */
    private suspend fun transcribir(model: Model) {
        val samples: FloatArray
        synchronized(pcmBuffer) {
            samples = pcmBuffer.toShortArray().toFloat32()
            pcmBuffer.clear()
        }

        if (samples.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                isTranscribing = false,
                errorMessage = context.getString(R.string.misc2_whisper_no_audio),
            )
            return
        }

        val engine = model.instance as? WhisperEngine ?: run {
            _uiState.value = _uiState.value.copy(
                isTranscribing = false,
                errorMessage = context.getString(R.string.misc2_whisper_model_not_loaded),
            )
            return
        }

        // «auto» deja que Whisper detecte el idioma; sirve igual para español e inglés.
        val result = engine.transcribe(samples, language = "auto")
        _uiState.value = _uiState.value.copy(
            isTranscribing = false,
            transcript = result.ifEmpty { _uiState.value.transcript },
            errorMessage = if (result.isEmpty()) context.getString(R.string.misc2_whisper_transcribe_error) else null,
        )
    }

    fun clearTranscript() {
        _uiState.value = _uiState.value.copy(transcript = "", errorMessage = null)
    }

    private fun MutableList<Short>.toShortArray(): ShortArray {
        val arr = ShortArray(size)
        for (i in indices) arr[i] = this[i]
        return arr
    }
}
