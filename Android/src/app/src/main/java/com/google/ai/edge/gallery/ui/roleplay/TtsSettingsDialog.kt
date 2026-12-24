package com.google.ai.edge.gallery.ui.roleplay

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.SpeechScope
import com.google.ai.edge.gallery.data.characters.TtsSettingsStore
import com.google.ai.edge.gallery.i18n.NexoLocale
import com.google.ai.edge.gallery.data.characters.VoiceVisualizerStyle
import com.google.ai.edge.gallery.data.characters.autoTtsThreads
import com.jegly.offlineLLM.smollm.SmolLM
import com.google.ai.edge.gallery.tts.KokoroModelFiles
import com.google.ai.edge.gallery.tts.MediaPipePocketEngine
import com.google.ai.edge.gallery.tts.MediaPipePocketModelFiles
import com.google.ai.edge.gallery.tts.KokoroVoice
import com.google.ai.edge.gallery.tts.KokoroVoices
import com.google.ai.edge.gallery.tts.PocketModelFiles
import com.google.ai.edge.gallery.tts.TtsModelInfo
import com.google.ai.edge.gallery.tts.TtsModelType
import com.google.ai.edge.gallery.tts.TtsVoiceRef
import com.google.ai.edge.gallery.tts.SherpaPocketEngine
import com.google.ai.edge.gallery.tts.SupertonicModelFiles
import com.google.ai.edge.gallery.tts.SupertonicVoices
import com.google.ai.edge.gallery.tts.TtsFiles
import com.google.ai.edge.gallery.tts.TtsManager
import com.google.ai.edge.gallery.tts.TtsModels
import com.google.ai.edge.gallery.tts.Voice
import com.google.ai.edge.gallery.tts.VoiceLibrary
import com.google.ai.edge.gallery.tts.VoiceStore
import com.google.ai.edge.gallery.tts.ttsLanguageName
import com.google.ai.edge.gallery.tts.ttsKokoroLanguageName
import com.google.ai.edge.gallery.ui.common.chat.VoiceVisualizer
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import java.io.File

/** Ajustes de voz en pantalla completa (se abre desde Roleplay y desde Ajustes de Configuración). */
@Composable
fun TtsSettingsScreen(onBack: () -> Unit) {
    NexoScaffold(
        title = stringResource(R.string.tts_settings_title),
        subtitle = stringResource(R.string.tts_settings_subtitle),
        onBack = onBack,
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            TtsSettingsPanel()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Voz: modelos instalados (Pocket TTS, Kokoro y Supertonic), voz, qué se lee, velocidad y lectura automática.
 * Es una sola interfaz: la usa el diálogo de ajustes y la app «Texto a voz» ([textArea] pone ahí el texto).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TtsSettingsPanel(
    textArea: (@Composable () -> Unit)? = null,
    showChatPlayback: Boolean = true,
) {
    val context = LocalContext.current
    val store = remember { TtsSettingsStore(context) }
    var refresh by remember { mutableIntStateOf(0) }
    var autoRead by remember { mutableStateOf(store.autoRead()) }
    var live by remember { mutableStateOf(store.streamWhileGenerating()) }
    var scope by remember { mutableStateOf(store.scope()) }
    var speed by remember { mutableStateOf(store.speed().toString()) }
    var steps by remember { mutableIntStateOf(store.numSteps()) }
    var stSteps by remember { mutableIntStateOf(store.supertonicSteps()) }
    var threads by remember { mutableIntStateOf(store.ttsThreads()) }
    var visualizer by remember { mutableStateOf(store.callVisualizer()) }

    val pickModel =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
            if (uri != null) {
                // Cada importación es un modelo nuevo (no pisa los que ya hay) y pasa a ser el activo.
                val model = TtsModels.create(context, TtsFiles.folderName(context, uri) ?: context.getString(R.string.tts_imported_model_default))
                val copied = runCatching { TtsFiles.importModelFolder(context, uri, model.dir) }.getOrElse { emptyList() }
                if (copied.isEmpty()) TtsModels.delete(context, model.id)
                Toast.makeText(
                    context,
                    // BUG-014: el error lista los archivos esperados (y avisa si la carpeta es del formato v2).
                    if (copied.isEmpty()) context.getString(
                        R.string.tts_import_extra_formats,
                        PocketModelFiles.noPartsMessage(listFolderNames(context, uri)),
                        SupertonicModelFiles.EXPECTED_NAMES.joinToString(", "),
                        MediaPipePocketModelFiles.MODEL_FILE,
                    )
                    else {
                        val faltan =
                            when (TtsModels.typeOf(model.dir)) {
                                TtsModelType.SUPERTONIC -> SupertonicModelFiles.missing(model.dir)
                                TtsModelType.MEDIAPIPE -> MediaPipePocketModelFiles.missing(model.dir)
                                else -> PocketModelFiles.missing(model.dir)
                            }
                        if (faltan.isNotEmpty()) context.getString(R.string.tts_import_partial, copied.size, faltan.joinToString(", "))
                        else context.getString(R.string.tts_import_success, copied.size)
                    },
                    Toast.LENGTH_LONG,
                ).show()
                if (copied.isNotEmpty()) TtsModels.setActive(context, model.id)
                TtsManager.release() // recarga el motor con los archivos nuevos
                refresh++
            }
        }
    var showDownload by remember { mutableStateOf(false) }
    if (showDownload) TtsModelDownloadDialog(onDismiss = { showDownload = false }, onDone = { refresh++ })

    // Las voces propias se eligen aquí en línea, igual que las de Kokoro/Supertonic; ya no se abre el modal.
    val voiceStore = remember { VoiceStore(context) }
    var voices by remember(refresh) { mutableStateOf(voiceStore.all()) }

    val models = remember(refresh) { TtsModels.list(context) }
    val activeId = remember(refresh) { TtsModels.activeId(context) }
    var toDelete by remember { mutableStateOf<com.google.ai.edge.gallery.tts.TtsModelInfo?>(null) }
    toDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.tts_delete_model_title)) },
            text = { Text(stringResource(R.string.tts_delete_model_body, m.label, m.sizeMb)) },
            confirmButton = { TextButton(onClick = { TtsModels.delete(context, m.id); toDelete = null; refresh++ }) { Text(stringResource(R.string.tts_delete)) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.tts_cancel)) } },
        )
    }
    val libOk = remember { SherpaPocketEngine.isLibraryAvailable() }
    val active = models.firstOrNull { it.id == activeId }
    val isKokoro = active?.type == TtsModelType.KOKORO
    val isSupertonic = active?.type == TtsModelType.SUPERTONIC
    val isMediaPipe = active?.type == TtsModelType.MEDIAPIPE
    var kokoroSid by remember(refresh) { mutableStateOf(store.kokoroDefaultSid()) }
    var supertonicSid by remember(refresh) { mutableStateOf(store.supertonicDefaultSid()) }
    var supertonicLang by remember(refresh) { mutableStateOf(store.supertonicLang()) }
    var mediaPipeVoice by remember(refresh) { mutableStateOf(store.mediaPipeVoice()) }
    var voiceFilter by remember { mutableStateOf("") }
    var showFormatsHelp by remember { mutableStateOf(false) }

            if (showFormatsHelp) {
                AlertDialog(
                    onDismissRequest = { showFormatsHelp = false },
                    title = { Text(stringResource(R.string.tts_formats_help_title)) },
                    text = {
                        Text(
                            stringResource(R.string.tts_formats_help_body),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    confirmButton = { TextButton(onClick = { showFormatsHelp = false }) { Text(stringResource(R.string.tts_understood)) } },
                )
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (libOk) stringResource(R.string.tts_sherpa_ok)
                    else stringResource(R.string.tts_sherpa_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (libOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )

                Text(stringResource(R.string.tts_voice_model), style = MaterialTheme.typography.titleSmall)
                if (models.isEmpty()) {
                    Text(stringResource(R.string.tts_no_models), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                models.forEach { m ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = m.id == activeId,
                            enabled = m.complete,
                            onClick = { TtsModels.setActive(context, m.id); refresh++ },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(m.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (m.complete) stringResource(R.string.tts_model_line, m.type.label, m.sizeMb)
                                else stringResource(R.string.tts_model_incomplete, m.type.label, m.missing.joinToString(", ")),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (m.complete) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            )
                        }
                        TextButton(onClick = { toDelete = m }) { Text(stringResource(R.string.tts_delete)) }
                    }
                }
                OutlinedButton(onClick = { showDownload = true }) { Text(stringResource(R.string.tts_search_models)) }
                OutlinedButton(onClick = { pickModel.launch(null) }) { Text(stringResource(R.string.tts_import_folder)) }
                TextButton(onClick = { showFormatsHelp = true }) { Text(stringResource(R.string.tts_see_format)) }
                Text(
                    when (active?.type) {
                        TtsModelType.POCKET -> stringResource(R.string.tts_desc_pocket)
                        TtsModelType.MEDIAPIPE -> stringResource(R.string.tts_desc_mediapipe)
                        TtsModelType.KOKORO -> stringResource(R.string.tts_desc_kokoro)
                        TtsModelType.SUPERTONIC -> stringResource(R.string.tts_desc_supertonic)
                        else -> stringResource(R.string.tts_desc_install)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                textArea?.invoke()

                if (isKokoro && active != null) {
                    val numVoices = KokoroModelFiles.estimatedVoices(active.dir)
                    val all = KokoroVoices.available(numVoices)
                    val currentDefault = store.defaultVoicePath()
                    val customSelected = currentDefault?.takeIf { TtsVoiceRef.isKokoroFile(it) }
                    val shownSid =
                        if (customSelected != null) -1
                        else if (kokoroSid >= 0) kokoroSid
                        else KokoroVoices.defaultSid(numVoices)
                    Text(stringResource(R.string.tts_voice), style = MaterialTheme.typography.titleSmall)
                    KokoroVoiceList(
                        voices = all,
                        selectedSid = shownSid,
                        filter = voiceFilter,
                        onFilter = { voiceFilter = it },
                        onSelect = {
                            store.setKokoroDefaultSid(it)
                            kokoroSid = it
                            if (TtsVoiceRef.isKokoroFile(store.defaultVoicePath())) {
                                store.setDefaultVoicePath(null)
                            }
                            refresh++
                        },
                        onPreview = { v ->
                            TtsManager.currentCharacterId = ""
                            TtsManager.speakAs(context, "\"" + KokoroVoices.sample(v.langCode) + "\"", TtsVoiceRef.kokoro(v.sid))
                        },
                    )
                    val importedKokoro = voices.filter { it.engine == Voice.ENGINE_KOKORO }
                    if (importedKokoro.isNotEmpty()) {
                        Text(stringResource(R.string.tts_kokoro_mixes_title), style = MaterialTheme.typography.titleSmall)
                        VoiceOptionList(
                            options = importedKokoro.map { it.ref to context.getString(R.string.tts_voice_kokoro_mix, it.name) },
                            selected = customSelected,
                            onSelect = { ref ->
                                store.setDefaultVoicePath(ref)
                                refresh++
                            },
                            onPreview = { ref ->
                                TtsManager.currentCharacterId = ""
                                val lang = TtsVoiceRef.kokoroFileLang(ref).orEmpty()
                                TtsManager.speakAs(context, KokoroVoices.sample(lang), ref)
                            },
                        )
                    }
                } else if (isSupertonic && active != null) {
                    Text(stringResource(R.string.tts_voice), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SupertonicVoices.languages.forEach { (code, _) ->
                            FilterChip(
                                selected = supertonicLang == code,
                                onClick = { supertonicLang = code; store.setSupertonicLang(code) },
                                label = { Text(SupertonicVoices.languageName(context, code)) },
                            )
                        }
                    }
                    val imported = voices.filter { it.engine == Voice.ENGINE_SUPERTONIC }
                    val currentDefault = store.defaultVoicePath()
                    SupertonicVoiceList(
                        count = SupertonicVoices.COUNT,
                        selectedSid =
                            if (TtsVoiceRef.isSupertonicFile(currentDefault)) -1 else supertonicSid,
                        onSelect = {
                            store.setSupertonicDefaultSid(it)
                            supertonicSid = it
                            if (TtsVoiceRef.isSupertonicFile(store.defaultVoicePath())) {
                                store.setDefaultVoicePath(null)
                            }
                            refresh++
                        },
                        onPreview = { sid ->
                            TtsManager.currentCharacterId = ""
                            val lang = supertonicLang
                            TtsManager.speakAs(context, "\"" + SupertonicVoices.sample(lang) + "\"", TtsVoiceRef.supertonic(sid, lang))
                        },
                    )
                    if (imported.isNotEmpty()) {
                        Text(stringResource(R.string.tts_imported_styles), style = MaterialTheme.typography.titleSmall)
                        VoiceOptionList(
                            options = imported.map { it.ref to (it.name + " · Supertonic") },
                            selected = currentDefault.takeIf { TtsVoiceRef.isSupertonicFile(it) },
                            onSelect = { ref ->
                                store.setDefaultVoicePath(ref)
                                refresh++
                            },
                            onPreview = { ref ->
                                TtsManager.currentCharacterId = ""
                                val lang = supertonicLang
                                TtsManager.speakAs(context, "\"" + SupertonicVoices.sample(lang) + "\"", ref)
                            },
                        )
                    }
                } else if (isMediaPipe && active != null) {
                    Text(stringResource(R.string.tts_voice), style = MaterialTheme.typography.titleSmall)
                    val options = MediaPipePocketModelFiles.voices(context, active.dir)
                    val defaultVoice = MediaPipePocketModelFiles.defaultVoice(context, active.dir)
                    val currentRef = store.defaultVoicePath()?.takeIf { TtsVoiceRef.isMediaPipe(it) }
                    val requestedId = TtsVoiceRef.mediapipeId(currentRef) ?: mediaPipeVoice
                    val selectedId =
                        options.firstOrNull { it.id.equals(requestedId, ignoreCase = true) }?.id
                            ?: defaultVoice.id
                    VoiceOptionList(
                        options = options.map { TtsVoiceRef.mediapipe(it.id) to it.label },
                        selected = TtsVoiceRef.mediapipe(selectedId),
                        onSelect = { ref ->
                            val id = TtsVoiceRef.mediapipeId(ref) ?: defaultVoice.id
                            store.setMediaPipeVoice(id)
                            mediaPipeVoice = id
                            store.setDefaultVoicePath(ref)
                            refresh++
                        },
                        onPreview = { ref ->
                            TtsManager.currentCharacterId = ""
                            val id = TtsVoiceRef.mediapipeId(ref)
                            val locale = options.firstOrNull { it.id.equals(id, ignoreCase = true) }?.locale ?: defaultVoice.locale
                            TtsManager.speakAs(context, mediaPipeSample(locale), ref)
                        },
                    )
                    Text(
                        stringResource(R.string.tts_mediapipe_side_voices),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(stringResource(R.string.tts_default_voice), style = MaterialTheme.typography.titleSmall)
                    PocketVoiceList(
                        voices = voices.filter { it.engine == Voice.ENGINE_POCKET },
                        currentPath = store.defaultVoicePath(),
                        onSelect = { _, path -> store.setDefaultVoicePath(path); refresh++ },
                        onDelete = { v ->
                            voiceStore.delete(v.id)
                            voices = voiceStore.all()
                            refresh++
                        },
                    )
                }

                Text(stringResource(R.string.tts_what_is_read), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        SpeechScope.ALL to stringResource(R.string.tts_scope_all),
                        SpeechScope.DIALOGUE_ONLY to stringResource(R.string.tts_scope_dialogue),
                        SpeechScope.NARRATION_AND_DIALOGUE to stringResource(R.string.tts_scope_narration_dialogue),
                    ).forEach { (sc, label) ->
                        FilterChip(
                            selected = scope == sc,
                            onClick = { scope = sc; store.setScope(sc) },
                            label = { Text(label) },
                        )
                    }
                }

                Text(stringResource(R.string.tts_call_visualizer), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceVisualizerStyle.entries.forEach { st ->
                        FilterChip(
                            selected = visualizer == st,
                            onClick = { visualizer = st; store.setCallVisualizer(st) },
                            label = { Text(stringResource(st.labelRes)) },
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VoiceVisualizer(
                        style = visualizer,
                        color = Color(0xFF60A5FA),
                        speaking = true,
                        listening = true,
                        loading = false,
                        level = 0.65f,
                        modifier = Modifier.size(88.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        val visualizerDesc = stringResource(visualizer.descriptionRes)
                        Text(stringResource(visualizer.labelRes), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.tts_visualizer_desc, visualizerDesc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                OutlinedTextField(
                    value = speed,
                    onValueChange = { t ->
                        speed = t
                        t.toFloatOrNull()?.let { store.setSpeed(it) }
                    },
                    label = { Text(stringResource(R.string.tts_speed_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isKokoro && !isSupertonic && !isMediaPipe) {
                    Text(stringResource(R.string.tts_pocket_steps, steps), style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = steps.toFloat(),
                        onValueChange = { v ->
                            steps = v.toInt()
                            store.setNumSteps(steps)
                        },
                        valueRange = 1f..10f,
                        steps = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.tts_pocket_steps_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isSupertonic) {
                    Text(stringResource(R.string.tts_supertonic_steps, stSteps), style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = stSteps.toFloat(),
                        onValueChange = { v ->
                            stSteps = v.toInt()
                            store.setSupertonicSteps(stSteps)
                        },
                        valueRange = 5f..12f,
                        steps = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.tts_supertonic_steps_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val autoThreads = remember { autoTtsThreads(SmolLM.performanceCoreCount()) }
                Text(
                    if (threads == 0) stringResource(R.string.tts_threads_auto, autoThreads) else stringResource(R.string.tts_threads_count, threads),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = threads.toFloat(),
                    onValueChange = { v ->
                        threads = v.toInt()
                        store.setTtsThreads(threads)
                    },
                    valueRange = 0f..8f,
                    steps = 7,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.tts_threads_help, autoThreads),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (showChatPlayback) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = live, enabled = autoRead, onCheckedChange = { live = it; store.setStreamWhileGenerating(it) })
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(stringResource(R.string.tts_live_speak_title), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(R.string.tts_live_speak_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = autoRead, onCheckedChange = { autoRead = it; store.setAutoRead(it) })
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(stringResource(R.string.tts_auto_read_title), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(R.string.tts_auto_read_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.tts_playback_other_apps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                OutlinedButton(
                    onClick = {
                        TtsManager.currentCharacterId = ""
                        TtsManager.speak(context, "\"Hola, esta es mi voz. ¿Qué te parece cómo suena?\"")
                    },
                    enabled =
                        (if (isMediaPipe) MediaPipePocketEngine.isLibraryAvailable() else libOk) &&
                            active?.complete == true &&
                            (isKokoro || isSupertonic || isMediaPipe || voices.isNotEmpty()),
                ) { Text(stringResource(R.string.tts_test_voice)) }
            }
}

/** Lista en línea de voces guardadas de PocketTTS: selección, vista previa (▶) y borrado confirmado. */
@Composable
fun PocketVoiceList(
    voices: List<Voice>,
    currentPath: String?,
    onSelect: (Voice, String) -> Unit,
    onDelete: (Voice) -> Unit,
) {
    val context = LocalContext.current
    val store = remember { VoiceStore(context) }
    var query by remember { mutableStateOf("") }
    var playingKey by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Voice?>(null) }
    val player = remember { PreviewPlayer() }
    DisposableEffect(Unit) { onDispose { player.stop() } }

    fun togglePreview(v: Voice) {
        if (playingKey == v.id) {
            player.stop()
            playingKey = null
            return
        }
        playingKey = v.id
        player.play(store.pathOf(v.id)) { playingKey = null }
    }

    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text(stringResource(R.string.tts_search_voice)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val shown = remember(voices, query) { VoiceLibrary.search(voices, query).sortedBy { it.name.lowercase() } }
    if (shown.isEmpty()) {
        Text(
            if (voices.isEmpty()) stringResource(R.string.tts_no_saved_voices_studio) else stringResource(R.string.tts_no_voice_match),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    shown.forEach { v ->
        val path = store.pathOf(v.id)
        val selected = currentPath == path
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onSelect(v, path) }
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f) else Color.Transparent)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.RadioButton(selected = selected, onClick = { onSelect(v, path) })
            Column(Modifier.weight(1f)) {
                Text(v.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildList {
                        add(VoiceLibrary.formatDuration(v.durationMs))
                        VoiceLibrary.languageName(v.language).takeIf { it.isNotEmpty() }?.let { add(it) }
                        addAll(v.tags)
                    }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selected) {
                    Text(stringResource(R.string.tts_in_use), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(onClick = { togglePreview(v) }) {
                Icon(if (playingKey == v.id) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, stringResource(R.string.tts_cd_listen, v.name))
            }
            IconButton(onClick = { deleting = v }) {
                Icon(Icons.Rounded.Delete, stringResource(R.string.tts_cd_delete_voice_named, v.name), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
    deleting?.let { v ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.tts_delete_voice_title, v.name)) },
            text = { Text(stringResource(R.string.tts_delete_voice_body)) },
            confirmButton = {
                TextButton(onClick = {
                    player.stop()
                    playingKey = null
                    onDelete(v)
                    deleting = null
                }) { Text(stringResource(R.string.tts_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.tts_cancel)) } },
        )
    }
}

/** Lista de voces de Kokoro con filtro por idioma, vista previa (▶) y selección. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KokoroVoiceList(
    voices: List<KokoroVoice>,
    selectedSid: Int?,
    filter: String,
    onFilter: (String) -> Unit,
    onSelect: (Int) -> Unit,
    onPreview: (KokoroVoice) -> Unit,
) {
    val context = LocalContext.current
    val languages = remember(voices, context) {
        voices
            .map { it.langCode to ttsKokoroLanguageName(context, it.langCode, it.language) }
            .distinct()
            .sortedBy { it.second }
    }
    var nameQuery by remember { mutableStateOf("") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = filter.isEmpty(), onClick = { onFilter("") }, label = { Text(stringResource(R.string.tts_all_voices_count, voices.size)) })
        languages.forEach { (code, name) ->
            FilterChip(selected = filter == code, onClick = { onFilter(code) }, label = { Text(name) })
        }
    }
    OutlinedTextField(
        value = nameQuery,
        onValueChange = { nameQuery = it },
        label = { Text(stringResource(R.string.tts_search_voice_name)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    // em_santa es la voz 54 y está al final de la lista oficial: se agrupa con el resto de español
    // solo en la vista, sin cambiar su sid (que debe seguir apuntando al índice del modelo).
    val shown = remember(voices, filter, nameQuery) {
        voices
            .filter { (filter.isEmpty() || it.langCode == filter) && it.id.contains(nameQuery.trim(), ignoreCase = true) }
            .sortedWith(compareBy<KokoroVoice> { it.language }.thenBy { it.sid })
    }
    shown.forEach { v ->
        val selected = v.sid == selectedSid
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onSelect(v.sid) }
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f) else Color.Transparent)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.RadioButton(selected = selected, onClick = { onSelect(v.sid) })
            Column(Modifier.weight(1f)) {
                Text(v.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(v.localizedSubtitle(context), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { onPreview(v) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.tts_cd_listen, v.displayName)) }
        }
    }
}

/** Frase de prueba para una voz MediaPipe según el idioma de la voz seleccionada. */
private fun mediaPipeSample(locale: String): String =
    when {
        locale.startsWith("en") -> "Hello, this is my voice. How does it sound?"
        locale.startsWith("fr") -> "Bonjour, voici ma voix. Qu'en penses-tu ?"
        locale.startsWith("pt") -> "Olá, esta é a minha voz. O que você achou?"
        locale.startsWith("de") -> "Hallo, das ist meine Stimme. Wie klingt sie?"
        locale.startsWith("it") -> "Ciao, questa è la mia voce. Come suona?"
        locale.startsWith("nl") -> "Hallo, dit is mijn stem. Hoe klinkt het?"
        else -> "Hola, esta es mi voz. ¿Qué te parece cómo suena?"
    }

/** Lista genérica de voces por referencia (estilos Supertonic importados o laterales MediaPipe). */
@Composable
fun VoiceOptionList(
  options: List<Pair<String, String>>,
  selected: String?,
  onSelect: (String) -> Unit,
  onPreview: (String) -> Unit,
) {
  options.forEach { (ref, label) ->
    val isSelected = selected == ref
    Row(
      Modifier
        .fillMaxWidth()
        .clickable { onSelect(ref) }
        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f) else Color.Transparent)
        .padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      RadioButton(selected = isSelected, onClick = { onSelect(ref) })
      Text(
        label,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      IconButton(onClick = { onPreview(ref) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.tts_cd_listen, label)) }
    }
  }
}

/** Lista sencilla de voces de Supertonic (sid + escucha rápida); el idioma se elige aparte. */
@Composable
fun SupertonicVoiceList(
  count: Int,
  selectedSid: Int,
  onSelect: (Int) -> Unit,
  onPreview: (Int) -> Unit,
) {
  (0 until count).forEach { sid ->
    val selected = sid == selectedSid
    Row(
      Modifier
        .fillMaxWidth()
        .clickable { onSelect(sid) }
        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f) else Color.Transparent)
        .padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      RadioButton(selected = selected, onClick = { onSelect(sid) })
      Text(stringResource(R.string.tts_voice_number, sid), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
      IconButton(onClick = { onPreview(sid) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.tts_cd_listen_voice, sid)) }
    }
  }
}

/** Una voz seleccionable del modelo de un personaje, con su frase de prueba. */
private data class CharacterVoiceChoice(val ref: String, val label: String, val sample: String)

/** Voces de [model] filtradas por [langFilter] ("" = todos los idiomas). */
private fun buildCharacterVoiceChoices(
    context: Context,
    model: TtsModelInfo,
    langFilter: String,
    store: TtsSettingsStore,
): List<CharacterVoiceChoice> {
    val allVoices = VoiceStore(context).all()
    return when (model.type) {
        TtsModelType.KOKORO -> {
            val builtIn =
                KokoroVoices.available(KokoroModelFiles.estimatedVoices(model.dir))
                    .filter { langFilter.isEmpty() || TtsModels.normalizeLanguage(it.langCode) == langFilter }
                    .map { v ->
                        CharacterVoiceChoice(
                            TtsVoiceRef.kokoro(v.sid),
                            "${v.displayName} · ${v.localizedSubtitle(context)}",
                            "\"" + KokoroVoices.sample(v.langCode) + "\"",
                        )
                    }
            val mixes =
                allVoices.filter { it.engine == Voice.ENGINE_KOKORO }
                    .filter { v ->
                        val lang = v.language.ifBlank { TtsVoiceRef.kokoroFileLang(v.ref).orEmpty() }
                        langFilter.isEmpty() || lang == langFilter
                    }
                    .map { v ->
                        val lang = v.language.ifBlank { TtsVoiceRef.kokoroFileLang(v.ref).orEmpty() }
                        CharacterVoiceChoice(
                            v.ref,
                            context.getString(R.string.tts_voice_kokoro_mix, v.name),
                            "\"" + KokoroVoices.sample(lang) + "\"",
                        )
                    }
            builtIn + mixes
        }
        TtsModelType.SUPERTONIC -> {
            val supported = SupertonicVoices.languages.map { it.first }
            val lang =
                if (langFilter.isNotEmpty()) langFilter
                else store.supertonicLang().ifBlank { NexoLocale.effectiveCode(context) }
            val builtIn =
                if (langFilter.isNotEmpty() && lang !in supported) emptyList()
                else
                    (0 until SupertonicVoices.COUNT).map { sid ->
                        CharacterVoiceChoice(
                            TtsVoiceRef.supertonic(sid, lang),
                            context.getString(R.string.tts_voice_number_lang, sid, VoiceLibrary.languageName(lang).ifEmpty { lang }),
                            "\"" + SupertonicVoices.sample(lang) + "\"",
                        )
                    }
            val imported =
                allVoices.filter { it.engine == Voice.ENGINE_SUPERTONIC }
                    .filter { v -> langFilter.isEmpty() || v.language == langFilter }
                    .map { v ->
                        val sampleLang = v.language.ifBlank { lang }
                        CharacterVoiceChoice(
                            v.ref,
                            "${v.name} · Supertonic",
                            "\"" + SupertonicVoices.sample(sampleLang) + "\"",
                        )
                    }
            builtIn + imported
        }
        TtsModelType.MEDIAPIPE ->
            MediaPipePocketModelFiles.voices(context, model.dir).mapNotNull { v ->
                val stored = allVoices.firstOrNull { it.ref == TtsVoiceRef.mediapipe(v.id) }
                val lang =
                    stored?.language?.takeIf { it.isNotBlank() } ?: TtsModels.normalizeLanguage(v.locale)
                if (langFilter.isNotEmpty() && lang != langFilter) null
                else {
                    val sampleLocale = stored?.language?.takeIf { it.isNotBlank() } ?: v.locale
                    CharacterVoiceChoice(
                        TtsVoiceRef.mediapipe(v.id),
                        v.label,
                        "\"" + mediaPipeSample(sampleLocale) + "\"",
                    )
                }
            }
        else ->
            allVoices
                .filter { it.engine == Voice.ENGINE_POCKET }
                .filter { v -> langFilter.isEmpty() || v.language == langFilter }
                .map { v ->
                    val langTag = if (v.language.isNotBlank()) " · ${VoiceLibrary.languageName(v.language)}" else ""
                    val sample =
                        if ((v.language.ifBlank { langFilter }) == "en") "Hello, this is my voice. How does it sound?"
                        else "Hola, esta es mi voz. ¿Qué te parece cómo suena?"
                    CharacterVoiceChoice(
                        VoiceStore(context).pathOf(v.id),
                        "${v.name} · ${VoiceLibrary.formatDuration(v.durationMs)}$langTag",
                        "\"" + sample + "\"",
                    )
                }
    }
}

/** Etiqueta legible de una voz guardada (para el resumen de la ficha del personaje). */
private fun characterVoiceLabel(
    context: Context,
    current: String?,
    model: TtsModelInfo?,
): String {
    val kokoroSid = TtsVoiceRef.kokoroSid(current)
    val kokoroFile = TtsVoiceRef.kokoroFilePath(current)
    val supertonicSid = TtsVoiceRef.supertonicSid(current)
    val supertonicFile = TtsVoiceRef.supertonicFilePath(current)
    val mediaPipeId = TtsVoiceRef.mediapipeId(current)
    val stored = VoiceStore(context).all()
    return when {
        supertonicFile != null ->
            context.getString(
                R.string.tts_own_voice_supertonic_file,
                stored.firstOrNull { it.ref == current }?.name ?: File(supertonicFile).name,
            )
        supertonicSid != null ->
            TtsVoiceRef.supertonicLang(current)?.let {
                val langName = ttsLanguageName(context, it, it)
                context.getString(R.string.tts_own_voice_supertonic_builtin_lang, supertonicSid, langName)
            } ?: context.getString(R.string.tts_own_voice_supertonic_builtin, supertonicSid)
        mediaPipeId != null ->
            context.getString(
                R.string.tts_own_voice_mediapipe,
                stored.firstOrNull { it.ref == current }?.name
                    ?: model?.dir?.let { MediaPipePocketModelFiles.find(context, it, mediaPipeId)?.label?.substringBefore(" · ") }
                    ?: mediaPipeId,
            )
        kokoroFile != null ->
            context.getString(
                R.string.tts_own_voice_kokoro_mix,
                stored.firstOrNull { it.ref == current }?.name ?: File(kokoroFile).name,
            )
        kokoroSid != null ->
            context.getString(
                R.string.tts_own_voice,
                KokoroVoices.byIndex(kokoroSid)?.let { "${it.displayName} (${it.localizedSubtitle(context)})" } ?: "Kokoro #$kokoroSid",
            )
        current != null ->
            context.getString(
                R.string.tts_own_voice,
                stored.firstOrNull { VoiceStore(context).pathOf(it.id) == current }?.name
                    ?: File(current).name,
            )
        else -> context.getString(R.string.tts_default_voice_from_settings)
    }
}

/**
 * Fila del editor de personaje: modelo y voz propios del personaje. Puede usar cualquier modelo
 * TTS instalado (Pocket Sherpa, Pocket MediaPipe, Kokoro o Supertonic) sin cambiar el modelo
 * global; si no se elige ninguno, usa el de Configuración de texto a voz.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CharacterVoiceRow(characterId: String) {
    val context = LocalContext.current
    val store = remember { TtsSettingsStore(context) }
    var refresh by remember { mutableIntStateOf(0) }
    val allModels = remember(refresh) { TtsModels.list(context) }
    val activeModel = remember(refresh) { TtsModels.active(context) }
    val savedModelId = remember(refresh, characterId) { store.characterVoiceModelId(characterId) }
    val savedModel = remember(refresh, savedModelId, allModels) {
        savedModelId?.let { id -> allModels.firstOrNull { it.id == id } }
    }
    val current = remember(refresh, characterId) {
        store.characterVoicePath(characterId)?.takeIf { TtsVoiceRef.usable(it) }
    }
    var showVoices by remember { mutableStateOf(false) }

    if (showVoices) {
        val appLang = remember { NexoLocale.effectiveCode(context) }
        var langFilter by remember { mutableStateOf(appLang) }
        val globalModel = activeModel?.takeIf { it.complete }
        var pickedModelId by remember {
            mutableStateOf(savedModel?.takeIf { it.complete }?.id ?: "")
        }
        val availableLangs = remember(refresh, allModels) {
            val codes = linkedSetOf<String>()
            codes.add(appLang)
            allModels.forEach { codes.addAll(TtsModels.languagesOf(it)) }
            VoiceStore(context).all().forEach { if (it.language.isNotBlank()) codes.add(it.language) }
            codes.toList()
        }
        val langOptions =
            listOf("" to context.getString(R.string.tts_all_languages)) +
                availableLangs.map { code -> code to VoiceLibrary.languageName(code).ifEmpty { code } }
        val modelChoices =
            buildList {
                add(
                    "" to
                        (globalModel?.label?.let { context.getString(R.string.tts_model_from_settings_label, it) }
                            ?: context.getString(R.string.tts_model_from_settings_no_model))
                )
                allModels
                    .filter { it.complete }
                    .filter { m ->
                        langFilter.isEmpty() ||
                            TtsModels.languagesOf(m).let { langs -> langs.isEmpty() || langFilter in langs }
                    }
                    .forEach { m -> add(m.id to "${m.label} · ${m.type.label}") }
            }
        val selectedModel =
            if (pickedModelId.isEmpty()) globalModel
            else allModels.firstOrNull { it.id == pickedModelId && it.complete }
        val choices =
            remember(refresh, selectedModel?.id, langFilter) {
                selectedModel?.let { buildCharacterVoiceChoices(context, it, langFilter, store) } ?: emptyList()
            }
        AlertDialog(
            onDismissRequest = { showVoices = false; refresh++ },
            title = { Text(stringResource(R.string.tts_character_voice_title)) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(stringResource(R.string.tts_voice_language), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        langOptions.forEach { (code, label) ->
                            FilterChip(
                                selected = langFilter == code,
                                onClick = { langFilter = code },
                                label = { Text(label) },
                            )
                        }
                    }
                    Text(stringResource(R.string.tts_voice_model), style = MaterialTheme.typography.titleSmall)
                    modelChoices.forEach { (id, label) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { pickedModelId = id },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = pickedModelId == id, onClick = { pickedModelId = id })
                            Text(
                                label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (modelChoices.size <= 1) {
                        Text(
                            stringResource(R.string.tts_no_models_language),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(stringResource(R.string.tts_voices), style = MaterialTheme.typography.titleSmall)
                    when {
                        selectedModel == null ->
                            Text(
                                stringResource(R.string.tts_no_active_model),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        choices.isEmpty() ->
                            Text(
                                if (selectedModel.type == TtsModelType.POCKET)
                                    stringResource(R.string.tts_no_pocket_voices_language)
                                else stringResource(R.string.tts_model_no_voices_language),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        else ->
                            choices.forEach { choice ->
                                val isSelected = current == choice.ref
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            store.setCharacterVoicePath(characterId, choice.ref)
                                            store.setCharacterVoiceModelId(
                                                characterId,
                                                if (pickedModelId.isEmpty()) null else pickedModelId,
                                            )
                                            refresh++
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = {
                                            store.setCharacterVoicePath(characterId, choice.ref)
                                            store.setCharacterVoiceModelId(
                                                characterId,
                                                if (pickedModelId.isEmpty()) null else pickedModelId,
                                            )
                                            refresh++
                                        },
                                    )
                                    Text(
                                        choice.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    IconButton(
                                        onClick = {
                                            val previous = TtsManager.currentCharacterId
                                            TtsManager.currentCharacterId = ""
                                            try {
                                                TtsManager.speakAs(
                                                    context,
                                                    choice.sample,
                                                    choice.ref,
                                                    modelId = selectedModel?.id,
                                                )
                                            } finally {
                                                TtsManager.currentCharacterId = previous
                                            }
                                        },
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, stringResource(R.string.tts_cd_listen, choice.label))
                                    }
                                }
                            }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVoices = false; refresh++ }) { Text(stringResource(R.string.tts_done)) }
            },
        )
    }

    val modelForCurrent = savedModel ?: activeModel
    val missingBoundModel =
        !savedModelId.isNullOrBlank() && (savedModel == null || !savedModel.complete)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        Text(stringResource(R.string.tts_character_this_voice), style = MaterialTheme.typography.titleSmall)
        Text(
            if (current == null) stringResource(R.string.tts_default_voice_from_settings)
            else {
                val base = characterVoiceLabel(context, current, modelForCurrent)
                if (savedModel != null) stringResource(R.string.tts_voice_model_line_saved, base, savedModel.label)
                else stringResource(R.string.tts_voice_model_line_global, base)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (missingBoundModel) {
            Text(
                stringResource(R.string.tts_bound_model_missing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        val refType = TtsVoiceRef.typeOf(current)
        val modelType = modelForCurrent?.type
        if (!missingBoundModel && current != null && refType != null && modelType != null && refType != modelType) {
            Text(
                stringResource(R.string.tts_voice_model_mismatch, refType.label, modelType.label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showVoices = true }) { Text(stringResource(R.string.tts_choose_voice)) }
            if (current != null || !savedModelId.isNullOrBlank()) {
                TextButton(
                    onClick = {
                        store.setCharacterVoicePath(characterId, null)
                        store.setCharacterVoiceModelId(characterId, null)
                        refresh++
                    },
                ) { Text(stringResource(R.string.tts_remove)) }
            }
        }
    }
}

/** Nombres de los archivos de la carpeta elegida (vacío si no se puede leer). */
private fun listFolderNames(context: android.content.Context, tree: Uri): List<String> =
    runCatching {
        androidx.documentfile.provider.DocumentFile.fromTreeUri(context, tree)
            ?.listFiles()?.mapNotNull { it.name }.orEmpty()
    }.getOrDefault(emptyList())
