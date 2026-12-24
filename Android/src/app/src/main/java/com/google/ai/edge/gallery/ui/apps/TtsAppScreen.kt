package com.google.ai.edge.gallery.ui.apps

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.google.ai.edge.gallery.data.characters.TtsSettingsStore
import com.google.ai.edge.gallery.tts.TtsManager
import com.google.ai.edge.gallery.tts.TtsModelType
import com.google.ai.edge.gallery.tts.TtsVoiceRef
import com.google.ai.edge.gallery.tts.KokoroVoices
import com.google.ai.edge.gallery.tts.MediaPipePocketModelFiles
import com.google.ai.edge.gallery.tts.SupertonicVoices
import com.google.ai.edge.gallery.tts.TtsModels
import com.google.ai.edge.gallery.tts.VoiceStore
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import com.google.ai.edge.gallery.ui.roleplay.TtsSettingsPanel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App independiente de voz, dividida en dos pestañas: «Lectura» (texto, controles y selectores rápidos)
 * y «Modelos y voces» (descargas, importación, biblioteca de voces y ajustes detallados).
 */
@Composable
fun TtsAppScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { TtsSettingsStore(context) }
    var text by remember { mutableStateOf("") }
    val speaking by TtsManager.speaking.collectAsState()
    val lastWav by TtsManager.lastWav.collectAsState()
    val scope = rememberCoroutineScope()
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var exported by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var modelMenu by remember { mutableStateOf(false) }
    val voiceStore = remember { VoiceStore(context) }
    val models = remember(refresh, tab) { TtsModels.list(context) }
    val active = remember(refresh, tab) { TtsModels.active(context) }
    val exportAudio =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri: Uri? ->
            val bytes = pendingBytes
            pendingBytes = null
            if (uri != null && bytes != null) {
                scope.launch(Dispatchers.IO) {
                    val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }.isSuccess
                    withContext(Dispatchers.Main) { exported = ok }
                }
            }
        }
    LaunchedEffect(Unit) { TtsManager.currentCharacterId = "" }

    NexoScaffold(
        title = stringResource(R.string.app_tts_title),
        subtitle = stringResource(R.string.app_tts_subtitle),
        onBack = onBack,
    ) {
        Column(Modifier.fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text(stringResource(R.string.app_tts_tab_reading)) },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text(stringResource(R.string.app_tts_tab_models)) },
                )
            }
            when (tab) {
                0 ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Selectores rápidos: el panel completo de modelos y voces queda en la otra pestaña.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                OutlinedButton(onClick = { modelMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                    val modelLabel =
                                        active?.label ?: stringResource(R.string.app_tts_no_model)
                                    Text(
                                        stringResource(R.string.app_tts_model_button, modelLabel),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                                    models.filter { it.complete }.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text("${m.label} · ${m.type.label}") },
                                            onClick = { TtsModels.setActive(context, m.id); refresh++; modelMenu = false },
                                        )
                                    }
                                    if (models.none { it.complete }) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(R.string.app_tts_no_models_menu))
                                            },
                                            onClick = { modelMenu = false; tab = 1 },
                                        )
                                    }
                                }
                            }
                            val voiceLabel =
                                when (active?.type) {
                                    TtsModelType.POCKET -> {
                                        val path = store.defaultVoicePath()
                                        if (path == null) stringResource(R.string.app_tts_no_voice)
                                        else voiceStore.all().firstOrNull { voiceStore.pathOf(it.id) == path }?.name ?: File(path).name
                                    }
                                    TtsModelType.KOKORO -> {
                                        val def = store.defaultVoicePath()
                                        val custom =
                                            if (TtsVoiceRef.isKokoroFile(def))
                                                voiceStore.all().firstOrNull { it.ref == def }?.name
                                                    ?: stringResource(R.string.app_tts_kokoro_mix)
                                            else null
                                        if (custom != null) custom else {
                                            val sid = store.kokoroDefaultSid()
                                            if (sid < 0) stringResource(R.string.app_tts_auto_voice)
                                            else KokoroVoices.byIndex(sid)?.displayName?.let { "$it" }
                                                ?: stringResource(R.string.app_tts_voice_number, sid)
                                        }
                                    }
                                    TtsModelType.SUPERTONIC -> {
                                        val lang = store.supertonicLang()
                                        val langName = SupertonicVoices.languageName(context, lang)
                                        val def = store.defaultVoicePath()
                                        val custom =
                                            if (TtsVoiceRef.isSupertonicFile(def))
                                                voiceStore.all().firstOrNull { it.ref == def }?.name
                                                    ?: stringResource(R.string.app_tts_custom_style)
                                            else null
                                        custom ?: stringResource(
                                            R.string.app_tts_voice_with_lang,
                                            store.supertonicDefaultSid(),
                                            langName,
                                        )
                                    }
                                    TtsModelType.MEDIAPIPE -> {
                                        val modelDir = active?.dir
                                        val voiceDirVoices =
                                            modelDir?.let { MediaPipePocketModelFiles.voices(context, it) }.orEmpty()
                                        val defaultId =
                                            modelDir?.let { MediaPipePocketModelFiles.defaultVoice(context, it).id } ?: "lola"
                                        val def = store.defaultVoicePath()
                                        val requested = TtsVoiceRef.mediapipeId(def) ?: store.mediaPipeVoice()
                                        val id =
                                            voiceDirVoices.firstOrNull { it.id.equals(requested, ignoreCase = true) }?.id
                                                ?: defaultId
                                        voiceDirVoices.firstOrNull { it.id == id }?.label
                                            ?: voiceStore.all().firstOrNull { it.ref == TtsVoiceRef.mediapipe(id) }?.name
                                            ?: id
                                    }
                                    else -> stringResource(R.string.app_tts_no_model)
                                }
                            OutlinedButton(
                                onClick = { tab = 1 },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    stringResource(R.string.app_tts_voice_button, voiceLabel),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = { Text(stringResource(R.string.app_tts_input_label)) },
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                enabled = text.isNotBlank() && !speaking,
                                onClick = { exported = false; TtsManager.speakDocument(context, text) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null)
                                Text(stringResource(R.string.app_tts_read))
                            }
                            OutlinedButton(
                                enabled = speaking,
                                onClick = { TtsManager.stop() },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Stop, null)
                                Text(stringResource(R.string.app_tts_stop))
                            }
                            OutlinedButton(
                                enabled = lastWav != null && !speaking,
                                onClick = {
                                    val wav = lastWav ?: return@OutlinedButton
                                    pendingBytes = wav
                                    exportAudio.launch("tts_${System.currentTimeMillis()}.wav")
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.app_tts_export_audio)) }
                        }
                        Text(
                            stringResource(
                                when {
                                    speaking -> R.string.app_tts_status_generating
                                    exported -> R.string.app_tts_status_exported
                                    lastWav != null -> R.string.app_tts_status_ready
                                    else -> R.string.app_tts_status_export_hint
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                1 ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        // En «Texto a voz» (solo texto) no hay respuestas del modelo ni escritura en
                        // streaming: los dos interruptores de chat se ocultan para no parecer averiados.
                        TtsSettingsPanel(showChatPlayback = false)
                    }
            }
        }
    }
}
