package com.google.ai.edge.gallery.ui.apps

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.tts.TtsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.google.ai.edge.gallery.ui.home.BoxScaffold
import com.google.ai.edge.gallery.ui.roleplay.TtsModelDownloadDialog
import com.google.ai.edge.gallery.ui.roleplay.TtsSettingsPanel

/**
 * App independiente de voz, en una sola pantalla: modelo, texto, voz y ajustes. Escribe un texto y escúchalo con
 * el modelo de voz activo (Pocket TTS, Kokoro o Supertonic), sin cargar ningún modelo de lenguaje.
 */
@Composable
fun TtsAppScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    val speaking by TtsManager.speaking.collectAsState()
    val lastWav by TtsManager.lastWav.collectAsState()
    val scope = rememberCoroutineScope()
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showDownload by remember { mutableStateOf(false) }
    var downloads by remember { mutableStateOf(0) }
    if (showDownload) {
        TtsModelDownloadDialog(onDismiss = { showDownload = false }, onDone = { downloads++ })
    }
    val exportAudio =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri: Uri? ->
            val bytes = pendingBytes
            pendingBytes = null
            if (uri != null && bytes != null) {
                scope.launch(Dispatchers.IO) {
                    runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }
                }
            }
        }
    androidx.compose.runtime.LaunchedEffect(Unit) { TtsManager.currentCharacterId = "" }

    BoxScaffold(title = "Texto a voz", subtitle = "Pocket, Kokoro y Supertonic · sin modelo de lenguaje", onBack = onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = { showDownload = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Buscar modelos / pegar enlace de Hugging Face")
            }
            TtsSettingsPanel(
                externalRefresh = downloads,
                textArea = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = { Text("Escribe lo que quieres escuchar") },
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                enabled = text.isNotBlank() && !speaking,
                                onClick = { TtsManager.speak(context, text) },
                                modifier = Modifier.weight(1f),
                            ) { Icon(Icons.Rounded.PlayArrow, null); Text("Leer") }
                            OutlinedButton(
                                enabled = speaking,
                                onClick = { TtsManager.stop() },
                                modifier = Modifier.weight(1f),
                            ) { Icon(Icons.Rounded.Stop, null); Text("Parar") }
                            OutlinedButton(
                                enabled = lastWav != null && !speaking,
                                onClick = {
                                    val wav = lastWav ?: return@OutlinedButton
                                    pendingBytes = wav
                                    exportAudio.launch("tts_${System.currentTimeMillis()}.wav")
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("Exportar audio") }
                        }
                        Text(
                            "«Exportar audio» guarda la última lectura completa. Se descarta al volver a leer o al detener la generación.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }
    }
}
