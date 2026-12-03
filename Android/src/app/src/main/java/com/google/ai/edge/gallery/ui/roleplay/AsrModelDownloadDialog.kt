package com.google.ai.edge.gallery.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.asr.AsrModels
import com.google.ai.edge.gallery.asr.AsrPreset
import com.google.ai.edge.gallery.asr.AsrPresets
import com.google.ai.edge.gallery.data.characters.HfApi
import com.google.ai.edge.gallery.data.characters.HfClient
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Descarga de un modelo de dictado local desde Hugging Face. Se baja a una carpeta temporal, se
 * instala como modelo propio y queda activo. Reutiliza [HfClient], que reanuda descargas cortadas.
 */
@Composable
fun AsrModelDownloadDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var picked by remember { mutableStateOf<AsrPreset>(AsrPresets.KROKO_ES) }
  var status by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf(0f) }
  var cancelled by remember { mutableStateOf(false) }
  val installed = remember { AsrModels.list(context).map { it.label } }

  fun descargar() {
    val preset = picked
    busy = true
    cancelled = false
    progress = 0f
    scope.launch {
      val total = preset.totalBytes.coerceAtLeast(1)
      var base = 0L
      val stage = AsrModels.stagingDir(context)
      val res = withContext(Dispatchers.IO) {
        runCatching {
          for (f in preset.files) {
            status = "Descargando ${f.localName}…"
            HfClient.download(
              url = HfApi.downloadUrl(f.repo, f.path),
              dest = File(stage, f.localName),
              expectedSize = f.bytes,
              onProgress = { done, _ -> progress = ((base + done).toFloat() / total).coerceIn(0f, 1f) },
              isCancelled = { cancelled },
            )
            base += f.bytes
          }
          val model = AsrModels.create(context, preset.label)
          for (f in preset.files) {
            val src = File(stage, f.localName)
            val dst = File(model.dir, f.localName)
            if (!src.renameTo(dst)) {
              src.copyTo(dst, overwrite = true)
              src.delete()
            }
          }
          AsrModels.setActive(context, model.id)
        }
      }
      busy = false
      res
        .onSuccess {
          onDone()
          onDismiss()
        }
        .onFailure { status = "Falló: ${it.message}. Vuelve a intentarlo para reanudar." }
    }
  }

  AlertDialog(
    onDismissRequest = { if (!busy) onDismiss() },
    title = { Text("Descargar modelo de dictado") },
    text = {
      Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          "Reconocimiento 100 % local: el audio no sale del teléfono y funciona sin conexión. " +
            "Se descarga una vez.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          Modifier.fillMaxWidth().clickable(enabled = !busy) { picked = AsrPresets.KROKO_ES }
            .padding(vertical = 2.dp)
        ) {
          RadioButton(
            selected = picked == AsrPresets.KROKO_ES,
            onClick = { picked = AsrPresets.KROKO_ES },
            enabled = !busy,
          )
          Column(Modifier.weight(1f)) {
            Text(AsrPresets.KROKO_ES.label, style = MaterialTheme.typography.bodyMedium)
            Text(AsrPresets.KROKO_ES.note, style = MaterialTheme.typography.bodySmall)
            if (AsrPresets.KROKO_ES.label in installed) {
              Text(
                "Ya instalado",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
        if (busy && progress > 0f) {
          LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        Text(
          AsrPresets.KROKO_ES.licenseNote,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      TextButton(onClick = { descargar() }, enabled = !busy) { Text("Descargar") }
    },
    dismissButton = {
      TextButton(onClick = { if (busy) cancelled = true else onDismiss() }) {
        Text(if (busy) "Cancelar" else "Cerrar")
      }
    },
  )
}
