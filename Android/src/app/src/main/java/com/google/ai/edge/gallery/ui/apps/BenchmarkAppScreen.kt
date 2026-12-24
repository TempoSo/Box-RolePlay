package com.google.ai.edge.gallery.ui.apps

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.characters.AutoTune
import com.google.ai.edge.gallery.data.characters.BenchCfg
import com.google.ai.edge.gallery.data.characters.BenchMath
import com.google.ai.edge.gallery.data.characters.EnginePerfStore
import com.google.ai.edge.gallery.data.characters.BenchPrompt
import com.google.ai.edge.gallery.data.characters.BenchRow
import com.google.ai.edge.gallery.data.characters.BenchStore
import com.google.ai.edge.gallery.data.downloads.DownloadLinkFormat
import com.google.ai.edge.gallery.runtime.LlamaCppModelHelper
import com.google.ai.edge.gallery.runtime.runtimeHelper
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Un trabajo de la cola del benchmark: un modelo con su configuración y su motor. */
private data class BenchJob(
  val model: Model,
  /** Ajustes de motor GGUF; null en LiteRT. */
  val cfg: BenchCfg?,
  /** Texto que acompaña al modelo en el progreso (barrido o motor). */
  val tag: String,
  /** Acelerador forzado en LiteRT; null usa el predeterminado del modelo. */
  val accelerator: String?,
)

/**
 * App «Benchmark»: una sola pantalla. Marcas modelos (GGUF y LiteRT), pulsas Ejecutar y se miden
 * uno tras otro, aislados, con el mismo prompt de resumen. Los resultados se guardan y se ordenan
 * con una puntuación local (velocidad + memoria): no hay servidor, es una estimación del equipo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BenchmarkAppScreen(modelManagerViewModel: ModelManagerViewModel, onBack: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val store = remember { BenchStore(context) }
  val task = remember { modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)!! }
  val uiState by modelManagerViewModel.uiState.collectAsState()
  val models = remember(uiState.modelDownloadStatus) { modelManagerViewModel.getAllDownloadedModels().distinctBy { it.name } }
  val totalRamMb = remember {
    val mi = ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
    (mi.totalMem / (1024 * 1024)).toInt()
  }

  val selected = remember { mutableStateListOf<String>() }
  // Controles de la medición: tamaño del prompt, tokens generados, pasadas y acelerador.
  var prefillTokens by remember { mutableIntStateOf(256) }
  var decodeTokens by remember { mutableIntStateOf(256) }
  var runs by remember { mutableIntStateOf(3) }
  var accelerator by remember { mutableStateOf("") }
  // Mide cada LiteRT marcado con todos sus motores (CPU, GPU…), no solo con uno.
  var compareAccel by remember { mutableStateOf(false) }
  var rows by remember { mutableStateOf(store.load()) }
  var running by remember { mutableStateOf(false) }
  var status by remember { mutableStateOf("") }
  var progress by remember { mutableStateOf("") }
  var job by remember { mutableStateOf<Job?>(null) }
  var showPrompt by remember { mutableStateOf(false) }
  var cfg by remember { mutableStateOf(store.loadCfg()) }
  var warmup by remember { mutableStateOf(true) }
  var sweepParam by remember { mutableStateOf("") }
  var sweepText by remember { mutableStateOf("64, 128, 512") }
  var appliedNote by remember { mutableStateOf<String?>(null) }
  fun setCfg(c: BenchCfg) { cfg = c; store.saveCfg(c) }
  val anyGguf = models.any { it.name in selected && it.runtimeHelper is LlamaCppModelHelper }
  /** Aceleradores que ofrecen los modelos marcados (los GGUF siempre van en CPU). */
  val acceleratorOptions =
    remember(selected.toList()) {
      val litert = models.filter { it.name in selected && it.runtimeHelper !is LlamaCppModelHelper }
      (litert.flatMap { m -> m.accelerators.map { it.label } }).distinct()
    }
  /** Acelerador elegido para un modelo concreto; Auto usa el predeterminado del modelo. */
  fun acceleratorFor(model: Model): String? =
    accelerator.takeIf { it.isNotBlank() && model.accelerators.any { a -> a.label == it } }

  // Pantalla encendida mientras se mide (una medición larga con la pantalla apagada falsea los números).
  val view = LocalView.current
  DisposableEffect(running) {
    view.keepScreenOn = running
    onDispose { view.keepScreenOn = false }
  }

  // Auto-optimización: por cada GGUF marcado, etapa a etapa (hilos → lectura → nBatch → flash → KV).
  fun runAuto() {
    val cores = Runtime.getRuntime().availableProcessors()
    val targets = models.filter { it.name in selected && it.runtimeHelper is LlamaCppModelHelper }
    if (targets.isEmpty()) return
    val maxTokens = decodeTokens.coerceIn(16, 64)
    running = true
    appliedNote = null
    job = scope.launch {
      val summary = StringBuilder()
      try {
        for (m in targets) {
          val name = m.displayName.ifBlank { m.name }
          val measured = mutableMapOf<String, Double>()
          var best = cfg
          var n = 0
          for ((si, stage) in AutoTune.stages(cores).withIndex()) {
            val cands = AutoTune.candidates(stage, best)
            for (c in cands) {
              if (c.encode() in measured) continue
              n++
              progress = context.getString(R.string.app_bench_auto_progress, name, si + 1, stage.param, n)
              val row = BenchRunner.measure(context, modelManagerViewModel, task, m, maxTokens, c, 1, true, { status = it }, prefillTokens = minOf(prefillTokens, 64))
              store.add(row)
              rows = store.load()
              if (row.ok) measured[c.encode()] = BenchMath.score(row, totalRamMb)
            }
            best = AutoTune.pickWinner(cands, measured)
          }
          summary.append(context.getString(R.string.app_bench_auto_best_line, name, best.label()))
        }
      } catch (_: CancellationException) {
      } finally {
        running = false
        status = ""
        progress = ""
        if (summary.isNotEmpty()) appliedNote = summary.toString().trim() + "\n" + context.getString(R.string.app_bench_auto_apply_hint)
      }
    }
  }

  fun run() {
    val maxTokens = decodeTokens.coerceIn(16, 1024)
    val reps = runs.coerceIn(1, 10)
    val sweep = if (sweepParam.isBlank()) emptyList() else BenchMath.parseSweep(sweepText)
    // Cola: cada modelo × cada configuración (solo GGUF; LiteRT no tiene estos ajustes). En LiteRT
    // se añade una prueba por motor si está activada la comparación (CPU, GPU, NPU…).
    val jobs = mutableListOf<BenchJob>()
    for (m in models.filter { it.name in selected }) {
      if (m.runtimeHelper is LlamaCppModelHelper) {
        if (sweep.isEmpty()) jobs.add(BenchJob(m, cfg, "", null))
        else sweep.forEach { v -> cfg.with(sweepParam, v)?.let { jobs.add(BenchJob(m, it, "$sweepParam=$v", null)) } }
      } else if (compareAccel && m.accelerators.size > 1) {
        m.accelerators.forEach { a -> jobs.add(BenchJob(m, null, a.label, a.label)) }
      } else jobs.add(BenchJob(m, null, "", acceleratorFor(m)))
    }
    if (jobs.isEmpty()) return
    running = true
    appliedNote = null
    job = scope.launch {
      try {
        jobs.forEachIndexed { i, job ->
          progress = context.getString(
            R.string.app_bench_progress_test,
            i + 1,
            jobs.size,
            job.model.displayName.ifBlank { job.model.name },
          ) + (if (job.tag.isNotEmpty()) context.getString(R.string.app_bench_progress_tag, job.tag) else "")
          val row =
            BenchRunner.measure(
              context,
              modelManagerViewModel,
              task,
              job.model,
              maxTokens,
              job.cfg,
              reps,
              warmup,
              { status = it },
              prefillTokens = prefillTokens,
              accelerator = job.accelerator,
            )
          store.add(row)
          rows = store.load()
        }
      } catch (_: CancellationException) {
      } finally {
        running = false
        status = ""
        progress = ""
      }
    }
  }

  NexoScaffold(
    title = stringResource(R.string.app_bench_title),
    subtitle = stringResource(R.string.app_bench_subtitle),
    onBack = { if (!running) onBack() },
  ) {
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (running) {
        Card(Modifier.fillMaxWidth()) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.app_bench_working), style = MaterialTheme.typography.titleMedium)
            Text(progress, style = MaterialTheme.typography.bodyMedium)
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
              stringResource(R.string.app_bench_keep_awake),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { job?.cancel() }) { Text(stringResource(R.string.app_bench_cancel)) }
          }
        }
        return@Column
      }

      Text(
        stringResource(R.string.app_bench_engine_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      // ── Recomendación local ──
      val best = BenchMath.best(rows, totalRamMb)
      val guess =
        if (best == null)
          BenchMath.suggestBySize(models.associate { it.name to (it.totalBytes / (1024 * 1024)).toInt() }, totalRamMb)
        else null
      if (best != null || guess != null) {
        Card(Modifier.fillMaxWidth()) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              stringResource(
                if (best != null) R.string.app_bench_recommended_device else R.string.app_bench_unmeasured_guess
              ),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(best?.model ?: guess!!, style = MaterialTheme.typography.titleMedium)
            Text(
              if (best != null)
                stringResource(
                  R.string.app_bench_recommend_best_desc,
                  "%.0f".format(BenchMath.score(best, totalRamMb)),
                  "%.1f".format(best.decodeTps),
                )
              else
                stringResource(R.string.app_bench_recommend_guess_desc, totalRamMb / 1024),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // ── Selección ──
      Text(stringResource(R.string.app_bench_choose_models), style = MaterialTheme.typography.titleSmall)
      if (models.isEmpty()) {
        Text(
          stringResource(R.string.app_bench_no_models),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }
      models.forEach { m ->
        val last = rows.filter { it.model == m.name && it.ok }.maxByOrNull { it.whenMs }
        Card(Modifier.fillMaxWidth()) {
          Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
              checked = m.name in selected,
              onCheckedChange = { if (it) selected.add(m.name) else selected.remove(m.name) },
            )
            Column(Modifier.weight(1f)) {
              Text(m.displayName.ifBlank { m.name }, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
              Text(
                (if (m.runtimeHelper is LlamaCppModelHelper) "GGUF" else "LiteRT") + " · ${DownloadLinkFormat.size(m.totalBytes)}" +
                  (last?.let { " · ${"%.1f".format(it.decodeTps)} t/s" } ?: stringResource(R.string.app_bench_not_measured)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
      // ── Controles de la medición ──
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(stringResource(R.string.app_bench_how_to_measure), style = MaterialTheme.typography.titleSmall)
          Text(
            stringResource(R.string.app_bench_same_config),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          BenchSlider(
            stringResource(R.string.app_bench_prefill_label),
            prefillTokens,
            16,
            4096,
            16,
          ) { prefillTokens = it }
          BenchSlider(
            stringResource(R.string.app_bench_decode_label),
            decodeTokens,
            16,
            1024,
            16,
          ) { decodeTokens = it }
          BenchSlider(
            stringResource(R.string.app_bench_runs_label),
            runs,
            1,
            10,
            1,
          ) { runs = it }
          if (acceleratorOptions.isNotEmpty()) {
            Text(
              stringResource(R.string.app_bench_accelerator_heading),
              style = MaterialTheme.typography.labelMedium,
              modifier = Modifier.padding(top = 4.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(
                selected = accelerator.isBlank() && !compareAccel,
                onClick = { accelerator = ""; compareAccel = false },
                label = { Text(stringResource(R.string.app_bench_accel_auto)) },
              )
              FilterChip(
                selected = compareAccel,
                onClick = { compareAccel = !compareAccel; accelerator = "" },
                label = { Text(stringResource(R.string.app_bench_compare_engines)) },
              )
              acceleratorOptions.forEach { label ->
                FilterChip(
                  selected = accelerator == label && !compareAccel,
                  onClick = { accelerator = label; compareAccel = false },
                  label = { Text(label) },
                )
              }
            }
            Text(
              stringResource(
                when {
                  anyGguf && compareAccel -> R.string.app_bench_gguf_compare_note
                  compareAccel -> R.string.app_bench_compare_note
                  anyGguf -> R.string.app_bench_gguf_accel_note
                  else -> R.string.app_bench_auto_note
                }
              ),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(checked = warmup, onCheckedChange = { warmup = it })
        Text(stringResource(R.string.app_bench_warmup_label), style = MaterialTheme.typography.bodySmall)
      }

      if (anyGguf) {
        Card(Modifier.fillMaxWidth()) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              stringResource(R.string.app_bench_gguf_settings_title),
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              stringResource(R.string.app_bench_gguf_settings_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              NumField(
                stringResource(R.string.app_bench_threads_label),
                cfg.threads,
                Modifier.weight(1f),
              ) { setCfg(cfg.copy(threads = it.coerceIn(0, 16))) }
              NumField(
                stringResource(R.string.app_bench_threads_batch_label),
                cfg.threadsBatch,
                Modifier.weight(1f),
              ) { setCfg(cfg.copy(threadsBatch = it.coerceIn(0, 16))) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              NumField("nBatch", cfg.nBatch, Modifier.weight(1f)) { setCfg(cfg.copy(nBatch = it.coerceIn(1, 4096))) }
              NumField("nUBatch", cfg.nUBatch, Modifier.weight(1f)) { setCfg(cfg.copy(nUBatch = it.coerceIn(1, 4096))) }
            }
            Text(stringResource(R.string.app_bench_flash_heading), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf(
                stringResource(R.string.app_bench_flash_auto),
                stringResource(R.string.app_bench_flash_off),
                stringResource(R.string.app_bench_flash_on),
              ).forEachIndexed { i, l ->
                FilterChip(selected = cfg.flash == i, onClick = { setCfg(cfg.copy(flash = i)) }, label = { Text(l) })
              }
            }
            Text(stringResource(R.string.app_bench_kv_type), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              BenchCfg.KV.forEachIndexed { i, l ->
                FilterChip(selected = cfg.kv == i, onClick = { setCfg(cfg.copy(kv = i)) }, label = { Text(l) })
              }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Switch(checked = cfg.repack, onCheckedChange = { setCfg(cfg.copy(repack = it)) })
              Text(stringResource(R.string.app_bench_repack), style = MaterialTheme.typography.bodySmall)
              Switch(checked = cfg.noMmap, onCheckedChange = { setCfg(cfg.copy(noMmap = it)) })
              Text(stringResource(R.string.app_bench_no_mmap), style = MaterialTheme.typography.bodySmall)
            }
            Text(
              stringResource(R.string.app_bench_sweep_heading),
              style = MaterialTheme.typography.labelMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf(
                "" to stringResource(R.string.app_bench_sweep_none),
                "nbatch" to "nBatch",
                "hilos" to stringResource(R.string.app_bench_sweep_threads),
                "hilosl" to stringResource(R.string.app_bench_sweep_threads_read),
                "flash" to stringResource(R.string.app_bench_sweep_flash),
                "kv" to stringResource(R.string.app_bench_sweep_kv),
              ).forEach { (k, l) ->
                FilterChip(selected = sweepParam == k, onClick = { sweepParam = k }, label = { Text(l) })
              }
            }
            if (sweepParam.isNotBlank()) {
              OutlinedTextField(
                value = sweepText,
                onValueChange = { sweepText = it.filter { c -> c.isDigit() || c == ',' || c == ' ' }.take(40) },
                label = { Text(stringResource(R.string.app_bench_sweep_values_label)) },
                supportingText = { Text(stringResource(R.string.app_bench_sweep_values_support)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              Text(
                stringResource(R.string.app_bench_sweep_reload_note, BenchMath.parseSweep(sweepText).size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(enabled = selected.isNotEmpty(), onClick = { run() }) {
          Text(stringResource(R.string.app_bench_run_button, selected.size))
        }
        if (anyGguf) {
          OutlinedButton(onClick = { runAuto() }) { Text(stringResource(R.string.app_bench_auto_optimize)) }
        }
        TextButton(onClick = { showPrompt = !showPrompt }) {
          Text(
            stringResource(
              if (showPrompt) R.string.app_bench_hide_prompt else R.string.app_bench_show_prompt
            )
          )
        }
      }
      if (anyGguf) {
        Text(
          stringResource(
            R.string.app_bench_auto_desc,
            AutoTune.maxTests(Runtime.getRuntime().availableProcessors()),
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (showPrompt) {
        Text(BenchPrompt.forPrefill(prefillTokens), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }

      // ── Resultados ──
      if (rows.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(R.string.app_bench_results), style = MaterialTheme.typography.titleSmall)
          TextButton(onClick = { store.clear(); rows = emptyList() }) { Text(stringResource(R.string.app_bench_clear)) }
        }
        val ranked = BenchMath.rank(rows, totalRamMb)
        appliedNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        val failed = rows.filter { !it.ok }.take(5)
        ranked.forEachIndexed { i, top ->
          ModelResults(
            pos = i + 1, top = top, all = rows.filter { it.ok && it.model == top.model },
            totalRamMb = totalRamMb,
            onApply = {
              val c = BenchCfg.parse(top.cfg)
              val ps = EnginePerfStore(context)
              ps.save(ps.load().copy(threads = c.threads, nBatch = c.nBatch, nUBatch = c.nUBatch,
                flashAttn = c.flash, kvType = c.kv, noMmap = c.noMmap, repack = c.repack, threadsBatch = c.threadsBatch))
              appliedNote = context.getString(R.string.app_bench_applied_note, c.label())
            },
          )
        }
        failed.forEach { r ->
          Text(
            "✗ ${r.model}: ${r.error}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    }
  }
}

@Composable
private fun BenchSlider(label: String, value: Int, min: Int, max: Int, step: Int, onValue: (Int) -> Unit) {
  Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
      Text("$value", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
    Slider(
      value = value.coerceIn(min, max).toFloat(),
      onValueChange = { raw -> onValue(((raw / step).roundToInt() * step).coerceIn(min, max)) },
      valueRange = min.toFloat()..max.toFloat(),
      steps = (((max - min) / step) - 1).coerceAtLeast(0),
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

@Composable
private fun NumField(label: String, value: Int, modifier: Modifier, onValue: (Int) -> Unit) {
  var text by remember(value) { mutableStateOf(value.toString()) }
  OutlinedTextField(
    value = text,
    onValueChange = { t ->
      text = t.filter(Char::isDigit).take(6)
      text.toIntOrNull()?.let(onValue)
    },
    label = { Text(label) },
    singleLine = true,
    modifier = modifier,
  )
}

/** Un modelo con todas sus configuraciones medidas; la mejor por puntuación va marcada. */
@Composable
private fun ModelResults(pos: Int, top: BenchRow, all: List<BenchRow>, totalRamMb: Int, onApply: () -> Unit) {
  Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("$pos · ${top.model}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 2)
        Text("${"%.0f".format(BenchMath.score(top, totalRamMb))} pts", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        Metric("%.1f".format(top.decodeTps), stringResource(R.string.app_bench_metric_generation))
        Metric("%.1f".format(top.prefillTps), stringResource(R.string.app_bench_metric_reading))
      }
      val accelSuffix = if (top.accel.isNotBlank()) " · ${top.accel}" else ""
      Text(
        stringResource(
          R.string.app_bench_metrics_detail,
          top.engine,
          accelSuffix,
          "%.1f".format(top.ttftMs / 1000f),
          if (top.promptExact) "" else "≈",
          top.promptTokens,
          top.outTokens,
          "%.2f".format(top.ramMb / 1024f),
          "%.0f".format(top.loadSec),
          top.reps,
          "%.0f".format(top.totalSec),
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (top.engine == "GGUF") {
        Text(
          stringResource(R.string.app_bench_tested_configs),
          style = MaterialTheme.typography.labelMedium,
        )
        all.sortedByDescending { BenchMath.score(it, totalRamMb) }.forEach { r ->
          val best = r === top
          Text(
            (if (best) "★ " else "• ") + BenchCfg.parse(r.cfg).label() + "\n   " +
              stringResource(
                R.string.app_bench_config_row_detail,
                "%.1f".format(r.decodeTps),
                "%.1f".format(r.prefillTps),
                "%.1f".format(r.ramMb / 1024f),
              ),
            style = MaterialTheme.typography.bodySmall,
            color = if (best) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        OutlinedButton(onClick = onApply) {
          Text(stringResource(R.string.app_bench_apply_best))
        }
      } else if (all.map { it.accel }.distinct().size > 1) {
        // El mismo modelo medido con varios motores: se comparan aquí, en una sola tarjeta.
        Text(
          stringResource(R.string.app_bench_measured_engines),
          style = MaterialTheme.typography.labelMedium,
        )
        all.groupBy { it.accel }
          .map { (_, v) -> v.maxBy { BenchMath.score(it, totalRamMb) } }
          .sortedByDescending { BenchMath.score(it, totalRamMb) }
          .forEach { r ->
            val best = r.accel == top.accel
            Text(
              (if (best) "★ " else "• ") +
                stringResource(
                  R.string.app_bench_engine_row_detail,
                  r.accel,
                  "%.1f".format(r.decodeTps),
                  "%.1f".format(r.prefillTps),
                  "%.1f".format(r.ramMb / 1024f),
                ),
              style = MaterialTheme.typography.bodySmall,
              color = if (best) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        Text(
          stringResource(R.string.app_bench_choose_winner_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun Metric(value: String, label: String) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = MaterialTheme.typography.headlineSmall)
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}
