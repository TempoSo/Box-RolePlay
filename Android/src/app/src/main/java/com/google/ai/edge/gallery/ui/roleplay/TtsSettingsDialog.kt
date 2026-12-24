package com.google.ai.edge.gallery.ui.roleplay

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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.characters.SpeechScope
import com.google.ai.edge.gallery.data.characters.TtsSettingsStore
import com.google.ai.edge.gallery.data.characters.VoiceVisualizerStyle
import com.google.ai.edge.gallery.data.characters.autoTtsThreads
import com.jegly.offlineLLM.smollm.SmolLM
import com.google.ai.edge.gallery.tts.KokoroModelFiles
import com.google.ai.edge.gallery.tts.MediaPipePocketEngine
import com.google.ai.edge.gallery.tts.MediaPipePocketModelFiles
import com.google.ai.edge.gallery.tts.KokoroVoice
import com.google.ai.edge.gallery.tts.KokoroVoices
import com.google.ai.edge.gallery.tts.PocketModelFiles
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
import com.google.ai.edge.gallery.ui.common.chat.VoiceVisualizer
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import java.io.File

/** Ajustes de voz en pantalla completa (se abre desde Roleplay y desde Ajustes de Configuración). */
@Composable
fun TtsSettingsScreen(onBack: () -> Unit) {
    NexoScaffold(
        title = "Texto a voz",
        subtitle = "Modelos de voz, voces y lectura automática",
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
                val model = TtsModels.create(context, TtsFiles.folderName(context, uri) ?: "Importado")
                val copied = runCatching { TtsFiles.importModelFolder(context, uri, model.dir) }.getOrElse { emptyList() }
                if (copied.isEmpty()) TtsModels.delete(context, model.id)
                Toast.makeText(
                    context,
                    // BUG-014: el error lista los archivos esperados (y avisa si la carpeta es del formato v2).
                    if (copied.isEmpty()) PocketModelFiles.noPartsMessage(listFolderNames(context, uri)) +
                        " También vale Supertonic: ${SupertonicModelFiles.EXPECTED_NAMES.joinToString(", ")}" +
                        " o un modelo MediaPipe (${MediaPipePocketModelFiles.MODEL_FILE})."
                    else {
                        val faltan =
                            when (TtsModels.typeOf(model.dir)) {
                                TtsModelType.SUPERTONIC -> SupertonicModelFiles.missing(model.dir)
                                TtsModelType.MEDIAPIPE -> MediaPipePocketModelFiles.missing(model.dir)
                                else -> PocketModelFiles.missing(model.dir)
                            }
                        if (faltan.isNotEmpty()) "Copiados ${copied.size} archivos, pero faltan: ${faltan.joinToString(", ")}"
                        else "Modelo importado (${copied.size} archivos)."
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
            title = { Text("Borrar modelo") },
            text = { Text("¿Borrar «${m.label}» (${m.sizeMb} MB)? Se puede volver a descargar.") },
            confirmButton = { TextButton(onClick = { TtsModels.delete(context, m.id); toDelete = null; refresh++ }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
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
                    title = { Text("Formatos que acepta cada modelo") },
                    text = {
                        Text(
                            "Importar vale para Pocket TTS (lm_flow, lm_main, encoder, decoder, text_conditioner, " +
                                "vocab.json y token_scores.json), Supertonic (cuatro .onnx, tts.json, " +
                                "unicode_indexer.bin y voice.bin) y Pocket MediaPipe (*.litertlm). Kokoro se descarga " +
                                "con el botón de búsqueda; sus voces vienen dentro de voices.bin.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    confirmButton = { TextButton(onClick = { showFormatsHelp = false }) { Text("Entendido") } },
                )
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (libOk) "Biblioteca sherpa-onnx: lista."
                    else "Biblioteca sherpa-onnx: NO está en la app. Copia el .aar de sherpa-onnx a " +
                        "Android/src/app/libs/sherpa-onnx.aar y vuelve a compilar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (libOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )

                Text("Modelo de voz", style = MaterialTheme.typography.titleSmall)
                if (models.isEmpty()) {
                    Text("No hay ningún modelo instalado.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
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
                                if (m.complete) "${m.type.label} · ${m.sizeMb} MB" else "${m.type.label} · incompleto, faltan: ${m.missing.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (m.complete) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            )
                        }
                        TextButton(onClick = { toDelete = m }) { Text("Borrar") }
                    }
                }
                OutlinedButton(onClick = { showDownload = true }) { Text("Buscar modelos / pegar enlace de Hugging Face") }
                OutlinedButton(onClick = { pickModel.launch(null) }) { Text("Importar carpeta de modelo") }
                TextButton(onClick = { showFormatsHelp = true }) { Text("Ver formato requerido") }
                Text(
                    when (active?.type) {
                        TtsModelType.POCKET -> "Pocket TTS: clona una muestra de voz; usa pasos y voz propia."
                        TtsModelType.MEDIAPIPE -> "Pocket MediaPipe: voces integradas y laterales PKTV; voces completas y sin pasos."
                        TtsModelType.KOKORO -> "Kokoro: 54 voces incluidas; sin pasos. No clona voces: admite mezclas de voces existentes."
                        TtsModelType.SUPERTONIC -> "Supertonic: voces incluidas, 31 idiomas y estilos propios importables (JSON/voice.bin)."
                        else -> "Instala un modelo para ver sus funciones."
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
                    Text("Voz", style = MaterialTheme.typography.titleSmall)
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
                        Text("Mezclas propias (no clonan; mezclan voces Kokoro)", style = MaterialTheme.typography.titleSmall)
                        VoiceOptionList(
                            options = importedKokoro.map { it.ref to (it.name + " · Kokoro (mezcla)") },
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
                    Text("Voz", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SupertonicVoices.languages.forEach { (code, name) ->
                            FilterChip(
                                selected = supertonicLang == code,
                                onClick = { supertonicLang = code; store.setSupertonicLang(code) },
                                label = { Text(name) },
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
                        Text("Estilos importados", style = MaterialTheme.typography.titleSmall)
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
                    Text("Voz", style = MaterialTheme.typography.titleSmall)
                    val options = MediaPipePocketModelFiles.voices(active.dir)
                    val defaultVoice = MediaPipePocketModelFiles.defaultVoice(active.dir)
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
                        "Voces laterales: importa un archivo PKTV (.bin) en Estudio de voz > Importar; se copia al modelo sin tocar el .litertlm. Licencia del modelo y voces base: CC-BY-4.0 (Kyutai).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text("Voz predeterminada", style = MaterialTheme.typography.titleSmall)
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

                Text("Qué se lee", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        SpeechScope.ALL to "Todo",
                        SpeechScope.DIALOGUE_ONLY to "Solo diálogo",
                        SpeechScope.NARRATION_AND_DIALOGUE to "Narración y diálogo",
                    ).forEach { (sc, label) ->
                        FilterChip(
                            selected = scope == sc,
                            onClick = { scope = sc; store.setScope(sc) },
                            label = { Text(label) },
                        )
                    }
                }

                Text("Visualizador de llamada", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceVisualizerStyle.entries.forEach { st ->
                        FilterChip(
                            selected = visualizer == st,
                            onClick = { visualizer = st; store.setCallVisualizer(st) },
                            label = { Text(st.label) },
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
                        Text(visualizer.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            visualizer.description + " Reacciona al micrófono y a la voz del TTS.",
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
                    label = { Text("Velocidad (0.5 - 2.0)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isKokoro && !isSupertonic && !isMediaPipe) {
                    Text("Pasos de Pocket: $steps", style = MaterialTheme.typography.bodyMedium)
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
                        "La app usa 5 pasos por defecto (estándar de conversación): con 1 paso el modelo pequeño repite más; 5 lo estabiliza y sigue en tiempo real; 10 = máxima calidad.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isSupertonic) {
                    Text("Pasos de Supertonic: $stSteps", style = MaterialTheme.typography.bodyMedium)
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
                        "Supertone recomienda 5-12 pasos; la app usa 5 por defecto (estándar común con Pocket). Con 6-10 mejora el detalle a costa de algo más de tiempo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val autoThreads = remember { autoTtsThreads(SmolLM.performanceCoreCount()) }
                Text(
                    if (threads == 0) "Hilos TTS: Auto ($autoThreads)" else "Hilos TTS: $threads",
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
                    "0 = Auto: mitad de los núcleos de rendimiento (1-3); en este móvil = $autoThreads. " +
                        "Kokoro gana con un par de núcleos más o con los mismos que el modelo de texto; " +
                        "si lo quieres exprimir, sube el slider.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (showChatPlayback) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = live, enabled = autoRead, onCheckedChange = { live = it; store.setStreamWhileGenerating(it) })
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Hablar mientras se escribe", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Empieza con la primera frase completa. La voz y el modelo comparten procesador: la escritura puede ir algo más lenta.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = autoRead, onCheckedChange = { autoRead = it; store.setAutoRead(it) })
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Leer cada respuesta automáticamente", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "También puedes pulsar el altavoz de cada mensaje.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Text(
                        "«Hablar mientras se escribe» y «Leer cada respuesta automáticamente» son ajustes de Personajes y Chat libre. " +
                            "En esta app la lectura empieza al pulsar «Leer».",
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
                ) { Text("Probar voz") }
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
        label = { Text("Buscar voz por nombre o etiqueta") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val shown = remember(voices, query) { VoiceLibrary.search(voices, query).sortedBy { it.name.lowercase() } }
    if (shown.isEmpty()) {
        Text(
            if (voices.isEmpty()) "No hay voces guardadas. Créalas en Estudio de voz." else "Ninguna voz coincide.",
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
                    (listOf(VoiceLibrary.formatDuration(v.durationMs)) + v.tags).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selected) {
                    Text("En uso", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(onClick = { togglePreview(v) }) {
                Icon(if (playingKey == v.id) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, "Escuchar ${v.name}")
            }
            IconButton(onClick = { deleting = v }) {
                Icon(Icons.Rounded.Delete, "Borrar ${v.name}", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
    deleting?.let { v ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar «${v.name}»?") },
            text = { Text("Los personajes que la usen volverán a la voz predeterminada.") },
            confirmButton = {
                TextButton(onClick = {
                    player.stop()
                    playingKey = null
                    onDelete(v)
                    deleting = null
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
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
    val languages = remember(voices) {
        voices.map { it.langCode to it.language }.distinct().sortedBy { it.second }
    }
    var nameQuery by remember { mutableStateOf("") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = filter.isEmpty(), onClick = { onFilter("") }, label = { Text("Todas (${voices.size})") })
        languages.forEach { (code, name) ->
            FilterChip(selected = filter == code, onClick = { onFilter(code) }, label = { Text(name) })
        }
    }
    OutlinedTextField(
        value = nameQuery,
        onValueChange = { nameQuery = it },
        label = { Text("Buscar voz por nombre") },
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
                Text(v.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { onPreview(v) }) { Icon(Icons.Rounded.PlayArrow, "Escuchar ${v.displayName}") }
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
      IconButton(onClick = { onPreview(ref) }) { Icon(Icons.Rounded.PlayArrow, "Escuchar $label") }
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
      Text("Voz $sid", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
      IconButton(onClick = { onPreview(sid) }) { Icon(Icons.Rounded.PlayArrow, "Escuchar voz $sid") }
    }
  }
}

/** Fila del editor de personaje: voz propia (Pocket, Kokoro o Supertonic); si no, se usa la predeterminada. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CharacterVoiceRow(characterId: String) {
    val context = LocalContext.current
    val store = remember { TtsSettingsStore(context) }
    var refresh by remember { mutableIntStateOf(0) }
    val current = remember(refresh) { store.characterVoicePath(characterId)?.takeIf { TtsVoiceRef.usable(it) } }
    val activeModel = remember(refresh) { TtsModels.active(context) }
    var supLang by remember { mutableStateOf(store.supertonicLang()) }
    var showVoices by remember { mutableStateOf(false) }
    if (showVoices) {
        if (activeModel?.type == TtsModelType.KOKORO) {
            var filter by remember { mutableStateOf("") }
            val voices = KokoroVoices.available(KokoroModelFiles.estimatedVoices(activeModel.dir))
            val importedKokoro = remember(refresh) { VoiceStore(context).all().filter { it.engine == Voice.ENGINE_KOKORO } }
            val customSelected = current?.takeIf { TtsVoiceRef.isKokoroFile(it) }
            AlertDialog(
                onDismissRequest = { showVoices = false; refresh++ },
                title = { Text("Voz del personaje") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KokoroVoiceList(
                            voices = voices,
                            selectedSid = if (customSelected != null) -1 else TtsVoiceRef.kokoroSid(current),
                            filter = filter,
                            onFilter = { filter = it },
                            onSelect = { store.setCharacterVoicePath(characterId, TtsVoiceRef.kokoro(it)); refresh++ },
                            onPreview = { v ->
                                TtsManager.currentCharacterId = ""
                                TtsManager.speakAs(context, "\"" + KokoroVoices.sample(v.langCode) + "\"", TtsVoiceRef.kokoro(v.sid))
                            },
                        )
                        if (importedKokoro.isNotEmpty()) {
                            Text("Mezclas propias (no clonan; mezclan voces Kokoro)", style = MaterialTheme.typography.titleSmall)
                            VoiceOptionList(
                                options = importedKokoro.map { it.ref to (it.name + " · Kokoro (mezcla)") },
                                selected = customSelected,
                                onSelect = { ref -> store.setCharacterVoicePath(characterId, ref); refresh++ },
                                onPreview = { ref ->
                                    TtsManager.currentCharacterId = ""
                                    val lang = TtsVoiceRef.kokoroFileLang(ref).orEmpty()
                                    TtsManager.speakAs(context, KokoroVoices.sample(lang), ref)
                                },
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showVoices = false; refresh++ }) { Text("Listo") } },
            )
        } else if (activeModel?.type == TtsModelType.MEDIAPIPE) {
            val options = MediaPipePocketModelFiles.voices(activeModel.dir)
            val defaultVoice = MediaPipePocketModelFiles.defaultVoice(activeModel.dir)
            AlertDialog(
                onDismissRequest = { showVoices = false; refresh++ },
                title = { Text("Voz del personaje") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VoiceOptionList(
                            options = options.map { TtsVoiceRef.mediapipe(it.id) to it.label },
                            selected = current?.takeIf { TtsVoiceRef.isMediaPipe(it) },
                            onSelect = { ref -> store.setCharacterVoicePath(characterId, ref); refresh++ },
                            onPreview = { ref ->
                                TtsManager.currentCharacterId = ""
                                val id = TtsVoiceRef.mediapipeId(ref)
                                val locale = options.firstOrNull { it.id.equals(id, ignoreCase = true) }?.locale ?: defaultVoice.locale
                                TtsManager.speakAs(context, mediaPipeSample(locale), ref)
                            },
                        )
                    }
                },
                confirmButton = { TextButton(onClick = { showVoices = false; refresh++ }) { Text("Listo") } },
            )
        } else if (activeModel?.type == TtsModelType.SUPERTONIC) {
            val imported = remember(refresh) { VoiceStore(context).all().filter { it.engine == Voice.ENGINE_SUPERTONIC } }
            AlertDialog(
                onDismissRequest = { showVoices = false; refresh++ },
                title = { Text("Voz del personaje") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SupertonicVoices.languages.forEach { (code, name) ->
                                FilterChip(
                                    selected = supLang == code,
                                    onClick = { supLang = code; store.setSupertonicLang(code) },
                                    label = { Text(name) },
                                )
                            }
                        }
                        SupertonicVoiceList(
                            count = SupertonicVoices.COUNT,
                            selectedSid = if (TtsVoiceRef.isSupertonicFile(current)) -1 else (TtsVoiceRef.supertonicSid(current) ?: -1),
                            onSelect = { store.setCharacterVoicePath(characterId, TtsVoiceRef.supertonic(it, supLang)); refresh++ },
                            onPreview = { sid ->
                                TtsManager.currentCharacterId = ""
                                TtsManager.speakAs(
                                    context,
                                    "\"" + SupertonicVoices.sample(supLang) + "\"",
                                    TtsVoiceRef.supertonic(sid, supLang),
                                )
                            },
                        )
                        if (imported.isNotEmpty()) {
                            Text("Estilos importados", style = MaterialTheme.typography.titleSmall)
                            VoiceOptionList(
                                options = imported.map { it.ref to it.name },
                                selected = current?.takeIf { TtsVoiceRef.isSupertonicFile(it) },
                                onSelect = { ref -> store.setCharacterVoicePath(characterId, ref); refresh++ },
                                onPreview = { ref ->
                                    TtsManager.currentCharacterId = ""
                                    TtsManager.speakAs(context, "\"" + SupertonicVoices.sample(supLang) + "\"", ref)
                                },
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showVoices = false; refresh++ }) { Text("Listo") } },
            )
        } else {
            VoiceLibraryDialog(
                onDismiss = { showVoices = false; refresh++ },
                currentPath = current?.takeIf { TtsVoiceRef.typeOf(it) == TtsModelType.POCKET },
                onPick = { _, path -> store.setCharacterVoicePath(characterId, path); refresh++ },
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        Text("Voz de este personaje", style = MaterialTheme.typography.titleSmall)
        if (characterId == "new") {
            Text(
                "Guarda el personaje primero y vuelve a abrirlo para asignarle una voz.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        val kokoroSid = TtsVoiceRef.kokoroSid(current)
        val kokoroFile = TtsVoiceRef.kokoroFilePath(current)
        val supertonicSid = TtsVoiceRef.supertonicSid(current)
        val supertonicFile = TtsVoiceRef.supertonicFilePath(current)
        val mediaPipeId = TtsVoiceRef.mediapipeId(current)
        Text(
            when {
                supertonicFile != null ->
                    "Voz propia: Supertonic · " +
                        (VoiceStore(context).all().firstOrNull { it.ref == current }?.name
                            ?: File(supertonicFile).name)
                supertonicSid != null -> "Voz propia: Supertonic #$supertonicSid" +
                    (TtsVoiceRef.supertonicLang(current)?.let { " · $it" } ?: "")
                mediaPipeId != null ->
                    "Voz propia: Pocket MediaPipe · " +
                        (VoiceStore(context).all().firstOrNull { it.ref == current }?.name
                            ?: activeModel?.dir?.let {
                                MediaPipePocketModelFiles.find(it, mediaPipeId)?.label?.substringBefore(" · ")
                            }
                            ?: mediaPipeId)
                kokoroFile != null ->
                    "Voz propia: Kokoro (mezcla) · " +
                        (VoiceStore(context).all().firstOrNull { it.ref == current }?.name ?: File(kokoroFile).name)
                kokoroSid != null -> "Voz propia: " + (KokoroVoices.byIndex(kokoroSid)?.let { "${it.displayName} (${it.subtitle})" } ?: "Kokoro #$kokoroSid")
                current != null -> "Voz propia: " + (VoiceStore(context).all().firstOrNull { VoiceStore(context).pathOf(it.id) == current }?.name ?: File(current).name)
                else -> "Usa la voz predeterminada de Configuración de texto a voz."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val refType = TtsVoiceRef.typeOf(current)
        if (refType != null && activeModel != null && refType != activeModel.type) {
            Text(
                "Esta voz es de ${refType.label} y el modelo activo es ${activeModel.type.label}: " +
                    "se usará la predeterminada hasta que actives ${refType.label}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showVoices = true }) { Text("Elegir voz") }
            if (current != null) {
                TextButton(onClick = { store.setCharacterVoicePath(characterId, null); refresh++ }) { Text("Quitar") }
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
