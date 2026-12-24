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

package com.google.ai.edge.gallery.ui.common.modelitem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.downloads.DownloadLinkFormat
import com.google.ai.edge.gallery.data.downloads.ProjectorInfo

/**
 * Diálogo de «Desinstalar»: dice qué se borra, cuánto espacio se libera y qué NO se pierde. Antes
 * solo preguntaba «¿borrar el modelo?» y no quedaba claro si se llevaba por delante los chats.
 *
 * Si el modelo trae proyector de visión, se ofrece borrarlo en el mismo gesto. Cuando lo comparten
 * otros modelos instalados, un motor guardado o es el que usa el motor ahora mismo, no se ofrece:
 * solo se explica por qué se conserva.
 */
@Composable
fun ConfirmDeleteModelDialog(
  model: Model,
  onConfirm: (deleteProjector: Boolean) -> Unit,
  onDismiss: () -> Unit,
  projector: ProjectorInfo? = null,
) {
  val name = model.displayName.ifBlank { model.name }
  var deleteProjector by remember(model, projector) {
    mutableStateOf(projector?.canDelete == true)
  }
  val freedBytes =
    model.sizeInBytes +
      if (deleteProjector && projector?.canDelete == true) projector.sizeBytes else 0L
  val freed = if (freedBytes > 0L) DownloadLinkFormat.size(freedBytes) else ""
  val projectorSize = projector?.let { DownloadLinkFormat.size(it.sizeBytes) } ?: ""

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.common_uninstall_model)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.common_delete_model_files, name))
        if (projector != null && projector.canDelete) {
          Row(
            modifier = Modifier.fillMaxWidth().clickable { deleteProjector = !deleteProjector },
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = deleteProjector,
              onCheckedChange = { deleteProjector = it },
            )
            Column(Modifier.weight(1f)) {
              Text(
                stringResource(R.string.common_also_delete_projector, projectorSize),
                style = MaterialTheme.typography.titleSmall,
              )
              Text(
                stringResource(R.string.common_projector_delete_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else if (projector != null) {
          Text(
            stringResource(R.string.common_projector_kept, projectorSize, projectorReason(projector)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (freed.isNotEmpty()) {
          Text(stringResource(R.string.common_space_freed_approx, freed), style = MaterialTheme.typography.titleSmall)
        }
        Text(
          stringResource(R.string.common_model_delete_keeps_data),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(deleteProjector && projector?.canDelete == true) },
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
      ) {
        Text(if (freed.isEmpty()) stringResource(R.string.common_uninstall) else stringResource(R.string.common_uninstall_with_size, freed))
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

/** Motivo por el que el proyector no se puede borrar con su modelo. */
@Composable
private fun projectorReason(projector: ProjectorInfo): String {
  val sharedReason = stringResource(R.string.common_projector_reason_shared)
  val activeReason = stringResource(R.string.common_projector_reason_active)
  val presetReason = stringResource(R.string.common_projector_reason_preset)
  val reasons = buildList {
    if (projector.sharedWith > 0) {
      add(sharedReason)
    }
    if (projector.activeForEngine) add(activeReason)
    if (projector.usedByPreset) add(presetReason)
  }
  return if (reasons.isEmpty()) stringResource(R.string.common_projector_reason_in_use) else reasons.joinToString(", ") + "."
}
