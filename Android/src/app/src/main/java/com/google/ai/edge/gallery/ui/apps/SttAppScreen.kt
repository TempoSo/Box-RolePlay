package com.google.ai.edge.gallery.ui.apps

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.asr.AsrDictationViewModel
import com.google.ai.edge.gallery.asr.AsrModelKind
import com.google.ai.edge.gallery.asr.AsrModels
import com.google.ai.edge.gallery.asr.AsrPresets
import com.google.ai.edge.gallery.asr.SherpaOfflineDictationViewModel
import com.google.ai.edge.gallery.asr.SherpaOfflineTranscriber
import com.google.ai.edge.gallery.asr.SttEngine
import com.google.ai.edge.gallery.asr.SttModels
import com.google.ai.edge.gallery.asr.WhisperCatalog
import com.google.ai.edge.gallery.asr.WhisperDictationViewModel
import com.google.ai.edge.gallery.asr.WhisperTranscriber
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatus
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.downloads.DownloadLinkFormat
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import java.io.File
import kotlinx.coroutines.launch

private const val TAB_LIVE = 0
private const val TAB_FILE = 1
private const val TAB_AUDIO = 2
private const val TAB_MODELS = 3

/**
 * App «Voz a texto»: dictado en vivo con parciales, transcripción de archivos de audio y —solo si
 * hay un modelo LiteRT-LM con audio— el chat de «Entender audio». Los ajustes y las descargas de
 * modelos viven en la última pestaña, separados de la app «Texto a voz».
 */
@Composable
fun SttAppScreen(
  modelManagerViewModel: ModelManagerViewModel,
  onBack: () -> Unit,
  onOpenAudioChat: (String) -> Unit,
  onOpenModels: () -> Unit,
) {
  val uiState by modelManagerViewModel.uiState.collectAsState()
  val whisperTask = modelManagerViewModel.getTaskById(BuiltInTaskId.WHISPER)
  // Solo los modelos que entienden audio; con ninguno, la pestaña no aparece.
  val audioModels =
    modelManagerViewModel
      .getTaskById(BuiltInTaskId.LLM_ASK_AUDIO)
      ?.models
      ?.filter { it.llmSupportAudio }
      ?.distinctBy { it.name }
      .orEmpty()

  val tabLive = stringResource(R.string.app_stt_tab_live)
  val tabFile = stringResource(R.string.app_stt_tab_file)
  val tabAudio = stringResource(R.string.app_stt_tab_audio)
  val tabModels = stringResource(R.string.app_stt_tab_models)
  val tabs =
    buildList {
      add(TAB_LIVE to tabLive)
      add(TAB_FILE to tabFile)
      if (audioModels.isNotEmpty()) add(TAB_AUDIO to tabAudio)
      add(TAB_MODELS to tabModels)
    }
  var tab by remember { mutableIntStateOf(TAB_LIVE) }
  val selectedIndex = tabs.indexOfFirst { it.first == tab }.coerceAtLeast(0)

  NexoScaffold(
    title = stringResource(R.string.app_stt_title),
    subtitle = stringResource(R.string.app_stt_subtitle),
    onBack = onBack,
  ) {
    Column(Modifier.fillMaxSize()) {
      PrimaryTabRow(selectedTabIndex = selectedIndex) {
        tabs.forEach { (id, label) ->
          Tab(selected = tab == id, onClick = { tab = id }, text = { Text(label) })
        }
      }
      when (tab) {
        TAB_LIVE -> LiveDictationTab()
        TAB_FILE -> FileTranscriptionTab(whisperTask = whisperTask, onOpenSettings = { tab = TAB_MODELS })
        TAB_AUDIO ->
          AudioUnderstandingTab(
            audioModels = audioModels,
            statuses = uiState.modelDownloadStatus,
            onOpen = onOpenAudioChat,
            onDownload = onOpenModels,
          )
        else ->
          Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
          ) {
            SttSettingsSection(
              whisperTask = whisperTask,
              statuses = uiState.modelDownloadStatus,
              onDownload = { model -> modelManagerViewModel.downloadModel(whisperTask, model) },
            )
          }
      }
    }
  }
}

@Composable
private fun LiveDictationTab() {
  val context = LocalContext.current
  val streaming: AsrDictationViewModel = hiltViewModel()
  val whisper: WhisperDictationViewModel = hiltViewModel()
  val offline: SherpaOfflineDictationViewModel = hiltViewModel()
  val engine = SttModels.engine(context)
  var escuchando by remember { mutableStateOf(false) }
  var parcial by remember { mutableStateOf("") }
  var texto by remember { mutableStateOf("") }
  var estado by remember { mutableStateOf("") }

  // Al salir de la pestaña se corta el micrófono: en modo continuo no debe quedar grabando.
  DisposableEffect(Unit) {
    onDispose {
      streaming.detener()
      whisper.detener()
      offline.detener()
    }
  }

  fun anadir(fragmento: String) {
    if (fragmento.isNotBlank()) {
      texto = if (texto.isBlank()) fragmento.trim() else "${texto.trim()} ${fragmento.trim()}"
    }
  }

  fun arrancarStreaming() {
    val ok =
      streaming.iniciar(
        onPartial = { parcial = it },
        onUtterance = { t ->
          parcial = ""
          anadir(t)
          // Modo continuo: el motor sigue escuchando sin soltar el micrófono entre turnos.
        },
        onError = { mensaje ->
          estado = mensaje
          escuchando = false
        },
        onStatus = { estado = it },
        continuo = true,
      )
    if (!ok) {
      escuchando = false
      estado = context.getString(R.string.app_stt_live_missing_streaming)
    }
  }

  fun arrancarWhisper() {
    estado = context.getString(R.string.app_stt_live_listening)
    val ok =
      whisper.iniciar(
        onUtterance = { t ->
          anadir(t)
          // El turno ya está transcrito: se vuelve a grabar sin espera añadida.
          if (escuchando) arrancarWhisper()
        },
        onError = { mensaje ->
          estado = mensaje
          escuchando = false
        },
        onStatus = { estado = it },
      )
    if (!ok) {
      escuchando = false
      estado = context.getString(R.string.app_stt_live_missing_whisper)
    }
  }

  fun arrancarParakeet() {
    estado = context.getString(R.string.app_stt_live_listening)
    val ok =
      offline.iniciar(
        onUtterance = { t ->
          anadir(t)
          // El turno ya está transcrito: se vuelve a grabar sin espera añadida.
          if (escuchando) arrancarParakeet()
        },
        onError = { mensaje ->
          estado = mensaje
          escuchando = false
        },
        onStatus = { estado = it },
      )
    if (!ok) {
      escuchando = false
      estado = context.getString(R.string.app_stt_live_missing_parakeet)
    }
  }

  fun arrancar() {
    parcial = ""
    estado = context.getString(R.string.app_stt_live_preparing)
    escuchando = true
    when {
      engine == SttEngine.WHISPER && whisper.disponible() -> arrancarWhisper()
      engine == SttEngine.PARAKEET && offline.disponible() -> arrancarParakeet()
      engine == SttEngine.STREAMING && streaming.disponible() -> arrancarStreaming()
      else -> {
        escuchando = false
        estado = context.getString(R.string.app_stt_live_no_engine)
      }
    }
  }

  fun parar() {
    escuchando = false
    parcial = ""
    estado = ""
    streaming.detener()
    whisper.detener()
    offline.detener()
  }

  val permisoLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
      if (concedido) arrancar()
      else estado = context.getString(R.string.app_stt_live_mic_permission)
    }

  fun alPulsar() {
    if (escuchando) {
      parar()
    } else if (tienePermisoMicrofono(context)) {
      arrancar()
    } else {
      permisoLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      stringResource(R.string.app_stt_live_engine_info, SttModels.labelOf(context, engine)),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Card(Modifier.fillMaxWidth()) {
      Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
          value = texto,
          onValueChange = { texto = it },
          modifier = Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.app_stt_live_text_label)) },
          placeholder = { Text(stringResource(R.string.app_stt_live_text_placeholder)) },
          minLines = 3,
          maxLines = 10,
        )
        if (parcial.isNotBlank()) {
          Text(
            parcial,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        if (estado.isNotBlank()) {
          Text(
            estado,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
    Button(onClick = { alPulsar() }, modifier = Modifier.fillMaxWidth()) {
      Icon(if (escuchando) Icons.Rounded.MicOff else Icons.Rounded.Mic, null)
      Text(
        stringResource(
          if (escuchando) R.string.app_stt_live_stop_listening
          else R.string.app_stt_live_start_listening
        )
      )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(
        onClick = { copiarTexto(context, texto) },
        enabled = texto.isNotBlank(),
        modifier = Modifier.weight(1f),
      ) {
        Icon(Icons.Rounded.ContentCopy, null)
        Text(stringResource(R.string.app_stt_copy))
      }
      OutlinedButton(
        onClick = {
          texto = ""
          parcial = ""
        },
        enabled = texto.isNotBlank() || parcial.isNotBlank(),
        modifier = Modifier.weight(1f),
      ) {
        Icon(Icons.Rounded.Delete, null)
        Text(stringResource(R.string.app_stt_clear))
      }
    }
  }
}

@Composable
private fun FileTranscriptionTab(
  whisperTask: com.google.ai.edge.gallery.data.Task?,
  onOpenSettings: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val transcriber = remember { WhisperTranscriber(context) }
  val parakeet = remember { SherpaOfflineTranscriber(context) }
  val usaParakeet = SttModels.engine(context) == SttEngine.PARAKEET
  var texto by remember { mutableStateOf("") }
  var estado by remember { mutableStateOf("") }
  var error by remember { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  var progreso by remember { mutableFloatStateOf(0f) }

  val modeloWhisper = SttModels.activeWhisper(context, whisperTask)
  val modeloParakeet = AsrModels.active(context, AsrModelKind.OFFLINE)
  val listo = if (usaParakeet) modeloParakeet?.complete == true else modeloWhisper != null
  val nombreMotor = if (usaParakeet) "Parakeet" else "Whisper"

  DisposableEffect(Unit) {
    onDispose {
      transcriber.close()
      parakeet.close()
    }
  }

  val picker =
    rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      if (!listo) {
        error = context.getString(R.string.app_stt_file_missing_model, nombreMotor)
        return@rememberLauncherForActivityResult
      }
      busy = true
      error = null
      texto = ""
      progreso = 0f
      estado = context.getString(R.string.app_stt_file_preparing_audio)
      scope.launch {
        val resultado =
          if (usaParakeet) {
            val modelo = AsrModels.active(context, AsrModelKind.OFFLINE)
            if (modelo == null) {
              Result.failure(IllegalStateException(context.getString(R.string.app_stt_file_missing_parakeet_exception)))
            } else {
              parakeet.transcribeUri(modelo, uri) { p -> progreso = p }
            }
          } else {
            val modelo = SttModels.activeWhisper(context, whisperTask)
            if (modelo == null) {
              Result.failure(IllegalStateException(context.getString(R.string.app_stt_file_missing_whisper_exception)))
            } else {
              transcriber.transcribeUri(modelo, uri, SttModels.language(context)) { p -> progreso = p }
            }
          }
        busy = false
        estado = ""
        resultado
          .onSuccess { texto = it }
          .onFailure { error = it.message ?: context.getString(R.string.app_stt_file_transcribe_error) }
      }
    }

  Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      stringResource(R.string.app_stt_file_intro, nombreMotor) +
        if (usaParakeet) {
          stringResource(R.string.app_stt_file_long_parakeet)
        } else {
          stringResource(R.string.app_stt_file_long_windows)
        },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      when {
        usaParakeet && modeloParakeet != null ->
          stringResource(
            R.string.app_stt_file_model_parakeet,
            AsrPresets.displayLabel(context, modeloParakeet.label),
          )
        !usaParakeet && modeloWhisper != null ->
          stringResource(
            R.string.app_stt_file_model_whisper,
            WhisperCatalog.displayName(context, modeloWhisper),
            SttModels.labelOf(context, SttModels.language(context)),
          )
        usaParakeet -> stringResource(R.string.app_stt_file_no_parakeet)
        else -> stringResource(R.string.app_stt_file_no_whisper)
      },
      style = MaterialTheme.typography.bodyMedium,
      color = if (listo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
    )
    Button(
      onClick = { picker.launch("audio/*") },
      enabled = !busy && listo,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Icon(Icons.Rounded.FolderOpen, null)
      Text(
        stringResource(
          when {
            busy -> R.string.app_stt_file_transcribing
            !listo -> R.string.app_stt_file_install_to_pick
            else -> R.string.app_stt_file_pick_audio
          }
        )
      )
    }
    if (busy) {
      LinearProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth())
      if (estado.isNotBlank()) Text(estado, style = MaterialTheme.typography.bodySmall)
    }
    if (!listo) {
      OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.app_stt_file_download_model, nombreMotor))
      }
    }
    error?.let {
      Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (texto.isNotBlank()) {
      OutlinedTextField(
        value = texto,
        onValueChange = { texto = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.app_stt_file_transcription_label)) },
        minLines = 3,
        maxLines = 12,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
          onClick = { copiarTexto(context, texto) },
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Rounded.ContentCopy, null)
          Text(stringResource(R.string.app_stt_copy))
        }
        OutlinedButton(
          onClick = { texto = "" },
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Rounded.Delete, null)
          Text(stringResource(R.string.app_stt_clear))
        }
      }
    }
  }
}

@Composable
private fun AudioUnderstandingTab(
  audioModels: List<Model>,
  statuses: Map<String, ModelDownloadStatus>,
  onOpen: (String) -> Unit,
  onDownload: () -> Unit,
) {
  val context = LocalContext.current
  fun instalado(model: Model): Boolean =
    statuses[model.name]?.status == ModelDownloadStatusType.SUCCEEDED &&
      File(model.getPath(context)).exists()
  val instalados = audioModels.filter { instalado(it) }
  Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      stringResource(R.string.app_stt_audio_intro),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (instalados.isEmpty()) {
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            stringResource(R.string.app_stt_audio_no_model_title),
            style = MaterialTheme.typography.titleSmall,
          )
          Text(
            stringResource(R.string.app_stt_audio_no_model_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.app_stt_audio_find_models))
          }
        }
      }
    }
    Text(
      stringResource(R.string.app_stt_audio_compatible_models, audioModels.size),
      style = MaterialTheme.typography.titleSmall,
    )
    audioModels.forEach { model ->
      val listo = instalado(model)
      val installedSuffix =
        if (listo) stringResource(R.string.app_stt_audio_installed_suffix) else ""
      Card(Modifier.fillMaxWidth()) {
        Row(
          Modifier.fillMaxWidth().padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Column(Modifier.weight(1f)) {
            Text(model.displayName.ifBlank { model.name }, style = MaterialTheme.typography.titleSmall)
            Text(
              buildString {
                if (model.sizeInBytes > 0) append(DownloadLinkFormat.size(model.sizeInBytes)).append(" · ")
                append("LiteRT-LM · audio")
                if (listo) append(installedSuffix)
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (listo) {
            OutlinedButton(onClick = { onOpen(model.name) }) {
              Text(stringResource(R.string.app_stt_audio_open))
            }
          } else {
            OutlinedButton(onClick = onDownload) {
              Text(stringResource(R.string.app_stt_audio_download))
            }
          }
        }
      }
    }
    Text(
      stringResource(R.string.app_stt_audio_download_tip),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (instalados.isNotEmpty()) {
      Text(
        stringResource(R.string.app_stt_audio_chat_tip),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private fun tienePermisoMicrofono(context: Context): Boolean =
  ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
    PackageManager.PERMISSION_GRANTED

private fun copiarTexto(context: Context, texto: String) {
  if (texto.isBlank()) return
  val portapapeles = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
  portapapeles.setPrimaryClip(
    ClipData.newPlainText(context.getString(R.string.app_stt_title), texto)
  )
}
