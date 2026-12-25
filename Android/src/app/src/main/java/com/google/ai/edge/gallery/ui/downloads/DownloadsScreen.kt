package com.google.ai.edge.gallery.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.HfFit
import com.google.ai.edge.gallery.data.downloads.DeviceProfile
import com.google.ai.edge.gallery.data.downloads.DownloadLinkCatalog
import com.google.ai.edge.gallery.data.downloads.DownloadLink
import com.google.ai.edge.gallery.data.downloads.DownloadLinkFormat
import com.google.ai.edge.gallery.data.downloads.DownloadVariant
import com.google.ai.edge.gallery.data.downloads.LinkCategory
import com.google.ai.edge.gallery.data.downloads.LinkKind
import com.google.ai.edge.gallery.data.downloads.LinkState
import com.google.ai.edge.gallery.ui.common.FitBadge
import com.google.ai.edge.gallery.ui.common.fitColor
import com.google.ai.edge.gallery.ui.home.NexoSectionLabel
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel

/**
 * Pestaña «Catálogo» de la app Modelos: modelos recomendados más los enlaces que el usuario añade
 * desde Hugging Face. Cada familia (modelo + proyector) ocupa una sola tarjeta con su selector de
 * cuantización. Solo muestra nombres legibles, tamaños y la etiqueta de ajuste a la RAM: nunca URLs
 * ni rutas.
 *
 * No lleva barra propia: la app Modelos la pinta dentro de su pestaña. Las descargas siguen aunque
 * se cambie de pestaña porque el estado sale de [DownloadsViewModel.links], que es persistente.
 */
@Composable
fun DownloadsCatalog(
  onSearchHf: () -> Unit,
  onOpenInstalledModels: () -> Unit,
  modelManagerViewModel: ModelManagerViewModel,
  modifier: Modifier = Modifier,
  viewModel: DownloadsViewModel = hiltViewModel(),
) {
  val links by viewModel.links.collectAsState()
  val device = viewModel.device
  val context = LocalContext.current

  // Al entrar en la pestaña se reconcilia el disco: lo desinstalado en «Mis modelos» deja de salir
  // como «Instalado» aquí sin necesidad de reiniciar la app.
  LaunchedEffect(Unit) { viewModel.reconcile() }

  // Los modelos que acaban de descargarse se registran en la app aunque nadie esté mirando esta
  // pantalla; al volver a abrirla se reconcilian con la lista de ModelManager.
  val completed = links.filter { it.state == LinkState.COMPLETED }.map { it.id }
  LaunchedEffect(completed) {
    if (completed.isNotEmpty()) modelManagerViewModel.syncDownloadLinks()
  }

  // El proyector se pinta dentro de la tarjeta de su modelo, no como tarjeta suelta.
  val cards = links.filter { it.groupId.isBlank() || it.kind == LinkKind.MODEL }
  val sections =
    listOf(
      LinkCategory.RECOMMENDED to stringResource(R.string.misc2_downloads_section_recommended),
      LinkCategory.ASSISTANT to stringResource(R.string.misc2_downloads_section_assistants),
      LinkCategory.ROLEPLAY to stringResource(R.string.misc2_downloads_section_roleplay),
      LinkCategory.OTHER to stringResource(R.string.misc2_downloads_section_links),
    )

  LazyColumn(
    modifier.fillMaxSize().padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    contentPadding = PaddingValues(bottom = 24.dp),
  ) {
    item {
      Column(Modifier.padding(top = 8.dp)) {
        Text(
          stringResource(
            R.string.misc2_downloads_device_info,
            device.soc,
            DownloadLinkFormat.mb(device.ramBytes),
            DownloadLinkFormat.mb(device.recommendedMaxBytes),
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          stringResource(R.string.misc2_downloads_fit_legend),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp),
        )
        Button(onClick = onSearchHf, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
          Icon(Icons.Rounded.Search, null)
          Text(stringResource(R.string.misc2_downloads_search_hf))
        }
        Text(
          stringResource(R.string.misc2_downloads_quant_help),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 6.dp),
        )
      }
    }

    sections.forEach { (category, title) ->
      val sectionLinks =
        if (category == LinkCategory.OTHER) {
          cards.filter { it.category == category }.sortedByDescending { it.addedAtMs }
        } else {
          cards.filter { it.category == category }
        }
      if (sectionLinks.isNotEmpty()) {
        item(key = "section-${category.name}") {
          Column {
            NexoSectionLabel(title)
            if (category == LinkCategory.RECOMMENDED) {
              Text(
                stringResource(R.string.misc2_downloads_first_model),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
              )
            }
          }
        }
        items(sectionLinks, key = { it.id }) { link ->
          val projectorGroup = device.projectorGroup(link)
          val projector =
            links.firstOrNull { it.groupId == projectorGroup && it.kind == LinkKind.MMPROJ }
          val groupBytes = device.totalBytes(link, links)
          DownloadLinkCard(
            link = link,
            projector = projector,
            device = device,
            groupBytes = groupBytes,
            warning = device.warningFor(context, link, groupBytes),
            onSelectVariant = { viewModel.selectVariant(link, it) },
            isVariantInstalled = { viewModel.isVariantInstalled(link, it) },
            onDownload = { viewModel.download(link) },
            onPause = { viewModel.pause(link) },
            onCancel = { viewModel.cancel(link) },
            onRetry = { viewModel.download(link) },
            onRemove = { viewModel.removeLink(link) },
            partialBytes = viewModel.partialBytes(link),
            onDiscardPartial = { viewModel.discardPartial(link) },
            onOpenInstalled = {
              modelManagerViewModel.syncDownloadLinks()
              onOpenInstalledModels()
            },
            onProjectorAction = { action ->
              projector?.let { p ->
                when (action) {
                  "download", "retry" -> viewModel.download(p)
                  "pause" -> viewModel.pause(p)
                  "cancel" -> viewModel.cancel(p)
                  "delete" -> viewModel.deleteFile(p)
                }
              }
            },
            projectorPartialBytes = projector?.let { viewModel.partialBytes(it) } ?: 0L,
            onDiscardProjectorPartial = { projector?.let { viewModel.discardPartial(it) } },
          )
        }
      }
    }
  }
}

@Composable
private fun DownloadLinkCard(
  link: DownloadLink,
  projector: DownloadLink?,
  device: DeviceProfile,
  groupBytes: Long,
  warning: String?,
  onSelectVariant: (DownloadVariant) -> Unit,
  isVariantInstalled: (DownloadVariant) -> Boolean,
  onDownload: () -> Unit,
  onPause: () -> Unit,
  onCancel: () -> Unit,
  onRetry: () -> Unit,
  onRemove: () -> Unit,
  partialBytes: Long,
  onDiscardPartial: () -> Unit,
  onOpenInstalled: () -> Unit,
  onProjectorAction: (String) -> Unit,
  projectorPartialBytes: Long,
  onDiscardProjectorPartial: () -> Unit,
) {
  val context = LocalContext.current
  val shownLink = DownloadLinkCatalog.localized(context, link)
  val shownProjector = projector?.let { DownloadLinkCatalog.localized(context, it) }
  val extraBytes = projector?.sizeBytes ?: 0L
  val recommended = device.recommendedVariant(link, extraBytes)
  val fit = device.fit(groupBytes)

  Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        DownloadLinkFormat.title(shownLink),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (shownLink.note.isNotBlank()) {
        Text(
          shownLink.note,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          DownloadLinkFormat.size(link.sizeBytes) +
            if (projector != null) stringResource(R.string.misc2_downloads_projector_size, DownloadLinkFormat.size(projector.sizeBytes)) else "",
          style = MaterialTheme.typography.bodySmall,
        )
        if (link.runtimeLabel.isNotBlank()) {
          Text(
            link.runtimeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (link.vision) {
          Text(
            stringResource(R.string.misc2_downloads_vision),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        FitBadge(fit)
        if (link.state == LinkState.COMPLETED) InstalledChip()
      }

      if (link.variants.isNotEmpty()) {
        Text(
          if (recommended == null) {
            stringResource(R.string.misc2_downloads_no_variant_fits)
          } else {
            stringResource(
              R.string.misc2_downloads_recommended,
              recommended.quant,
              DownloadLinkFormat.size(recommended.sizeBytes + extraBytes),
            )
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          link.variants.forEach { variant ->
            val variantFit = device.fit(variant.sizeBytes + extraBytes)
            val selected = variant.fileName == link.fileName
            val installed = isVariantInstalled(variant)
            FilterChip(
              selected = selected,
              onClick = { onSelectVariant(variant) },
              leadingIcon =
                if (installed) {
                  {
                    Icon(
                      Icons.Rounded.Check,
                      contentDescription = stringResource(R.string.misc2_downloads_variant_installed_cd),
                      modifier = Modifier.size(16.dp),
                    )
                  }
                } else null,
              label = {
                Text(
                  "${variant.quant} · ${stringResource(variantFit.labelRes)}",
                  color =
                    if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                    else fitColor(variantFit),
                )
              },
            )
          }
        }
      }

      if (warning != null && link.state != LinkState.COMPLETED) {
        Text(
          "⚠ $warning",
          style = MaterialTheme.typography.bodySmall,
          color = fitColor(fit),
        )
      }
      ProgressOrError(link)
      if (isPartialState(link.state) && partialBytes > 0L) {
        Text(
          stringResource(R.string.misc2_downloads_partial_bytes, DownloadLinkFormat.size(partialBytes)),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      LinkActionButtons(
        state = link.state,
        partialBytes = partialBytes,
        onDownload = onDownload,
        onPause = onPause,
        onCancel = onCancel,
        onRetry = onRetry,
        onDiscardPartial = onDiscardPartial,
        onOpenInstalled = onOpenInstalled,
      )
      if (!link.pinned) TextButton(onClick = onRemove) { Text(stringResource(R.string.misc2_downloads_remove_link)) }

      if (projector != null) {
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text(shownProjector?.label ?: projector.label, style = MaterialTheme.typography.labelLarge)
        val projectorState = stateLabel(projector.state)
        Text(
          "${DownloadLinkFormat.size(projector.sizeBytes)} · $projectorState",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (projector.state == LinkState.COMPLETED) InstalledChip()
        ProgressOrError(projector)
        if (isPartialState(projector.state) && projectorPartialBytes > 0L) {
          Text(
            stringResource(R.string.misc2_downloads_partial_bytes, DownloadLinkFormat.size(projectorPartialBytes)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        LinkActionButtons(
          state = projector.state,
          partialBytes = projectorPartialBytes,
          onDownload = { onProjectorAction("download") },
          onPause = { onProjectorAction("pause") },
          onCancel = { onProjectorAction("cancel") },
          onRetry = { onProjectorAction("retry") },
          onDiscardPartial = onDiscardProjectorPartial,
          onOpenInstalled = null,
        )
      }
    }
  }
}

@Composable
private fun ProgressOrError(link: DownloadLink) {
  if (link.state == LinkState.DOWNLOADING || link.state == LinkState.PAUSED) {
    LinearProgressIndicator(progress = { link.fraction }, modifier = Modifier.fillMaxWidth())
    Text(
      DownloadLinkFormat.progress(link, stringResource(R.string.common_of)),
      style = MaterialTheme.typography.bodySmall,
    )
  }
  if (link.error.isNotBlank()) {
    Text(
      stringResource(R.string.misc2_downloads_error, link.error),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.error,
    )
  }
}

@Composable
private fun LinkActionButtons(
  state: LinkState,
  partialBytes: Long,
  onDownload: () -> Unit,
  onPause: () -> Unit,
  onCancel: () -> Unit,
  onRetry: () -> Unit,
  onDiscardPartial: () -> Unit,
  onOpenInstalled: (() -> Unit)?,
) {
  FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    when (state) {
      LinkState.IDLE -> Button(onClick = onDownload) { Text(stringResource(R.string.misc2_downloads_download)) }
      LinkState.DOWNLOADING -> {
        OutlinedButton(onClick = onPause) { Text(stringResource(R.string.misc2_downloads_pause)) }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.misc2_downloads_cancel)) }
      }
      LinkState.PAUSED -> {
        Button(onClick = onRetry) { Text(stringResource(R.string.misc2_downloads_resume)) }
        if (partialBytes > 0L) {
          TextButton(onClick = onDiscardPartial) {
            Text(stringResource(R.string.misc2_downloads_discard_partial, DownloadLinkFormat.size(partialBytes)))
          }
        }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.misc2_downloads_cancel)) }
      }
      LinkState.FAILED -> {
        Button(onClick = onRetry) { Text(stringResource(R.string.misc2_downloads_retry)) }
        if (partialBytes > 0L) {
          TextButton(onClick = onDiscardPartial) {
            Text(stringResource(R.string.misc2_downloads_discard_partial, DownloadLinkFormat.size(partialBytes)))
          }
        }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.misc2_downloads_cancel)) }
      }
      // Lo descargado no se «usa» desde el catálogo: se gestiona en «Mis modelos».
      LinkState.COMPLETED -> {
        if (onOpenInstalled != null) {
          OutlinedButton(onClick = onOpenInstalled) { Text(stringResource(R.string.misc2_downloads_open_installed)) }
        }
      }
    }
  }
}

/** Distintivo de una tarjeta cuyo archivo ya está en el dispositivo. */
@Composable
private fun InstalledChip() {
  Surface(
    shape = RoundedCornerShape(50),
    color = MaterialTheme.colorScheme.secondaryContainer,
  ) {
    Text(
      stringResource(R.string.misc2_downloads_installed),
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSecondaryContainer,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
    )
  }
}

private fun isPartialState(state: LinkState): Boolean =
  state == LinkState.PAUSED || state == LinkState.FAILED

@Composable
private fun stateLabel(state: LinkState): String =
  when (state) {
    LinkState.IDLE -> stringResource(R.string.misc2_downloads_state_idle)
    LinkState.DOWNLOADING -> stringResource(R.string.misc2_downloads_state_downloading)
    LinkState.PAUSED -> stringResource(R.string.misc2_downloads_state_paused)
    LinkState.FAILED -> stringResource(R.string.misc2_downloads_state_failed)
    LinkState.COMPLETED -> stringResource(R.string.misc2_downloads_state_completed)
  }
