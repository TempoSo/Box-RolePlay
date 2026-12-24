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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
      title = { Text("Guardar motor") },
      text = {
        Column {
          Text(
            "Guarda el modelo, la visión, la persona, el muestreo y el rendimiento actuales para volver a ellos con un toque.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = presetName, onValueChange = { presetName = it },
            placeholder = { Text("p. ej., Rápido para el móvil") }, singleLine = true,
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
        ) { Text("Guardar") }
      },
      dismissButton = { TextButton(onClick = { showSavePreset = false }) { Text("Cancelar") } },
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
    title = "Configuración de inferencia",
    subtitle = "Elige el modelo, la visión y tu persona para todos los chats",
    onBack = onBack,
  ) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
      NexoSectionLabel("Motores guardados")
      NexoActionCard(
        icon = Icons.Rounded.Bookmark,
        title = "Guardar combinación actual",
        subtitle = "Modelo, visión, persona, muestreo y rendimiento en un perfil",
        onClick = { showSavePreset = true },
        dashed = true,
      )
      presets.forEach { pr ->
        NexoActionCard(
          icon = Icons.Rounded.Bookmark,
          title = pr.name,
          subtitle = listOfNotNull(
            pr.model.takeIf { it.isNotBlank() }?.let { n -> models.firstOrNull { it.name == n }?.let { m -> m.displayName.ifBlank { m.name } } ?: n },
            pr.mmproj.takeIf { it.isNotBlank() }?.let { "visión" },
            personas.firstOrNull { it.id == pr.personaId }?.name,
            pr.samplerMode.takeIf { it.isNotBlank() },
          ).joinToString(" · ").ifBlank { "Vacío" },
          onClick = {
            val missing = mutableListOf<String>()
            if (pr.model.isNotBlank()) {
              if (models.any { it.name == pr.model }) onSelectModel(pr.model) else missing += "modelo"
            }
            if (pr.mmproj.isNotBlank() && pr.mmproj !in mmprojFiles) missing += "visión"
            // BUG-018: una única vía de aplicación (la misma que usa el motor por personaje):
            // visión, rendimiento y muestreo. Así no quedan dos rutas que puedan diverger.
            EngineApply.applyBasics(context, pr)
            mmproj = pr.mmproj
            if (pr.personaId.isNotBlank()) {
              val persona = personas.firstOrNull { it.id == pr.personaId }
              if (persona != null) viewModel.selectPersona(persona) else missing += "persona"
            }
            note = "Motor «${pr.name}» aplicado" + if (missing.isEmpty()) "" else " (no se encontró: ${missing.joinToString()})"
          },
          trailing = {
            IconButton(onClick = { presetStore.delete(pr.id); presets = presetStore.all() }) {
              Icon(Icons.Rounded.Delete, "Borrar motor", tint = MaterialTheme.colorScheme.error)
            }
          },
        )
      }

      NexoSectionLabel("Mis modelos")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        listOf("todos" to "TODOS", "gguf" to "GGUF", "litert" to "LITERT").forEach { (k, label) ->
          FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(label) })
        }
      }
      NexoActionCard(
        icon = Icons.Rounded.Download,
        title = "Descargar modelos",
        subtitle = "Abre el catálogo de Modelos: recomendados, ajuste a tu RAM y Hugging Face",
        onClick = onOpenCatalog,
      )
      NexoActionCard(
        icon = Icons.Rounded.Add,
        title = "Añadir modelo personalizado",
        subtitle = "Importa un archivo .gguf o .litertlm de tu teléfono",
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
          "No hay modelos descargados o importados con este filtro.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(8.dp),
        )
      }
      shown.forEach { m ->
        val isSel = m.name == selectedModel
        NexoActionCard(
          icon = Icons.Rounded.Psychology,
          title = m.displayName.ifBlank { m.name },
          subtitle = (if (m.isGguf()) "GGUF · llama.cpp" else "LiteRT-LM") + (if (isSel) " · en uso" else ""),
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
          title = "Decodificación especulativa",
          subtitle =
            when (speculativeSupport) {
              false -> "El modelo seleccionado no la soporta; el interruptor no tendrá efecto."
              true -> "Este modelo sí la soporta. Se aplica al volver a cargar el modelo."
              null -> "Acelera la respuesta si el modelo la soporta. Se comprueba al cargar el modelo."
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
        NexoSectionLabel("Visión LLM (solo GGUF)")
        NexoActionCard(
          icon = Icons.Rounded.Add,
          title = "Añadir proyector de visión (mmproj)",
          subtitle = "Abre Modelos → Mis modelos para importar, elegir o borrar proyectores",
          onClick = onAddMmproj,
          dashed = true,
        )
        NexoActionCard(
          icon = Icons.Rounded.RemoveRedEye,
          title = "Sin visión",
          subtitle = "El modelo solo lee texto",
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
            subtitle = "Debe ser de la misma familia y tamaño que el modelo",
            onClick = {
              mmproj = f
              perfStore.save(perfStore.load().copy(mmproj = f))
              note = "Visión elegida. Vuelve a cargar el modelo para aplicarla."
            },
            selected = f == mmproj,
          )
        }
      }

      NexoSectionLabel("Mis personas")
      NexoActionCard(
        icon = Icons.Rounded.Person,
        title = personas.firstOrNull { it.isActive }?.name ?: "Añadir persona",
        subtitle =
          personas.firstOrNull { it.isActive }?.description?.takeIf { it.isNotBlank() }
            ?: "Tu perfil en el chat: añade, edita o cambia de persona",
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
