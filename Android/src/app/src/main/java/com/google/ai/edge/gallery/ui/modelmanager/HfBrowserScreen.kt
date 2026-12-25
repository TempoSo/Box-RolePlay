package com.google.ai.edge.gallery.ui.modelmanager

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.google.ai.edge.gallery.data.characters.HfApi
import com.google.ai.edge.gallery.data.characters.HfFileKind
import com.google.ai.edge.gallery.data.downloads.DownloadLink
import com.google.ai.edge.gallery.data.downloads.DownloadLinkCatalog
import com.google.ai.edge.gallery.data.downloads.DownloadLinkStore
import com.google.ai.edge.gallery.data.downloads.LinkKind
import com.google.ai.edge.gallery.data.downloads.LinkState
import com.google.ai.edge.gallery.data.characters.HfFit
import com.google.ai.edge.gallery.ui.common.FitBadge
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import com.google.ai.edge.gallery.ui.home.NexoSectionLabel

private fun fmtSize(b: Long): String =
  when {
    b <= 0 -> "?"
    b >= 1L shl 30 -> String.format(java.util.Locale.US, "%.2f GB", b / (1L shl 30).toDouble())
    else -> "${b / (1L shl 20)} MB"
  }

private fun fmtCount(n: Long): String =
  when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format(java.util.Locale.US, "%.1fk", n / 1_000.0)
    else -> "$n"
  }

/** Buscar en Hugging Face (o pegar "usuario/repo" / un enlace), ver archivos y descargar. */
@Composable
fun HfBrowserScreen(
  onBack: () -> Unit,
  onModelReady: (fileName: String, size: Long, supportImage: Boolean) -> Unit,
  /** [start] = true para «Descargar» (registra y arranca); false para «Añadir a Descargas». */
  onAddLink: (link: DownloadLink, start: Boolean) -> Unit,
  onCancelLink: (DownloadLink) -> Unit,
  viewModel: HfBrowserViewModel = hiltViewModel(),
) {
  val localContext = LocalContext.current
  val loading by viewModel.loading.collectAsState()
  val results by viewModel.results.collectAsState()
  val repo by viewModel.repo.collectAsState()
  val files by viewModel.files.collectAsState()
  val message by viewModel.message.collectAsState()
  // Un único origen de verdad: el mismo estado que muestra «Descargas».
  val links by DownloadLinkStore.links.collectAsState()
  var query by remember { mutableStateOf("") }
  // BUG-046: elección de Visión por archivo; Gemma 3/4 viene marcado por defecto.
  val visionChoices = remember { mutableStateMapOf<String, Boolean>() }

  // Registrar el modelo al terminar aunque el usuario no visite «Descargas».
  val finished = links.filter { it.id.startsWith("hf:") && it.state == LinkState.COMPLETED }
  LaunchedEffect(finished.map { "${it.id}:${it.state}" }) {
    finished.forEach { link ->
      if (link.kind == LinkKind.MODEL) onModelReady(link.fileName, link.sizeBytes, link.vision)
    }
  }

  fun linkFor(f: com.google.ai.edge.gallery.data.characters.HfFile, kind: HfFileKind, vision: Boolean) =
    DownloadLinkCatalog.fromHfFile(
      repoId = repo.orEmpty(),
      path = f.path,
      sizeBytes = f.size,
      kind = if (kind == HfFileKind.MMPROJ) LinkKind.MMPROJ else LinkKind.MODEL,
      vision = vision,
      context = localContext,
    )

  NexoScaffold(
    title = "Hugging Face",
    subtitle = repo ?: stringResource(R.string.misc1_hf_subtitle),
    onBack = { if (repo != null) viewModel.closeRepo() else onBack() },
  ) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
      if (repo == null) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text(stringResource(R.string.misc1_hf_search_placeholder)) },
          leadingIcon = { Icon(Icons.Rounded.Search, null) },
          trailingIcon = {
            IconButton(enabled = query.isNotBlank() && !loading, onClick = { viewModel.searchOrOpen(query) }) {
              Icon(Icons.Rounded.Search, stringResource(R.string.misc1_search))
            }
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
      }
      message?.let {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
          TextButton(onClick = { viewModel.clearMessage() }) {
            Text(stringResource(R.string.misc1_understood))
          }
        }
      }
      if (loading) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
      }
      LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (repo == null) {
          items(results, key = { it.id }) { r ->
            Card(Modifier.fillMaxWidth().clickable { viewModel.openRepo(r.id) }) {
              Column(Modifier.padding(12.dp)) {
                Text(r.id, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(
                  "↓ ${fmtCount(r.downloads)}   ♥ ${fmtCount(r.likes)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          item {
            NexoSectionLabel(stringResource(R.string.misc1_files))
            Text(
              stringResource(R.string.misc1_hf_ram_note, fmtSize(viewModel.ramBytes)),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          items(files, key = { it.path }) { f ->
            val kind = HfApi.kind(f)
            val linkId = "hf:${repo.orEmpty()}:${f.path}"
            val link =
              links.firstOrNull { it.id == linkId }
                ?: links.firstOrNull { it.id.startsWith("hf:") && it.fileName == HfApi.safeFileName(f.path) }
            val fit = HfApi.fit(f.size, viewModel.ramBytes)
            val useVision = visionChoices[f.path] ?: HfApi.likelyVision(f.name)
            val downloading = link?.state == LinkState.DOWNLOADING
            Card(Modifier.fillMaxWidth()) {
              Column(Modifier.padding(12.dp)) {
                Text(f.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    listOfNotNull(
                      fmtSize(f.size),
                      HfApi.quant(f.name),
                      when (kind) {
                        HfFileKind.MMPROJ -> stringResource(R.string.misc1_kind_vision)
                        HfFileKind.SPLIT -> stringResource(R.string.misc1_kind_split)
                        else -> null
                      },
                      // BUG-020/BUG-028: la etiqueta de holgura se pinta aparte, con su color.
                    ).joinToString(" · "),
                    Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (!downloading) {
                    Button(
                      enabled = kind != HfFileKind.SPLIT && repo != null,
                      onClick = {
                        if (viewModel.warnIfSplit(f)) return@Button
                        onAddLink(linkFor(f, kind, useVision), true)
                      },
                    ) {
                      Icon(Icons.Rounded.Download, null)
                      Text(" " + stringResource(R.string.misc1_download))
                    }
                  } else {
                    TextButton(onClick = { link?.let(onCancelLink) }) {
                      Text(stringResource(R.string.misc1_cancel))
                    }
                  }
                }
                if (kind == HfFileKind.MODEL) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                      checked = useVision,
                      onCheckedChange = { visionChoices[f.path] = it },
                    )
                    Text(
                      stringResource(R.string.misc1_use_vision_too),
                      style = MaterialTheme.typography.bodySmall,
                    )
                  }
                }
                TextButton(
                  enabled = !downloading && kind != HfFileKind.SPLIT && repo != null,
                  onClick = { onAddLink(linkFor(f, kind, useVision), false) },
                ) { Text(stringResource(R.string.misc1_add_to_downloads)) }
                // BUG-028: hueco propio y separación fija bajo los metadatos. Nunca se pega al
                // texto ni se recorta contra el botón, y conserva el color de BUG-020.
                if (fit != HfFit.UNKNOWN && kind == HfFileKind.MODEL) {
                  // Misma pastilla de color que en Descargas (ver ui/common/FitLabel.kt).
                  FitBadge(fit, modifier = Modifier.padding(top = 4.dp))
                }
                if (downloading && link != null) {
                  val frac =
                    if (link.sizeBytes > 0) (link.receivedBytes.toFloat() / link.sizeBytes).coerceIn(0f, 1f) else 0f
                  LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                  Text(
                    stringResource(
                      R.string.misc1_progress_of,
                      fmtSize(link.receivedBytes),
                      fmtSize(link.sizeBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                  )
                }
              }
            }
          }
          item {
            Text(
              stringResource(R.string.misc1_hf_help),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(vertical = 8.dp),
            )
          }
        }
      }
    }
  }
}
