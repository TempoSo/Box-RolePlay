package com.google.ai.edge.gallery.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.asr.AsrModelInfo
import com.google.ai.edge.gallery.asr.AsrModelKind
import com.google.ai.edge.gallery.asr.AsrModels
import com.google.ai.edge.gallery.asr.AsrPresets
import com.google.ai.edge.gallery.asr.SherpaOffline
import com.google.ai.edge.gallery.asr.SherpaStreamingDictation
import com.google.ai.edge.gallery.asr.SttModels

/**
 * Sección de dictado local dentro de «Voz»: modelos instalados (Kroko en streaming y Parakeet por
 * turnos), descarga y activación. Hay un modelo activo por familia, porque cada motor solo puede
 * cargar la suya. El reconocimiento del sistema sigue disponible como respaldo sin modelo.
 */
@Composable
fun AsrSettingsSection() {
  val context = LocalContext.current
  var refresh by remember { mutableIntStateOf(0) }
  var enabled by remember { mutableStateOf(AsrModels.enabled(context)) }
  var showDownload by remember { mutableStateOf(false) }
  var toDelete by remember { mutableStateOf<AsrModelInfo?>(null) }

  val models = remember(refresh) { AsrModels.list(context) }
  val activoStreaming = remember(refresh) { AsrModels.active(context, AsrModelKind.STREAMING)?.id }
  val activoOffline = remember(refresh) { AsrModels.active(context, AsrModelKind.OFFLINE)?.id }
  val libOk = remember {
    SherpaStreamingDictation.isLibraryAvailable() || SherpaOffline.isLibraryAvailable()
  }
  // El interruptor es global para los tres motores: Whisper también cuenta aunque no haya
  // Kroko/Parakeet instalados. Se consulta en cada composición para enterarse de una descarga.
  val whisperListo = SttModels.activeWhisper(context) != null
  val sherpaListo = models.any { it.complete }
  val puedeDictar = whisperListo || (libOk && sherpaListo)

  if (showDownload) {
    AsrModelDownloadDialog(
      onDismiss = { showDownload = false },
      onDone = {
        refresh++
        enabled = AsrModels.enabled(context)
      },
    )
  }
  toDelete?.let { m ->
    AlertDialog(
      onDismissRequest = { toDelete = null },
      title = { Text(stringResource(R.string.app_asr_settings_delete_title)) },
      text = {
        Text(
          stringResource(
            R.string.app_asr_settings_delete_message,
            AsrPresets.displayLabel(context, m.label),
            m.sizeMb,
          )
        )
      },
      confirmButton = {
        TextButton(onClick = { AsrModels.delete(context, m.id); toDelete = null; refresh++ }) {
          Text(stringResource(R.string.app_asr_settings_delete))
        }
      },
      dismissButton = {
        TextButton(onClick = { toDelete = null }) {
          Text(stringResource(R.string.app_asr_settings_cancel))
        }
      },
    )
  }

  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      stringResource(R.string.app_asr_settings_models_title),
      style = MaterialTheme.typography.titleSmall,
    )
    Text(
      if (libOk) {
        stringResource(R.string.app_asr_settings_intro_ok)
      } else {
        stringResource(R.string.app_asr_settings_intro_missing_lib)
      },
      style = MaterialTheme.typography.bodySmall,
      color = if (libOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
      Switch(
        checked = enabled,
        enabled = puedeDictar,
        onCheckedChange = { enabled = it; AsrModels.setEnabled(context, it) },
      )
      Spacer(Modifier.width(8.dp))
      Text(
        stringResource(R.string.app_asr_settings_use_local_toggle),
        style = MaterialTheme.typography.bodyMedium,
      )
    }
    if (whisperListo && !sherpaListo) {
      Text(
        stringResource(R.string.app_asr_settings_whisper_ready_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (models.isEmpty()) {
      Text(
        if (whisperListo) stringResource(R.string.app_asr_settings_no_models_whisper)
        else stringResource(R.string.app_asr_settings_no_models),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    models.forEach { m ->
      val activo = if (m.kind == AsrModelKind.OFFLINE) activoOffline else activoStreaming
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(
          selected = m.id == activo,
          enabled = m.complete,
          onClick = { AsrModels.setActive(context, m.id, m.kind); refresh++ },
        )
        Column(Modifier.weight(1f)) {
          Text(
            AsrPresets.displayLabel(context, m.label),
            style = MaterialTheme.typography.bodyMedium,
          )
          Text(
            if (m.complete) {
              "${m.sizeMb} MB · " +
                when (m.kind) {
                  AsrModelKind.OFFLINE -> stringResource(R.string.app_asr_settings_kind_offline)
                  AsrModelKind.STREAMING ->
                    if (m.hasVad) stringResource(R.string.app_asr_settings_kind_streaming_vad)
                    else stringResource(R.string.app_asr_settings_kind_streaming_no_vad)
                }
            } else {
              stringResource(R.string.app_asr_settings_incomplete, m.missing.joinToString(", "))
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (m.complete) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
          )
        }
        TextButton(onClick = { toDelete = m }) {
          Text(stringResource(R.string.app_asr_settings_delete))
        }
      }
    }
    OutlinedButton(onClick = { showDownload = true }, enabled = libOk) {
      Text(stringResource(R.string.app_asr_settings_download_model))
    }
  }
}
