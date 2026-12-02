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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.downloads.DownloadLinkFormat

/**
 * Diálogo de «Desinstalar»: dice qué se borra, cuánto espacio se libera y qué NO se pierde. Antes
 * solo preguntaba «¿borrar el modelo?» y no quedaba claro si se llevaba por delante los chats.
 */
@Composable
fun ConfirmDeleteModelDialog(model: Model, onConfirm: () -> Unit, onDismiss: () -> Unit) {
  val freed = if (model.sizeInBytes > 0L) DownloadLinkFormat.size(model.sizeInBytes) else ""
  val name = model.displayName.ifBlank { model.name }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Desinstalar modelo") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Se borrarán los archivos de «$name» del teléfono.")
        if (freed.isNotEmpty()) {
          Text("Se liberarán aproximadamente $freed.", style = MaterialTheme.typography.titleSmall)
        }
        Text(
          "Tus chats, personajes y ajustes se conservan. Puedes volver a descargarlo desde el " +
            "catálogo cuando quieras.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
      ) {
        Text(if (freed.isEmpty()) "Desinstalar" else "Desinstalar ($freed)")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}
