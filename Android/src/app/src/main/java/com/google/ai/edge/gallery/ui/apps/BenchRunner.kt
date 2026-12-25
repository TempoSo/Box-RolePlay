package com.google.ai.edge.gallery.ui.apps

import android.content.Context
import android.os.Debug
import android.os.SystemClock
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.characters.BenchCfg
import com.google.ai.edge.gallery.data.characters.BenchMath
import com.google.ai.edge.gallery.data.characters.BenchSample
import com.google.ai.edge.gallery.data.characters.EnginePerfSettings
import com.google.ai.edge.gallery.data.characters.BenchPrompt
import com.google.ai.edge.gallery.data.characters.BenchRow
import com.google.ai.edge.gallery.data.characters.LastEnginePerf
import com.google.ai.edge.gallery.runtime.runtimeHelper
import com.google.ai.edge.gallery.runtime.LlamaCppModelHelper
import com.google.ai.edge.gallery.ui.modelmanager.ModelInitializationStatusType
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Mide UN modelo de forma aislada: descarga lo que haya cargado, carga el modelo, le pasa el
 * prompt fijo de resumen ([BenchPrompt]) y lo vuelve a descargar. Funciona igual para GGUF y
 * LiteRT: el tiempo hasta el primer token y los tokens se miden aquí; en GGUF, además, se usan las
 * cifras reales del motor nativo (recuento de tokens del prompt y velocidades).
 */
object BenchRunner {
  private suspend fun waitFor(timeoutMs: Long, cond: () -> Boolean): Boolean {
    val t0 = SystemClock.elapsedRealtime()
    while (SystemClock.elapsedRealtime() - t0 < timeoutMs) {
      if (cond()) return true
      delay(200)
    }
    return cond()
  }

  private fun pssMb(): Int = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024

  private suspend fun unloadAll(context: Context, mm: ModelManagerViewModel, task: Task, models: List<Model>) {
    val loaded = models.filter { it.instance != null }
    loaded.forEach { mm.cleanupModel(context = context, task = task, model = it) }
    waitFor(30_000) { loaded.all { it.instance == null } }
  }

  /**
   * Mide un modelo con una configuración. [cfg] solo se aplica a GGUF (null en LiteRT). Se hace una
   * pasada de calentamiento que no cuenta (si [warmup]) y [reps] pasadas medidas que se promedian.
   * [prefillTokens] recorta el prompt fijo a ese tamaño aproximado y [accelerator] fuerza el motor de
   * LiteRT (CPU/GPU/NPU); en GGUF se ignora porque llama.cpp siempre corre en CPU.
   */
  suspend fun measure(
    context: Context,
    mm: ModelManagerViewModel,
    task: Task,
    model: Model,
    maxTokens: Int,
    cfg: BenchCfg?,
    reps: Int,
    warmup: Boolean,
    onStatus: (String) -> Unit,
    prefillTokens: Int = 0,
    accelerator: String? = null,
  ): BenchRow = withContext(Dispatchers.Default) {
    val helper = model.runtimeHelper
    val engine = if (helper is LlamaCppModelHelper) "GGUF" else "LiteRT"
    val prompt = BenchPrompt.forPrefill(prefillTokens)
    val useAccelerator = engine != "GGUF" && !accelerator.isNullOrBlank()
    val previousConfigValues = model.configValues
    if (useAccelerator) {
      model.configValues =
        model.configValues + (ConfigKeys.ACCELERATOR.label to accelerator!!)
    }
    val sizeMb = (model.totalBytes / (1024 * 1024)).toInt()
    val allModels = mm.getAllDownloadedModels() + model
    val cfgText = if (engine == "GGUF") (cfg ?: BenchCfg()).encode() else ""
    // Motor real de la medición, para poder comparar el mismo modelo en CPU y en GPU.
    val accelLabel =
      when {
        engine == "GGUF" -> Accelerator.CPU.label
        useAccelerator -> accelerator!!
        else ->
          model.getStringConfigValue(
            key = ConfigKeys.ACCELERATOR,
            defaultValue = Accelerator.CPU.label,
          )
      }
    fun fail(msg: String) =
      BenchRow(model = model.name, engine = engine, ok = false, error = msg, sizeMb = sizeMb,
        whenMs = System.currentTimeMillis(), cfg = cfgText, accel = accelLabel)

    // Una pasada: devuelve la muestra o el motivo del fallo.
    suspend fun runOnce(): Pair<BenchSample?, String> {
      LastEnginePerf.stats = null
      val finished = CompletableDeferred<Unit>()
      var errMsg: String? = null
      var chunks = 0
      var tFirst = -1L
      var stopped = false
      val t0 = SystemClock.elapsedRealtime()
      helper.runInference(
        model = model,
        input = prompt,
        resultListener = { part, done, thought ->
          if (part.isNotEmpty() || !thought.isNullOrEmpty()) {
            if (tFirst < 0) {
              tFirst = SystemClock.elapsedRealtime()
              onStatus(context.getString(R.string.bench_status_generating))
            }
            chunks++
          }
          if (done) finished.complete(Unit)
          else if (chunks >= maxTokens && !stopped) {
            stopped = true
            helper.stopResponse(model)
          }
        },
        cleanUpListener = {},
        onError = { m ->
          errMsg = m
          finished.complete(Unit)
        },
        coroutineScope = CoroutineScope(Dispatchers.Default),
        extraContext = mapOf("max_response_tokens" to maxTokens.toString()),
      )
      val ok = withTimeoutOrNull(600_000) { finished.await() } != null
      val tEnd = SystemClock.elapsedRealtime()
      if (!ok) helper.stopResponse(model)
      errMsg?.let { return null to it }
      if (!ok) return null to context.getString(R.string.bench_err_timeout)
      if (tFirst < 0) return null to context.getString(R.string.bench_err_no_output)
      val ttft = tFirst - t0
      val total = tEnd - t0
      val perf = LastEnginePerf.stats.takeIf { engine == "GGUF" }
      val pt = perf?.promptTokens ?: BenchMath.estimateTokens(prompt)
      val ot = perf?.generatedTokens ?: chunks
      return BenchSample(
        prefillTps = perf?.promptTokensPerSecond ?: BenchMath.prefillTps(pt, ttft),
        decodeTps = perf?.generationTokensPerSecond ?: BenchMath.decodeTps(ot, ttft, total),
        ttftMs = ttft, promptTokens = pt, outTokens = ot, totalMs = total, ramMb = pssMb(),
      ) to ""
    }

    try {
      onStatus(context.getString(R.string.bench_status_freeing_memory))
      unloadAll(context, mm, task, allModels)

      if (engine == "GGUF") {
        val c = cfg ?: BenchCfg()
        LlamaCppModelHelper.perfOverride =
          EnginePerfSettings(
            threads = c.threads, threadsBatch = c.threadsBatch, nBatch = c.nBatch, nUBatch = c.nUBatch, flashAttn = c.flash,
            kvType = c.kv, noMmap = c.noMmap, repack = c.repack, contextLength = c.ctx,
          ).sanitized()
      }
      onStatus(context.getString(R.string.bench_status_loading, engine))
      val tLoad = SystemClock.elapsedRealtime()
      mm.initializeModel(context = context, task = task, model = model, force = true)
      val loaded = waitFor(300_000) {
        val st = mm.uiState.value.modelInitializationStatus[model.name]?.status
        st == ModelInitializationStatusType.ERROR ||
          (st == ModelInitializationStatusType.INITIALIZED && helper.isModelReady(model))
      }
      val st = mm.uiState.value.modelInitializationStatus[model.name]?.status
      if (!loaded || st != ModelInitializationStatusType.INITIALIZED) return@withContext fail(context.getString(R.string.bench_err_not_loaded))
      val loadSec = (SystemClock.elapsedRealtime() - tLoad) / 1000f

      val samples = mutableListOf<BenchSample>()
      val total = reps + if (warmup) 1 else 0
      for (i in 0 until total) {
        val isWarm = warmup && i == 0
        onStatus(if (isWarm) context.getString(R.string.bench_status_warmup) else context.getString(R.string.bench_status_pass, i + (if (warmup) 0 else 1), reps))
        if (i > 0) {
          helper.prepareForAuxInference(model)
          delay(500)
        }
        val (sample, err) = runOnce()
        if (sample == null) return@withContext fail(err)
        if (!isWarm) samples.add(sample)
      }
      val avg = BenchMath.average(samples) ?: return@withContext fail(context.getString(R.string.bench_err_no_rounds))
      BenchRow(
        model = model.name, engine = engine, ok = true, loadSec = loadSec,
        promptTokens = avg.promptTokens, promptExact = engine == "GGUF", outTokens = avg.outTokens,
        ttftMs = avg.ttftMs, prefillTps = avg.prefillTps, decodeTps = avg.decodeTps,
        totalSec = avg.totalMs / 1000f, ramMb = avg.ramMb, sizeMb = sizeMb,
        whenMs = System.currentTimeMillis(), cfg = cfgText, reps = samples.size,
        accel = accelLabel,
      )
    } finally {
      LlamaCppModelHelper.perfOverride = null
      if (useAccelerator) model.configValues = previousConfigValues
      withContext(NonCancellable) {
        runCatching { helper.stopResponse(model) }
        unloadAll(context, mm, task, allModels)
      }
    }
  }
}
