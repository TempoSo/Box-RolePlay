package com.google.ai.edge.gallery.ui.apps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.characters.EnginePerfStore
import com.google.ai.edge.gallery.data.characters.MmprojFiles
import com.google.ai.edge.gallery.data.characters.VisionSettings
import com.google.ai.edge.gallery.data.characters.VisionStore
import com.google.ai.edge.gallery.runtime.LlamaCppModelHelper
import com.google.ai.edge.gallery.runtime.runtimeHelper
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageText
import com.google.ai.edge.gallery.ui.common.chat.ChatSide
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import com.google.ai.edge.gallery.ui.llmchat.LlmAskImageViewModel
import com.google.ai.edge.gallery.ui.modelmanager.ModelInitializationStatusType
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App «Visión»: una sola pantalla en vez de «Ask Image» + lista de modelos + chat. Inspirada en la
 * miniapp de visión de Layla (solo como guía de funciones; código propio):
 *  01 Imagen de prueba (elegir, ver, «Procesar imagen» y la respuesta con sus tiempos)
 *  02 Archivos del modelo (modelo de texto y proyector mmproj)
 *  03 Plantilla del prompt (sistema e instrucción de imagen)
 *  04 Longitud de respuesta (tokens máximos)
 * Reutiliza el mismo motor, la misma carga de modelo y el modo diagnóstico del resto de la app, así
 * que cada prueba deja sus números en «Exportar logs».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VisionScreen(
  modelManagerViewModel: ModelManagerViewModel,
  onBack: () -> Unit,
  viewModel: LlmAskImageViewModel = hiltViewModel(),
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val task = remember { modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_ASK_IMAGE)!! }
  val visionStore = remember { VisionStore(context) }
  val perfStore = remember { EnginePerfStore(context) }

  var settings by remember { mutableStateOf(visionStore.load()) }
  var tokensText by remember { mutableStateOf(settings.maxResponseTokens.toString()) }
  var mmproj by remember { mutableStateOf(perfStore.load().mmproj) }
  var mmprojFiles by remember { mutableStateOf(MmprojFiles.list(context)) }
  var importing by remember { mutableStateOf(false) }
  var note by remember { mutableStateOf<String?>(null) }
  var promptOpen by remember { mutableStateOf(false) }

  var bitmap by remember { mutableStateOf<Bitmap?>(null) }
  var error by remember { mutableStateOf<String?>(null) }
  var reloadTick by remember { mutableIntStateOf(0) }

  // BUG-046: si el proyector guardado ya no existe (cambio de paquete o borrado), se limpia para
  // que la pantalla no siga apuntando a un archivo fantasma.
  LaunchedEffect(mmprojFiles) {
    if (mmproj.isNotBlank() && mmproj !in mmprojFiles) {
      mmproj = ""
      perfStore.save(perfStore.load().copy(mmproj = ""))
      reloadTick++
    }
  }

  val modelUi by modelManagerViewModel.uiState.collectAsState()
  val chatUi by viewModel.uiState.collectAsState()
  val perfLine by viewModel.perfLine.collectAsState()

  // Modelos con visión de esta tarea (los importados GGUF/LiteRT que la admiten).
  // Solo los ya descargados o importados: el catálogo LiteRT (Gemma-4 E2B/E4B) no debe aparecer sin archivo.
  val models: List<Model> =
    task.models.distinctBy { it.name }.filter { m ->
      m.imported || modelUi.modelDownloadStatus[m.name]?.status == ModelDownloadStatusType.SUCCEEDED
    }
  var selectedName by remember { mutableStateOf(visionStore.lastModel()) }
  val model: Model? = models.firstOrNull { it.name == selectedName } ?: models.firstOrNull()
  val isGguf = model?.runtimeHelper is LlamaCppModelHelper

  fun persist(next: VisionSettings) {
    settings = next.sanitized()
    visionStore.save(settings)
  }

  // Carga (o recarga) el modelo elegido; si cambió el mmproj se fuerza la recarga.
  var lastReload by remember { mutableIntStateOf(0) }
  LaunchedEffect(model?.name, reloadTick) {
    val m = model ?: return@LaunchedEffect
    modelManagerViewModel.selectModel(m)
    val force = reloadTick != lastReload
    lastReload = reloadTick
    modelManagerViewModel.initializeModel(context = context, task = task, model = m, force = force)
  }
  LaunchedEffect(settings.systemPrompt, settings.maxResponseTokens) {
    viewModel.updateSystemPrompt(settings.effectiveSystemPrompt())
  }

  val initStatus = model?.let { modelUi.modelInitializationStatus[it.name]?.status }
  val busy = chatUi.inProgress

  val imagePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
      if (uri != null) {
        scope.launch {
          bitmap = withContext(Dispatchers.IO) { runCatching { decodeScaled(context, uri) }.getOrNull() }
          if (bitmap == null) note = context.getString(R.string.app_vision_image_open_error)
          error = null
          model?.let { viewModel.clearAllMessages(it) }
        }
      }
    }
  // Cámara: se guarda la foto en cacheDir/images (ya compartido por el FileProvider de la app) y se
  // lee con el mismo decodeScaled que las imágenes de galería, así que respeta EXIF y no pasa de
  // 1536 px. Con ACTION_IMAGE_CAPTURE + Uri propia se obtiene la foto completa, no una miniatura.
  var cameraUri by remember { mutableStateOf<Uri?>(null) }
  val takePicture =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
      val uri = cameraUri
      if (ok && uri != null) {
        scope.launch {
          bitmap = withContext(Dispatchers.IO) { runCatching { decodeScaled(context, uri) }.getOrNull() }
          if (bitmap == null) note = context.getString(R.string.app_vision_photo_open_error)
          error = null
          model?.let { viewModel.clearAllMessages(it) }
          withContext(Dispatchers.IO) { runCatching { File(uri.path ?: "").delete() } }
          cameraUri = null
        }
      }
    }
  val askCamera =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (!granted) note = context.getString(R.string.app_vision_camera_permission_error)
      else cameraUri?.let { takePicture.launch(it) }
    }

  fun takePhoto() {
    val file = File(File(context.cacheDir, "images"), "vision_capture_${System.currentTimeMillis()}.jpg")
    file.parentFile?.mkdirs()
    cameraUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
      cameraUri?.let { takePicture.launch(it) }
    } else {
      askCamera.launch(Manifest.permission.CAMERA)
    }
  }

  val mmprojPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        importing = true
        scope.launch {
          val name = withContext(Dispatchers.IO) { runCatching { MmprojFiles.import(context, uri) }.getOrNull() }
          importing = false
          if (name == null) note = context.getString(R.string.app_vision_import_error)
          else {
            mmprojFiles = MmprojFiles.list(context)
            mmproj = name
            perfStore.save(perfStore.load().copy(mmproj = name))
            reloadTick++
            note = context.getString(R.string.app_vision_projector_selected, name)
          }
        }
      }
    }

  fun process() {
    val m = model ?: return
    val bmp = bitmap ?: return
    error = null
    viewModel.clearAllMessages(m)
    viewModel.addMessage(m, ChatMessageText(content = settings.imageInstruction, side = ChatSide.USER))
    viewModel.generateResponse(
      model = m,
      input = settings.imageInstruction,
      images = listOf(bmp),
      onError = { msg -> error = msg },
      allowThinking = false,
      persistInput = false,
      onModelStuck = { modelManagerViewModel.initializeModel(context = context, task = task, model = m) },
      maxResponseTokens = settings.maxResponseTokens.takeIf { it > 0 },
    )
  }

  val answer =
    model
      ?.let { chatUi.messagesByModel[it.name] }
      .orEmpty()
      .lastOrNull { it is ChatMessageText && it.side == ChatSide.AGENT } as? ChatMessageText

  NexoScaffold(
    title = stringResource(R.string.app_vision_title),
    subtitle = stringResource(R.string.app_vision_subtitle),
    onBack = onBack,
  ) {
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // ── 01 Imagen de prueba ────────────────────────────────────────────────
      VisionSection(
        "01",
        stringResource(R.string.app_vision_section_image_title),
        stringResource(R.string.app_vision_section_image_subtitle),
      ) {
        val bmp = bitmap
        if (bmp != null) {
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
          )
        } else {
          Box(
            Modifier.fillMaxWidth().heightIn(min = 120.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              stringResource(R.string.app_vision_no_image),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        // Tres botones en una sola fila partían el texto letra por letra. Las dos acciones de
        // captura comparten la primera fila y procesar/parar ocupa la segunda a ancho completo.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { imagePicker.launch("image/*") }, enabled = !busy, modifier = Modifier.weight(1f)) {
              Icon(Icons.Rounded.AddPhotoAlternate, null)
              Text(
                stringResource(
                  if (bmp == null) R.string.app_vision_choose_image
                  else R.string.app_vision_change_image
                )
              )
            }
            OutlinedButton(onClick = { takePhoto() }, enabled = !busy, modifier = Modifier.weight(1f)) {
              Icon(Icons.Rounded.PhotoCamera, null)
              Text(stringResource(R.string.app_vision_take_photo))
            }
          }
          if (busy) {
            Button(onClick = { model?.let { viewModel.stopResponse(it) } }, modifier = Modifier.fillMaxWidth()) {
              Icon(Icons.Rounded.Stop, null)
              Text(stringResource(R.string.app_vision_stop))
            }
          } else {
            Button(
              onClick = { process() },
              enabled = bmp != null && model != null && initStatus == ModelInitializationStatusType.INITIALIZED,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.Rounded.PlayArrow, null)
              Text(stringResource(R.string.app_vision_process_image))
            }
          }
        }
        Text(
          stringResource(
            when {
              model == null -> R.string.app_vision_no_model_hint
              initStatus == ModelInitializationStatusType.INITIALIZING -> R.string.app_vision_loading_model
              initStatus == ModelInitializationStatusType.ERROR -> R.string.app_vision_model_load_error
              initStatus == ModelInitializationStatusType.INITIALIZED -> R.string.app_vision_model_ready
              else -> R.string.app_vision_preparing_model
            }
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          stringResource(R.string.app_vision_answer_heading),
          style = MaterialTheme.typography.labelMedium,
        )
        val clipboard = LocalClipboardManager.current
        var copied by remember { mutableStateOf(false) }
        LaunchedEffect(answer?.content) { copied = false }
        // «Copiado» vuelve a «Copiar» a los pocos segundos, para que se vea que se puede volver a
        // pulsar (y para no dejarlo pegado si el portapapeles falló).
        LaunchedEffect(copied) {
          if (copied) {
            delay(2200)
            copied = false
          }
        }
        Card(Modifier.fillMaxWidth()) {
          Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val description = answer?.content?.takeIf { it.isNotBlank() }
            val shown = when {
              error != null -> stringResource(R.string.app_vision_error_prefix, error.orEmpty())
              description != null -> description
              busy -> stringResource(R.string.app_vision_processing)
              else -> stringResource(R.string.app_vision_placeholder)
            }
            Text(shown, style = MaterialTheme.typography.bodyMedium)
            if (perfLine.isNotBlank()) {
              Text(perfLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Copiar solo la descripción del modelo (no el error ni los tiempos).
            val copyText = if (error == null) answer?.content?.takeIf { it.isNotBlank() } else null
            if (copyText != null) {
              Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                  onClick = {
                    clipboard.setText(AnnotatedString(copyText))
                    copied = true
                  }
                ) {
                  Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
                  Text(
                    stringResource(
                      if (copied) R.string.app_vision_copied
                      else R.string.app_vision_copy
                    )
                  )
                }
              }
            }
          }
        }
        Text(
          stringResource(R.string.app_vision_timing_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      // ── 02 Archivos del modelo ─────────────────────────────────────────────
      VisionSection(
        "02",
        stringResource(R.string.app_vision_section_files_title),
        stringResource(R.string.app_vision_section_files_subtitle),
      ) {
        Text(stringResource(R.string.app_vision_model_label), style = MaterialTheme.typography.labelMedium)
        if (models.isEmpty()) {
          Text(
            stringResource(R.string.app_vision_no_models_files),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          models.forEach { m ->
            FilterChip(
              selected = m.name == model?.name,
              enabled = !busy,
              onClick = {
                selectedName = m.name
                visionStore.setLastModel(m.name)
              },
              label = { Text(m.displayName.ifBlank { m.name }.take(34)) },
            )
          }
        }
        if (isGguf) {
          Text(
            stringResource(R.string.app_vision_projector_label),
            style = MaterialTheme.typography.labelMedium,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = mmproj.isBlank(),
              enabled = !busy,
              onClick = {
                mmproj = ""
                perfStore.save(perfStore.load().copy(mmproj = ""))
                reloadTick++
              },
              label = { Text(stringResource(R.string.app_vision_no_vision)) },
            )
            mmprojFiles.forEach { f ->
              FilterChip(
                selected = f == mmproj,
                enabled = !busy,
                onClick = {
                  mmproj = f
                  perfStore.save(perfStore.load().copy(mmproj = f))
                  reloadTick++
                },
                label = { Text(f.take(34)) },
              )
            }
          }
          OutlinedButton(
            onClick = { if (!importing) mmprojPicker.launch(arrayOf("*/*")) },
            enabled = !busy && !importing,
          ) {
            Text(
              stringResource(
                if (importing) R.string.app_vision_importing
                else R.string.app_vision_add_projector
              )
            )
          }
          Text(
            stringResource(R.string.app_vision_projector_speed_tip),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else if (model != null) {
          Text(
            stringResource(R.string.app_vision_litert_integrated),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
      }

      // ── 03 Plantilla del prompt ────────────────────────────────────────────
      VisionSection(
        "03",
        stringResource(R.string.app_vision_section_prompt_title),
        stringResource(R.string.app_vision_section_prompt_subtitle),
      ) {
        TextButton(onClick = { promptOpen = !promptOpen }) {
          Text(
            stringResource(
              if (promptOpen) R.string.app_vision_hide
              else R.string.app_vision_edit
            )
          )
        }
        if (promptOpen) {
          OutlinedTextField(
            value = settings.systemPrompt,
            onValueChange = { persist(settings.copy(systemPrompt = it)) },
            label = { Text(stringResource(R.string.app_vision_system_prompt_label)) },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = settings.imageInstruction,
            onValueChange = { persist(settings.copy(imageInstruction = it)) },
            label = { Text(stringResource(R.string.app_vision_image_instruction_label)) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
          )
          TextButton(
            onClick = {
              val d = VisionSettings()
              persist(settings.copy(systemPrompt = d.systemPrompt, imageInstruction = d.imageInstruction))
            }
          ) { Text(stringResource(R.string.app_vision_reset)) }
        } else {
          Text(
            settings.imageInstruction,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        // El tope de tokens se añade solo al prompt del sistema; se muestra para que no sorprenda.
        val budget = settings.tokenBudgetLine()
        if (budget.isNotBlank()) {
          Text(
            stringResource(R.string.app_vision_budget_added_label),
            style = MaterialTheme.typography.labelSmall,
          )
          Text(budget, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }

      // ── 04 Longitud de respuesta ───────────────────────────────────────────
      VisionSection(
        "04",
        stringResource(R.string.app_vision_section_tokens_title),
        stringResource(R.string.app_vision_section_tokens_subtitle),
      ) {
        OutlinedTextField(
          value = tokensText,
          onValueChange = {
            tokensText = it.filter { c -> c.isDigit() || c == '-' }.take(5)
            tokensText.toIntOrNull()?.let { v -> persist(settings.copy(maxResponseTokens = v)) }
          },
          label = { Text(stringResource(R.string.app_vision_max_tokens_label)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(256, 512, 1024, 2048, 4096).forEach { preset ->
            FilterChip(
              selected = settings.maxResponseTokens == preset,
              onClick = {
                tokensText = preset.toString()
                persist(settings.copy(maxResponseTokens = preset))
              },
              label = { Text("$preset") },
            )
          }
        }
        Text(
          stringResource(R.string.app_vision_tokens_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun VisionSection(
  index: String,
  title: String,
  subtitle: String,
  content: @Composable () -> Unit,
) {
  Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(index, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
      }
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      content()
    }
  }
}

/** Decodifica la imagen respetando la rotación EXIF y reduciéndola (lado mayor ≤ 1536 px). */
private fun decodeScaled(context: android.content.Context, uri: Uri): Bitmap {
  val source = ImageDecoder.createSource(context.contentResolver, uri)
  return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    val longest = maxOf(info.size.width, info.size.height)
    if (longest > 1536) {
      val scale = 1536f / longest
      decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
    }
  }
}
