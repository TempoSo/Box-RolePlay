package com.google.ai.edge.gallery.ui.modelmanager

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.characters.EnginePerfStore
import com.google.ai.edge.gallery.data.characters.MmprojFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Gestor de proyectores de visión (`mmproj` .gguf) de la app Modelos.
 *
 * Aquí se importan proyectores sueltos, se elige cuál usa el motor GGUF (global para todos los
 * modelos GGUF) y se borran los que ya no se necesitan. Los proyectores que acompañan a un modelo
 * del catálogo se descargan con él, pero también se pueden elegir y borrar desde aquí.
 */
@Composable
fun MmprojManagerDialog(
  onDismiss: () -> Unit,
  onDeleteProjector: (String) -> Unit,
  onSearchHf: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val perfStore = remember { EnginePerfStore(context) }
  var files by remember { mutableStateOf(MmprojFiles.list(context)) }
  var active by remember { mutableStateOf(perfStore.load().mmproj) }
  var importing by remember { mutableStateOf(false) }
  var pendingDelete by remember { mutableStateOf<String?>(null) }
  var note by remember { mutableStateOf<String?>(null) }

  fun select(fileName: String) {
    perfStore.setMmproj(fileName)
    active = fileName
    note =
      if (fileName.isBlank()) "Sin visión: solo texto."
      else "Proyector «$fileName» elegido. Se aplica al recargar el modelo."
  }

  fun refresh() {
    files = MmprojFiles.list(context)
    active = perfStore.load().mmproj
  }

  val picker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        importing = true
        scope.launch {
          val name =
            withContext(Dispatchers.IO) {
              runCatching { MmprojFiles.import(context, uri) }.getOrNull()
            }
          importing = false
          if (name == null) {
            note = "No se pudo importar: debe ser un archivo .gguf (mmproj)."
          } else {
            perfStore.setMmproj(name)
            refresh()
            note =
              if (!name.contains("mmproj", ignoreCase = true)) {
                "Aviso: «$name» no lleva «mmproj» en el nombre; comprueba que es un proyector. " +
                  "Elegido para GGUF."
              } else {
                "Proyector «$name» importado y elegido. Se aplica al recargar el modelo."
              }
          }
        }
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Proyectores de visión (mmproj)") },
    text = {
      Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          "Solo para modelos GGUF de llama.cpp. El proyector debe coincidir en familia y tamaño " +
            "con el modelo (p. ej., Gemma 4 E4B F16). Los modelos del catálogo ya descargan su " +
            "proyector junto al modelo.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          Modifier.fillMaxWidth().clickable { select("") },
          verticalAlignment = Alignment.CenterVertically,
        ) {
          RadioButton(selected = active.isBlank(), onClick = { select("") })
          Text("Sin visión (solo texto)", style = MaterialTheme.typography.bodyMedium)
        }

        files.forEach { name ->
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
              Modifier.weight(1f).clickable { select(name) },
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(selected = active == name, onClick = { select(name) })
              Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
            }
            IconButton(onClick = { pendingDelete = name }) {
              Icon(
                Icons.Rounded.Delete,
                contentDescription = "Borrar $name",
                tint = MaterialTheme.colorScheme.error,
              )
            }
          }
        }

        if (files.isEmpty()) {
          Text(
            "No hay proyectores importados.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        OutlinedButton(
          onClick = { if (!importing) picker.launch(arrayOf("*/*")) },
          enabled = !importing,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(if (importing) "Importando…" else "Importar proyector (.gguf)")
        }

        OutlinedButton(
          onClick = onSearchHf,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Buscar proyectores en Hugging Face")
        }

        note?.let {
          Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } },
  )

  pendingDelete?.let { fileName ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text("Borrar proyector") },
      text = {
        Text(
          "¿Borrar «$fileName»? Se libera su espacio y, si era el activo, el motor se queda sin " +
            "visión hasta elegir o importar otro."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            pendingDelete = null
            onDeleteProjector(fileName)
            refresh()
            note = "Proyector «$fileName» borrado."
          }
        ) {
          Text("Borrar")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") }
      },
    )
  }
}
