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

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatus
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.RuntimeType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.DownloadAndTryButton
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel

/**
 * Fila de acciones de un modelo. En «Mis modelos» (cuando llegan [onTryModel] y [onEditModel]) los
 * modelos ya están instalados, así que solo se ofrecen «Probar» y «Editar»; en el resto de listas se
 * mantiene el botón de descarga/usar de siempre.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun DownloadModelPanel(
  model: Model,
  task: Task?,
  modelManagerViewModel: ModelManagerViewModel,
  downloadStatus: ModelDownloadStatus?,
  isExpanded: Boolean,
  sharedTransitionScope: SharedTransitionScope,
  animatedVisibilityScope: AnimatedVisibilityScope,
  onTryItClicked: () -> Unit,
  modifier: Modifier = Modifier,
  onTryModel: (() -> Unit)? = null,
  onEditModel: (() -> Unit)? = null,
) {
  val downloadSucceeded = downloadStatus?.status == ModelDownloadStatusType.SUCCEEDED
  with(sharedTransitionScope) {
    Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (onTryModel != null && downloadSucceeded) {
        // «Probar»: fija el modelo como predeterminado de inferencia (no abre un chat).
        Button(
          onClick = onTryModel,
          modifier = Modifier.height(42.dp).weight(1f),
          contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null)
          if (isExpanded) {
            Text(
              stringResource(R.string.common_try_model),
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(start = 6.dp),
            )
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (onEditModel != null) {
          // «Editar»: capacidades (imagen, audio, pensamiento, Mobile Actions) y motor.
          OutlinedButton(
            onClick = onEditModel,
            modifier = Modifier.height(42.dp).weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp),
          ) {
            Icon(Icons.Rounded.Edit, contentDescription = null)
            if (isExpanded) {
              Text(
                stringResource(R.string.edit),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
              )
            }
          }
        }
      } else {
        fun isDownloadButtonEnabled(downloadStatus: ModelDownloadStatus?, model: Model): Boolean {
          val downloadFailed = downloadStatus?.status == ModelDownloadStatusType.FAILED
          val isLitertLm = model.runtimeType == RuntimeType.LITERT_LM
          return !downloadFailed || isLitertLm
        }

        DownloadAndTryButton(
          task = task,
          model = model,
          downloadStatus = downloadStatus,
          enabled = isDownloadButtonEnabled(downloadStatus, model),
          modelManagerViewModel = modelManagerViewModel,
          onClicked = onTryItClicked,
          compact = !isExpanded,
          modifier =
            Modifier.sharedElement(
              sharedContentState = rememberSharedContentState(key = "download_button"),
              animatedVisibilityScope = animatedVisibilityScope,
            ),
          modifierWhenExpanded = Modifier.weight(1f),
        )
      }
    }
  }
}
