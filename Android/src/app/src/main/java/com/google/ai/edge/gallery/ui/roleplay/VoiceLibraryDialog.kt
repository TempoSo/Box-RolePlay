package com.google.ai.edge.gallery.ui.roleplay

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.google.ai.edge.gallery.data.characters.WavReader
import com.google.ai.edge.gallery.i18n.NexoLocale
import com.google.ai.edge.gallery.tts.SherpaPocketEngine
import com.google.ai.edge.gallery.tts.TtsManager
import com.google.ai.edge.gallery.tts.Voice
import com.google.ai.edge.gallery.tts.VoiceLibrary
import com.google.ai.edge.gallery.tts.VoiceRecorder
import com.google.ai.edge.gallery.tts.VoiceStore
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Una muestra por guardar: viene de un .wav subido o de una grabación. */
private class Pending(val bytes: ByteArray, val name: String, val durationMs: Long)

/**
 * Biblioteca de voces (BUG-041): sube un .wav o graba con el micrófono, escúchalo, ponle nombre y
 * etiquetas y guárdalo; después elige cualquiera como voz predeterminada o de un personaje.
 * [onPick] != null muestra el botón «Usar»; [currentPath] marca la voz que está en uso.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceLibraryDialog(onDismiss: () -> Unit, currentPath: String? = null, onPick: ((Voice, String) -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { VoiceStore(context) }
    var voices by remember { mutableStateOf(store.all().filter { it.isWav() }) }
    var query by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pending?>(null) }
    var pendingName by remember { mutableStateOf("") }
    var pendingTags by remember { mutableStateOf(setOf<String>()) }
    var pendingLanguage by remember { mutableStateOf(NexoLocale.effectiveCode(context)) }
    var customTag by remember { mutableStateOf("") }
    var testText by remember { mutableStateOf(context.getString(R.string.tts_test_phrase_default)) }
    var playingKey by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Voice?>(null) }
    var recording by remember { mutableStateOf(false) }
    var cleanVoice by remember { mutableStateOf(true) }
    var recSeconds by remember { mutableIntStateOf(0) }
    val stopFlag = remember { AtomicBoolean(false) }
    val player = remember { PreviewPlayer() }
    DisposableEffect(Unit) { onDispose { stopFlag.set(true); player.stop() } }

    fun setPending(p: Pending) {
        pending = p; pendingName = p.name; pendingTags = emptySet(); customTag = ""
        pendingLanguage = NexoLocale.effectiveCode(context)
    }

    val pickFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@rememberLauncherForActivityResult
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            val pcm = bytes?.let { WavReader.parse(it) }
            if (bytes == null || pcm == null) {
                Toast.makeText(context, context.getString(R.string.tts_invalid_wav), Toast.LENGTH_LONG).show()
            } else {
                val display =
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                setPending(Pending(bytes, VoiceLibrary.nameFromFileName(context, display ?: uri.lastPathSegment), (pcm.seconds * 1000).toLong()))
            }
        }

    fun startRecording() {
        stopFlag.set(false)
        recording = true
        recSeconds = 0
        scope.launch {
            val wav = withContext(Dispatchers.IO) { recordWav(stopFlag) { s -> recSeconds = s } }
            recording = false
            if (wav == null) Toast.makeText(context, context.getString(R.string.tts_record_failed), Toast.LENGTH_LONG).show()
            else WavReader.parse(wav)?.let { setPending(Pending(wav, context.getString(R.string.tts_recorded_voice_name), (it.seconds * 1000).toLong())) }
        }
    }
    val askMic =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startRecording() else Toast.makeText(context, context.getString(R.string.tts_mic_permission_needed), Toast.LENGTH_LONG).show()
        }

    fun togglePreview(key: String, path: String) {
        if (playingKey == key) { player.stop(); playingKey = null; return }
        playingKey = key
        player.play(path) { playingKey = null }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tts_voices)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.tts_voices_dialog_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { pickFile.launch(arrayOf("audio/*")) },
                        enabled = !recording,
                        modifier = Modifier.heightIn(min = 48.dp).weight(1f),
                    ) { Text(stringResource(R.string.tts_upload_wav), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    OutlinedButton(
                        onClick = {
                            if (recording) stopFlag.set(true)
                            else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                            else askMic.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier.heightIn(min = 48.dp).weight(1f),
                    ) {
                        Text(
                            if (recording) stringResource(R.string.tts_record_stop_timer, VoiceLibrary.formatDuration(recSeconds * 1000L)) else stringResource(R.string.tts_record),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                pending?.let { p ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HorizontalDivider()
                        Text(stringResource(R.string.tts_new_voice_line, VoiceLibrary.formatDuration(p.durationMs)), style = MaterialTheme.typography.titleSmall)
                        OutlinedButton(
                            onClick = {
                                val tmp = File(context.cacheDir, "voice_preview.wav").apply { writeBytes(p.bytes) }
                                togglePreview("pending", tmp.absolutePath)
                            },
                        ) { Text(if (playingKey == "pending") stringResource(R.string.tts_stop) else stringResource(R.string.tts_listen_sample)) }
                        OutlinedTextField(
                            value = pendingName,
                            onValueChange = { pendingName = it },
                            label = { Text(stringResource(R.string.tts_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(stringResource(R.string.tts_voice_language_single), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (listOf("" to stringResource(R.string.tts_no_language)) + VoiceLibrary.LANGUAGE_NAMES).forEach { (code, label) ->
                                FilterChip(
                                    selected = pendingLanguage == code,
                                    onClick = { pendingLanguage = code },
                                    label = { Text(label) },
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (VoiceLibrary.FIXED_TAGS + pendingTags.filter { it !in VoiceLibrary.FIXED_TAGS }).forEach { t ->
                                FilterChip(
                                    selected = t in pendingTags,
                                    onClick = { pendingTags = if (t in pendingTags) pendingTags - t else pendingTags + t },
                                    label = { Text(VoiceLibrary.tagLabel(context, t)) },
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = customTag,
                                onValueChange = { customTag = it },
                                label = { Text(stringResource(R.string.tts_custom_tag)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                enabled = customTag.isNotBlank(),
                                onClick = { pendingTags = pendingTags + customTag.trim().lowercase(); customTag = "" },
                            ) { Text(stringResource(R.string.tts_add)) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.tts_clean_voice_title), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    stringResource(R.string.tts_clean_voice_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            androidx.compose.material3.Switch(checked = cleanVoice, onCheckedChange = { cleanVoice = it })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                enabled = pendingName.isNotBlank(),
                                onClick = {
                                    player.stop(); playingKey = null
                                    val saved = store.add(p.bytes, pendingName, pendingTags, cleanVoice, pendingLanguage)
                                    if (saved == null) Toast.makeText(context, context.getString(R.string.tts_save_voice_failed), Toast.LENGTH_LONG).show()
                                    else {
                                        voices = store.all().filter { it.isWav() }; pending = null
                                        if (store.lastNotes.isNotEmpty()) Toast.makeText(context, store.lastNotes.joinToString("\n"), Toast.LENGTH_LONG).show()
                                    }
                                },
                            ) { Text(stringResource(R.string.tts_save_voice)) }
                            TextButton(onClick = { player.stop(); playingKey = null; pending = null }) { Text(stringResource(R.string.tts_discard)) }
                        }
                        HorizontalDivider()
                    }
                }

                Text(stringResource(R.string.tts_my_voices_count, voices.size), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = testText,
                    onValueChange = { testText = it },
                    label = { Text(stringResource(R.string.tts_test_text_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.tts_search_voice_tag)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val shown = VoiceLibrary.search(voices, query).sortedBy { it.name.lowercase() }
                if (shown.isEmpty()) {
                    Text(
                        if (voices.isEmpty()) stringResource(R.string.tts_no_saved_voices_yet) else stringResource(R.string.tts_no_voice_match),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                shown.forEach { v ->
                    val path = store.pathOf(v.id)
                    val inUse = currentPath != null && currentPath == path
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(v.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                buildList {
                                    add(VoiceLibrary.formatDuration(v.durationMs))
                                    VoiceLibrary.languageName(context, v.language).takeIf { it.isNotEmpty() }?.let { add(it) }
                                    addAll(v.tags.map { VoiceLibrary.tagLabel(context, it) })
                                }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (inUse) {
                                Text(
                                    stringResource(R.string.tts_in_use),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        IconButton(onClick = { togglePreview(v.id, path) }) {
                            Icon(if (playingKey == v.id) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, stringResource(R.string.tts_listen_sample))
                        }
                        IconButton(
                            onClick = {
                                if (!SherpaPocketEngine.isLibraryAvailable() || !TtsManager.isModelReady(context)) {
                                    Toast.makeText(context, context.getString(R.string.tts_model_or_library_missing), Toast.LENGTH_LONG).show()
                                } else {
                                    // Entre comillas para que también cuente con «Solo diálogo».
                                    TtsManager.speakAs(context, "\"" + testText.trim() + "\"", path)
                                }
                            },
                        ) { Icon(Icons.Rounded.RecordVoiceOver, stringResource(R.string.tts_cd_test_voice)) }
                        IconButton(onClick = { deleting = v }) {
                            Icon(Icons.Rounded.Delete, stringResource(R.string.tts_cd_delete_voice), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (onPick != null && !inUse) {
                        TextButton(
                            onClick = { player.stop(); onPick(v, path) },
                            modifier = Modifier.padding(start = 0.dp),
                        ) { Text(stringResource(R.string.tts_use_voice, v.name)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.tts_done)) } },
    )

    deleting?.let { v ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.tts_delete_voice_title, v.name)) },
            text = { Text(stringResource(R.string.tts_delete_voice_body)) },
            confirmButton = {
                TextButton(onClick = {
                    player.stop(); playingKey = null
                    store.delete(v.id); voices = store.all().filter { it.isWav() }; deleting = null
                }) { Text(stringResource(R.string.tts_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.tts_cancel)) } },
        )
    }
}

/** Reproduce una muestra con MediaPlayer; una sola a la vez. */
internal class PreviewPlayer {
    private var mp: MediaPlayer? = null

    fun play(path: String, onDone: () -> Unit) {
        stop()
        mp = runCatching {
            MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener { onDone() }
                prepare()
                start()
            }
        }.getOrElse { onDone(); null }
    }

    fun stop() {
        runCatching { mp?.stop() }
        runCatching { mp?.release() }
        mp = null
    }
}

/** Graba del micrófono a 24 kHz mono hasta [stop] o 30 s; devuelve un WAV, o null si no se pudo. */
private fun recordWav(stop: AtomicBoolean, onSecond: (Int) -> Unit): ByteArray? =
    VoiceRecorder.recordWav(stop, onSecond)
