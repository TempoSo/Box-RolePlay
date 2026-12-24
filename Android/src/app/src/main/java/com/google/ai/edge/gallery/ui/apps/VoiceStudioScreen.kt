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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
  val fx = VoiceFx.apply(selected, sample.pcm.sampleRate, config.fx)
  fun variant(key: String, label: String, result: VoiceCleaner.Result, notes: List<String>): StudioVariant {
    val samples = if (config.normalize) VoiceLab.normalizePeak(result.samples, config.targetPeak) else result.samples
    return StudioVariant(
      key,
      label,
      WavWriter.pcm16Mono(samples, result.sampleRate),
      result.report,
      VoiceQuality.assess(result.report),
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
        ReferenceDenoiser.DPDFNET -> listOf("Referencia con DPDFNet: conserva mejor los agudos que RNNoise.")
        ReferenceDenoiser.RNNOISE -> listOf("Referencia con RNNoise y altas recuperadas de la toma original (solo donde hay voz).")
        ReferenceDenoiser.NONE ->
          if (sourceSnr != null && sourceSnr >= CLEAN_SNR_DB)
            listOf("La toma ya es muy limpia (SNR ≈ %.0f dB): la referencia se guarda sin denoiser para no perder detalle.".format(sourceSnr))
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
    )
  val referenceVariant =
    variant(
      "reference",
      "Referencia",
      reference,
      referenceNotes + reference.report.notes + listOf("Pausas naturales: se conservan hasta %.1f s.".format(config.maxPauseSec)),
    )
  val basic = VoiceCleaner.clean(fx.samples, sample.pcm.sampleRate, config.maxSeconds)
  val basicVariant = variant("basic", "Limpia", basic, fx.notes + basic.report.notes)
  val enhancedVariant =
    if (cleanRnnoise != null) {
      val result = VoiceCleaner.clean(cleanRnnoise.samples, sample.pcm.sampleRate, config.maxSeconds)
      variant(
        "rnnoise",
        "Con RNNoise",
        result,
        fx.notes + result.report.notes + VoiceDenoiser.describe(cleanRnnoise.speechProbability),
      )
    } else null
  val dpdfnetVariant =
    if (cleanDpdfnet != null) {
      val result = VoiceCleaner.clean(cleanDpdfnet.samples, sample.pcm.sampleRate, config.maxSeconds)
      variant(
        "dpdfnet",
        "Con DPDFNet",
        result,
        fx.notes + result.report.notes + listOf("DPDFNet 48 kHz en CPU; no se realzan las altas para no duplicar el brillo."),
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
        .onFailure { Toast.makeText(context, "No se pudo analizar la muestra.", Toast.LENGTH_LONG).show() }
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
        Toast.makeText(context, "Ese WAV no es legible (se admite PCM de 8/16/24/32 bits o coma flotante).", Toast.LENGTH_LONG).show()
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
      voiceName = name.substringBeforeLast('.').ifBlank { "Voz de estudio" }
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
        }.getOrNull() ?: uri.lastPathSegment ?: "muestra.wav"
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
        Toast.makeText(context, "No se pudo leer ese audio. Prueba WAV, MP3, M4A, OGG o FLAC.", Toast.LENGTH_LONG).show()
        return@launch
      }
      val (data, directWav) = loaded
      val base = VoiceLibrary.nameFromFileName(name)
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
    Toast.makeText(context, "Recorte aplicado: %.1f s".format(pcm.seconds), Toast.LENGTH_SHORT).show()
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
      if (wav == null) Toast.makeText(context, "No se pudo grabar (¿micrófono en uso?).", Toast.LENGTH_LONG).show()
      else ingest(wav, "Toma ${takes.size + 1}", asTake = true)
    }
  }

  val askMic =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
      if (ok) startRecording() else Toast.makeText(context, "Sin permiso de micrófono no se puede grabar.", Toast.LENGTH_SHORT).show()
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
          importStatus = "Activa un modelo Supertonic 3 completo antes de importar un estilo."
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
          Toast.makeText(context, "No se pudo convertir el estilo. Usa el JSON de Supertonic 3 o un voice.bin de una voz.", Toast.LENGTH_LONG).show()
          return@launch
        }
        val name = importName.trim().ifBlank { VoiceLibrary.nameFromFileName(display ?: uri.lastPathSegment ?: "Estilo Supertonic") }
        val saved =
          withContext(Dispatchers.IO) {
            store.addSupertonicStyle(bytes, name, parseTags(importTags), importNotes)
          }
        if (saved == null) {
          Toast.makeText(context, "Ese archivo no es un voice.bin de Supertonic 3 válido (51.760 bytes, dimensiones 1×50×256 + 1×8×16).", Toast.LENGTH_LONG).show()
        } else {
          if (importUseDefault) setDefault(saved.ref)
          importName = ""
          importTags = ""
          importNotes = ""
          importStatus = "Estilo Supertonic guardado: ${saved.name}"
          refresh()
          Toast.makeText(context, "Voz Supertonic importada a la biblioteca.", Toast.LENGTH_SHORT).show()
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
          Toast.makeText(context, "No se pudo leer el archivo.", Toast.LENGTH_LONG).show()
        } else {
          val name = importName.trim().ifBlank { VoiceLibrary.nameFromFileName(display ?: uri.lastPathSegment ?: "Voz PKTV") }
          val saved =
            withContext(Dispatchers.IO) {
              store.addMediaPipeVoice(bytes, name, parseTags(importTags), importNotes)
            }
          if (saved == null) {
            importStatus = store.lastNotes.joinToString(" ").ifBlank { "No se pudo importar la voz lateral PKTV." }
            Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          } else {
            if (importUseDefault) setDefault(saved.ref)
            importName = ""
            importTags = ""
            importNotes = ""
            importStatus = "Voz lateral PKTV guardada: ${saved.name} · ${saved.ref.removePrefix("mediapipe:")}"
            refresh()
            Toast.makeText(context, "Voz MediaPipe importada al modelo activo.", Toast.LENGTH_SHORT).show()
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
          importStatus = "Activa un modelo Kokoro completo antes de importar una mezcla."
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          return@launch
        }
        val files = KokoroModelFiles.resolve(model.dir)
        if (files == null) {
          importStatus = "El modelo Kokoro está incompleto."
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
          importStatus = "No se pudo leer el archivo."
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          return@launch
        }
        val available = KokoroVoices.available(KokoroModelFiles.estimatedVoices(model.dir))
        val preparado =
          withContext(Dispatchers.IO) {
            runCatching {
              val recipe = KokoroVoiceMix.parseJson(json, available)
              val bytes = KokoroVoiceMix.mezclarDesdeArchivo(files.voices, recipe)
              recipe to bytes
            }
          }
        val par = preparado.getOrNull()
        if (par == null) {
          importStatus = preparado.exceptionOrNull()?.message ?: "No se pudo leer el JSON de mezcla Kokoro."
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
          return@launch
        }
        val (recipe, bytes) = par
        val name =
          importName.trim().ifBlank {
            recipe.name.ifBlank { VoiceLibrary.nameFromFileName(display ?: uri.lastPathSegment ?: "Mezcla Kokoro") }
          }
        val notes = importNotes.trim().ifBlank { "Mezcla Kokoro: ${recipe.summary()}" }
        val saved =
          withContext(Dispatchers.IO) {
            store.addKokoroMix(bytes, recipe.langCode, name, parseTags(importTags), notes)
          }
        if (saved == null) {
          importStatus = store.lastNotes.joinToString(" ").ifBlank { "No se pudo guardar la mezcla Kokoro." }
          Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
        } else {
          TtsManager.release()
          if (importUseDefault) setDefault(saved.ref)
          importName = ""
          importTags = ""
          importNotes = ""
          importStatus = "Mezcla Kokoro guardada: ${saved.name} · ${recipe.summary()}"
          refresh()
          Toast.makeText(context, "Mezcla Kokoro importada a la biblioteca.", Toast.LENGTH_SHORT).show()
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
          store.addReady(bytes, voiceName.ifBlank { "Voz de estudio" }, parseTags(voiceTags), score, voiceNotes)
        }
      if (saved == null) {
        Toast.makeText(context, "No se pudo guardar la voz.", Toast.LENGTH_LONG).show()
      } else {
        if (useAsDefault) setDefault(store.pathOf(saved.id))
        refresh()
        tab = 2
        Toast.makeText(context, "Voz guardada en la biblioteca.", Toast.LENGTH_SHORT).show()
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
    title = "Estudio de voz",
    subtitle = "Estudio de voz de bolsillo · solo audio, 100 % local",
    onBack = onBack,
  ) {
    Column(Modifier.fillMaxSize()) {
      TabRow(selectedTabIndex = tab) {
        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Estudio") })
        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Tomas") })
        Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Biblioteca") })
        Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Importar") })
        Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("Guía") })
      }
      Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        when (tab) {
          0 -> {
            Text("1 · Captura", style = MaterialTheme.typography.titleSmall)
            Text(
              "Graba 5-12 s en silencio, a 20-30 cm del micrófono y con el tono que quieres clonar. El medidor avisa de saturación; el audio no sale del teléfono.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { pickAudio.launch(arrayOf("audio/*")) },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.AudioFile, null)
                Text("Elegir audio")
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
                Text(if (recording) "Detener (${recSeconds}s)" else "Grabar")
              }
            }
            if (recording) {
              LinearProgressIndicator(Modifier.fillMaxWidth())
              VoiceMeter(recLevel)
              Text(
                "Entrada: ${(20 * kotlin.math.log10(recLevel.coerceAtLeast(1e-5f).toDouble())).toInt()} dBFS" +
                  if (recLevel >= 0.95f) " · BAJA EL VOLUMEN (saturando)" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (recLevel >= 0.95f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            source?.let { sample ->
              HorizontalDivider()
              Text("2 · Edición", style = MaterialTheme.typography.titleSmall)
              Text("Muestra: ${sample.name} · %.1f s".format(sample.seconds), style = MaterialTheme.typography.bodyMedium)
              Text(
                "Toca la onda para colocar el cursor y luego «Marcar inicio/fin». Arrastra un tirador para recortar o el centro para mover el tramo.",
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
                  "Selección: %.2f → %.2f s (%.2f s)".format(secFrom(), secTo(), secTo() - secFrom()),
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  if (cursorSet) "Cursor %.2f s".format(sample.seconds * cursor) else "Cursor: sin colocar",
                  style = MaterialTheme.typography.labelLarge,
                  color = if (cursorSet) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = { from = 0f; to = 1f; clearCursor() }) { Text("Toda") }
                TextButton(onClick = { from = cursor.coerceAtMost(to - 0.05f) }, enabled = cursorSet) { Text("Marcar inicio") }
                TextButton(onClick = { to = cursor.coerceAtLeast(from + 0.05f) }, enabled = cursorSet) { Text("Marcar fin") }
                TextButton(onClick = { from = (from - 0.01f).coerceAtLeast(0f) }) { Text("−10 ms") }
                TextButton(onClick = { to = (to + 0.01f).coerceAtMost(1f) }) { Text("+10 ms") }
                Button(onClick = { applyTrim() }) { Text("Aplicar recorte") }
                OutlinedButton(onClick = { undoTrim() }, enabled = undo.isNotEmpty()) { Text("Deshacer") }
              }
              val raw = VoiceLab.metrics(VoiceLab.slice(sample.pcm.samples, sample.pcm.sampleRate, secFrom(), secTo()), sample.pcm.sampleRate)
              Text(
                "Antes de efectos · pico %.0f dBFS · RMS %.0f dBFS · tono %s · saturación %.1f %%".format(
                  raw.peakDb,
                  raw.rmsDb,
                  analysis?.pitchHz?.let { "%.0f Hz".format(it) } ?: "n/d",
                  raw.clippedPct,
                ),
                style = MaterialTheme.typography.bodySmall,
              )
              analysis?.let { a ->
                Text(
                  "Después de efectos · pico %.0f dBFS · RMS %.0f dBFS · puerta cerrada %.0f %%".format(a.after.peakDb, a.after.rmsDb, a.gatePct),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }

              TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Ocultar mesa de efectos" else "Mesa de efectos y ajustes") }
              if (advanced) {
                Text("Ajuste predefinido", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                  VoiceFx.PRESETS.forEach { (name, chain) ->
                    FilterChip(
                      selected = config.preset == name,
                      onClick = { changeConfig(config.copy(preset = name, fx = chain)) },
                      label = { Text(name) },
                    )
                  }
                }
                SliderRow("Puerta de ruido", "%.0f dB".format(config.fx.gateDb), (config.fx.gateDb + 70f) / 60f, 0f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(gateDb = -70f + v * 60f)))
                }
                SliderRow("Compresor", "%.1f:1".format(config.fx.compRatio), (config.fx.compRatio - 1f) / 7f, 0f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(compRatio = 1f + v * 7f)))
                }
                SliderRow("Reductor de sibilantes", "${(config.fx.deEsser * 100).toInt()} %", config.fx.deEsser, 0f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(deEsser = v)))
                }
                SliderRow("Presencia", "%.2f".format(config.fx.brightness), config.fx.brightness, -1f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(brightness = v)))
                }
                SliderRow("Fundidos", "${config.fx.fadeMs} ms", config.fx.fadeMs / 100f, 0f..1f) { v ->
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(fadeMs = (v * 100f).toInt())))
                }
                SwitchRow("Quitar silencios de los bordes", "Recorte automático antes de los efectos.", config.fx.trimSilence) {
                  changeConfig(config.copy(preset = "Personalizado", fx = config.fx.copy(trimSilence = it)))
                }
                HorizontalDivider()
                SwitchRow("Reducir ruido con RNNoise", "Se aplica a la referencia que se guarda y a la variante de comparación.", config.rnnoise) { changeConfig(config.copy(rnnoise = it)) }
                SwitchRow(
                  "Usar DPDFNet en la referencia",
                  "Por defecto sí: conserva mejor los agudos que RNNoise. Abajo se comparan siempre las dos; si la toma ya es muy limpia, la referencia se guarda sin denoiser.",
                  config.dpdfnetReference,
                  enabled = VoiceDpdfNet.isLibraryAvailable(),
                ) { changeConfig(config.copy(dpdfnetReference = it)) }
                if (!VoiceDpdfNet.isLibraryAvailable()) {
                  Text(
                    "Este APK no incluye el motor DPDFNet de sherpa-onnx: se usará RNNoise.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                  )
                }
                SwitchRow("Normalizar al guardar", "Refuerza el pico; el limpiador ya ajusta el nivel, así que no hace falta.", config.normalize) { changeConfig(config.copy(normalize = it)) }
                SwitchRow("Analizar al grabar", "Puntúa cada toma en cuanto termina.", config.autoAnalyze) { changeConfig(config.copy(autoAnalyze = it)) }
                SwitchRow("Conservar tomas originales", "Guarda cada grabación en la pestaña Tomas.", config.keepOriginal) { changeConfig(config.copy(keepOriginal = it)) }
                SliderRow("Pico objetivo", "%.2f".format(config.targetPeak), config.targetPeak, 0.3f..0.8f) { v -> changeConfig(config.copy(targetPeak = v)) }
                Text("Referencia máxima: ${config.maxSeconds.toInt()} s (el motor usa 12 s)", style = MaterialTheme.typography.bodySmall)
                Slider(value = config.maxSeconds, onValueChange = { changeConfig(config.copy(maxSeconds = it)) }, valueRange = 6f..12f)
                Text("Pausas de la referencia: hasta ${"%.1f".format(config.maxPauseSec)} s (las más largas se recortan)", style = MaterialTheme.typography.bodySmall)
                Slider(value = config.maxPauseSec, onValueChange = { changeConfig(config.copy(maxPauseSec = it)) }, valueRange = 0.4f..1.5f)
              }
              Button(onClick = { runAnalysis(sample, secFrom(), secTo()) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Procesando…" else "Aplicar cadena y analizar")
              }
              if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            analysis?.let { result ->
              HorizontalDivider()
              Text("3 · Comparación", style = MaterialTheme.typography.titleSmall)
              val chosen = result.variant(variantKey)
              // Se reinicia al cambiar de variante: cada comprobación es de la señal elegida.
              var audioCheck by remember(result, variantKey) { mutableStateOf<VoiceQualityAudit.Report?>(null) }
              var checking by remember(result, variantKey) { mutableStateOf(false) }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(selected = variantKey == "reference", onClick = { variantKey = "reference" }, label = { Text("Referencia") })
                FilterChip(selected = variantKey == "basic", onClick = { variantKey = "basic" }, label = { Text("Limpia") })
                result.enhanced?.let {
                  FilterChip(selected = variantKey == "rnnoise", onClick = { variantKey = "rnnoise" }, label = { Text("RNNoise") })
                }
                result.dpdfnet?.let {
                  FilterChip(selected = variantKey == "dpdfnet", onClick = { variantKey = "dpdfnet" }, label = { Text("DPDFNet") })
                }
              }
              Text(
                "Calidad: ${chosen.assessment.level.label} (${chosen.assessment.score}/100)",
                style = MaterialTheme.typography.titleMedium,
                color =
                  when (chosen.assessment.level) {
                    VoiceQuality.Level.BUENA -> MaterialTheme.colorScheme.primary
                    VoiceQuality.Level.MEJORABLE -> MaterialTheme.colorScheme.tertiary
                    VoiceQuality.Level.MALA -> MaterialTheme.colorScheme.error
                  },
              )
              Text(
                "Duración: %.1f s → %.1f s · Voz/ruido: %s → %s · Saturación: %.1f %%".format(
                  chosen.report.inSeconds,
                  chosen.report.outSeconds,
                  chosen.report.snrDb?.let { "%.0f dB".format(it) } ?: "n/d",
                  chosen.report.snrAfterDb?.let { "%.0f dB".format(it) } ?: "n/d",
                  chosen.report.clippedPct,
                ),
                style = MaterialTheme.typography.bodySmall,
              )
              Text(
                "Voz detectada: %.0f %% (%.1f s de %.1f s) · Pausa más larga: %.2f s".format(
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
                  Text(if (playing == "original") "Detener" else "A · Original")
                }
                OutlinedButton(onClick = { playBytes("fx", result.fxWav) }, modifier = Modifier.widthIn(min = 96.dp)) {
                  Text(if (playing == "fx") "Detener" else "B · Con efectos")
                }
                OutlinedButton(onClick = { playBytes("reference", result.reference.wav) }, modifier = Modifier.widthIn(min = 110.dp)) {
                  Text(if (playing == "reference") "Detener" else "C · Referencia")
                }
                OutlinedButton(onClick = { playBytes("basic", result.basic.wav) }, modifier = Modifier.widthIn(min = 96.dp)) {
                  Text(if (playing == "basic") "Detener" else "D · Limpia")
                }
                result.enhanced?.let {
                  OutlinedButton(onClick = { playBytes("rnnoise", it.wav) }, modifier = Modifier.widthIn(min = 110.dp)) {
                    Text(if (playing == "rnnoise") "Detener" else "E · RNNoise")
                  }
                }
                result.dpdfnet?.let {
                  OutlinedButton(onClick = { playBytes("dpdfnet", it.wav) }, modifier = Modifier.widthIn(min = 110.dp)) {
                    Text(if (playing == "dpdfnet") "Detener" else "F · DPDFNet")
                  }
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = { showReport = true }) { Text("Informe técnico") }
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
                        Toast.makeText(context, "No se pudo leer el WAV de la variante.", Toast.LENGTH_LONG).show()
                      } else {
                        audioCheck = report
                      }
                    }
                  },
                  enabled = !checking,
                ) {
                  Text(if (checking) "Comprobando…" else "Comprobar audio")
                }
                TextButton(onClick = { pendingBytes = result.variant(variantKey).wav; exportBytes.launch("${voiceName.ifBlank { "voz" }}_${variantKey}.wav") }) {
                  Text("Exportar WAV")
                }
                TextButton(onClick = { pendingBytes = result.fxWav; exportBytes.launch("${voiceName.ifBlank { "voz" }}_fx.wav") }) {
                  Text("Exportar con efectos")
                }
              }
              audioCheck?.let { report ->
                Card(Modifier.fillMaxWidth()) {
                  Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Comprobación de «${chosen.label}»", style = MaterialTheme.typography.titleSmall)
                    if (report.clean) {
                      Text(
                        "Sin avisos: no hay silencios largos, saturación ni saltos de volumen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    } else {
                      Text(
                        "Toca un aviso para oír ese tramo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      report.warnings.forEachIndexed { index, warning ->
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
                          Text("${warning.kind.label} · %.1f–%.1f s".format(warning.startSec, warning.endSec))
                        }
                      }
                    }
                  }
                }
              }

              Text("4 · Guardar", style = MaterialTheme.typography.titleSmall)
              Text(
                when (analysis?.referenceDenoiser) {
                  ReferenceDenoiser.DPDFNET ->
                    "Se guarda la variante «Referencia»: con DPDFNet y pausas naturales, aunque estés escuchando otra. Es lo que clona Pocket TTS."
                  ReferenceDenoiser.RNNOISE ->
                    "Se guarda la variante «Referencia»: con RNNoise y pausas naturales, aunque estés escuchando otra. Es lo que clona Pocket TTS."
                  else -> {
                    val snr = analysis?.sourceSnrDb
                    if (snr != null && snr >= CLEAN_SNR_DB)
                      "Se guarda la variante «Referencia» (pausas naturales) sin denoiser: la toma ya es muy limpia (SNR ≈ %.0f dB). Es lo que clona Pocket TTS.".format(snr)
                    else
                      "Se guarda la variante «Referencia» (pausas naturales), aunque estés escuchando otra. Activa RNNoise o DPDFNet para que salga limpia."
                  }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedTextField(value = voiceName, onValueChange = { voiceName = it }, label = { Text("Nombre de la voz") }, singleLine = true, modifier = Modifier.fillMaxWidth())
              OutlinedTextField(value = voiceTags, onValueChange = { voiceTags = it }, label = { Text("Etiquetas (separadas por comas)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                VoiceLibrary.FIXED_TAGS.forEach { tag ->
                  FilterChip(
                    selected = tag in parseTags(voiceTags),
                    onClick = {
                      val tags = parseTags(voiceTags).toMutableList()
                      if (tag in tags) tags.remove(tag) else tags.add(tag)
                      voiceTags = tags.joinToString(", ")
                    },
                    label = { Text(tag) },
                  )
                }
              }
              OutlinedTextField(value = voiceNotes, onValueChange = { voiceNotes = it }, label = { Text("Notas") }, modifier = Modifier.fillMaxWidth())
              SwitchRow("Usar como voz predeterminada", "Se aplica a los personajes sin voz propia.", useAsDefault) { useAsDefault = it }
              Button(onClick = { saveVoice() }, modifier = Modifier.fillMaxWidth()) { Text("Guardar en biblioteca") }
              TextButton(onClick = { tab = 2 }) { Text("Ver biblioteca") }
            }
          }

          1 -> {
            Text("Tomas", style = MaterialTheme.typography.titleSmall)
            Text(
              "Graba varias veces con el mismo texto. «Probar» reproduce la toma tal como se grabó, sin efectos ni recortes; «Probar limpia» reproduce el resultado del limpiador (acorta las pausas largas, por eso suena más seguido). «Exportar original» guarda la toma sin procesar. Cada toma conserva su nota de calidad y tu valoración de 1 a 5 estrellas.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Text("Guion de lectura (opcional)", style = MaterialTheme.typography.titleSmall)
            Text(
              "Solo referencia para leer en voz alta: este campo no genera voz y se guarda automáticamente.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
              value = config.script,
              onValueChange = { changeConfig(config.copy(script = it)) },
              label = { Text("Guion") },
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
                VoiceScript.describe(scriptSeconds),
                style = MaterialTheme.typography.bodySmall,
                color =
                  when (scriptFit) {
                    VoiceScript.Fit.IDEAL -> MaterialTheme.colorScheme.primary
                    VoiceScript.Fit.CORTO -> MaterialTheme.colorScheme.tertiary
                    VoiceScript.Fit.LARGO -> MaterialTheme.colorScheme.error
                  },
                modifier = Modifier.weight(1f),
              )
              TextButton(onClick = { changeConfig(config.copy(script = VoiceScript.DEFAULT)) }) {
                Icon(Icons.Rounded.Delete, null)
                Text("Borrar")
              }
            }
            Text(
              "Aproximado por palabras y pausas. El limpiador y el clonador aprovechan 5-12 s.",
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
                Text(if (recording) "Detener (${recSeconds}s)" else "Grabar toma")
              }
              OutlinedButton(onClick = { importAudio.launch(arrayOf("audio/*")) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Add, null)
                Text("Importar")
              }
            }
            if (recording) VoiceMeter(recLevel)
            OutlinedButton(onClick = { analyzeAllTakes() }, enabled = !busy && takes.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
              Text(if (busy) "Analizando…" else "Analizar todas las tomas")
            }
            if (takes.isEmpty()) {
              Text("Aún no hay tomas. Grabá una o importá un audio (WAV, MP3, M4A…).", style = MaterialTheme.typography.bodyMedium)
            }
            takes.forEachIndexed { i, take ->
              Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                      "Toma ${takes.size - i} · %.1f s · %s".format(
                        take.sample.seconds,
                        take.analysis?.let { "${it.variant(variantKey).assessment.score}/100" } ?: "sin analizar",
                      ),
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
                      Text(if (playing == "take:${take.id}:original") "Detener" else "Probar")
                    }
                    take.analysis?.let { a ->
                      OutlinedButton(onClick = { playBytes("take:${take.id}:limpia", a.variant(variantKey).wav) }, modifier = Modifier.weight(1f)) {
                        Text(if (playing == "take:${take.id}:limpia") "Detener" else "Probar limpia")
                      }
                    }
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (take.analysis == null) {
                      OutlinedButton(onClick = { runAnalysis(take.sample, 0f, take.sample.seconds, take.id) }, modifier = Modifier.weight(1f)) { Text("Analizar") }
                    } else {
                      Button(onClick = { loadTake(take) }, modifier = Modifier.weight(1f)) { Text("Usar en estudio") }
                    }
                    OutlinedButton(
                      onClick = {
                        pendingBytes = take.sample.bytes
                        exportBytes.launch(take.sample.name)
                      },
                      modifier = Modifier.weight(1f),
                    ) { Text("Exportar original") }
                  }
                }
              }
            }
            Button(
              onClick = {
                val best = takes.maxByOrNull { (it.analysis?.variant(variantKey)?.assessment?.score ?: -1) + it.rating * 4 }
                if (best != null && best.analysis != null) loadTake(best)
                else Toast.makeText(context, "Analiza primero las tomas.", Toast.LENGTH_SHORT).show()
              },
              enabled = takes.isNotEmpty(),
              modifier = Modifier.fillMaxWidth(),
            ) { Text("Elegir la mejor toma") }
          }

          2 -> {
            Text("Biblioteca de voces", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Buscar por nombre o etiqueta") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              IconButton(onClick = { importAudio.launch(arrayOf("audio/*")) }) {
                Icon(Icons.Rounded.Add, "Importar WAV")
              }
            }
            val shown = VoiceLibrary.search(voices, query)
            if (shown.isEmpty()) {
              Text("No hay voces que coincidan.", style = MaterialTheme.typography.bodyMedium)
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
                      voice.engineLabel(),
                      if (voice.durationMs > 0) VoiceLibrary.formatDuration(voice.durationMs) else null,
                      voice.tags.joinToString(" · ").ifBlank { null },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (voice.notes.isNotBlank()) {
                    Text(voice.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                  }
                  if (!compatible && !voice.isWav()) {
                    Text(
                      "Bloqueada: esta voz es de ${requiredEngine?.label ?: "otro motor"} y el modelo activo es " +
                        "${activeTtsType?.label ?: "ninguno"}. Activa ${requiredEngine?.label ?: "su motor"} para probarla o predeterminarla.",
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
                                Voice.ENGINE_SUPERTONIC -> SupertonicVoices.sample(defaultVoiceStore.supertonicLang())
                                Voice.ENGINE_KOKORO -> KokoroVoices.sample(TtsVoiceRef.kokoroFileLang(voice.ref).orEmpty())
                                else -> "Hola, esta es mi voz. ¿Qué te parece cómo suena?"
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
                        if (playing == key) "Detener" else "Probar voz",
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
                          "Predeterminada",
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
                          "Predeterminar",
                          style = MaterialTheme.typography.labelMedium,
                          maxLines = 1,
                          softWrap = false,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                  Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = { editing = voice }) { Icon(Icons.Rounded.Edit, "Editar") }
                    if (voice.isWav()) {
                      IconButton(onClick = { exporting = voice; exportWav.launch("${voice.name}.wav") }) {
                        Icon(Icons.Rounded.Download, "Exportar")
                      }
                    }
                    IconButton(onClick = { deleting = voice }) { Icon(Icons.Rounded.Delete, "Borrar") }
                  }
                }
              }
            }
          }

          3 -> {
            Text("Importar voces para otros motores", style = MaterialTheme.typography.titleMedium)
            Text(
              "Pocket Sherpa se crea en «Estudio» grabando 5-12 s. Para los motores que no clonan un WAV, importa aquí voces ya preparadas (las voces solo se buscan con consentimiento y sin extraer recursos de pago).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Text("Datos comunes", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
              value = importName,
              onValueChange = { importName = it },
              label = { Text("Nombre de la voz (opcional, por defecto el nombre del archivo)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = importTags,
              onValueChange = { importTags = it },
              label = { Text("Etiquetas (separadas por comas)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = importNotes,
              onValueChange = { importNotes = it },
              label = { Text("Notas / procedencia / consentimiento") },
              modifier = Modifier.fillMaxWidth(),
            )
            SwitchRow("Usar como voz predeterminada al importar", "Se aplica a los personajes sin voz propia.", importUseDefault) { importUseDefault = it }
            if (importStatus.isNotBlank()) {
              Text(importStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            HorizontalDivider()
            Text("Supertonic 3 · estilo propio", style = MaterialTheme.typography.titleSmall)
            val activeSuper = activeTtsModel
            val superListo = activeSuper?.type == TtsModelType.SUPERTONIC && activeSuper.complete
            Text(
              if (superListo)
                "Acepta un JSON de estilo de Supertonic 3 (style_ttl + style_dp) o un voice.bin de una sola voz. El JSON se convierte en el móvil a voice.bin (51.760 bytes) y se guarda en files/tts/voices/supertonic/; no duplica los ONNX. Para probarlo o asignarlo, activa un modelo Supertonic."
              else
                "Activa primero un modelo Supertonic 3 completo para importar un estilo propio. Así no se mezclan voces de otros motores (Kokoro, Pocket MediaPipe o Pocket Sherpa).",
              style = MaterialTheme.typography.bodySmall,
              color = if (superListo) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = { importSupertonic.launch(arrayOf("*/*")) },
              enabled = superListo,
              modifier = Modifier.fillMaxWidth(),
            ) { Text("Elegir JSON o voice.bin de Supertonic") }
            HorizontalDivider()
            val activeKokoro = TtsModels.active(context)
            Text("Kokoro · mezcla de voces (NO clona)", style = MaterialTheme.typography.titleSmall)
            Text(
              if (activeKokoro?.type == TtsModelType.KOKORO && activeKokoro.complete)
                "Kokoro no clona un WAV: crea una voz nueva mezclando los vectores de estilo de voces ya existentes del modelo activo (por ejemplo 70 % Dora + 30 % Alex). Formato JSON: {\"voices\": {\"ef_dora\": 0.7, \"em_alex\": 0.3}}; las voces deben ser del mismo idioma."
              else
                "Kokoro no clona voces: mezcla voces ya existentes del modelo. Activa primero un modelo Kokoro completo para importar un JSON de mezcla.",
              style = MaterialTheme.typography.bodySmall,
              color = if (activeKokoro?.type == TtsModelType.KOKORO) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = { importKokoro.launch(arrayOf("*/*")) },
              enabled = activeKokoro?.type == TtsModelType.KOKORO && activeKokoro.complete,
              modifier = Modifier.fillMaxWidth(),
            ) { Text("Elegir JSON de mezcla Kokoro") }
            HorizontalDivider()
            val activeMedia = TtsModels.active(context)
            Text("Pocket MediaPipe · voz lateral PKTV", style = MaterialTheme.typography.titleSmall)
            Text(
              if (activeMedia?.type == TtsModelType.MEDIAPIPE && activeMedia.complete)
                "Se copiará a la carpeta voices/ del modelo activo «${activeMedia.label}» como <id>.bin sin tocar el .litertlm. También puedes usar las voces integradas del modelo sin importar nada (por ejemplo lola en el paquete español; alba y las demás en el inglés/multilingüe)."
              else
                "Activa primero un modelo Pocket MediaPipe completo para poder importar voces laterales (.bin PKTV).",
              style = MaterialTheme.typography.bodySmall,
              color = if (activeMedia?.type == TtsModelType.MEDIAPIPE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = { importMediaPipe.launch(arrayOf("*/*")) },
              enabled = activeMedia?.type == TtsModelType.MEDIAPIPE && activeMedia.complete,
              modifier = Modifier.fillMaxWidth(),
            ) { Text("Elegir voz lateral (.bin PKTV)") }
            Text(
              "Formato PKTV: cabecera «PKTV» + uint32 T + T tramas de 24.576 bytes (bfloat16). Se valida antes de copiar.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { tab = 2 }) { Text("Ver biblioteca") }
          }

          4 -> {
            Text("Guía rápida del estudio", style = MaterialTheme.typography.titleMedium)
            Text(
              "Este es un estudio de voz, no un generador de texto. Para oír la voz hablando, abre «Texto a voz» y elige la muestra guardada aquí.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(
              "1. Abre «Tomas» y lee el guion por defecto (o edítalo); el contador te dice si durará 5-12 s. Graba en silencio y sin saturar.",
              "2. Toca la onda para poner el cursor y usa «Marcar inicio/fin»; también puedes arrastrar los tiradores. Luego «Aplicar recorte».",
              "3. Elige un ajuste predefinido (Natural, Narración, Cercana, Susurro, Teléfono) y afina puerta, compresor, reductor de sibilantes y presencia.",
              "4. Pulsa «Aplicar cadena y analizar»; compara A original / B con efectos / C Referencia / D Limpia / E RNNoise / F DPDFNet con auriculares. «Comprobar audio» marca silencios, saturación y saltos de volumen con su tramo.",
              "5. Repite 3-5 tomas, puntúa cada una con estrellas y deja que «Elegir la mejor» traiga la ganadora al estudio.",
              "6. Guarda con nombre, etiquetas y notas; márcala como predeterminada o expórtala a WAV.",
              "7. En «Texto a voz», usa esa voz guardada y escribe el texto allí (además del refuerzo local).",
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            HorizontalDivider()
            Text("Límites honestos", style = MaterialTheme.typography.titleSmall)
            listOf(
              "Importa WAV, MP3, M4A, OGG o FLAC: los comprimidos se convierten a WAV PCM16 mono 24 kHz con los códecs del sistema (sin librerías nuevas).",
              "Grabación hasta 30 s; Pocket TTS solo aprovecha 12 s de referencia.",
              "La variante «Referencia» conserva el ritmo hablado y es la que se guarda por defecto; «Limpia» acorta las pausas solo para comparar.",
              "Es procesamiento local con DSP clásico, RNNoise o DPDFNet opcionales: no hay clonación tipo F5-TTS/OpenVoice ni conversión de timbre.",
              "DPDFNet (10,5 MB) va incluido en el APK y funciona sin red; RNNoise y él limpian la misma muestra para poder compararlos.",
              "La puntuación 0-100 es una guía heurística (duración, ruido y saturación), no una medida de laboratorio.",
              "«Comprobar audio» es una auditoría de señal (silencio, saturación, volumen): avisa del tramo, pero no mide naturalidad ni parecido con la voz.",
              "El guion de «Tomas» es solo referencia para leer: no genera voz. El estudio de voz no hace clonación ni conversión de timbre.",
              "No hay historial de sesión persistente: las tomas y el deshacer viven mientras la pantalla está abierta (el guion sí se guarda).",
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
          }
        }
      }
    }
  }

  deleting?.let { voice ->
    AlertDialog(
      onDismissRequest = { deleting = null },
      title = { Text("Borrar voz") },
      text = { Text("Se borrará «${voice.name}» de la biblioteca.") },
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
        ) { Text("Borrar") }
      },
      dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
    )
  }

  editing?.let { voice ->
    var editName by remember(voice.id) { mutableStateOf(voice.name) }
    var editTags by remember(voice.id) { mutableStateOf(voice.tags.joinToString(", ")) }
    var editNotes by remember(voice.id) { mutableStateOf(voice.notes) }
    AlertDialog(
      onDismissRequest = { editing = null },
      title = { Text("Editar voz") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = editName, onValueChange = { editName = it }, label = { Text("Nombre") }, singleLine = true)
          OutlinedTextField(value = editTags, onValueChange = { editTags = it }, label = { Text("Etiquetas") }, singleLine = true)
          OutlinedTextField(value = editNotes, onValueChange = { editNotes = it }, label = { Text("Notas") })
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            store.update(voice.id, editName, parseTags(editTags), editNotes)
            editing = null
            refresh()
          },
        ) { Text("Guardar") }
      },
      dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } },
    )
  }

  showReport.let { visible ->
    if (!visible) return@let
    val sample = source
    val info = sample?.let { VoiceLab.info(it.bytes) }
    AlertDialog(
      onDismissRequest = { showReport = false },
      title = { Text("Informe técnico") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Archivo: ${sample?.name ?: "—"}")
          Text("Formato: ${info?.format ?: "desconocido"} · ${info?.sampleRate ?: 0} Hz · ${info?.channels ?: 0} canal(es) · ${info?.bits ?: 0} bits")
          Text("Duración: %.2f s · tamaño: %.0f KB".format(info?.seconds ?: 0f, (info?.bytes ?: 0L) / 1024f))
          analysis?.let { a ->
            Text("Pico antes/después de efectos: %.0f / %.0f dBFS".format(a.before.peakDb, a.after.peakDb))
            Text("RMS antes/después de efectos: %.0f / %.0f dBFS".format(a.before.rmsDb, a.after.rmsDb))
            Text("Tono aproximado: ${a.pitchHz?.let { "%.0f Hz".format(it) } ?: "n/d"} · puerta: %.0f %%".format(a.gatePct))
            Text("Original → limpia: %.1f s → %.1f s".format(a.basic.report.inSeconds, a.basic.report.outSeconds))
            Text("SNR antes/después: %s → %s".format(
              a.basic.report.snrDb?.let { "%.0f dB".format(it) } ?: "n/d",
              a.basic.report.snrAfterDb?.let { "%.0f dB".format(it) } ?: "n/d",
            ))
            (a.fxNotes + a.basic.notes + a.basic.assessment.tips).distinct().forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showReport = false }) { Text("Cerrar") } },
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
