package com.google.ai.edge.gallery.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.asr.SttEngine
import com.google.ai.edge.gallery.asr.SttModels
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatus
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task

/**
 * Ajustes de voz a texto: motor (streaming o Whisper por turnos), idioma de Whisper, modelos
 * Whisper de la tarea y biblioteca de modelos en streaming ([AsrSettingsSection]).
 *
 * La descarga de Whisper se hace aquí mismo con [onDownload], que engancha con el gestor de modelos
 * de la app (progreso, reanudación y borrado ya resueltos).
 */
@Composable
fun SttSettingsSection(
  whisperTask: Task?,
  statuses: Map<String, ModelDownloadStatus>,
  onDownload: (Model) -> Unit,
) {
  val context = LocalContext.current
  var refresh by remember { mutableIntStateOf(0) }
  var engine by remember { mutableStateOf(SttModels.engine(context)) }
  var language by remember { mutableStateOf(SttModels.language(context)) }
  val whisperModels =
    remember(refresh, whisperTask, statuses) { SttModels.whisperModels(context, whisperTask) }
  val activeName =
    remember(refresh, whisperModels) { SttModels.activeWhisper(context, whisperTask)?.name }

  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(
      "«En vivo», el dictado del chat y «Archivo» usan el motor que elijas aquí. «Entender audio» " +
        "no usa estos modelos: necesita uno de LiteRT-LM con audio.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text("Motor del dictado", style = MaterialTheme.typography.titleSmall)
    Text(
      "El streaming reconoce mientras hablas y envía el turno al callarte. Whisper y Parakeet graban " +
        "el turno y lo transcriben al final: tardan algo más, pero suelen acertar más con ruido.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SttEngine.entries.forEach { opcion ->
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(
          selected = engine == opcion,
          onClick = {
            engine = opcion
            SttModels.setEngine(context, opcion)
          },
        )
        Column(Modifier.weight(1f)) {
          Text(SttModels.labelOf(opcion), style = MaterialTheme.typography.bodyMedium)
          Text(
            when (opcion) {
              SttEngine.STREAMING -> "Parciales en el campo y respuesta inmediata. Modelo Kroko."
              SttEngine.WHISPER -> "Más preciso; sin parciales, transcribe al callar. Modelo aparte."
              SttEngine.PARAKEET ->
                "25 idiomas (español incluido); transcribe el turno al callar, sin parciales."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    if (engine == SttEngine.WHISPER) {
      Text("Idioma de Whisper", style = MaterialTheme.typography.titleSmall)
      Text(
        "Solo se aplica a Whisper. Parakeet detecta el idioma solo entre los 25 que entiende.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SttModels.LANGUAGES.forEach { idioma ->
          FilterChip(
            selected = language == idioma.code,
            onClick = {
              language = idioma.code
              SttModels.setLanguage(context, idioma.code)
            },
            label = { Text(idioma.label) },
          )
        }
      }

      Text("Modelos Whisper", style = MaterialTheme.typography.titleSmall)
      if (whisperModels.isEmpty()) {
        Text(
          "La tarea Whisper no está disponible en esta instalación.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }
      whisperModels.forEach { m ->
        val estado = statuses[m.model.name]
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          RadioButton(
            selected = m.label == activeName,
            enabled = m.installed,
            onClick = {
              SttModels.setWhisperModel(context, m.model)
              refresh++
            },
          )
          Column(Modifier.weight(1f)) {
            Text(m.label, style = MaterialTheme.typography.bodyMedium)
            Text(
              "${m.sizeMb} MB" +
                when (estado?.status) {
                  ModelDownloadStatusType.IN_PROGRESS -> " · descargando…"
                  ModelDownloadStatusType.FAILED -> " · falló la descarga"
                  else -> if (m.installed) " · instalado" else ""
                },
              style = MaterialTheme.typography.bodySmall,
              color =
                if (estado?.status == ModelDownloadStatusType.FAILED)
                  MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (estado?.status == ModelDownloadStatusType.IN_PROGRESS && estado.totalBytes > 0) {
              val progreso = (estado.receivedBytes.toFloat() / estado.totalBytes).coerceIn(0f, 1f)
              LinearProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth())
            }
          }
          if (!m.installed) {
            val descargando =
              estado?.status == ModelDownloadStatusType.IN_PROGRESS ||
                estado?.status == ModelDownloadStatusType.PARTIALLY_DOWNLOADED
            TextButton(onClick = { onDownload(m.model) }, enabled = !descargando) {
              Text(if (descargando) "Descargando" else "Descargar")
            }
          }
        }
      }
      if (whisperModels.none { it.installed }) {
        Text(
          "Sin un Whisper instalado, el motor Whisper no funciona. Los modelos son multilingües salvo " +
            "los «English».",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

    }
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    AsrSettingsSection()
  }
}
