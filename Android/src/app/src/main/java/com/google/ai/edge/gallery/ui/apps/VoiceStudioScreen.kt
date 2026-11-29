package com.google.ai.edge.gallery.ui.apps

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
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
import com.google.ai.edge.gallery.tts.Voice
import com.google.ai.edge.gallery.tts.VoiceCleaner
import com.google.ai.edge.gallery.tts.VoiceDenoiser
import com.google.ai.edge.gallery.tts.VoiceLab
import com.google.ai.edge.gallery.tts.VoiceLabConfig
import com.google.ai.edge.gallery.tts.VoiceLabSettings
import com.google.ai.edge.gallery.tts.VoiceLibrary
import com.google.ai.edge.gallery.tts.VoiceQuality
import com.google.ai.edge.gallery.tts.VoiceStore
import com.google.ai.edge.gallery.tts.WavWriter
import com.google.ai.edge.gallery.ui.home.BoxScaffold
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
  val basic: StudioVariant,
  val enhanced: StudioVariant?,
  val metrics: VoiceLab.Metrics,
  val pitchHz: Float?,
) {
  fun variant(key: String): StudioVariant = if (key == "rnnoise") enhanced ?: basic else basic
}

private data class Take(val id: String, val sample: StudioSample, val analysis: StudioAnalysis?, val createdAt: Long)

private fun parseTags(text: String): List<String> =
  text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

/** Analiza una vez el tramo elegido y produce las dos variantes limpias para el A/B/C. */
private fun buildAnalysis(
  sample: StudioSample,
  fromSec: Float,
  toSec: Float,
  config: VoiceLabConfig,
): StudioAnalysis {
  val selected = VoiceLab.slice(sample.pcm.samples, sample.pcm.sampleRate, fromSec, toSec)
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
  val basic = VoiceCleaner.clean(selected, sample.pcm.sampleRate, config.maxSeconds)
  val basicVariant = variant("basic", "Limpia", basic, basic.report.notes)
  val enhancedVariant =
    if (config.rnnoise) {
      val denoised = VoiceDenoiser.denoise(selected, sample.pcm.sampleRate)
      if (denoised.applied) {
        val result = VoiceCleaner.clean(denoised.samples, sample.pcm.sampleRate, config.maxSeconds)
        variant(
          "rnnoise",
          "Con RNNoise",
          result,
          result.report.notes + VoiceDenoiser.describe(denoised.speechProbability),
        )
      } else null
    } else null
  return StudioAnalysis(
    basicVariant,
    enhancedVariant,
    VoiceLab.metrics(selected, sample.pcm.sampleRate),
    VoiceLab.pitch(selected, sample.pcm.sampleRate),
  )
}

/** Reproductor desechable para comparar la original con las limpias; una sola muestra a la vez. */
private class WavPlayer {
  private var mp: android.media.MediaPlayer? = null

  fun play(path: String, onDone: () -> Unit) {
    stop()
    val player = android.media.MediaPlayer()
    val started =
      runCatching {
        player.setDataSource(path)
        player.setOnCompletionListener { onDone() }
        // Sin prepare(), start() lanza el error -38 ("estado inválido") y no se oye nada.
        player.setOnErrorListener { _, _, _ -> onDone(); true }
        player.prepare()
        player.start()
      }.isSuccess
    if (started) mp = player
    else {
      runCatching { player.release() }
      onDone()
    }
  }

  fun stop() {
    runCatching { mp?.stop() }
    runCatching { mp?.release() }
    mp = null
  }
}

/**
 * Voice Studio: laboratorio de voz aislado. Prepara muestras WAV (grabación, recorte, limpieza,
 * RNNoise opcional, A/B/C y puntuación) y las guarda en la biblioteca. La generación con texto
 * queda en «Texto a voz»: aquí solo se trabaja con audio.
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
  var voiceName by remember { mutableStateOf("") }
  var voiceTags by remember { mutableStateOf("") }
  var voiceNotes by remember { mutableStateOf("") }
  var variantKey by remember { mutableStateOf("basic") }
  var useAsDefault by remember { mutableStateOf(true) }
  var busy by remember { mutableStateOf(false) }
  var recording by remember { mutableStateOf(false) }
  var recSeconds by remember { mutableIntStateOf(0) }
  var playing by remember { mutableStateOf<String?>(null) }
  var advanced by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  var voices by remember { mutableStateOf(store.all()) }
  var exporting by remember { mutableStateOf<Voice?>(null) }
  var deleting by remember { mutableStateOf<Voice?>(null) }
  val takes = remember { mutableStateListOf<Take>() }
  val stopFlag = remember { AtomicBoolean(false) }
  val player = remember { WavPlayer() }
  val peaks = remember(source) { source?.let { VoiceLab.waveform(it.pcm.samples) } ?: FloatArray(180) }

  fun changeConfig(next: VoiceLabConfig) {
    config = next
    VoiceLabSettings.save(context, next)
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
    val file = File(context.cacheDir, "voice_lab_${key.replace(Regex("[^A-Za-z0-9]"), "_")}.wav")
    file.writeBytes(bytes)
    playing = key
    player.play(file.absolutePath) { playing = null }
  }

  DisposableEffect(Unit) {
    onDispose {
      stopFlag.set(true)
      player.stop()
    }
  }

  fun runAnalysis(sample: StudioSample, a: Float, b: Float, takeId: String? = null) {
    busy = true
    scope.launch {
      val result = runCatching { withContext(Dispatchers.Default) { buildAnalysis(sample, a, b, config) } }
      busy = false
      result
        .onFailure { Toast.makeText(context, "No se pudo analizar la muestra.", Toast.LENGTH_LONG).show() }
        .onSuccess { value ->
          if (takeId == null) {
            analysis = value
            variantKey = if (value.enhanced != null) "rnnoise" else "basic"
          } else {
            val i = takes.indexOfFirst { it.id == takeId }
            if (i >= 0) takes[i] = takes[i].copy(analysis = value)
          }
        }
    }
  }

  fun ingest(bytes: ByteArray, name: String, asTake: Boolean) {
    scope.launch {
      val pcm = withContext(Dispatchers.IO) { WavReader.parse(bytes) }
      if (pcm == null) {
        Toast.makeText(context, "Ese archivo no es un WAV legible (PCM de 8/16/24/32 bits).", Toast.LENGTH_LONG).show()
        return@launch
      }
      val sample = StudioSample(bytes, name, pcm)
      player.stop()
      playing = null
      source = sample
      from = 0f
      to = 1f
      analysis = null
      variantKey = "basic"
      voiceName = name.substringBeforeLast('.').ifBlank { "Voz de estudio" }
      tab = 0
      val id = UUID.randomUUID().toString()
      val kept = asTake && config.keepOriginal
      if (kept) takes.add(0, Take(id, sample, null, System.currentTimeMillis()))
      if (config.autoAnalyze) runAnalysis(sample, 0f, 1f, if (kept) id else null)
    }
  }

  fun startRecording() {
    stopFlag.set(false)
    recording = true
    recSeconds = 0
    scope.launch {
      val wav = withContext(Dispatchers.IO) { com.google.ai.edge.gallery.tts.VoiceRecorder.recordWav(stopFlag) { recSeconds = it } }
      recording = false
      if (wav == null) Toast.makeText(context, "No se pudo grabar (¿micrófono en uso?).", Toast.LENGTH_LONG).show()
      else ingest(wav, "Toma ${takes.size + 1}", asTake = true)
    }
  }

  val askMic =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
      if (ok) startRecording() else Toast.makeText(context, "Sin permiso de micrófono no se puede grabar.", Toast.LENGTH_SHORT).show()
    }

  val pickWav =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
        val name =
          runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
              if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
            }
          }.getOrNull() ?: uri.lastPathSegment ?: "muestra.wav"
        if (bytes != null) ingest(bytes, name, asTake = false) else Toast.makeText(context, "No se pudo leer ese archivo.", Toast.LENGTH_SHORT).show()
      }
    }

  val importWav =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
        val name =
          runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
              if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
            }
          }.getOrNull()
        if (bytes != null) ingest(bytes, VoiceLibrary.nameFromFileName(name), asTake = true)
      }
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

  fun refresh() {
    voices = store.all()
  }

  fun saveVoice() {
    val result = analysis ?: return
    val bytes = result.variant(variantKey).wav
    val score = result.variant(variantKey).assessment.score
    scope.launch {
      val saved =
        withContext(Dispatchers.IO) {
          store.addReady(bytes, voiceName.ifBlank { "Voz de estudio" }, parseTags(voiceTags), score, voiceNotes)
        }
      if (saved == null) {
        Toast.makeText(context, "No se pudo guardar la voz.", Toast.LENGTH_LONG).show()
      } else {
        if (useAsDefault) withContext(Dispatchers.IO) { defaultVoiceStore.setDefaultVoicePath(store.pathOf(saved.id)) }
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
    analysis = take.analysis
    variantKey = if (take.analysis?.enhanced != null) "rnnoise" else "basic"
    voiceName = take.sample.name
    tab = 0
  }

  BoxScaffold(
    title = "Voice Studio",
    subtitle = "Laboratorio de voz · solo audio, 100 % local",
    onBack = onBack,
  ) {
    Column(Modifier.fillMaxSize()) {
      TabRow(selectedTabIndex = tab) {
        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Estudio") })
        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Tomas (${takes.size})") })
        Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Biblioteca") })
      }
      Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        when (tab) {
          0 -> {
            Text("1 · Muestra", style = MaterialTheme.typography.titleSmall)
            Text(
              "Pocket TTS clona la muestra tal cual suena. Graba 5-12 s en silencio, sin saturar y con el tono que quieres oír. Todo se procesa aquí; el audio no sale del teléfono.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { pickWav.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.AudioFile, null)
                Text("Elegir WAV")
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
            if (recording) LinearProgressIndicator(Modifier.fillMaxWidth())

            source?.let { sample ->
              Text("Muestra: ${sample.name} · %.1f s".format(sample.seconds), style = MaterialTheme.typography.bodyMedium)
              Text("Arrastra los tiradores para elegir el tramo:", style = MaterialTheme.typography.bodySmall)
              VoiceWaveform(peaks, from, to, onRange = { a, b -> from = a; to = b })
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  "%.1f s → %.1f s (%d s)".format(secFrom(), secTo(), (secTo() - secFrom()).toInt()),
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { from = 0f; to = 1f }) { Text("Usar toda") }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { playBytes("selection", WavWriter.pcm16Mono(VoiceLab.slice(sample.pcm.samples, sample.pcm.sampleRate, secFrom(), secTo()), sample.pcm.sampleRate)) }, modifier = Modifier.weight(1f)) {
                  Icon(if (playing == "selection") Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null)
                  Text(if (playing == "selection") "Detener" else "Selección")
                }
                OutlinedButton(onClick = { playBytes("original", sample.bytes) }, modifier = Modifier.weight(1f)) {
                  Text(if (playing == "original") "Detener original" else "Original")
                }
              }
              val m = VoiceLab.metrics(VoiceLab.slice(sample.pcm.samples, sample.pcm.sampleRate, secFrom(), secTo()), sample.pcm.sampleRate)
              Text(
                "Pico %.0f dBFS · RMS %.0f dBFS · Tono %s · Saturación %.1f %%".format(
                  m.peakDb,
                  m.rmsDb,
                  analysis?.pitchHz?.let { "%.0f Hz".format(it) } ?: "n/d",
                  m.clippedPct,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Ocultar ajustes" else "Ajustes avanzados") }
              if (advanced) {
                SwitchRow("Reducir ruido con RNNoise", "Solo en la muestra, nunca en la generación.", config.rnnoise) { changeConfig(config.copy(rnnoise = it)) }
                SwitchRow("Normalizar al guardar", "Ajusta el pico de la muestra limpia.", config.normalize) { changeConfig(config.copy(normalize = it)) }
                SwitchRow("Analizar al grabar", "Puntúa cada toma en cuanto termina.", config.autoAnalyze) { changeConfig(config.copy(autoAnalyze = it)) }
                SwitchRow("Conservar muestras originales", "Guarda cada toma en la pestaña Tomas.", config.keepOriginal) { changeConfig(config.copy(keepOriginal = it)) }
                Text("Pico objetivo: %.2f".format(config.targetPeak), style = MaterialTheme.typography.bodySmall)
                Slider(value = config.targetPeak, onValueChange = { changeConfig(config.copy(targetPeak = it)) }, valueRange = 0.5f..1f)
                Text("Máximo de referencia: ${config.maxSeconds.toInt()} s (el motor usa 12 s)", style = MaterialTheme.typography.bodySmall)
                Slider(value = config.maxSeconds, onValueChange = { changeConfig(config.copy(maxSeconds = it)) }, valueRange = 6f..12f)
              }
              Button(onClick = { runAnalysis(sample, secFrom(), secTo()) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Analizando…" else "Analizar y limpiar")
              }
              if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            analysis?.let { result ->
              HorizontalDivider()
              Text("2 · Resultado", style = MaterialTheme.typography.titleSmall)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(selected = variantKey == "basic", onClick = { variantKey = "basic" }, label = { Text("Limpia") })
                result.enhanced?.let {
                  FilterChip(selected = variantKey == "rnnoise", onClick = { variantKey = "rnnoise" }, label = { Text("RNNoise") })
                }
              }
              val chosen = result.variant(variantKey)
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
                  result.basic.report.inSeconds,
                  chosen.report.outSeconds,
                  result.basic.report.snrDb?.let { "%.0f dB".format(it) } ?: "n/d",
                  chosen.report.snrAfterDb?.let { "%.0f dB".format(it) } ?: "n/d",
                  chosen.report.clippedPct,
                ),
                style = MaterialTheme.typography.bodySmall,
              )
              (chosen.notes + chosen.assessment.tips).distinct().forEach { note ->
                Text("• $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              Text("A/B/C", style = MaterialTheme.typography.titleSmall)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { playBytes("original", source?.bytes) }, modifier = Modifier.weight(1f)) {
                  Text(if (playing == "original") "Detener" else "Original")
                }
                OutlinedButton(onClick = { playBytes("basic", result.basic.wav) }, modifier = Modifier.weight(1f)) {
                  Text(if (playing == "basic") "Detener" else "Limpia")
                }
                result.enhanced?.let {
                  OutlinedButton(onClick = { playBytes("rnnoise", it.wav) }, modifier = Modifier.weight(1f)) {
                    Text(if (playing == "rnnoise") "Detener" else "RNNoise")
                  }
                }
              }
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
              "Cada grabación o WAV importado se guarda aquí con su puntuación. Elige la mejor y llévala al estudio.",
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
              OutlinedButton(onClick = { importWav.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Add, null)
                Text("Importar")
              }
            }
            if (takes.isEmpty()) {
              Text("Aún no hay tomas. Grabá una o importá un WAV.", style = MaterialTheme.typography.bodyMedium)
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
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { playBytes("take:${take.id}", take.analysis?.variant(variantKey)?.wav ?: take.sample.bytes) }, modifier = Modifier.weight(1f)) {
                      Text(if (playing == "take:${take.id}") "Detener" else "Probar")
                    }
                    if (take.analysis == null) {
                      OutlinedButton(onClick = { runAnalysis(take.sample, 0f, 1f, take.id) }, modifier = Modifier.weight(1f)) { Text("Analizar") }
                    } else {
                      Button(onClick = { loadTake(take) }, modifier = Modifier.weight(1f)) { Text("Usar en estudio") }
                    }
                  }
                }
              }
            }
            Button(
              onClick = {
                val best = takes.maxByOrNull { it.analysis?.variant(variantKey)?.assessment?.score ?: -1 }
                if (best != null) loadTake(best) else Toast.makeText(context, "Analiza primero las tomas.", Toast.LENGTH_SHORT).show()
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
              IconButton(onClick = { importWav.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) }) {
                Icon(Icons.Rounded.Add, "Importar WAV")
              }
            }
            val shown = VoiceLibrary.search(voices, query)
            if (shown.isEmpty()) {
              Text("No hay voces que coincidan.", style = MaterialTheme.typography.bodyMedium)
            }
            shown.forEach { voice ->
              Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(voice.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (voice.score > 0) Text("${voice.score}/100", style = MaterialTheme.typography.labelSmall)
                  }
                  Text(
                    listOfNotNull(VoiceLibrary.formatDuration(voice.durationMs), voice.tags.joinToString(" · ").ifBlank { null }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (voice.notes.isNotBlank()) {
                    Text(voice.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                  }
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                      onClick = {
                        scope.launch {
                          val bytes = withContext(Dispatchers.IO) { runCatching { File(store.pathOf(voice.id)).readBytes() }.getOrNull() }
                          playBytes("voice:${voice.id}", bytes)
                        }
                      },
                      modifier = Modifier.weight(1f),
                    ) {
                      Icon(if (playing == "voice:${voice.id}") Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                      Text(if (playing == "voice:${voice.id}") "Detener" else "Probar")
                    }
                    if (defaultVoiceStore.defaultVoicePath() == store.pathOf(voice.id)) {
                      Text("Predeterminada", style = MaterialTheme.typography.labelSmall)
                    } else {
                      TextButton(onClick = { defaultVoiceStore.setDefaultVoicePath(store.pathOf(voice.id)); refresh() }) { Text("Predeterm.") }
                    }
                    IconButton(onClick = { exporting = voice; exportWav.launch("${voice.name}.wav") }) {
                      Icon(Icons.Rounded.Download, "Exportar")
                    }
                    IconButton(onClick = { deleting = voice }) { Icon(Icons.Rounded.Delete, "Borrar") }
                  }
                }
              }
            }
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
            store.delete(voice.id)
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
}

@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
    Switch(checked = checked, onCheckedChange = onChange)
  }
}
