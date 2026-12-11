package com.google.ai.edge.gallery.ui.apps

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.asr.SttEngine
import com.google.ai.edge.gallery.asr.SttModels
import com.google.ai.edge.gallery.asr.SttWhisperModel
import com.google.ai.edge.gallery.asr.WhisperCatalog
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

      WhisperModelsSection(
        models = whisperModels,
        activeName = activeName,
        statuses = statuses,
        language = language,
        onActivate = { model ->
          SttModels.setWhisperModel(context, model)
          refresh++
        },
        onDownload = onDownload,
      )
    }
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    AsrSettingsSection()
  }
}

/**
 * Lista agrupada de Whisper: una fila por familia y las variantes (f16/q8_0/q5_1/English) en una
 * hoja inferior. Así añadir cuantizaciones no alarga la pantalla y el modelo recomendado queda
 * siempre a la vista.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhisperModelsSection(
  models: List<SttWhisperModel>,
  activeName: String?,
  statuses: Map<String, ModelDownloadStatus>,
  language: String,
  onActivate: (Model) -> Unit,
  onDownload: (Model) -> Unit,
) {
  val context = LocalContext.current
  var showEnglish by remember(language) { mutableStateOf(language == "en") }
  var sheetFamily by remember { mutableStateOf<String?>(null) }
  val visible =
    remember(models, showEnglish) {
      models.filter { showEnglish || !WhisperCatalog.isEnglish(it.model) }
    }
  val families =
    remember(visible) {
      visible
        .groupBy { WhisperCatalog.familyOf(it.model) }
        .toList()
        .sortedBy { (_, list) -> WhisperCatalog.familyOrder(list.first().model) }
    }
  val ramGb =
    remember {
      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
      val info = ActivityManager.MemoryInfo()
      am.getMemoryInfo(info)
      (info.totalMem / (1024L * 1024L * 1024L)).toInt().coerceAtLeast(1)
    }
  val recommended =
    remember(models, ramGb) {
      WhisperCatalog.recommendedFor(ramGb, models.map { it.model })
        ?.let { rec -> models.firstOrNull { it.model.name == rec.name } }
    }

  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(
        "Modelos Whisper",
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.weight(1f),
      )
      FilterChip(
        selected = showEnglish,
        onClick = { showEnglish = !showEnglish },
        label = { Text("Inglés") },
      )
    }
    recommended?.let { rec ->
      RecommendedWhisperCard(
        item = rec,
        ramGb = ramGb,
        activeName = activeName,
        status = statuses[rec.model.name],
        onActivate = { onActivate(rec.model) },
        onDownload = { onDownload(rec.model) },
      )
    }
    families.forEach { (family, variants) ->
      val activeVariant = variants.firstOrNull { it.label == activeName }
      val min = variants.minOf { it.sizeMb }
      val max = variants.maxOf { it.sizeMb }
      Row(
        Modifier.fillMaxWidth().clickable { sheetFamily = family }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f)) {
          Text(family, style = MaterialTheme.typography.bodyLarge)
          Text(
            "$min–$max MB · ${variants.size} versiones" +
              if (activeVariant != null) {
                " · Activo: ${WhisperCatalog.variantOf(activeVariant.model)}"
              } else {
                ""
              },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = "Ver versiones")
      }
      HorizontalDivider()
    }
    if (visible.isEmpty()) {
      Text(
        "No hay modelos visibles. Activa «Inglés» si quieres las variantes solo para inglés.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (models.none { it.installed }) {
      Text(
        "Sin un Whisper instalado, el motor Whisper no funciona. Los modelos son multilingües " +
          "salvo los «English».",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }

  sheetFamily?.let { family ->
    val variants = visible.filter { WhisperCatalog.familyOf(it.model) == family }
    ModalBottomSheet(onDismissRequest = { sheetFamily = null }) {
      Column(
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(family, style = MaterialTheme.typography.titleLarge)
        Text(
          "q8_0 es el mejor equilibrio calidad/tamaño; q5_1 es la más ligera; f16 es la referencia.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        variants
          .sortedWith(compareBy({ variantRank(it.model) }, { it.sizeMb }))
          .forEach { item ->
            val status = statuses[item.model.name]
            Row(
              Modifier.fillMaxWidth().padding(vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(
                selected = item.label == activeName,
                enabled = item.installed,
                onClick = {
                  onActivate(item.model)
                  sheetFamily = null
                },
              )
              Column(Modifier.weight(1f)) {
                Text(
                  WhisperCatalog.variantOf(item.model),
                  style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                  "${item.sizeMb} MB · ${WhisperCatalog.qualityLabel(item.model)}" +
                    statusText(status, item.installed),
                  style = MaterialTheme.typography.bodySmall,
                  color =
                    if (status?.status == ModelDownloadStatusType.FAILED) {
                      MaterialTheme.colorScheme.error
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (status?.status == ModelDownloadStatusType.IN_PROGRESS && status.totalBytes > 0) {
                  LinearProgressIndicator(
                    progress = { (status.receivedBytes.toFloat() / status.totalBytes).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                  )
                }
                if (item.model.info.isNotBlank()) {
                  Text(
                    item.model.info,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              if (!item.installed) {
                val downloading = isDownloading(status)
                TextButton(onClick = { onDownload(item.model) }, enabled = !downloading) {
                  Text(if (downloading) "Descargando" else "Descargar")
                }
              } else if (item.label != activeName) {
                TextButton(onClick = { onActivate(item.model) }) { Text("Usar") }
              } else {
                Text(
                  "Activo",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.padding(horizontal = 8.dp),
                )
              }
            }
            HorizontalDivider()
          }
        Spacer(Modifier.height(24.dp))
      }
    }
  }
}

@Composable
private fun RecommendedWhisperCard(
  item: SttWhisperModel,
  ramGb: Int,
  activeName: String?,
  status: ModelDownloadStatus?,
  onActivate: () -> Unit,
  onDownload: () -> Unit,
) {
  val downloading = isDownloading(status)
  Card(
    Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
  ) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        "Recomendado para tu móvil ($ramGb GB)",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      Text(item.model.name, style = MaterialTheme.typography.titleSmall)
      Text(
        "${item.sizeMb} MB · ${WhisperCatalog.qualityLabel(item.model)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
          item.label == activeName -> Text("Activo", style = MaterialTheme.typography.labelMedium)
          item.installed -> Button(onClick = onActivate) { Text("Usar") }
          else ->
            OutlinedButton(onClick = onDownload, enabled = !downloading) {
              Text(if (downloading) "Descargando" else "Descargar")
            }
        }
        if (status?.status == ModelDownloadStatusType.IN_PROGRESS && status.totalBytes > 0) {
          LinearProgressIndicator(
            progress = { (status.receivedBytes.toFloat() / status.totalBytes).coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

private fun isDownloading(status: ModelDownloadStatus?): Boolean =
  status?.status == ModelDownloadStatusType.IN_PROGRESS ||
    status?.status == ModelDownloadStatusType.PARTIALLY_DOWNLOADED

private fun statusText(status: ModelDownloadStatus?, installed: Boolean): String =
  when (status?.status) {
    ModelDownloadStatusType.IN_PROGRESS -> " · descargando…"
    ModelDownloadStatusType.FAILED -> " · falló la descarga"
    else -> if (installed) " · instalado" else ""
  }

private fun variantRank(model: Model): Int =
  when (WhisperCatalog.variantOf(model)) {
    "q8_0" -> 0
    "q5_1", "q5_0" -> 1
    "f16" -> 2
    else -> 3
  }
