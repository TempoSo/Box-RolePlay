package com.google.ai.edge.gallery.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.HfApi
import com.google.ai.edge.gallery.data.characters.HfClient
import com.google.ai.edge.gallery.tts.KokoroHfSelect
import com.google.ai.edge.gallery.tts.KokoroVariant
import com.google.ai.edge.gallery.tts.PocketBosPatch
import com.google.ai.edge.gallery.tts.PocketHfSelect
import com.google.ai.edge.gallery.tts.PocketModelFiles
import com.google.ai.edge.gallery.tts.PocketVariant
import com.google.ai.edge.gallery.tts.SentencePieceModel
import com.google.ai.edge.gallery.tts.SupertonicHfSelect
import com.google.ai.edge.gallery.tts.SupertonicVariant
import com.google.ai.edge.gallery.tts.TtsFiles
import com.google.ai.edge.gallery.tts.TtsManager
import com.google.ai.edge.gallery.tts.TtsModelType
import com.google.ai.edge.gallery.tts.TtsModels
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// BUG-013: `haex-space` solo tiene el 24l en francés. Se usa el repo original de KevinAHM: sus
// int8 son byte-idénticos a los de los espejos (`akrv`, `vlapky`, …) y además conserva los fp32 y
// `voices.bin` para futuras comparaciones; el selector sigue bajando solo los int8. El BOS se
// inserta en el codificador al descargar (PocketBosPatch).
private const val DEFAULT_REPO = "KevinAHM/pocket-tts-onnx"
private const val PREFERRED_FOLDER = "onnx/spanish_24l"

// Repo de Kokoro multilingüe preparado para sherpa-onnx (54 voces, entre ellas 3 en español).
private const val KOKORO_REPO = "csukuangfj/kokoro-multi-lang-v1_0"

// Supertonic 3: 31 idiomas y 10 voces incluidas en voice.bin (24 kHz, archivos int8 en la raíz).
private const val SUPERTONIC_REPO = "csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11"

// PocketTTS vía MediaPipe + LiteRT (español, 126 MB, voz integrada lola + laterales PKTV).
private const val MEDIAPIPE_REPO = "litert-community/pocket-tts"
private const val MEDIAPIPE_FILE = "pocket_tts_es_int8.litertlm"

/** Una opción descargable: un modelo Pocket, Kokoro, Supertonic o Pocket MediaPipe. */
private class Choice(
  val type: TtsModelType,
  val label: String,
  val bytes: Long,
  val pocket: PocketVariant?,
  val kokoro: KokoroVariant?,
  val supertonic: SupertonicVariant? = null,
  val singleFile: com.google.ai.edge.gallery.data.characters.HfFile? = null,
)

/**
 * Descarga el modelo Pocket TTS directo de Hugging Face. Se escribe el repo (o un enlace), se leen sus
 * carpetas con un modelo completo (p. ej. una por idioma) y se elige cuál bajar.
 */
@Composable
fun TtsModelDownloadDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var repoInput by remember { mutableStateOf(DEFAULT_REPO) }
  var preferredFolder by remember { mutableStateOf(PREFERRED_FOLDER) }
  var variants by remember { mutableStateOf<List<Choice>>(emptyList()) }
  var picked by remember { mutableStateOf<Choice?>(null) }
  var status by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf(0f) }
  var cancelled by remember { mutableStateOf(false) }
  val installedLabels = remember { TtsModels.list(context).map { it.label } }

  fun search() {
    val repo = HfApi.parseRepoId(repoInput)
    if (repo == null) { status = context.getString(R.string.rp_tts_repo_hint_error); return }
    busy = true; status = context.getString(R.string.rp_tts_reading_repo, repo); variants = emptyList(); picked = null
    scope.launch {
      // BUG-013: el TTS necesita el árbol sin filtrar; HfClient.files() solo ve .gguf/.litertlm.
      val res =
        withContext(Dispatchers.IO) {
          runCatching {
            val tree = HfClient.treeFiles(repo, context)
            val mediaPipe =
              tree
                .filter {
                  val rel = it.path.substringBeforeLast('/', "")
                  rel.isEmpty() && it.name.endsWith(".litertlm") && it.name.startsWith("pocket_tts_")
                }
                .sortedBy { if (it.name == MEDIAPIPE_FILE) 0 else 1 }
                .map {
                  Choice(
                    TtsModelType.MEDIAPIPE,
                    context.getString(R.string.rp_tts_pocket_mediapipe_label, it.name.removeSuffix(".litertlm")),
                    it.size,
                    null,
                    null,
                    singleFile = it,
                  )
                }
            PocketHfSelect.variants(tree).map { Choice(TtsModelType.POCKET, it.localizedLabel(context), it.totalBytes, it, null) } +
              KokoroHfSelect.variants(tree).map { Choice(TtsModelType.KOKORO, it.label, it.totalBytes, null, it) } +
              SupertonicHfSelect.variants(tree).map { Choice(TtsModelType.SUPERTONIC, it.label, it.totalBytes, null, null, it) } +
              mediaPipe
          }
        }
      busy = false
      res.onSuccess {
        variants = it
        picked =
          it.firstOrNull { v -> v.pocket?.folder == preferredFolder }
            ?: it.firstOrNull { v -> v.singleFile?.name == preferredFolder }
            ?: it.firstOrNull()
        status = if (it.isEmpty()) context.getString(R.string.rp_tts_no_compatible)
        else context.getString(R.string.rp_tts_compatible_found, it.size)
      }.onFailure { status = context.getString(R.string.rp_tts_read_failed, it.message ?: "") }
    }
  }

  fun download() {
    val repo = HfApi.parseRepoId(repoInput) ?: return
    val v = picked ?: return
    busy = true; cancelled = false; progress = 0f
    scope.launch {
      val total = v.bytes.coerceAtLeast(1)
      var base = 0L
      val stage = TtsFiles.stagingDir(context)
      val res = withContext(Dispatchers.IO) {
        runCatching {
          // Lista común: archivo remoto → ruta local (Kokoro trae subcarpetas: espeak-ng-data/…).
          val jobs: List<Triple<com.google.ai.edge.gallery.data.characters.HfFile, String, String>> =
            when {
              v.singleFile != null -> listOf(Triple(v.singleFile, v.singleFile.name, v.singleFile.name))
              v.pocket != null -> v.pocket.files.map { Triple(it.file, it.localName, it.localName) }
              v.kokoro != null -> v.kokoro.files.map { Triple(it.file, it.localPath, it.localPath) }
              else -> v.supertonic!!.files.map { Triple(it.file, it.localPath, it.localPath) }
            }
          for ((i, j) in jobs.withIndex()) {
            status = if (jobs.size > 12) context.getString(R.string.rp_tts_downloading_progress, v.label, i + 1, jobs.size) else context.getString(R.string.rp_tts_downloading_file, j.first.name)
            HfClient.download(
              HfApi.downloadUrl(repo, j.first.path), File(stage, j.second), j.first.size,
              onProgress = { done, _ -> progress = ((base + done).toFloat() / total).coerceIn(0f, 1f) },
              isCancelled = { cancelled },
              context = context,
            )
            base += j.first.size
          }
          if (v.type == TtsModelType.POCKET) {
            // BUG-013: en los bundles v2 el BOS está fuera del grafo. Se inserta en el encoder ya
            // descargado antes de instalar el modelo; si el repo ya lo trae dentro, no se toca.
            val bos = File(stage, PocketBosPatch.BOS_FILE)
            val encoders = listOf(File(stage, "encoder.onnx"), File(stage, "encoder.int8.onnx"))
            if (bos.exists()) {
              status = context.getString(R.string.rp_tts_inserting_bos)
              for (enc in encoders.filter { it.exists() }) {
                val patched = PocketBosPatch.patch(enc.readBytes(), bos.readBytes(), context)
                if (!patched.contentEquals(enc.readBytes())) enc.writeBytes(patched)
              }
            }
            // El formato v2 trae tokenizer.model: se convierte a los dos JSON que usa sherpa-onnx.
            val tokM = File(stage, PocketHfSelect.TOKENIZER)
            val tokJ = File(stage, PocketHfSelect.TOKENIZER_JSON)
            if (tokM.exists() || tokJ.exists()) {
              status = context.getString(R.string.rp_tts_preparing_tokenizer)
              val pieces =
                if (tokM.exists()) SentencePieceModel.parse(tokM.readBytes(), context)
                else SentencePieceModel.parseHfJson(tokJ.readText(), context)
              File(stage, "vocab.json").writeText(SentencePieceModel.vocabJson(pieces))
              File(stage, "token_scores.json").writeText(SentencePieceModel.scoresJson(pieces))
            }
          }
          // Todo bajado: se instala como un modelo más (no borra los otros) y pasa a ser el activo.
          val repoName = repo.substringAfterLast('/')
          val model = TtsModels.create(context, "${v.label} · $repoName")
          // Solo las piezas de este modelo (en la carpeta de trabajo pueden quedar restos de otra descarga).
          val wanted =
            jobs.map { it.third }.filter { it != PocketBosPatch.BOS_FILE }.toSet() +
              if (v.type == TtsModelType.POCKET) setOf("vocab.json", "token_scores.json") else emptySet()
          for (rel in wanted) {
            val f = File(stage, rel)
            if (!f.exists()) continue
            val dest = File(model.dir, rel).also { it.parentFile?.mkdirs() }
            if (!f.renameTo(dest)) { f.copyTo(dest, overwrite = true); f.delete() }
          }
          stage.deleteRecursively()
          TtsModels.setActive(context, model.id)
        }
      }
      busy = false
      res.onSuccess {
        TtsManager.release()
        status = context.getString(R.string.rp_tts_model_downloaded)
        onDone()
        onDismiss()
      }.onFailure { status = context.getString(R.string.rp_tts_download_failed, it.message ?: "") }
    }
  }

  LaunchedEffect(Unit) { search() }

  AlertDialog(
    onDismissRequest = { if (!busy) onDismiss() },
    title = { Text(stringResource(R.string.rp_tts_download_title)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = repoInput,
          onValueChange = { repoInput = it; preferredFolder = "" },
          enabled = !busy,
          singleLine = true,
          label = { Text(stringResource(R.string.rp_tts_repo_label)) },
          placeholder = { Text(stringResource(R.string.rp_tts_repo_placeholder)) },
          modifier = Modifier.fillMaxWidth(),
        )
        Text(
          stringResource(R.string.rp_tts_download_explanation),
          style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Los presets van en una fila con scroll horizontal: antes el último se apilaba en vertical.
        Row(
          Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(onClick = { repoInput = DEFAULT_REPO; preferredFolder = PREFERRED_FOLDER; search() }, enabled = !busy) {
            Text("PocketTTS", maxLines = 1, softWrap = false)
          }
          OutlinedButton(onClick = { repoInput = KOKORO_REPO; preferredFolder = ""; search() }, enabled = !busy) {
            Text("Kokoro", maxLines = 1, softWrap = false)
          }
          OutlinedButton(onClick = { repoInput = SUPERTONIC_REPO; preferredFolder = ""; search() }, enabled = !busy) {
            Text("Supertonic", maxLines = 1, softWrap = false)
          }
          OutlinedButton(onClick = { repoInput = MEDIAPIPE_REPO; preferredFolder = MEDIAPIPE_FILE; search() }, enabled = !busy) {
            Text("Pocket MediaPipe", maxLines = 1, softWrap = false)
          }
          OutlinedButton(onClick = { search() }, enabled = !busy) { Text(stringResource(R.string.rp_search), maxLines = 1, softWrap = false) }
        }
        variants.forEach { v ->
          Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { picked = v }.padding(vertical = 2.dp)) {
            RadioButton(selected = picked == v, onClick = { picked = v }, enabled = !busy)
            Column(Modifier.weight(1f)) {
              Text(v.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text("${v.type.label} · ${v.bytes / (1024 * 1024)} MB", style = MaterialTheme.typography.bodySmall)
              // Solo marcamos la variante bajada: antes se marcaban todas las de ese tipo.
              val installedHere = installedLabels.filter { it == v.label || it.startsWith(v.label + " ·") }
              if (installedHere.isNotEmpty()) {
                val count = if (installedHere.size > 1) " (${installedHere.size})" else ""
                Text(stringResource(R.string.rp_tts_installed, v.label, count), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
              }
            }
          }
        }
        if (busy && progress > 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        Text(
          stringResource(R.string.rp_tts_check_license),
          style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      TextButton(onClick = { download() }, enabled = !busy && picked != null) { Text(stringResource(R.string.rp_download)) }
    },
    dismissButton = {
      TextButton(onClick = { if (busy) cancelled = true else onDismiss() }) { Text(if (busy) stringResource(R.string.rp_cancel) else stringResource(R.string.rp_close)) }
    },
  )
}
