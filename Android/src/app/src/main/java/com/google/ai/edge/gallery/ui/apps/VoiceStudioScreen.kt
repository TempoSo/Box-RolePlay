package com.google.ai.edge.gallery.ui.apps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.TtsSettingsStore
import com.google.ai.edge.gallery.data.characters.WavReader
import com.google.ai.edge.gallery.tts.CLEAN_SNR_DB
import com.google.ai.edge.gallery.tts.Voice
import com.google.ai.edge.gallery.tts.ReferenceDenoiser
import com.google.ai.edge.gallery.tts.chooseReferenceDenoiser
import com.google.ai.edge.gallery.tts.VoiceAudioDecoder
import com.google.ai.edge.gallery.tts.VoiceCleaner
import com.google.ai.edge.gallery.tts.VoiceDenoiser
import com.google.ai.edge.gallery.tts.VoiceDpdfNet
import com.google.ai.edge.gallery.tts.VoiceFx
import com.google.ai.edge.gallery.tts.VoiceLab
import com.google.ai.edge.gallery.tts.VoiceLabConfig
import com.google.ai.edge.gallery.tts.VoiceLabSettings
import com.google.ai.edge.gallery.i18n.NexoLocale
import com.google.ai.edge.gallery.tts.VoiceLibrary
import com.google.ai.edge.gallery.tts.VoiceQuality
import com.google.ai.edge.gallery.tts.VoiceQualityAudit
import com.google.ai.edge.gallery.tts.VoiceRecorder
import com.google.ai.edge.gallery.tts.VoiceScript
import com.google.ai.edge.gallery.tts.VoiceStore
import com.google.ai.edge.gallery.tts.WavWriter
import com.google.ai.edge.gallery.tts.KokoroModelFiles
import com.google.ai.edge.gallery.tts.KokoroVoiceMix
import com.google.ai.edge.gallery.tts.KokoroVoices
import com.google.ai.edge.gallery.tts.MediaPipePocketModelFiles
import com.google.ai.edge.gallery.tts.PocketPktv
import com.google.ai.edge.gallery.tts.TtsSamples
import com.google.ai.edge.gallery.tts.SupertonicVoiceStyle
import com.google.ai.edge.gallery.tts.SupertonicVoices
import com.google.ai.edge.gallery.tts.TtsManager
import com.google.ai.edge.gallery.tts.TtsModelType
import com.google.ai.edge.gallery.tts.TtsModels
import com.google.ai.edge.gallery.tts.TtsVoiceRef
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class StudioSample(val bytes: ByteArray, val name: String, val pcm: WavReader.Pcm) {
  val seconds: Float get() = pcm.seconds
}

private data class StudioVariant(
  val key: String,
  val label: String,
  val wav: ByteArray,
  val report: VoiceCleaner.Report,
  val assessment: VoiceQuality.Assessment,
  val notes: List<String>,
)

private data class StudioAnalysis(
  /** Selección después de la cadena de efectos, aún sin limpiar. */
  val fxWav: ByteArray,
  val fxNotes: List<String>,
  val gatePct: Float,
  /** Referencia para Pocket: DPDFNet o RNNoise (según ajuste) y pausas naturales. Es la que se guarda. */
  val reference: StudioVariant,
  /** Con qué se limpió la referencia guardada, para explicarlo en el paso 4. */
  val referenceDenoiser: ReferenceDenoiser,
  /** SNR estimado de la toma antes de procesarla (dB); null si no se pudo medir. */
  val sourceSnrDb: Float?,
  val basic: StudioVariant,
  val enhanced: StudioVariant?,
  val dpdfnet: StudioVariant?,
  val before: VoiceLab.Metrics,
  val after: VoiceLab.Metrics,
  val pitchHz: Float?,
) {
  fun variant(key: String): StudioVariant =
    when (key) {
      "rnnoise" -> enhanced ?: reference
      "dpdfnet" -> dpdfnet ?: reference
      "basic" -> basic
      else -> reference
    }
}

private data class Take(
  val id: String,
  val sample: StudioSample,
  val analysis: StudioAnalysis?,
  val createdAt: Long,
  val rating: Int = 0,
)

private fun parseTags(text: String): List<String> =
  text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

/** Analiza una vez el tramo elegido y produce las variantes limpias para la comparación. */
private fun buildAnalysis(
  context: Context,
  sample: StudioSample,
  fromSec: Float,
  toSec: Float,
  config: VoiceLabConfig,
): StudioAnalysis {
  val selected = VoiceLab.slice(sample.pcm.samples, sample.pcm.sampleRate, fromSec, toSec)
  val fx = VoiceFx.apply(selected, sample.pcm.sampleRate, config.fx, context)
  fun variant(key: String, label: String, result: VoiceCleaner.Result, notes: List<String>): StudioVariant {
    val samples = if (config.normalize) VoiceLab.normalizePeak(result.samples, config.targetPeak) else result.samples
    return StudioVariant(
      key,
      label,
      WavWriter.pcm16Mono(samples, result.sampleRate),
      result.report,
      VoiceQuality.assess(result.report, context),
      notes,
    )
  }
  // Pocket TTS clona el suelo de ruido y el nivel de la referencia. Se calculan las dos limpiezas
  // disponibles para poder escucharlas; el ajuste decide cuál se guarda.
  val rnnoise = if (config.rnnoise) VoiceDenoiser.denoise(fx.samples, sample.pcm.sampleRate) else null
  val cleanRnnoise = rnnoise?.takeIf { it.applied }
  val dpdfnet =
    if (VoiceDpdfNet.isReady(context)) VoiceDpdfNet.denoise(context, fx.samples, sample.pcm.sampleRate) else null
  val cleanDpdfnet = dpdfnet?.takeIf { it.applied }
  val sourceSnr = VoiceCleaner.estimateSnrDb(selected, sample.pcm.sampleRate)
  val referenceDenoiser =
    chooseReferenceDenoiser(cleanRnnoise != null, cleanDpdfnet != null, config.dpdfnetReference, sourceSnr)
  val referenceInput =
    when (referenceDenoiser) {
      ReferenceDenoiser.DPDFNET -> cleanDpdfnet!!.samples
      // RNNoise recorta las altas; se recuperan de la toma original solo donde hay voz.
      ReferenceDenoiser.RNNOISE -> VoiceCleaner.restoreHighs(cleanRnnoise!!.samples, fx.samples, sample.pcm.sampleRate)
      ReferenceDenoiser.NONE -> fx.samples
    }
  val referenceNotes =
    fx.notes +
      when (referenceDenoiser) {
        ReferenceDenoiser.DPDFNET -> listOf(context.getString(R.string.vs_note_ref_dpdfnet))
        ReferenceDenoiser.RNNOISE -> listOf(context.getString(R.string.vs_note_ref_rnnoise))
        ReferenceDenoiser.NONE ->
          if (sourceSnr != null && sourceSnr >= CLEAN_SNR_DB)
            listOf(context.getString(R.string.vs_note_ref_clean_snr, sourceSnr))
          else emptyList()
      }
  // La referencia conserva el ritmo hablado: Pocket TTS clona también las pausas de la muestra.
  val reference =
    VoiceCleaner.clean(
      referenceInput,
      sample.pcm.sampleRate,
      config.maxSeconds,
      VoiceCleaner.PauseMode.NATURAL,
      config.maxPauseSec,
      context = context,
    )
  val referenceVariant =
    variant(
      "reference",
      context.getString(R.string.vs_variant_reference),
      reference,
      referenceNotes + reference.report.notes + listOf(context.getString(R.string.vs_note_natural_pauses, config.maxPauseSec)),
    )
  val basic = VoiceCleaner.clean(fx.samples, sample.pcm.sampleRate, config.maxSeconds, context = context)
  val basicVariant = variant("basic", context.getString(R.string.vs_variant_clean), basic, fx.notes + basic.report.notes)
  val enhancedVariant =
    if (cleanRnnoise != null) {
      val result = VoiceCleaner.clean(cleanRnnoise.samples, sample.pcm.sampleRate, config.maxSeconds, context = context)
      variant(
        "rnnoise",
        context.getString(R.string.vs_variant_with_rnnoise),
        result,
        fx.notes + result.report.notes + VoiceDenoiser.describe(cleanRnnoise.speechProbability, context),
      )
    } else null
  val dpdfnetVariant =
    if (cleanDpdfnet != null) {
      val result = VoiceCleaner.clean(cleanDpdfnet.samples, sample.pcm.sampleRate, config.maxSeconds, context = context)
      variant(
        "dpdfnet",
        context.getString(R.string.vs_variant_with_dpdfnet),
        result,
        fx.notes + result.report.notes + listOf(context.getString(R.string.vs_note_dpdfnet)),
      )
    } else null
  return StudioAnalysis(
    WavWriter.pcm16Mono(fx.samples, sample.pcm.sampleRate),
    fx.notes,
    fx.gateReducedPct,
    referenceVariant,
    referenceDenoiser,
    sourceSnr,
    basicVariant,
    enhancedVariant,
    dpdfnetVariant,
    VoiceLab.metrics(selected, sample.pcm.sampleRate),
    VoiceLab.metrics(fx.samples, sample.pcm.sampleRate),
    VoiceLab.pitch(fx.samples, sample.pcm.sampleRate),
  )
}

/** Reproductor desechable para comparar señales; una sola a la vez y siempre liberado. */
private class WavPlayer {
  private var mp: android.media.MediaPlayer? = null
  private var token = 0

  /**
   * Devuelve un token de esta reproducción. Los avisos de fin/error de una reproducción anterior
   * llegan tarde y, sin el token, podían apagar el estado de la nueva mientras seguía sonando.
   */
  fun play(path: String, onDone: (Int) -> Unit): Int {
    stop()
    val mine = token
    val player = android.media.MediaPlayer()
    val started =
      runCatching {
        player.setDataSource(path)
        player.setOnCompletionListener { onDone(mine) }
        // Sin prepare(), start() falla con estado inválido (-38) y no se oye nada.
        player.setOnErrorListener { _, _, _ -> onDone(mine); true }
        player.prepare()
        player.start()
      }.isSuccess
    if (started) mp = player
    else {
      runCatching { player.release() }
      onDone(mine)
    }
    return mine
  }

  fun stop() {
    token++
    runCatching { mp?.stop() }
    runCatching { mp?.release() }
    mp = null
  }
}

/**
 * Voice Studio: estudio de voz de bolsillo, aislado y 100 % local. Graba, recorta, aplica efectos,
 * limpia, compara cinco versiones, puntúa tomas y guarda una biblioteca de referencias para Pocket
 * TTS. Nada de texto aquí: la generación con texto sigue en «Texto a voz».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceStudioScreen(onBack: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val store = remember { VoiceStore(context) }
  val defaultVoiceStore = remember { TtsSettingsStore(context) }
  var config by remember { mutableStateOf(VoiceLabSettings.load(context)) }
  var tab by remember { mutableIntStateOf(0) }
  var source by remember { mutableStateOf<StudioSample?>(null) }
  var analysis by remember { mutableStateOf<StudioAnalysis?>(null) }
  var from by remember { mutableStateOf(0f) }
  var to by remember { mutableStateOf(1f) }
  var cursor by remember { mutableFloatStateOf(0f) }
  var cursorSet by remember { mutableStateOf(false) }
  var voiceName by remember { mutableStateOf("") }
  var voiceTags by remember { mutableStateOf("") }
  var voiceNotes by remember { mutableStateOf("") }
  val appLanguage = remember { NexoLocale.effectiveCode(context) }
  var voiceLanguage by remember { mutableStateOf(appLanguage) }
  var variantKey by remember { mutableStateOf("reference") }
  var useAsDefault by remember { mutableStateOf(true) }
  var busy by remember { mutableStateOf(false) }
  var recording by remember { mutableStateOf(false) }
  var recSeconds by remember { mutableIntStateOf(0) }
  var recLevel by remember { mutableFloatStateOf(0f) }
  var playing by remember { mutableStateOf<String?>(null) }
  var playToken by remember { mutableIntStateOf(0) }
  var advanced by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  var voices by remember { mutableStateOf(store.all()) }
  // Estado observable: leer SharedPreferences durante la composición no avisaba a Compose y el
  // cambio de predeterminada solo se veía al cambiar de pestaña.
  var defaultPath by remember { mutableStateOf(defaultVoiceStore.defaultVoicePath()) }
  var exporting by remember { mutableStateOf<Voice?>(null) }
  var deleting by remember { mutableStateOf<Voice?>(null) }
  var editing by remember { mutableStateOf<Voice?>(null) }
  var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
  var showReport by remember { mutableStateOf(false) }
  var importName by remember { mutableStateOf("") }
  var importTags by remember { mutableStateOf("") }
  var importNotes by remember { mutableStateOf("") }
  var importLanguage by remember { mutableStateOf(appLanguage) }
  var importUseDefault by remember { mutableStateOf(true) }
  var importStatus by remember { mutableStateOf("") }
  val ttsSpeaking by TtsManager.speaking.collectAsState()
  val activeTtsModel = TtsModels.active(context)
  val activeTtsType = activeTtsModel?.type
  val activeTtsReady = activeTtsModel?.complete == true
  val takes = remember { mutableStateListOf<Take>() }
  val undo = remember { mutableStateListOf<StudioSample>() }
  val stopFlag = remember { AtomicBoolean(false) }
  val player = remember { WavPlayer() }
  val peaks = remember(source) { source?.let { VoiceLab.waveform(it.pcm.samples) } ?: FloatArray(180) }

  fun changeConfig(next: VoiceLabConfig) {
    config = next
    VoiceLabSettings.save(context, next)
  }

  fun setDefault(path: String?) {
    defaultVoiceStore.setDefaultVoicePath(path)
    defaultPath = path
  }

  fun clearCursor() {
    cursor = 0f
    cursorSet = false
  }

  fun secFrom(): Float = source?.let { it.pcm.seconds * from } ?: 0f

  fun secTo(): Float = source?.let { it.pcm.seconds * to } ?: 0f

  fun playBytes(key: String, bytes: ByteArray?) {
    if (bytes == null) return
    if (playing == key) {
      player.stop()
      playing = null
      return
    }
    // Antes de reescribir el WAV en caché hay que soltar el reproductor anterior: si no, puede
    // seguir leyendo el archivo mientras se sobrescribe y se oye entrecortado.
    player.stop()
    val file = File(context.cacheDir, "voice_lab_${key.replace(Regex("[^A-Za-z0-9]"), "_")}.wav")
    file.writeBytes(bytes)
    playing = key
    playToken = player.play(file.absolutePath) { finished ->
      if (finished == playToken) playing = null
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      stopFlag.set(true)
      player.stop()
    }
  }

  // La reproducción TTS de una voz importada no usa MediaPlayer: al callar se limpia el botón.
  androidx.compose.runtime.LaunchedEffect(ttsSpeaking) {
    if (!ttsSpeaking && playing?.endsWith(":tts") == true) playing = null
  }

  fun runAnalysis(sample: StudioSample, a: Float, b: Float, takeId: String? = null) {
    busy = true
    scope.launch {
      val result = runCatching { withContext(Dispatchers.Default) { buildAnalysis(context, sample, a, b, config) } }
      busy = false
      result
        .onFailure { Toast.makeText(context, context.getString(R.string.vs_toast_analysis_failed), Toast.LENGTH_LONG).show() }
        .onSuccess { value ->
          if (takeId == null) {
            analysis = value
            // La referencia es la toma completa que se guarda y la que clona Pocket TTS.
            variantKey = "reference"
          } else {
            val i = takes.indexOfFirst { it.id == takeId }
            if (i >= 0) takes[i] = takes[i].copy(analysis = value)
          }
        }
    }
  }

  fun analyzeAllTakes() {
    busy = true
    scope.launch {
      takes.toList().forEach { take ->
        if (take.analysis == null) {
          runCatching { withContext(Dispatchers.Default) { buildAnalysis(context, take.sample, 0f, take.sample.seconds, config) } }
            .onSuccess { value ->
              val i = takes.indexOfFirst { it.id == take.id }
              if (i >= 0) takes[i] = takes[i].copy(analysis = value)
            }
        }
      }
      busy = false
    }
  }

  fun ingest(bytes: ByteArray, name: String, asTake: Boolean) {
    scope.launch {
      val pcm = withContext(Dispatchers.IO) { WavReader.parse(bytes) }
      if (pcm == null) {
        Toast.makeText(context, context.getString(R.string.vs_toast_wav_unreadable), Toast.LENGTH_LONG).show()
        return@launch
      }
      val sample = StudioSample(bytes, name, pcm)
      player.stop()
      playing = null
      source = sample
      from = 0f
      to = 1f
      clearCursor()
      undo.clear()
      analysis = null
      variantKey = "reference"
      voiceName = name.substringBeforeLast('.').ifBlank { context.getString(R.string.vs_default_voice_name) }
      tab = 0
      val id = UUID.randomUUID().toString()
      val kept = asTake && config.keepOriginal
      if (kept) takes.add(0, Take(id, sample, null, System.currentTimeMillis()))
      if (config.autoAnalyze) runAnalysis(sample, 0f, sample.seconds, if (kept) id else null)
    }
  }

  /**
   * WAV entra directo por [WavReader]; cualquier otro audio se convierte con los códecs del sistema
   * a WAV PCM16 mono a 24 kHz antes de seguir por el mismo pipeline.
   */
  fun openAudio(uri: Uri, asTake: Boolean) {
    scope.launch {
      val name =
        runCatching {
          context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
          }
        }.getOrNull() ?: uri.lastPathSegment ?: context.getString(R.string.vs_default_sample_filename)
      val loaded =
        withContext(Dispatchers.IO) {
          val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
          if (bytes != null && WavReader.parse(bytes) != null) {
            bytes to true
          } else {
            VoiceAudioDecoder.decode(context, uri)?.let { it to false }
          }
        }
      if (loaded == null) {
        Toast.makeText(context, context.getString(R.string.vs_toast_audio_read_failed), Toast.LENGTH_LONG).show()
        return@launch
      }
      val (data, directWav) = loaded
      val base = VoiceLibrary.nameFromFileName(context, name)
      ingest(data, if (directWav) name else "$base.wav", asTake)
    }
  }

  fun applyTrim() {
    val s = source ?: return
    val cut = VoiceLab.slice(s.pcm.samples, s.pcm.sampleRate, secFrom(), secTo())
    val wav = WavWriter.pcm16Mono(cut, s.pcm.sampleRate)
    val pcm = WavReader.parse(wav) ?: return
    undo.add(s)
    player.stop()
    playing = null
    source = StudioSample(wav, s.name, pcm)
    from = 0f
    to = 1f
    clearCursor()
    analysis = null
    Toast.makeText(context, context.getString(R.string.vs_toast_trim_applied, pcm.seconds), Toast.LENGTH_SHORT).show()
  }

  fun undoTrim() {
    if (undo.isEmpty()) return
    source = undo.removeAt(undo.lastIndex)
    from = 0f
    to = 1f
    clearCursor()
    analysis = null
  }

  fun startRecording() {
    stopFlag.set(false)
    recording = true
    recSeconds = 0
    recLevel = 0f
    scope.launch {
      val wav =
        withContext(Dispatchers.IO) {
          VoiceRecorder.recordWav(stopFlag, { recSeconds = it }, { recLevel = it })
        }
      recording = false
      recLevel = 0f
      if (wav == null) Toast.makeText(context, context.getString(R.string.vs_toast_record_failed), Toast.LENGTH_LONG).show()
      else ingest(wav, context.getString(R.string.vs_take_name, takes.size + 1), asTake = true)
    }
  }

  val askMic =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
      if (ok) startRecording() else Toast.makeText(context, context.getString(R.string.vs_toast_mic_permission), Toast.LENGTH_SHORT).show()
    }

  val pickAudio =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) openAudio(uri, asTake = false)
    }

  val importAudio =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) openAudio(uri, asTake = true)
    }

  val exportWav =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri: Uri? ->
      val voice = exporting
      exporting = null
      if (uri != null && voice != null) {
        scope.launch(Dispatchers.IO) {
          runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(File(store.pathOf(voice.id)).readBytes()) } }
        }
      }
    }

  val exportBytes =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri: Uri? ->
      val bytes = pendingBytes
      pendingBytes = null
      if (uri != null && bytes != null) {
        scope.launch(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } } }
      }
    }

  fun refresh() {
    voices = store.all()
  }

  val importSupertonic =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        val model = TtsModels.active(context)?.takeIf { it.type == TtsModelType.SUPERTONIC && it.complete }
        if (model == null) {
          importStatus = context.getString(R.string.vs_status_supertonic_model_required)
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          return@launch
        }
        val display =
          runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
              ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
          }.getOrNull()
        val bytes =
          withContext(Dispatchers.IO) {
            val raw = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (raw == null) null
            else if (raw.isNotEmpty() && raw[0].toInt().toChar() == '{') {
              runCatching { SupertonicVoiceStyle.desdeJson(String(raw, Charsets.UTF_8)) }.getOrNull()
            } else raw
          }
        if (bytes == null) {
          Toast.makeText(context, context.getString(R.string.vs_toast_style_convert_failed), Toast.LENGTH_LONG).show()
          return@launch
        }
        val name = importName.trim().ifBlank { VoiceLibrary.nameFromFileName(context, display ?: uri.lastPathSegment ?: context.getString(R.string.vs_default_supertonic_name)) }
        val saved =
          withContext(Dispatchers.IO) {
            store.addSupertonicStyle(bytes, name, parseTags(importTags), importNotes, importLanguage)
          }
        if (saved == null) {
          Toast.makeText(context, context.getString(R.string.vs_toast_invalid_supertonic_bin), Toast.LENGTH_LONG).show()
        } else {
          if (importUseDefault) setDefault(saved.ref)
          importName = ""
          importTags = ""
          importNotes = ""
          importStatus = context.getString(R.string.vs_status_supertonic_saved, saved.name)
          refresh()
          Toast.makeText(context, context.getString(R.string.vs_toast_supertonic_imported), Toast.LENGTH_SHORT).show()
        }
      }
    }

  val importMediaPipe =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        val display =
          runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
              ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
          }.getOrNull()
        val bytes =
          withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
          }
        if (bytes == null) {
          Toast.makeText(context, context.getString(R.string.vs_toast_file_read_failed), Toast.LENGTH_LONG).show()
        } else {
          val name = importName.trim().ifBlank { VoiceLibrary.nameFromFileName(context, display ?: uri.lastPathSegment ?: context.getString(R.string.vs_default_pktv_voice_name)) }
          val saved =
            withContext(Dispatchers.IO) {
              store.addMediaPipeVoice(bytes, name, parseTags(importTags), importNotes, importLanguage)
            }
          if (saved == null) {
            importStatus = store.lastNotes.joinToString(" ").ifBlank { context.getString(R.string.vs_status_pktv_import_failed) }
            Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          } else {
            if (importUseDefault) setDefault(saved.ref)
            importName = ""
            importTags = ""
            importNotes = ""
            importStatus = context.getString(R.string.vs_status_pktv_saved, saved.name, saved.ref.removePrefix("mediapipe:"))
            refresh()
            Toast.makeText(context, context.getString(R.string.vs_toast_mediapipe_imported), Toast.LENGTH_SHORT).show()
          }
        }
      }
    }

  val importKokoro =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        val model = TtsModels.active(context)?.takeIf { it.type == TtsModelType.KOKORO && it.complete }
        if (model == null) {
          importStatus = context.getString(R.string.vs_status_kokoro_model_required)
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          return@launch
        }
        val files = KokoroModelFiles.resolve(model.dir)
        if (files == null) {
          importStatus = context.getString(R.string.vs_status_kokoro_incomplete)
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          return@launch
        }
        val display =
          runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
              ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
          }.getOrNull()
        val json =
          withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
          }
        if (json == null) {
          importStatus = context.getString(R.string.vs_toast_file_read_failed)
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          return@launch
        }
        val available = KokoroVoices.available(KokoroModelFiles.estimatedVoices(model.dir))
        val preparado =
          withContext(Dispatchers.IO) {
            runCatching {
              val recipe = KokoroVoiceMix.parseJson(json, available, context)
              val bytes = KokoroVoiceMix.mezclarDesdeArchivo(files.voices, recipe, context)
              recipe to bytes
            }
          }
        val par = preparado.getOrNull()
        if (par == null) {
          importStatus = preparado.exceptionOrNull()?.message ?: context.getString(R.string.vs_status_kokoro_json_failed)
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          return@launch
        }
        val (recipe, bytes) = par
        val name =
          importName.trim().ifBlank {
            recipe.name.ifBlank { VoiceLibrary.nameFromFileName(context, display ?: uri.lastPathSegment ?: context.getString(R.string.vs_default_kokoro_mix_name)) }
          }
        val notes = importNotes.trim().ifBlank { context.getString(R.string.vs_kokoro_mix_notes, recipe.summary()) }
        val saved =
          withContext(Dispatchers.IO) {
            store.addKokoroMix(bytes, recipe.langCode, name, parseTags(importTags), notes)
          }
        if (saved == null) {
          importStatus = store.lastNotes.joinToString(" ").ifBlank { context.getString(R.string.vs_status_kokoro_save_failed) }
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
        } else {
          TtsManager.release()
          if (importUseDefault) setDefault(saved.ref)
          importName = ""
          importTags = ""
          importNotes = ""
          importStatus = context.getString(R.string.vs_status_kokoro_saved, saved.name, recipe.summary())
          refresh()
          Toast.makeText(context, context.getString(R.string.vs_toast_kokoro_imported), Toast.LENGTH_SHORT).show()
        }
      }
    }

  fun saveVoice() {
    val result = analysis ?: return
    // Se guarda siempre la referencia, aunque la comparación esté viendo otra variante: es la que
    // Pocket TTS usa para clonar y la que conserva el ritmo hablado.
    val bytes = result.reference.wav
    val score = result.reference.assessment.score
    scope.launch {
      val saved =
        withContext(Dispatchers.IO) {
          store.addReady(bytes, voiceName.ifBlank { context.getString(R.string.vs_default_voice_name) }, parseTags(voiceTags), score, voiceNotes, voiceLanguage)
        }
      if (saved == null) {
        Toast.makeText(context, context.getString(R.string.vs_toast_save_voice_failed), Toast.LENGTH_LONG).show()
      } else {
        if (useAsDefault) setDefault(store.pathOf(saved.id))
        refresh()
        tab = 2
        Toast.makeText(context, context.getString(R.string.vs_toast_voice_saved), Toast.LENGTH_SHORT).show()
      }
    }
  }

  fun loadTake(take: Take) {
    player.stop()
    playing = null
    source = take.sample
    from = 0f
    to = 1f
    clearCursor()
    undo.clear()
    analysis = take.analysis
    variantKey = "reference"
    voiceName = take.sample.name
    tab = 0
  }

  NexoScaffold(
    title = stringResource(R.string.vs_title),
    subtitle = stringResource(R.string.vs_subtitle),
    onBack = onBack,
  ) {
    Column(Modifier.fillMaxSize()) {
      TabRow(selectedTabIndex = tab) {
        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.vs_tab_studio)) })
        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.vs_tab_takes)) })
        Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(R.string.vs_tab_library)) })
        Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text(stringResource(R.string.vs_tab_import)) })
        Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text(stringResource(R.string.vs_tab_guide)) })
      }
      Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        when (tab) {
          0 -> {
            Text(stringResource(R.string.vs_section_capture), style = MaterialTheme.typography.titleSmall)
            Text(
              stringResource(R.string.vs_capture_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { pickAudio.launch(arrayOf("audio/*")) },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.AudioFile, null)
                Text(stringResource(R.string.vs_choose_audio))
              }
              Button(
                onClick = {
                  if (recording) stopFlag.set(true)
                  else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                  else askMic.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.weight(1f),
              ) {
                Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, null)
                Text(if (recording) stringResource(R.string.vs_stop_with_seconds, recSeconds) else stringResource(R.string.vs_record))
              }
            }
            if (recording) {
              LinearProgressIndicator(Modifier.fillMaxWidth())
              VoiceMeter(recLevel)
              val inputDb = (20 * kotlin.math.log10(recLevel.coerceAtLeast(1e-5f).toDouble())).toInt()
              Text(
                stringResource(
                  if (recLevel >= 0.95f) R.string.vs_input_clipping else R.string.vs_input_level,
                  inputDb,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (recLevel >= 0.95f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            source?.let { sample ->
              HorizontalDivider()
              Text(stringResource(R.string.vs_section_edit), style = MaterialTheme.typography.titleSmall)
              Text(stringResource(R.string.vs_sample_info, sample.name, sample.seconds), style = MaterialTheme.typography.bodyMedium)
              Text(
                stringResource(R.string.vs_edit_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              VoiceWaveform(
                peaks,
                from,
                to,
                cursor,
                onRange = { a, b -> from = a; to = b },
                onCursor = { cursor = it; cursorSet = true },
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  stringResource(R.string.vs_selection_info, secFrom(), secTo(), secTo() - secFrom()),
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  if (cursorSet) stringResource(R.string.vs_cursor_position, sample.seconds * cursor) else stringResource(R.string.vs_cursor_unset),
                  style = MaterialTheme.typography.labelLarge,
                  color = if (cursorSet) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = { from = 0f; to = 1f; clearCursor() }) { Text(stringResource(R.string.vs_range_all)) }
                TextButton(onClick = { from = cursor.coerceAtMost(to - 0.05f) }, enabled = cursorSet) { Text(stringResource(R.string.vs_mark_start)) }
                TextButton(onClick = { to = cursor.coerceAtLeast(from + 0.05f) }, enabled = cursorSet) { Text(stringResource(R.string.vs_mark_end)) }
                TextButton(onClick = { from = (from - 0.01f).coerceAtLeast(0f) }) { Text("−10 ms") }
                TextButton(onClick = { to = (to + 0.01f).coerceAtMost(1f) }) { Text("+10 ms") }
                Button(onClick = { applyTrim() }) { Text(stringResource(R.string.vs_apply_trim)) }
                OutlinedButton(onClick = { undoTrim() }, enabled = undo.isNotEmpty()) { Text(stringResource(R.string.vs_undo)) }
              }
              val raw = VoiceLab.metrics(VoiceLab.slice(sample.pcm.samples, sample.pcm.sampleRate, secFrom(), secTo()), sample.pcm.sampleRate)
              val pitchText = analysis?.pitchHz?.let { "%.0f Hz".format(it) } ?: stringResource(R.string.vs_na)
              Text(
                stringResource(
                  R.string.vs_stats_before_fx,
                  raw.peakDb,
                  raw.rmsDb,
                  pitchText,
                  raw.clippedPct,
                ),
                style = MaterialTheme.typography.bodySmall,
              )
              analysis?.let { a ->
                Text(
                  stringResource(R.string.vs_stats_after_fx, a.after.peakDb, a.after.rmsDb, a.gatePct),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }

              TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) stringResource(R.string.vs_hide_fx) else stringResource(R.string.vs_show_fx)) }
              if (advanced) {
                Text(stringResource(R.string.vs_fx_preset), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                  VoiceFx.PRESETS.forEach { (name, chain) ->
                    FilterChip(
                      selected = config.preset == name,
                      onClick = { changeConfig(config.copy(preset = name, fx = chain)) },
                      label = { Text(VoiceFx.presetLabel(context, name)) },
                    )
                  }
                }
                SliderRow(stringResource(R.string.vs_fx_gate), "%.0f dB".format(config.fx.gateDb), (config.fx.gateDb + 70f) / 60f, 0f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(gateDb = -70f + v * 60f)))
                }
                SliderRow(stringResource(R.string.vs_fx_compressor), "%.1f:1".format(config.fx.compRatio), (config.fx.compRatio - 1f) / 7f, 0f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(compRatio = 1f + v * 7f)))
                }
                SliderRow(stringResource(R.string.vs_fx_deesser), "${(config.fx.deEsser * 100).toInt()} %", config.fx.deEsser, 0f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(deEsser = v)))
                }
                SliderRow(stringResource(R.string.vs_fx_presence), "%.2f".format(config.fx.brightness), config.fx.brightness, -1f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(brightness = v)))
                }
                SliderRow(stringResource(R.string.vs_fx_fades), "${config.fx.fadeMs} ms", config.fx.fadeMs / 100f, 0f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(fadeMs = (v * 100f).toInt())))
                }
                SwitchRow(stringResource(R.string.vs_trim_silence_title), stringResource(R.string.vs_trim_silence_detail), config.fx.trimSilence) {
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(trimSilence = it)))
                }
                HorizontalDivider()
                SwitchRow(stringResource(R.string.vs_rnnoise_title), stringResource(R.string.vs_rnnoise_detail), config.rnnoise) { changeConfig(config.copy(rnnoise = it)) }
                SwitchRow(
                  stringResource(R.string.vs_dpdfnet_ref_title),
                  stringResource(R.string.vs_dpdfnet_ref_detail),
                  config.dpdfnetReference,
                  enabled = VoiceDpdfNet.isLibraryAvailable(),
                ) { changeConfig(config.copy(dpdfnetReference = it)) }
                if (!VoiceDpdfNet.isLibraryAvailable()) {
                  Text(
                    stringResource(R.string.vs_dpdfnet_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                  )
                }
                SwitchRow(stringResource(R.string.vs_normalize_title), stringResource(R.string.vs_normalize_detail), config.normalize) { changeConfig(config.copy(normalize = it)) }
                SwitchRow(stringResource(R.string.vs_auto_analyze_title), stringResource(R.string.vs_auto_analyze_detail), config.autoAnalyze) { changeConfig(config.copy(autoAnalyze = it)) }
                SwitchRow(stringResource(R.string.vs_keep_original_title), stringResource(R.string.vs_keep_original_detail), config.keepOriginal) { changeConfig(config.copy(keepOriginal = it)) }
                SliderRow(stringResource(R.string.vs_target_peak), "%.2f".format(config.targetPeak), config.targetPeak, 0.3f..0.8f) { v -> changeConfig(config.copy(targetPeak = v)) }
                Text(stringResource(R.string.vs_max_seconds, config.maxSeconds.toInt()), style = MaterialTheme.typography.bodySmall)
                Slider(value = config.maxSeconds, onValueChange = { changeConfig(config.copy(maxSeconds = it)) }, valueRange = 6f..12f)
                Text(stringResource(R.string.vs_max_pause, config.maxPauseSec), style = MaterialTheme.typography.bodySmall)
                Slider(value = config.maxPauseSec, onValueChange = { changeConfig(config.copy(maxPauseSec = it)) }, valueRange = 0.4f..1.5f)
              }
              Button(onClick = { runAnalysis(sample, secFrom(), secTo()) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) stringResource(R.string.vs_processing) else stringResource(R.string.vs_apply_chain))
              }
              if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            analysis?.let { result ->
              HorizontalDivider()
              Text(stringResource(R.string.vs_section_compare), style = MaterialTheme.typography.titleSmall)
              val chosen = result.variant(variantKey)
              // Se reinicia al cambiar de variante: cada comprobación es de la señal elegida.
              var audioCheck by remember(result, variantKey) { mutableStateOf<VoiceQualityAudit.Report?>(null) }
              var checking by remember(result, variantKey) { mutableStateOf(false) }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(selected = variantKey == "reference", onClick = { variantKey = "reference" }, label = { Text(stringResource(R.string.vs_variant_reference)) })
                FilterChip(selected = variantKey == "basic", onClick = { variantKey = "basic" }, label = { Text(stringResource(R.string.vs_variant_clean)) })
                result.enhanced?.let {
                  FilterChip(selected = variantKey == "rnnoise", onClick = { variantKey = "rnnoise" }, label = { Text("RNNoise") })
                }
                result.dpdfnet?.let {
                  FilterChip(selected = variantKey == "dpdfnet", onClick = { variantKey = "dpdfnet" }, label = { Text("DPDFNet") })
                }
              }
              val qualityLevel = stringResource(chosen.assessment.level.labelRes)
              Text(
                stringResource(R.string.vs_quality, qualityLevel, chosen.assessment.score),
                style = MaterialTheme.typography.titleMedium,
                color =
                  when (chosen.assessment.level) {
                    VoiceQuality.Level.BUENA -> MaterialTheme.colorScheme.primary
                    VoiceQuality.Level.MEJORABLE -> MaterialTheme.colorScheme.tertiary
                    VoiceQuality.Level.MALA -> MaterialTheme.colorScheme.error
                  },
              )
              val snrBefore = chosen.report.snrDb?.let { "%.0f dB".format(it) } ?: stringResource(R.string.vs_na)
              val snrAfter = chosen.report.snrAfterDb?.let { "%.0f dB".format(it) } ?: stringResource(R.string.vs_na)
              Text(
                stringResource(
                  R.string.vs_stats_duration,
                  chosen.report.inSeconds,
                  chosen.report.outSeconds,
                  snrBefore,
                  snrAfter,
                  chosen.report.clippedPct,
                ),
                style = MaterialTheme.typography.bodySmall,
              )
              Text(
                stringResource(
                  R.string.vs_stats_voice,
                  chosen.report.speechSeconds / chosen.report.outSeconds.coerceAtLeast(0.01f) * 100f,
                  chosen.report.speechSeconds,
                  chosen.report.outSeconds,
                  chosen.report.longestPauseSec,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              (result.fxNotes + chosen.notes + chosen.assessment.tips).distinct().forEach { note ->
                Text("• $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                OutlinedButton(onClick = { playBytes("original", source?.bytes) }, modifier = Modifier.widthIn(min = 96.dp)) {
                  Text(if (playing == "original") stringResource(R.string.vs_stop) else stringResource(R.string.vs_play_original))
                }
                OutlinedButton(onClick = { playBytes("fx", result.fxWav) }, modifier = Modifier.widthIn(min = 96.dp)) {
                  Text(if (playing == "fx") stringResource(R.string.vs_stop) else stringResource(R.string.vs_play_fx))
                }
                OutlinedButton(onClick = { playBytes("reference", result.reference.wav) }, modifier = Modifier.widthIn(min = 110.dp)) {
                  Text(if (playing == "reference") stringResource(R.string.vs_stop) else stringResource(R.string.vs_play_reference))
                }
                OutlinedButton(onClick = { playBytes("basic", result.basic.wav) }, modifier = Modifier.widthIn(min = 96.dp)) {
                  Text(if (playing == "basic") stringResource(R.string.vs_stop) else stringResource(R.string.vs_play_clean))
                }
                result.enhanced?.let {
                  OutlinedButton(onClick = { playBytes("rnnoise", it.wav) }, modifier = Modifier.widthIn(min = 110.dp)) {
                    Text(if (playing == "rnnoise") stringResource(R.string.vs_stop) else stringResource(R.string.vs_play_rnnoise))
                  }
                }
                result.dpdfnet?.let {
                  OutlinedButton(onClick = { playBytes("dpdfnet", it.wav) }, modifier = Modifier.widthIn(min = 110.dp)) {
                    Text(if (playing == "dpdfnet") stringResource(R.string.vs_stop) else stringResource(R.string.vs_play_dpdfnet))
                  }
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = { showReport = true }) { Text(stringResource(R.string.vs_technical_report)) }
                TextButton(
                  onClick = {
                    if (checking) return@TextButton
                    checking = true
                    scope.launch {
                      val report =
                        withContext(Dispatchers.Default) {
                          WavReader.parse(chosen.wav)?.let { VoiceQualityAudit.analyze(it.samples, it.sampleRate) }
                        }
                      checking = false
                      if (report == null) {
                        Toast.makeText(context, context.getString(R.string.vs_toast_variant_wav_failed), Toast.LENGTH_LONG).show()
                      } else {
                        audioCheck = report
                      }
                    }
                  },
                  enabled = !checking,
                ) {
                  Text(if (checking) stringResource(R.string.vs_checking) else stringResource(R.string.vs_check_audio))
                }
                TextButton(onClick = { pendingBytes = result.variant(variantKey).wav; exportBytes.launch("${voiceName.ifBlank { context.getString(R.string.vs_voice_filename) }}_${variantKey}.wav") }) {
                  Text(stringResource(R.string.vs_export_wav))
                }
                TextButton(onClick = { pendingBytes = result.fxWav; exportBytes.launch("${voiceName.ifBlank { context.getString(R.string.vs_voice_filename) }}_fx.wav") }) {
                  Text(stringResource(R.string.vs_export_fx))
                }
              }
              audioCheck?.let { report ->
                Card(Modifier.fillMaxWidth()) {
                  Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.vs_audio_check_title, chosen.label), style = MaterialTheme.typography.titleSmall)
                    if (report.clean) {
                      Text(
                        stringResource(R.string.vs_audio_check_clean),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    } else {
                      Text(
                        stringResource(R.string.vs_audio_check_tap_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      report.warnings.forEachIndexed { index, warning ->
                        val warningKind = stringResource(warning.kind.labelRes)
                        TextButton(
                          onClick = {
                            val pcm = WavReader.parse(chosen.wav)
                            if (pcm != null) {
                              val from = (warning.startSec - 0.2f).coerceAtLeast(0f)
                              val to = (warning.endSec + 0.2f).coerceAtMost(pcm.seconds)
                              if (to > from) {
                                val slice = VoiceLab.slice(pcm.samples, pcm.sampleRate, from, to)
                                playBytes("check:$index", WavWriter.pcm16Mono(slice, pcm.sampleRate))
                              }
                            }
                          },
                        ) {
                          Text(stringResource(R.string.vs_warning_item, warningKind, warning.startSec, warning.endSec))
                        }
                      }
                    }
                  }
                }
              }

              Text(stringResource(R.string.vs_section_save), style = MaterialTheme.typography.titleSmall)
              Text(
                when (analysis?.referenceDenoiser) {
                  ReferenceDenoiser.DPDFNET ->
                    stringResource(R.string.vs_save_note_dpdfnet)
                  ReferenceDenoiser.RNNOISE ->
                    stringResource(R.string.vs_save_note_rnnoise)
                  else -> {
                    val snr = analysis?.sourceSnrDb
                    if (snr != null && snr >= CLEAN_SNR_DB)
                      stringResource(R.string.vs_save_note_clean_snr, snr)
                    else
                      stringResource(R.string.vs_save_note_default)
                  }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedTextField(value = voiceName, onValueChange = { voiceName = it }, label = { Text(stringResource(R.string.vs_field_voice_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
              VoiceLanguageChips(selected = voiceLanguage, onSelect = { voiceLanguage = it })
              OutlinedTextField(value = voiceTags, onValueChange = { voiceTags = it }, label = { Text(stringResource(R.string.vs_field_tags)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                VoiceLibrary.FIXED_TAGS.forEach { tag ->
                  FilterChip(
                    selected = tag in parseTags(voiceTags),
                    onClick = {
                      val tags = parseTags(voiceTags).toMutableList()
                      if (tag in tags) tags.remove(tag) else tags.add(tag)
                      voiceTags = tags.joinToString(", ")
                    },
                    label = { Text(VoiceLibrary.tagLabel(context, tag)) },
                  )
                }
              }
              OutlinedTextField(value = voiceNotes, onValueChange = { voiceNotes = it }, label = { Text(stringResource(R.string.vs_field_notes)) }, modifier = Modifier.fillMaxWidth())
              SwitchRow(stringResource(R.string.vs_use_default_title), stringResource(R.string.vs_use_default_detail), useAsDefault) { useAsDefault = it }
              Button(onClick = { saveVoice() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.vs_save_to_library)) }
              TextButton(onClick = { tab = 2 }) { Text(stringResource(R.string.vs_view_library)) }
            }
          }

          1 -> {
            Text(stringResource(R.string.vs_tab_takes), style = MaterialTheme.typography.titleSmall)
            Text(
              stringResource(R.string.vs_takes_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Text(stringResource(R.string.vs_script_title), style = MaterialTheme.typography.titleSmall)
            Text(
              stringResource(R.string.vs_script_detail),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
              value = config.script,
              onValueChange = { changeConfig(config.copy(script = it)) },
              label = { Text(stringResource(R.string.vs_field_script)) },
              modifier = Modifier.fillMaxWidth(),
              minLines = 3,
              maxLines = 6,
            )
            val scriptSeconds = VoiceScript.estimateSeconds(config.script)
            val scriptFit = VoiceScript.fit(scriptSeconds)
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                VoiceScript.describe(context, scriptSeconds),
                style = MaterialTheme.typography.bodySmall,
                color =
                  when (scriptFit) {
                    VoiceScript.Fit.IDEAL -> MaterialTheme.colorScheme.primary
                    VoiceScript.Fit.CORTO -> MaterialTheme.colorScheme.tertiary
                    VoiceScript.Fit.LARGO -> MaterialTheme.colorScheme.error
                  },
                modifier = Modifier.weight(1f),
              )
              TextButton(onClick = { changeConfig(config.copy(script = VoiceScript.defaultFor(context))) }) {
                Icon(Icons.Rounded.Refresh, null)
                Text(stringResource(R.string.vs_script_restore_default))
              }
            }
            Text(
              stringResource(R.string.vs_script_estimate_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = {
                  if (recording) stopFlag.set(true)
                  else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                  else askMic.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.weight(1f),
              ) {
                Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, null)
                Text(if (recording) stringResource(R.string.vs_stop_with_seconds, recSeconds) else stringResource(R.string.vs_record_take))
              }
              OutlinedButton(onClick = { importAudio.launch(arrayOf("audio/*")) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Add, null)
                Text(stringResource(R.string.vs_import_action))
              }
            }
            if (recording) VoiceMeter(recLevel)
            OutlinedButton(onClick = { analyzeAllTakes() }, enabled = !busy && takes.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
              Text(if (busy) stringResource(R.string.vs_analyzing) else stringResource(R.string.vs_analyze_all_takes))
            }
            if (takes.isEmpty()) {
              Text(stringResource(R.string.vs_no_takes_hint), style = MaterialTheme.typography.bodyMedium)
            }
            takes.forEachIndexed { i, take ->
              Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    val takeScore =
                      take.analysis?.let { "${it.variant(variantKey).assessment.score}/100" }
                        ?: stringResource(R.string.vs_unanalyzed)
                    Text(
                      stringResource(R.string.vs_take_summary, takes.size - i, take.sample.seconds, takeScore),
                      style = MaterialTheme.typography.titleSmall,
                      modifier = Modifier.weight(1f),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { takes.removeAt(i) }) { Icon(Icons.Rounded.Delete, null) }
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    (1..5).forEach { star ->
                      FilterChip(
                        selected = take.rating >= star,
                        onClick = {
                          takes[i] = take.copy(rating = if (take.rating == star) star - 1 else star)
                        },
                        label = { Text("★") },
                      )
                    }
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { playBytes("take:${take.id}:original", take.sample.bytes) }, modifier = Modifier.weight(1f)) {
                      Text(if (playing == "take:${take.id}:original") stringResource(R.string.vs_stop) else stringResource(R.string.vs_preview))
                    }
                    take.analysis?.let { a ->
                      OutlinedButton(onClick = { playBytes("take:${take.id}:limpia", a.variant(variantKey).wav) }, modifier = Modifier.weight(1f)) {
                        Text(if (playing == "take:${take.id}:limpia") stringResource(R.string.vs_stop) else stringResource(R.string.vs_preview_clean))
                      }
                    }
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (take.analysis == null) {
                      OutlinedButton(onClick = { runAnalysis(take.sample, 0f, take.sample.seconds, take.id) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.vs_analyze)) }
                    } else {
                      Button(onClick = { loadTake(take) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.vs_use_in_studio)) }
                    }
                    OutlinedButton(
                      onClick = {
                        pendingBytes = take.sample.bytes
                        exportBytes.launch(take.sample.name)
                      },
                      modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.vs_export_original)) }
                  }
                }
              }
            }
            Button(
              onClick = {
                val best = takes.maxByOrNull { (it.analysis?.variant(variantKey)?.assessment?.score ?: -1) + it.rating * 4 }
                if (best != null && best.analysis != null) loadTake(best)
                else Toast.makeText(context, context.getString(R.string.vs_toast_analyze_takes_first), Toast.LENGTH_SHORT).show()
              },
              enabled = takes.isNotEmpty(),
              modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.vs_choose_best_take)) }
          }

          2 -> {
            Text(stringResource(R.string.vs_library_title), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.vs_search_placeholder)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              IconButton(onClick = { importAudio.launch(arrayOf("audio/*")) }) {
                Icon(Icons.Rounded.Add, stringResource(R.string.vs_cd_import_wav))
              }
            }
            val shown = VoiceLibrary.search(voices, query)
            if (shown.isEmpty()) {
              Text(stringResource(R.string.vs_no_matching_voices), style = MaterialTheme.typography.bodyMedium)
            }
            shown.forEach { voice ->
              val voiceRef = if (voice.isWav()) store.pathOf(voice.id) else voice.ref
              val requiredEngine = VoiceLibrary.modelType(voice)
              val compatible = VoiceLibrary.compatibleWith(voice, activeTtsType, activeTtsReady)
              Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(voice.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (voice.score > 0) Text("${voice.score}/100", style = MaterialTheme.typography.labelSmall)
                  }
                  Text(
                    listOfNotNull(
                      voice.engineLabel(context),
                      if (voice.durationMs > 0) VoiceLibrary.formatDuration(voice.durationMs) else null,
                      voice.tags.joinToString(" · ") { VoiceLibrary.tagLabel(context, it) }.ifBlank { null },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (voice.notes.isNotBlank()) {
                    Text(voice.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                  }
                  if (!compatible && !voice.isWav()) {
                    Text(
                      stringResource(
                        R.string.vs_blocked_voice,
                        requiredEngine?.label ?: stringResource(R.string.vs_other_engine),
                        activeTtsType?.label ?: stringResource(R.string.vs_none_engine),
                        requiredEngine?.label ?: stringResource(R.string.vs_its_engine),
                      ),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.error,
                    )
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                      onClick = {
                        if (voice.isWav()) {
                          scope.launch {
                            val bytes = withContext(Dispatchers.IO) { runCatching { File(store.pathOf(voice.id)).readBytes() }.getOrNull() }
                            playBytes("voice:${voice.id}", bytes)
                          }
                        } else {
                          val key = "voice:${voice.id}:tts"
                          if (playing == key) {
                            TtsManager.stop()
                            playing = null
                          } else {
                            TtsManager.currentCharacterId = ""
                            playing = key
                            val sample =
                              when (voice.engine) {
                                Voice.ENGINE_SUPERTONIC -> SupertonicVoices.sample(voice.language.ifBlank { defaultVoiceStore.supertonicLang() })
                                Voice.ENGINE_KOKORO -> KokoroVoices.sample(TtsVoiceRef.kokoroFileLang(voice.ref).orEmpty())
                                else -> TtsSamples.forVoice(context, voice.language)
                              }
                            TtsManager.speakAs(context, sample, voiceRef)
                          }
                        }
                      },
                      enabled = voice.isWav() || compatible,
                      modifier = Modifier.weight(1f),
                      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                      val key = if (voice.isWav()) "voice:${voice.id}" else "voice:${voice.id}:tts"
                      Icon(if (playing == key) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                      Text(
                        if (playing == key) stringResource(R.string.vs_stop) else stringResource(R.string.vs_preview_voice),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    if (defaultPath == voiceRef) {
                      // Sin check ni relleno ancho: en pantallas estrechas «Predeterminada» se partía en dos líneas.
                      Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                      ) {
                        Text(
                          stringResource(R.string.vs_default_badge),
                          style = MaterialTheme.typography.labelMedium,
                          maxLines = 1,
                          softWrap = false,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    } else {
                      OutlinedButton(
                        onClick = { setDefault(voiceRef) },
                        enabled = compatible,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                      ) {
                        Text(
                          stringResource(R.string.vs_set_default),
                          style = MaterialTheme.typography.labelMedium,
                          maxLines = 1,
                          softWrap = false,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                  Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = { editing = voice }) { Icon(Icons.Rounded.Edit, stringResource(R.string.vs_cd_edit)) }
                    if (voice.isWav()) {
                      IconButton(onClick = { exporting = voice; exportWav.launch("${voice.name}.wav") }) {
                        Icon(Icons.Rounded.Download, stringResource(R.string.vs_cd_export))
                      }
                    }
                    IconButton(onClick = { deleting = voice }) { Icon(Icons.Rounded.Delete, stringResource(R.string.vs_delete)) }
                  }
                }
              }
            }
          }

          3 -> {
            Text(stringResource(R.string.vs_import_title), style = MaterialTheme.typography.titleMedium)
            Text(
              stringResource(R.string.vs_import_intro),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Text(stringResource(R.string.vs_import_common_data), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
              value = importName,
              onValueChange = { importName = it },
              label = { Text(stringResource(R.string.vs_field_import_name)) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = importTags,
              onValueChange = { importTags = it },
              label = { Text(stringResource(R.string.vs_field_tags)) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = importNotes,
              onValueChange = { importNotes = it },
              label = { Text(stringResource(R.string.vs_field_import_notes)) },
              modifier = Modifier.fillMaxWidth(),
            )
            VoiceLanguageChips(selected = importLanguage, onSelect = { importLanguage = it })
            SwitchRow(stringResource(R.string.vs_use_default_import_title), stringResource(R.string.vs_use_default_detail), importUseDefault) { importUseDefault = it }
            if (importStatus.isNotBlank()) {
              Text(importStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            HorizontalDivider()
            Text(stringResource(R.string.vs_supertonic_section), style = MaterialTheme.typography.titleSmall)
            val activeSuper = activeTtsModel
            val superListo = activeSuper?.type == TtsModelType.SUPERTONIC && activeSuper.complete
            Text(
              if (superListo)
                stringResource(R.string.vs_supertonic_ready_hint)
              else
                stringResource(R.string.vs_supertonic_not_ready_hint),
              style = MaterialTheme.typography.bodySmall,
              color = if (superListo) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = { importSupertonic.launch(arrayOf("*/*")) },
              enabled = superListo,
              modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.vs_choose_supertonic_file)) }
            HorizontalDivider()
            val activeKokoro = TtsModels.active(context)
            Text(stringResource(R.string.vs_kokoro_section), style = MaterialTheme.typography.titleSmall)
            Text(
              if (activeKokoro?.type == TtsModelType.KOKORO && activeKokoro.complete)
                stringResource(R.string.vs_kokoro_ready_hint)
              else
                stringResource(R.string.vs_kokoro_not_ready_hint),
              style = MaterialTheme.typography.bodySmall,
              color = if (activeKokoro?.type == TtsModelType.KOKORO) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = { importKokoro.launch(arrayOf("*/*")) },
              enabled = activeKokoro?.type == TtsModelType.KOKORO && activeKokoro.complete,
              modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.vs_choose_kokoro_file)) }
            HorizontalDivider()
            val activeMedia = TtsModels.active(context)
            Text(stringResource(R.string.vs_mediapipe_section), style = MaterialTheme.typography.titleSmall)
            Text(
              if (activeMedia?.type == TtsModelType.MEDIAPIPE && activeMedia.complete)
                stringResource(R.string.vs_mediapipe_ready_hint, activeMedia.label)
              else
                stringResource(R.string.vs_mediapipe_not_ready_hint),
              style = MaterialTheme.typography.bodySmall,
              color = if (activeMedia?.type == TtsModelType.MEDIAPIPE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = { importMediaPipe.launch(arrayOf("*/*")) },
              enabled = activeMedia?.type == TtsModelType.MEDIAPIPE && activeMedia.complete,
              modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.vs_choose_pktv_file)) }
            Text(
              stringResource(R.string.vs_pktv_format_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { tab = 2 }) { Text(stringResource(R.string.vs_view_library)) }
          }

          4 -> {
            Text(stringResource(R.string.vs_guide_title), style = MaterialTheme.typography.titleMedium)
            Text(
              stringResource(R.string.vs_guide_intro),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(
              stringResource(R.string.vs_guide_step1),
              stringResource(R.string.vs_guide_step2),
              stringResource(R.string.vs_guide_step3),
              stringResource(R.string.vs_guide_step4),
              stringResource(R.string.vs_guide_step5),
              stringResource(R.string.vs_guide_step6),
              stringResource(R.string.vs_guide_step7),
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            HorizontalDivider()
            Text(stringResource(R.string.vs_limits_title), style = MaterialTheme.typography.titleSmall)
            listOf(
              stringResource(R.string.vs_limit1),
              stringResource(R.string.vs_limit2),
              stringResource(R.string.vs_limit3),
              stringResource(R.string.vs_limit4),
              stringResource(R.string.vs_limit5),
              stringResource(R.string.vs_limit6),
              stringResource(R.string.vs_limit7),
              stringResource(R.string.vs_limit8),
              stringResource(R.string.vs_limit9),
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
          }
        }
      }
    }
  }

  deleting?.let { voice ->
    AlertDialog(
      onDismissRequest = { deleting = null },
      title = { Text(stringResource(R.string.vs_dialog_delete_title)) },
      text = { Text(stringResource(R.string.vs_dialog_delete_message, voice.name)) },
      confirmButton = {
        TextButton(
          onClick = {
            val ref = if (voice.isWav()) store.pathOf(voice.id) else voice.ref
            store.delete(voice.id)
            if (voice.engine == Voice.ENGINE_KOKORO) TtsManager.release()
            if (defaultPath == ref) setDefault(null)
            if (playing == "voice:${voice.id}") {
              player.stop()
              playing = null
            }
            deleting = null
            refresh()
          },
        ) { Text(stringResource(R.string.vs_delete)) }
      },
      dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.vs_cancel)) } },
    )
  }

  editing?.let { voice ->
    var editName by remember(voice.id) { mutableStateOf(voice.name) }
    var editTags by remember(voice.id) { mutableStateOf(voice.tags.joinToString(", ")) }
    var editNotes by remember(voice.id) { mutableStateOf(voice.notes) }
    var editLanguage by remember(voice.id) { mutableStateOf(voice.language) }
    AlertDialog(
      onDismissRequest = { editing = null },
      title = { Text(stringResource(R.string.vs_dialog_edit_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = editName, onValueChange = { editName = it }, label = { Text(stringResource(R.string.vs_field_name)) }, singleLine = true)
          VoiceLanguageChips(selected = editLanguage, onSelect = { editLanguage = it })
          OutlinedTextField(value = editTags, onValueChange = { editTags = it }, label = { Text(stringResource(R.string.vs_field_tags_short)) }, singleLine = true)
          OutlinedTextField(value = editNotes, onValueChange = { editNotes = it }, label = { Text(stringResource(R.string.vs_field_notes)) })
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            store.update(voice.id, editName, parseTags(editTags), editNotes, editLanguage)
            editing = null
            refresh()
          },
        ) { Text(stringResource(R.string.vs_save)) }
      },
      dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.vs_cancel)) } },
    )
  }

  showReport.let { visible ->
    if (!visible) return@let
    val sample = source
    val info = sample?.let { VoiceLab.info(it.bytes) }
    AlertDialog(
      onDismissRequest = { showReport = false },
      title = { Text(stringResource(R.string.vs_technical_report)) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(stringResource(R.string.vs_report_file, sample?.name ?: "—"))
          val formatText = info?.format ?: stringResource(R.string.vs_unknown)
          Text(
            stringResource(
              R.string.vs_report_format,
              formatText,
              info?.sampleRate ?: 0,
              info?.channels ?: 0,
              info?.bits ?: 0,
            ),
          )
          Text(stringResource(R.string.vs_report_duration, info?.seconds ?: 0f, (info?.bytes ?: 0L) / 1024f))
          analysis?.let { a ->
            Text(stringResource(R.string.vs_report_peak, a.before.peakDb, a.after.peakDb))
            Text(stringResource(R.string.vs_report_rms, a.before.rmsDb, a.after.rmsDb))
            val reportPitch = a.pitchHz?.let { "%.0f Hz".format(it) } ?: stringResource(R.string.vs_na)
            Text(stringResource(R.string.vs_report_pitch, reportPitch, a.gatePct))
            Text(stringResource(R.string.vs_report_duration_clean, a.basic.report.inSeconds, a.basic.report.outSeconds))
            val reportSnrBefore = a.basic.report.snrDb?.let { "%.0f dB".format(it) } ?: stringResource(R.string.vs_na)
            val reportSnrAfter = a.basic.report.snrAfterDb?.let { "%.0f dB".format(it) } ?: stringResource(R.string.vs_na)
            Text(stringResource(R.string.vs_report_snr, reportSnrBefore, reportSnrAfter))
            (a.fxNotes + a.basic.notes + a.basic.assessment.tips).distinct().forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showReport = false }) { Text(stringResource(R.string.vs_close)) } },
    )
  }
}

@Composable
private fun SwitchRow(
  title: String,
  detail: String,
  checked: Boolean,
  enabled: Boolean = true,
  onChange: (Boolean) -> Unit,
) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
    Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
  }
}

@Composable
private fun SliderRow(
  title: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onChange: (Float) -> Unit,
) {
  Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
      Text(valueText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
  }
}

/** Chips para etiquetar una voz con su idioma (o dejarla sin idioma). */
@Composable
private fun VoiceLanguageChips(selected: String, onSelect: (String) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(stringResource(R.string.vs_field_language), style = MaterialTheme.typography.titleSmall)
    Row(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
      (listOf("" to stringResource(R.string.vs_language_none)) + VoiceLibrary.LANGUAGE_NAMES).forEach { (code, label) ->
        FilterChip(
          selected = VoiceLibrary.cleanLanguage(selected) == code,
          onClick = { onSelect(code) },
          label = { Text(label) },
        )
      }
    }
  }
}
