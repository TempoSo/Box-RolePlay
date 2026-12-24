package com.google.ai.edge.gallery.ui.apps

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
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
      stringResource(R.string.app_stt_settings_intro),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      stringResource(R.string.app_stt_settings_engine_title),
      style = MaterialTheme.typography.titleSmall,
    )
    Text(
      stringResource(R.string.app_stt_settings_engine_desc),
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
          Text(SttModels.labelOf(context, opcion), style = MaterialTheme.typography.bodyMedium)
          Text(
            when (opcion) {
              SttEngine.STREAMING -> stringResource(R.string.app_stt_settings_streaming_desc)
              SttEngine.WHISPER -> stringResource(R.string.app_stt_settings_whisper_desc)
              SttEngine.PARAKEET -> stringResource(R.string.app_stt_settings_parakeet_desc)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    if (engine == SttEngine.WHISPER) {
      val activeModel =
        remember(activeName, whisperModels) {
          whisperModels.firstOrNull { it.label == activeName }?.model
        }
      val activeIsEnglish = activeModel?.let { WhisperCatalog.isEnglish(it) } == true

      Text(
        stringResource(R.string.app_stt_settings_whisper_language_title),
        style = MaterialTheme.typography.titleSmall,
      )
      if (activeIsEnglish) {
        Text(
          stringResource(
            R.string.app_stt_settings_english_only,
            activeModel?.let { WhisperCatalog.displayName(context, it) }.orEmpty(),
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        WhisperLanguageSelector(
          language = language,
          onSelect = { codigo ->
            language = codigo
            SttModels.setLanguage(context, codigo)
          },
        )
      }

      WhisperModelsSection(
        models = whisperModels,
        activeName = activeName,
        statuses = statuses,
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
 * Selector de idioma plegado: un chip con el idioma actual. Al tocarlo se despliega el buscador y
 * la fila de chips; sin búsqueda se ven los idiomas habituales y con búsqueda los 99 de Whisper.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhisperLanguageSelector(language: String, onSelect: (String) -> Unit) {
  val context = LocalContext.current
  var open by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  val idiomas = remember(query) { SttModels.searchLanguages(query, context) }

  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    FilterChip(
      selected = open,
      onClick = { open = !open },
      label = {
        Text(
          stringResource(
            R.string.app_stt_settings_language_chip,
            SttModels.labelOf(context, language),
          )
        )
      },
      trailingIcon = {
        Icon(
          if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
          contentDescription = stringResource(
            if (open) R.string.app_stt_settings_hide_languages_cd
            else R.string.app_stt_settings_choose_language_cd
          ),
        )
      },
    )
    if (open) {
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        singleLine = true,
        label = { Text(stringResource(R.string.app_stt_settings_search_language)) },
        placeholder = { Text(stringResource(R.string.app_stt_settings_search_language_placeholder)) },
        modifier = Modifier.fillMaxWidth(),
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        idiomas.forEach { idioma ->
          FilterChip(
            selected = language == idioma.code,
            onClick = { onSelect(idioma.code) },
            label = { Text(SttModels.labelOf(context, idioma.code)) },
          )
        }
      }
      if (query.isBlank()) {
        Text(
          stringResource(R.string.app_stt_settings_missing_languages),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else if (idiomas.isEmpty()) {
        Text(
          stringResource(R.string.app_stt_settings_no_language_match, query),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }
    } else {
      Text(
        stringResource(R.string.app_stt_settings_auto_language_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/**
 * Lista agrupada de Whisper en dos pestañas: «Multilingüe» (familias con sus cuantizaciones) e
 * «Inglés» (las versiones `.en`). Dentro de cada pestaña, una fila por familia y las variantes en
 * una hoja inferior: así las cuantizaciones no alargan la pantalla y el recomendado queda a la vista.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhisperModelsSection(
  models: List<SttWhisperModel>,
  activeName: String?,
  statuses: Map<String, ModelDownloadStatus>,
  onActivate: (Model) -> Unit,
  onDownload: (Model) -> Unit,
) {
  val context = LocalContext.current
  val activeIsEnglish =
    remember(activeName, models) {
      models.firstOrNull { it.label == activeName }?.let { WhisperCatalog.isEnglish(it.model) } ==
        true
    }
  var englishTab by remember { mutableStateOf(activeIsEnglish || SttModels.whisperTab(context)) }
  var sheetFamily by remember { mutableStateOf<String?>(null) }
  val visible =
    remember(models, englishTab) {
      models.filter { WhisperCatalog.isEnglish(it.model) == englishTab }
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
    remember(models, ramGb, englishTab) {
      WhisperCatalog.recommendedFor(ramGb, models.map { it.model }, englishTab)
        ?.let { rec -> models.firstOrNull { it.model.name == rec.name } }
    }

  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      stringResource(R.string.app_stt_settings_whisper_models_title),
      style = MaterialTheme.typography.titleSmall,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(
        false to stringResource(R.string.app_stt_settings_tab_multilingual),
        true to stringResource(R.string.app_stt_settings_tab_english),
      ).forEach { (english, etiqueta) ->
        FilterChip(
          selected = englishTab == english,
          onClick = {
            englishTab = english
            SttModels.setWhisperTab(context, english)
          },
          label = { Text(etiqueta) },
          modifier = Modifier.weight(1f),
        )
      }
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
            stringResource(
              R.string.app_stt_settings_versions_info,
              min,
              max,
              variants.size,
            ) +
              if (activeVariant != null) {
                stringResource(
                  R.string.app_stt_settings_active_variant,
                  WhisperCatalog.variantOf(activeVariant.model),
                )
              } else {
                ""
              },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Icon(
          Icons.Rounded.KeyboardArrowRight,
          contentDescription = stringResource(R.string.app_stt_settings_view_versions_cd),
        )
      }
      HorizontalDivider()
    }
    if (visible.isEmpty()) {
      Text(
        if (englishTab) {
          stringResource(R.string.app_stt_settings_no_english_models)
        } else {
          stringResource(R.string.app_stt_settings_no_multilingual_models)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (englishTab) {
      Text(
        stringResource(R.string.app_stt_settings_english_tab_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else if (models.none { it.installed }) {
      Text(
        stringResource(R.string.app_stt_settings_no_whisper_note),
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
        Text(
          if (englishTab) stringResource(R.string.app_stt_settings_family_english, family) else family,
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          if (englishTab) {
            stringResource(R.string.app_stt_settings_english_variants_note)
          } else {
            stringResource(R.string.app_stt_settings_multilingual_variants_note)
          },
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
                  if (englishTab) {
                    stringResource(
                      R.string.app_stt_settings_english_variant,
                      WhisperCatalog.variantOf(item.model),
                    )
                  } else {
                    WhisperCatalog.variantOf(item.model)
                  },
                  style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                  "${item.sizeMb} MB · " +
                    stringResource(WhisperCatalog.qualityLabelRes(item.model)) +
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
                val descripcion = WhisperCatalog.displayInfo(context, item.model)
                if (descripcion.isNotBlank()) {
                  Text(
                    descripcion,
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
                  Text(
                    stringResource(
                      if (downloading) R.string.app_stt_settings_downloading
                      else R.string.app_stt_settings_download
                    )
                  )
                }
              } else if (item.label != activeName) {
                TextButton(onClick = { onActivate(item.model) }) {
                  Text(stringResource(R.string.app_stt_settings_use))
                }
              } else {
                Text(
                  stringResource(R.string.app_stt_settings_active),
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
  val context = LocalContext.current
  val downloading = isDownloading(status)
  Card(
    Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
  ) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        stringResource(R.string.app_stt_settings_recommended, ramGb),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      Text(
        WhisperCatalog.displayName(context, item.model),
        style = MaterialTheme.typography.titleSmall,
      )
      Text(
        "${item.sizeMb} MB · " +
          stringResource(WhisperCatalog.qualityLabelRes(item.model)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
          item.label == activeName -> Text(
            stringResource(R.string.app_stt_settings_active),
            style = MaterialTheme.typography.labelMedium,
          )
          item.installed -> Button(onClick = onActivate) {
            Text(stringResource(R.string.app_stt_settings_use))
          }
          else ->
            OutlinedButton(onClick = onDownload, enabled = !downloading) {
              Text(
                stringResource(
                  if (downloading) R.string.app_stt_settings_downloading
                  else R.string.app_stt_settings_download
                )
              )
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

@Composable
private fun statusText(status: ModelDownloadStatus?, installed: Boolean): String =
  when (status?.status) {
    ModelDownloadStatusType.IN_PROGRESS -> stringResource(R.string.app_stt_settings_status_downloading)
    ModelDownloadStatusType.FAILED -> stringResource(R.string.app_stt_settings_status_failed)
    else -> if (installed) stringResource(R.string.app_stt_settings_status_installed) else ""
  }

private fun variantRank(model: Model): Int =
  when (WhisperCatalog.variantOf(model)) {
    "q8_0" -> 0
    "q5_1", "q5_0" -> 1
    "f16" -> 2
    else -> 3
  }
