package com.google.ai.edge.gallery.ui.roleplay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.MemoryPromptBuilder
import com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore
import com.google.ai.edge.gallery.data.local.entities.CharacterMemory
import com.google.ai.edge.gallery.data.local.entities.RoleplayCharacter
import com.google.ai.edge.gallery.ui.memory.MemoryCard

/**
 * Memoria a largo plazo de un personaje: recuerdos (por ejemplo, resúmenes de charlas anteriores)
 * que se añaden al prompt cuando abres un chat nuevo con él.
 */
@Composable
fun MemoryDialog(
    character: RoleplayCharacter,
    viewModel: RoleplayViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { RoleplaySettingsStore(context) }
    val memories by remember(character.id) { viewModel.memories(character.id) }.collectAsState(emptyList())
    var enabled by remember { mutableStateOf(store.memoryEnabled(character.id)) }
    var maxText by remember { mutableStateOf(store.memoryMaxInjections().toString()) }
    var editing by remember { mutableStateOf<CharacterMemory?>(null) }
    var editText by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rp_memory_of, character.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.rp_memory_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.rp_memory_enable), Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = {
                        enabled = it
                        store.setMemoryEnabled(character.id, it)
                    })
                }
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { t ->
                        maxText = t
                        t.toIntOrNull()?.let { store.setMemoryMaxInjections(it) }
                    },
                    label = { Text(stringResource(R.string.rp_memory_max_injections)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { editText = ""; editing = CharacterMemory(characterId = character.id, content = "") }) {
                    Text(stringResource(R.string.rp_add_memory))
                }
                if (memories.isEmpty()) {
                    Text(stringResource(R.string.rp_no_memories), style = MaterialTheme.typography.bodySmall)
                }
                memories.forEach { m ->
                    MemoryCard(
                        memory = m,
                        onEdit = { editText = m.content; editing = m },
                        onDelete = { viewModel.deleteMemory(m) },
                    )
                }
                if (memories.isNotEmpty()) {
                    TextButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.rp_clear_all_memories)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.rp_done)) } },
    )

    editing?.let { target ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (target.content.isEmpty()) stringResource(R.string.rp_new_memory) else stringResource(R.string.rp_edit_memory)) },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 12,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveMemory(target.copy(content = editText))
                    editing = null
                }) { Text(stringResource(R.string.rp_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.rp_cancel)) } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.rp_confirm_clear_memories_title)) },
            text = { Text(stringResource(R.string.rp_confirm_clear_memories_body, character.name)) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearMemories(character.id); confirmClear = false }) { Text(stringResource(R.string.rp_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.rp_cancel)) } },
        )
    }
}
