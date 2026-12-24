package com.google.ai.edge.gallery.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import com.google.ai.edge.gallery.data.characters.EngineApply
import com.google.ai.edge.gallery.data.characters.EnginePreset
import com.google.ai.edge.gallery.data.characters.EnginePresetStore
import com.google.ai.edge.gallery.data.characters.SamplerSettings
import com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore
import com.google.ai.edge.gallery.data.characters.SamplerSettingsStore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.characters.EnginePerfStore
import com.google.ai.edge.gallery.data.isGguf
import com.google.ai.edge.gallery.data.characters.MmprojFiles
import com.google.ai.edge.gallery.ui.roleplay.PersonaManagerDialog
import com.google.ai.edge.gallery.ui.roleplay.RoleplayViewModel

/**
 * Configuración de inferencia: se elige aquí lo que usan todos los chats (modelo, visión y
 * persona) antes de hablar con nadie. Los ajustes finos siguen en Configuración.
 */
@Composable
fun NexoInferenceScreen(
  models: List<Model>,
  selectedModel: String?,
  onSelectModel: (String) -> Unit,
  onAddModel: () -> Unit,
  onOpenCatalog: () -> Unit = {},
  onAddMmproj: () -> Unit = {},
  onBack: () -> Unit,
  viewModel: RoleplayViewModel = hiltViewModel(),
) {
  val context = LocalContext.current
  val perfStore = remember { EnginePerfStore(context) }
  val settingsStore = remember { RoleplaySettingsStore(context) }
  var mmproj by remember { mutableStateOf(perfStore.load().mmproj) }
  var mmprojFiles by remember { mutableStateOf(MmprojFiles.list(context)) }
  var filter by remember { mutableStateOf("todos") }
  var showPersonas by remember { mutableStateOf(false) }
  val presetStore = remember { EnginePresetStore(context) }
  val samplerStore = remember { SamplerSettingsStore(context) }
  var presets by remember { mutableStateOf(presetStore.all()) }
  var showSavePreset by remember { mutableStateOf(false) }
  var presetName by remember { mutableStateOf("") }
  var note by remember { mutableStateOf<String?>(null) }
  val personas by viewModel.personas.collectAsState()
  val effectiveModelName = selectedModel ?: models.firstOrNull()?.name
  val selectedIsGguf = models.firstOrNull { it.name == effectiveModelName }?.isGguf() == true
  var speculative by remember { mutableStateOf(settingsStore.speculativeDecoding()) }
  val speculativeSupport = remember(effectiveModelName) { settingsStore.speculativeSupported(effectiveModelName) }

  // Al volver de Modelos (importar, elegir o borrar proyectores) se relee la lista del disco.
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        mmprojFiles = MmprojFiles.list(context)
        mmproj = perfStore.load().mmproj
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  if (showSavePreset) {
    AlertDialog(
      onDismissRequest = { showSavePreset = false },
      title = { Text(stringResource(R.string.home_inference_save_engine_title)) },
      text = {
        Column {
          Text(
            stringResource(R.string.home_inference_save_engine_desc),
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = presetName, onValueChange = { presetName = it },
            placeholder = { Text(stringResource(R.string.home_inference_save_engine_placeholder)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
          )
        }
      },
      confirmButton = {
        TextButton(
          enabled = presetName.isNotBlank(),
          onClick = {
            // BUG-018: se guarda también el rendimiento vigente para poder restaurarlo.
            val perf = perfStore.load()
            presetStore.save(
              EnginePreset(
                name = presetName,
                model = selectedModel ?: "",
                mmproj = mmproj,
                personaId = personas.firstOrNull { it.isActive }?.id ?: "",
                samplerMode = samplerStore.mode().id,
                samplerCustom = samplerStore.custom()?.let { SamplerSettings.encode(it) } ?: "",
                threads = perf.threads,
                threadsBatch = perf.threadsBatch,
                nBatch = perf.nBatch,
                nUBatch = perf.nUBatch,
                flashAttn = perf.flashAttn,
                kvType = perf.kvType,
                noMmap = perf.noMmap,
                repack = perf.repack,
                maxResponse = perf.maxResponse,
                imageMaxSide = perf.imageMaxSide,
              )
            )
            presets = presetStore.all(); showSavePreset = false; presetName = ""
          },
        ) { Text(stringResource(R.string.home_action_save)) }
      },
      dismissButton = { TextButton(onClick = { showSavePreset = false }) { Text(stringResource(R.string.home_action_cancel)) } },
    )
  }

  if (showPersonas) {
    PersonaManagerDialog(
      personas = personas,
      onDismiss = { showPersonas = false },
      onSelect = { viewModel.selectPersona(it) },
      onSave = { viewModel.savePersona(it) },
      onDelete = { viewModel.deletePersona(it) },
    )
  }

  NexoScaffold(
    title = stringResource(R.string.home_inference_title),
    subtitle = stringResource(R.string.home_inference_subtitle),
    onBack = onBack,
  ) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
      NexoSectionLabel(stringResource(R.string.home_inference_saved_engines))
      NexoActionCard(
        icon = Icons.Rounded.Bookmark,
        title = stringResource(R.string.home_inference_save_current_title),
        subtitle = stringResource(R.string.home_inference_save_current_subtitle),
        onClick = { showSavePreset = true },
        dashed = true,
      )
      presets.forEach { pr ->
        NexoActionCard(
          icon = Icons.Rounded.Bookmark,
          title = pr.name,
          subtitle = listOfNotNull(
            pr.model.takeIf { it.isNotBlank() }?.let { n -> models.firstOrNull { it.name == n }?.let { m -> m.displayName.ifBlank { m.name } } ?: n },
            pr.mmproj.takeIf { it.isNotBlank() }?.let { context.getString(R.string.home_inference_vision) },
            personas.firstOrNull { it.id == pr.personaId }?.name,
            pr.samplerMode.takeIf { it.isNotBlank() },
          ).joinToString(" · ").ifBlank { context.getString(R.string.home_inference_empty) },
          onClick = {
            val missing = mutableListOf<String>()
            if (pr.model.isNotBlank()) {
              if (models.any { it.name == pr.model }) onSelectModel(pr.model) else missing += context.getString(R.string.home_inference_missing_model)
            }
            if (pr.mmproj.isNotBlank() && pr.mmproj !in mmprojFiles) missing += context.getString(R.string.home_inference_vision)
            // BUG-018: una única vía de aplicación (la misma que usa el motor por personaje):
            // visión, rendimiento y muestreo. Así no quedan dos rutas que puedan diverger.
            EngineApply.applyBasics(context, pr)
            mmproj = pr.mmproj
            if (pr.personaId.isNotBlank()) {
              val persona = personas.firstOrNull { it.id == pr.personaId }
              if (persona != null) viewModel.selectPersona(persona) else missing += context.getString(R.string.home_inference_missing_persona)
            }
            note =
              if (missing.isEmpty()) context.getString(R.string.home_inference_preset_applied, pr.name)
              else context.getString(R.string.home_inference_preset_applied_missing, pr.name, missing.joinToString())
          },
          trailing = {
            IconButton(onClick = { presetStore.delete(pr.id); presets = presetStore.all() }) {
              Icon(Icons.Rounded.Delete, stringResource(R.string.home_inference_delete_engine), tint = MaterialTheme.colorScheme.error)
            }
          },
        )
      }

      NexoSectionLabel(stringResource(R.string.home_inference_my_models))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        listOf("todos" to stringResource(R.string.home_inference_filter_all), "gguf" to "GGUF", "litert" to "LITERT").forEach { (k, label) ->
          FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(label) })
        }
      }
      NexoActionCard(
        icon = Icons.Rounded.Download,
        title = stringResource(R.string.home_inference_download_models),
        subtitle = stringResource(R.string.home_inference_download_models_subtitle),
        onClick = onOpenCatalog,
      )
      NexoActionCard(
        icon = Icons.Rounded.Add,
        title = stringResource(R.string.home_inference_add_custom_title),
        subtitle = stringResource(R.string.home_inference_add_custom_subtitle),
        onClick = onAddModel,
        dashed = true,
      )
      val shown =
        models.filter {
          when (filter) {
            "gguf" -> it.isGguf()
            "litert" -> !it.isGguf()
            else -> true
          }
        }
      if (shown.isEmpty()) {
        Text(
          stringResource(R.string.home_inference_no_models),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(8.dp),
        )
      }
      shown.forEach { m ->
        val isSel = m.name == selectedModel
        val modelKind = if (m.isGguf()) "GGUF · llama.cpp" else "LiteRT-LM"
        NexoActionCard(
          icon = Icons.Rounded.Psychology,
          title = m.displayName.ifBlank { m.name },
          subtitle = if (isSel) context.getString(R.string.home_inference_model_in_use, modelKind) else modelKind,
          onClick = { onSelectModel(m.name) },
          selected = isSel,
          trailing =
            if (isSel) {
              { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) }
            } else null,
        )
      }

      if (effectiveModelName != null && !selectedIsGguf) {
        NexoSectionLabel("LiteRT-LM")
        NexoActionCard(
          icon = Icons.Rounded.Speed,
          title = stringResource(R.string.home_inference_speculative_title),
          subtitle =
            when (speculativeSupport) {
              false -> stringResource(R.string.home_inference_speculative_unsupported)
              true -> stringResource(R.string.home_inference_speculative_supported)
              null -> stringResource(R.string.home_inference_speculative_unknown)
            },
          enabled = speculativeSupport != false,
          onClick = {
            speculative = !speculative
            settingsStore.setSpeculativeDecoding(speculative)
          },
          trailing = {
            Switch(
              checked = speculative,
              enabled = speculativeSupport != false,
              onCheckedChange = {
                speculative = it
                settingsStore.setSpeculativeDecoding(it)
              },
            )
          },
        )
      }

      if (selectedIsGguf) {
        NexoSectionLabel(stringResource(R.string.home_inference_vision_section))
        NexoActionCard(
          icon = Icons.Rounded.Add,
          title = stringResource(R.string.home_inference_add_mmproj_title),
          subtitle = stringResource(R.string.home_inference_add_mmproj_subtitle),
          onClick = onAddMmproj,
          dashed = true,
        )
        NexoActionCard(
          icon = Icons.Rounded.RemoveRedEye,
          title = stringResource(R.string.home_inference_no_vision_title),
          subtitle = stringResource(R.string.home_inference_no_vision_subtitle),
          onClick = {
            mmproj = ""
            perfStore.save(perfStore.load().copy(mmproj = ""))
          },
          selected = mmproj.isBlank(),
        )
        mmprojFiles.forEach { f ->
          NexoActionCard(
            icon = Icons.Rounded.RemoveRedEye,
            title = f,
            subtitle = stringResource(R.string.home_inference_mmproj_hint),
            onClick = {
              mmproj = f
              perfStore.save(perfStore.load().copy(mmproj = f))
              note = context.getString(R.string.home_inference_vision_selected)
            },
            selected = f == mmproj,
          )
        }
      }

      NexoSectionLabel(stringResource(R.string.home_inference_my_personas))
      NexoActionCard(
        icon = Icons.Rounded.Person,
        title = personas.firstOrNull { it.isActive }?.name ?: stringResource(R.string.home_inference_add_persona),
        subtitle =
          personas.firstOrNull { it.isActive }?.description?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.home_inference_persona_subtitle),
        onClick = { showPersonas = true },
        selected = personas.any { it.isActive },
      )

      note?.let {
        Spacer(Modifier.height(12.dp))
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
      }
      Spacer(Modifier.height(28.dp))
    }
  }
}
