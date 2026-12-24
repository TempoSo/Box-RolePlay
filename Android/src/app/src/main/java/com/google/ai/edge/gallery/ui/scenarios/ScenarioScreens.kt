package com.google.ai.edge.gallery.ui.scenarios

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.Scenario
import com.google.ai.edge.gallery.data.characters.SceneLanguage
import com.google.ai.edge.gallery.data.characters.RoleplayModelResolver
import com.google.ai.edge.gallery.data.characters.toStringList
import kotlin.math.roundToInt
import com.google.ai.edge.gallery.ui.common.TagChips
import com.google.ai.edge.gallery.ui.home.NexoActionCard
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import com.google.ai.edge.gallery.ui.home.NexoSectionLabel

/** Lista de escenas: buscar, crear, editar, borrar y empezar una. */
@Composable
fun ScenariosScreen(
    onBack: () -> Unit,
    availableModels: List<String>,
    defaultModel: String?,
    onEdit: (String) -> Unit,
    onOpenChat: (modelName: String, conversationId: String) -> Unit,
    onNeedModel: () -> Unit,
    viewModel: ScenariosViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scenarios by viewModel.scenarios.collectAsState()
    val characters by viewModel.characters.collectAsState()
    val message by viewModel.message.collectAsState()
    var query by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<Scenario?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(message) { message?.let { note = it; viewModel.clearMessage() } }

    val shown = scenarios.filter {
        query.isBlank() || it.name.contains(query, true) || it.prompt.contains(query, true) ||
            it.tags.any { t -> t.contains(query, true) }
    }

    NexoScaffold(
        title = stringResource(R.string.misc1_scenarios_title),
        subtitle = stringResource(R.string.misc1_scenarios_subtitle),
        onBack = onBack,
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.misc1_scenarios_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            note?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            NexoSectionLabel(stringResource(R.string.misc1_scenarios_all_count, scenarios.size))
            NexoActionCard(
                icon = Icons.Rounded.Add,
                title = stringResource(R.string.misc1_create_scenario),
                subtitle = stringResource(R.string.misc1_create_scenario_sub),
                onClick = { onEdit("new") },
                dashed = true,
            )
            shown.forEach { s ->
                val names = characters.filter { it.id in s.participantIds }.map { it.name }
                NexoActionCard(
                    icon = Icons.Rounded.Groups,
                    title = s.name.ifBlank { context.getString(R.string.misc1_unnamed_scene) },
                    subtitle = (s.prompt.ifBlank { context.getString(R.string.misc1_no_description) }) +
                        "\n" + (if (names.isEmpty()) context.getString(R.string.misc1_no_characters) else names.joinToString(", ")) +
                        (if (s.tags.isNotEmpty()) "  ·  " + s.tags.joinToString(" ") { "#$it" } else ""),
                    onClick = {
                        val model = RoleplayModelResolver.resolve(characterModel = null, defaultModel = defaultModel, available = availableModels)
                        if (model == null) onNeedModel()
                        else viewModel.startScene(s, model) { convId -> onOpenChat(model, convId) }
                    },
                    trailing = {
                        Row {
                            IconButton(onClick = { onEdit(s.id) }) {
                                Icon(Icons.Rounded.Edit, stringResource(R.string.misc1_edit))
                            }
                            IconButton(onClick = { toDelete = s }) {
                                Icon(Icons.Rounded.Delete, stringResource(R.string.misc1_delete))
                            }
                        }
                    },
                )
            }
            if (scenarios.isEmpty()) {
                Text(
                    stringResource(R.string.misc1_scenarios_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
            androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 24.dp))
        }
    }

    toDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = {
                Text(
                    stringResource(
                        R.string.misc1_delete_scene_title,
                        s.name.ifBlank { context.getString(R.string.misc1_scene_default_name) },
                    )
                )
            },
            text = { Text(stringResource(R.string.misc1_delete_scene_body)) },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(s.id); toDelete = null }) {
                    Text(stringResource(R.string.misc1_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) {
                    Text(stringResource(R.string.misc1_cancel))
                }
            },
        )
    }
}

/** Crear o editar una escena ("new" = nueva). */
@Composable
fun ScenarioEditorScreen(
    scenarioId: String,
    onBack: () -> Unit,
    viewModel: ScenariosViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val characters by viewModel.characters.collectAsState()
    val scenarios by viewModel.scenarios.collectAsState()
    // BUG-006: etiquetas ya usadas en otras escenas y en personajes de la biblioteca.
    val tagSuggestions =
        remember(scenarios, characters) {
            TagChips.collect(scenarios.flatMap { it.tags }, characters.flatMap { it.tagsJson.toStringList() })
        }
    val existing = remember(scenarioId) { if (scenarioId == "new") null else viewModel.get(scenarioId) }
    val personas by viewModel.personas.collectAsState()
    val activePersona by viewModel.activePersona.collectAsState()
    val hasPersona = activePersona != null
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var prompt by remember { mutableStateOf(existing?.prompt ?: "") }
    var tagText by remember { mutableStateOf(existing?.tags?.joinToString(", ") ?: "") }
    var narrator by remember { mutableStateOf(existing?.narrator ?: true) }
    var usePersona by remember(hasPersona) { mutableStateOf(hasPersona && (existing?.usePersona ?: true)) }
    var muted by remember { mutableStateOf(existing?.mutedParticipantIds?.toSet() ?: emptySet()) }
    var talkativeness by remember { mutableStateOf(existing?.talkativeness ?: emptyMap()) }
    var replyToUser by remember { mutableStateOf(existing?.replyToUser ?: true) }
    var language by remember { mutableStateOf(existing?.language ?: SceneLanguage.AUTO) }
    var groupTurns by remember { mutableStateOf(existing?.groupTurns ?: 1) }
    var participants by remember { mutableStateOf(existing?.participantIds ?: emptyList()) }
    var showPicker by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf(false) }

    NexoScaffold(
        title =
            if (existing == null) stringResource(R.string.misc1_new_roleplay_title)
            else stringResource(R.string.misc1_edit_roleplay_title),
        subtitle = stringResource(R.string.misc1_roleplay_editor_subtitle),
        onBack = onBack,
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NexoSectionLabel(stringResource(R.string.misc1_roleplay_name_label))
                OutlinedTextField(
                    value = name, onValueChange = { name = it; nameError = false },
                    placeholder = { Text(stringResource(R.string.misc1_roleplay_name_placeholder)) },
                    isError = nameError, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                NexoSectionLabel(stringResource(R.string.misc1_scene_prompt_label))
                OutlinedTextField(
                    value = prompt, onValueChange = { prompt = it },
                    placeholder = { Text(stringResource(R.string.misc1_scene_prompt_placeholder)) },
                    minLines = 5, modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.misc1_scene_prompt_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                NexoSectionLabel(stringResource(R.string.misc1_tags_label))
                Text(
                    stringResource(R.string.misc1_tags_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TagChips(suggestions = tagSuggestions, value = tagText, onValueChange = { tagText = it })
                OutlinedTextField(
                    value = tagText, onValueChange = { tagText = it },
                    placeholder = { Text(stringResource(R.string.misc1_tags_placeholder)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )

                NexoSectionLabel(stringResource(R.string.misc1_participants_count, participants.size))
                NexoActionCard(
                    icon = Icons.Rounded.Groups,
                    title =
                        if (participants.isEmpty()) stringResource(R.string.misc1_choose_characters)
                        else stringResource(R.string.misc1_change_characters),
                    subtitle = if (participants.isEmpty()) stringResource(R.string.misc1_add_character_hint)
                    else characters.filter { it.id in participants }.joinToString(", ") {
                        val mute = if (it.id in muted) "🔇 " else ""
                        val weight = talkativeness[it.id] ?: 50
                        mute + it.name + if (weight != 50) context.getString(R.string.misc1_weight_percent, weight) else ""
                    },
                    onClick = { showPicker = true },
                    dashed = participants.isEmpty(),
                )

                NexoSectionLabel(stringResource(R.string.misc1_scene_options_label))
                NexoActionCard(
                    icon = Icons.Rounded.PlayArrow,
                    title = stringResource(R.string.misc1_narrator_title),
                    subtitle = stringResource(R.string.misc1_narrator_subtitle),
                    onClick = { narrator = !narrator },
                    trailing = { Switch(checked = narrator, onCheckedChange = { narrator = it }) },
                )
                NexoActionCard(
                    icon = Icons.Rounded.PlayArrow,
                    title = stringResource(R.string.misc1_persona_title),
                    subtitle =
                        when {
                            personas.isEmpty() ->
                                stringResource(R.string.misc1_persona_none)
                            !hasPersona ->
                                stringResource(R.string.misc1_persona_inactive)
                            else ->
                                stringResource(R.string.misc1_persona_off)
                        },
                    onClick = { if (hasPersona) usePersona = !usePersona },
                    enabled = hasPersona,
                    trailing = {
                        Switch(
                            checked = usePersona,
                            enabled = hasPersona,
                            onCheckedChange = { if (hasPersona) usePersona = it },
                        )
                    },
                )
                NexoActionCard(
                    icon = Icons.Rounded.PlayArrow,
                    title = stringResource(R.string.misc1_model_replies_title),
                    subtitle = stringResource(R.string.misc1_model_replies_subtitle),
                    onClick = { replyToUser = !replyToUser },
                    trailing = { Switch(checked = replyToUser, onCheckedChange = { replyToUser = it }) },
                )
                NexoSectionLabel(stringResource(R.string.misc1_scene_language_label))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SceneLanguage.choices.forEach { code ->
                        FilterChip(
                            selected = language == code,
                            onClick = { language = code },
                            label = {
                                Text(
                                    SceneLanguage.labelRes(code)?.let { stringResource(it) } ?: code
                                )
                            },
                        )
                    }
                }
                Text(
                    stringResource(R.string.misc1_scene_language_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NexoSectionLabel(stringResource(R.string.misc1_group_turns_label))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..3).forEach { n ->
                        FilterChip(
                            selected = groupTurns == n,
                            onClick = { groupTurns = n },
                            label = { Text("$n") },
                        )
                    }
                }
                Text(
                    stringResource(R.string.misc1_group_turns_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.misc1_ooc_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.misc1_cancel))
                }
                Button(
                    onClick = {
                        if (name.isBlank()) { nameError = true; return@Button }
                        viewModel.save(
                            Scenario(
                                id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                                name = name.trim(),
                                prompt = prompt.trim(),
                                tags = tagText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                participantIds = participants,
                                mutedParticipantIds = muted.filter { it in participants },
                                talkativeness =
                                  talkativeness
                                    .filterKeys { it in participants }
                                    .filterValues { it != 50 }
                                    .mapValues { it.value.coerceIn(0, 100) },
                                narrator = narrator,
                                usePersona = usePersona && hasPersona,
                                replyToUser = replyToUser,
                                language = language,
                                groupTurns = groupTurns.coerceIn(0, 3),
                            )
                        )
                        onBack()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.misc1_save)) }
            }
        }
    }

    if (showPicker) {
        var picked by remember { mutableStateOf(participants.toSet()) }
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(stringResource(R.string.misc1_select_characters_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (characters.isEmpty()) {
                        Text(stringResource(R.string.misc1_no_characters_yet))
                    } else {
                        Text(
                            stringResource(R.string.misc1_talkativeness_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    characters.forEach { c ->
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = c.id in picked,
                                    onCheckedChange = { on ->
                                        picked = if (on) picked + c.id else picked - c.id
                                        if (!on) {
                                            muted = muted - c.id
                                            talkativeness = talkativeness - c.id
                                        }
                                    },
                                )
                                Text(c.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (c.id in picked) {
                                    IconButton(onClick = { muted = if (c.id in muted) muted - c.id else muted + c.id }) {
                                        Icon(
                                            imageVector = if (c.id in muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                            contentDescription =
                                                if (c.id in muted) stringResource(R.string.misc1_unmute_character, c.name)
                                                else stringResource(R.string.misc1_mute_character, c.name),
                                        )
                                    }
                                }
                            }
                            if (c.id in picked) {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 48.dp, end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.misc1_talkativeness_label), style = MaterialTheme.typography.labelSmall)
                                    Slider(
                                        value = (talkativeness[c.id] ?: 50).toFloat(),
                                        onValueChange = { v ->
                                            talkativeness =
                                                talkativeness + (c.id to v.roundToInt().coerceIn(0, 100))
                                        },
                                        valueRange = 0f..100f,
                                        steps = 9,
                                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                                    )
                                    Text(
                                        stringResource(R.string.misc1_percent, talkativeness[c.id] ?: 50),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    participants = characters.map { it.id }.filter { it in picked }
                    muted = muted.filter { it in picked }.toSet()
                    talkativeness = talkativeness.filterKeys { it in picked }
                    showPicker = false
                }) { Text(stringResource(R.string.misc1_done)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.misc1_cancel))
                }
            },
        )
    }
}
