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

package com.google.ai.edge.gallery.ui.common

// import androidx.compose.ui.tooling.preview.Preview
// import com.google.ai.edge.gallery.ui.preview.PreviewModelManagerViewModel
// import com.google.ai.edge.gallery.ui.preview.TASK_TEST1
// import com.google.ai.edge.gallery.ui.theme.GalleryTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.RuntimeType
import com.google.ai.edge.gallery.data.ModelText
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.TaskText
import com.google.ai.edge.gallery.ui.common.modelitem.StatusIcon
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.theme.labelSmallNarrow

@Composable
fun ModelPicker(
  task: Task,
  currentModel: Model,
  modelManagerViewModel: ModelManagerViewModel,
  onModelSelected: (Model) -> Unit,
) {
  val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()

  // Solo los modelos que ya están en el móvil (descargados o importados). Antes se listaba el
  // catálogo entero del chat y, al tocar uno sin descargar, la pantalla se quedaba en «Download».
  // Desde el chat no se descarga nada: eso vive en Apps → Modelos.
  val installed =
    task.models.filter {
      modelManagerUiState.modelDownloadStatus[it.name]?.status == ModelDownloadStatusType.SUCCEEDED
    }
  // El modelo en uso se enseña siempre, aunque su estado aún no haya llegado, para no dejar la
  // hoja vacía ni marcar como activo uno que no lo es.
  val models =
    if (installed.any { it.name == currentModel.name }) installed else installed + currentModel

  Column(modifier = Modifier.padding(bottom = 8.dp)) {
    // Title
    Row(
      modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        task.icon ?: ImageVector.vectorResource(task.iconVectorResourceId!!),
        tint = getTaskIconColor(task = task),
        modifier = Modifier.size(16.dp),
        contentDescription = null,
      )
      Text(
        stringResource(R.string.common_models_of, TaskText.label(task)),
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleMedium,
        color = getTaskIconColor(task = task),
      )
    }

    // Model list.
    for (model in models) {
      // La marca es la del modelo que se está usando en este chat, no la del último modelo global
      // elegido en otra pantalla (antes podían no coincidir y la ✓ salía en otra fila).
      val selected = model.name == currentModel.name
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier =
          Modifier.fillMaxWidth()
            .clickable { onModelSelected(model) }
            .background(
              if (selected) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
      ) {
        Spacer(modifier = Modifier.width(24.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            ModelText.displayName(LocalContext.current, model),
            style = MaterialTheme.typography.bodyMedium,
          )
          if (model.runtimeType != RuntimeType.AICORE) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              StatusIcon(
                task = task,
                model = model,
                downloadStatus = modelManagerUiState.modelDownloadStatus[model.name],
              )
              Text(
                if (model.localFileRelativeDirPathOverride.isEmpty()) {
                  model.sizeInBytes.humanReadableSize()
                } else {
                  "{ext_file_dir}/${model.localFileRelativeDirPathOverride}"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = labelSmallNarrow.copy(lineHeight = 10.sp),
              )
            }
          }
        }
        if (selected) {
          Icon(
            Icons.Filled.CheckCircle,
            modifier = Modifier.size(16.dp),
            contentDescription = stringResource(R.string.cd_selected_icon),
          )
        }
      }
    }

    Text(
      stringResource(R.string.common_model_picker_hint),
      modifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }

}

// @Preview(showBackground = true)
// @Composable
// fun ModelPickerPreview() {
//   val context = LocalContext.current

//   GalleryTheme {
//     ModelPicker(
//       task = TASK_TEST1,
//       modelManagerViewModel = PreviewModelManagerViewModel(context = context),
//       onModelSelected = {},
//     )
//   }
// }
