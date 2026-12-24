package com.google.ai.edge.gallery.ui.roleplay

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.characters.EnginePerfSettings
import com.google.ai.edge.gallery.data.characters.EnginePerfStore
import com.google.ai.edge.gallery.data.characters.KvCacheFiles
import com.google.ai.edge.gallery.data.characters.EnginePreset
import com.google.ai.edge.gallery.data.characters.EnginePresetStore
import com.google.ai.edge.gallery.data.characters.LastEnginePerf
import com.google.ai.edge.gallery.data.characters.MmprojFiles
import com.google.ai.edge.gallery.ui.home.NexoScaffold
import com.google.ai.edge.gallery.ui.home.NexoSectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Rendimiento del motor GGUF (llama.cpp): hilos, lotes, mmap, repack, Flash Attention, caché KV,
 * contexto y longitud máxima de respuesta. Cada cambio se guarda al momento y se aplica al volver
 * a cargar el modelo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnginePerfScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { EnginePerfStore(context) }
    var s by remember { mutableStateOf(store.load()) }
    val presetStore = remember { EnginePresetStore(context) }
    var presets by remember { mutableStateOf(presetStore.all().filter { it.threads != null }) }
    fun update(n: EnginePerfSettings) {
        s = n
        store.save(n)
    }

    val scope = rememberCoroutineScope()
    var mmprojRefresh by remember { mutableIntStateOf(0) }
    var copying by remember { mutableStateOf(false) }
    val mmprojFiles = remember(mmprojRefresh) { MmprojFiles.list(context) }
    val pickMmproj =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                copying = true
                scope.launch {
                    val name = withContext(Dispatchers.IO) { runCatching { MmprojFiles.import(context, uri) }.getOrNull() }
                    copying = false
                    if (name == null) {
                        Toast.makeText(context, "Elige un archivo mmproj en formato .gguf.", Toast.LENGTH_LONG).show()
                    } else {
                        update(s.copy(mmproj = name))
                        mmprojRefresh++
                    }
                }
            }
        }

    NexoScaffold(
        title = "Rendimiento del motor",
        subtitle = "Hilos, lotes, Flash Attention, caché KV y visión · solo modelos GGUF",
        onBack = onBack,
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
                Text(
                    "Se aplican al volver a cargar el modelo. Solo afectan a modelos GGUF.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // BUG-040: presets de rendimiento. «Nuevo» guarda los valores actuales (hilos, batch, flash
                // attention, contexto…) como EnginePreset con modelo, persona y muestreo vacíos = "no cambiar",
                // así también aparece en «Motores guardados» y se aplica por la misma vía.
                fun applied(p: EnginePreset): EnginePerfSettings {
                    val next = s.overriddenBy(p)
                    return if (p.mmproj.isBlank() || p.mmproj in mmprojFiles) next.copy(mmproj = p.mmproj) else next
                }
                val current = presets.firstOrNull { applied(it) == s }
                PresetBar(
                    items = presets.map { PresetBarItem(it.id, it.name) },
                    selectedKey = current?.id,
                    statusText = current?.let { "Usando «${it.name}»" } ?: "Valores personalizados (sin guardar). Toca «Nuevo» para guardarlos.",
                    onPick = { id -> presets.firstOrNull { it.id == id }?.let { update(applied(it)) } },
                    onDelete = { id -> presetStore.delete(id); presets = presetStore.all().filter { it.threads != null } },
                    onNew = { name ->
                        presetStore.save(
                            EnginePreset(
                                name = name,
                                mmproj = s.mmproj,
                                threads = s.threads,
                                threadsBatch = s.threadsBatch,
                                nBatch = s.nBatch,
                                nUBatch = s.nUBatch,
                                flashAttn = s.flashAttn,
                                kvType = s.kvType,
                                noMmap = s.noMmap,
                                repack = s.repack,
                                maxResponse = s.maxResponse,
                                imageMaxSide = s.imageMaxSide,
                            )
                        )
                        presets = presetStore.all().filter { it.threads != null }
                    },
                )

                Section("CPU")
                NumberField("Hilos (0 = automático)", s.threads) { update(s.copy(threads = it)) }
                NumberField("Hilos de lectura (0 = igual que generación)", s.threadsBatch) {
                    update(s.copy(threadsBatch = it))
                }
                NumberField("Tamaño de lote (n_batch)", s.nBatch) { update(s.copy(nBatch = it)) }
                NumberField("Lote físico (n_ubatch)", s.nUBatch) { update(s.copy(nUBatch = it)) }
                SwitchRow(
                    "Sin mmap",
                    "Carga el modelo entero en RAM en vez de mapearlo desde el archivo.",
                    s.noMmap,
                ) { update(s.copy(noMmap = it)) }
                SwitchRow(
                    "Reempaquetado de CPU",
                    "Reordena los pesos al cargar para ir más rápido por token; tarda más en cargar.",
                    s.repack,
                ) { update(s.copy(repack = it)) }

                Text("Flash Attention", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EnginePerfSettings.FLASH_LABELS.forEachIndexed { i, label ->
                        FilterChip(
                            selected = s.flashAttn == i,
                            onClick = { update(s.copy(flashAttn = i)) },
                            label = { Text(label) },
                        )
                    }
                }

                Section("Caché KV")
                Text(
                    "Cuantizar la caché ahorra RAM (q8_0 usa la mitad) y exige Flash Attention.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EnginePerfSettings.KV_TYPES.forEachIndexed { i, label ->
                        FilterChip(
                            selected = s.kvType == i,
                            onClick = { update(s.copy(kvType = i)) },
                            label = { Text(label) },
                        )
                    }
                }

                Section("Respuesta")
                Text(
                    "El contexto se elige por modelo en «Mis modelos → Editar».",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NumberField("Longitud máx. de respuesta (-1 = sin límite)", s.maxResponse, allowNegative = true) {
                    update(s.copy(maxResponse = it))
                }

                Section("Visión (mmproj)")
                Text(
                    "Para enviar imágenes a un modelo GGUF hace falta su archivo mmproj (el que coincide con ese " +
                        "modelo). Marca «soporta imágenes» al importar el modelo y úsalo en «AI Chat con imágenes».",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.fillMaxWidth().clickable { update(s.copy(mmproj = "")) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = s.mmproj.isEmpty(), onClick = { update(s.copy(mmproj = "")) })
                    Text("Ninguno (solo texto)", style = MaterialTheme.typography.bodyMedium)
                }
                mmprojFiles.forEach { name ->
                    Row(
                        Modifier.fillMaxWidth().clickable { update(s.copy(mmproj = name)) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = s.mmproj == name, onClick = { update(s.copy(mmproj = name)) })
                        Text(name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedButton(onClick = { pickMmproj.launch(arrayOf("*/*")) }, enabled = !copying) {
                    Text(if (copying) "Copiando…" else "Importar mmproj (.gguf)")
                }
                NumberField("Reducir imagen enviada (px, lado máximo)", s.imageMaxSide) {
                    update(s.copy(imageMaxSide = it))
                }

                Section("Caché en disco")
                SwitchRow(
                    "Caché del sistema",
                    "Guarda la ficha del personaje ya procesada: el primer mensaje tras cargar el modelo " +
                        "tarda mucho menos. No guarda la conversación.",
                    s.kvCacheSystem,
                ) { update(s.copy(kvCacheSystem = it)) }
                SwitchRow(
                    "Caché del chat completo",
                    "Guarda también la conversación (solo si pasa de ~1000 tokens; máx. 2 chats y 400 MB en total) para reanudar chats largos sin reprocesarlos. Se borra al eliminar un chat. " +
                        "ATENCIÓN: el contenido del chat queda SIN CIFRAR en el almacenamiento de la app.",
                    s.kvCacheChat,
                ) { update(s.copy(kvCacheChat = it)) }
                var cacheMb by remember { mutableStateOf(KvCacheFiles.sizeMb(context)) }
                OutlinedButton(
                    onClick = {
                        val n = KvCacheFiles.clear(context)
                        cacheMb = KvCacheFiles.sizeMb(context)
                        Toast.makeText(context, "Cachés borradas ($n)", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Borrar cachés (ocupan $cacheMb MB)")
                }
                Text(
                    "Los cambios se aplican al volver a cargar el modelo.",
                    style = MaterialTheme.typography.bodySmall,
                )

                Section("Último turno")
                val st = LastEnginePerf.stats
                Text(
                    if (st == null) "Aún no hay datos: envía un mensaje con un modelo GGUF."
                    else
                        "Carga del modelo: ${"%.1f".format(LastEnginePerf.loadSeconds)} s\n" +
                            "Prompt: ${st.promptTokens} tokens, ${"%.1f".format(st.promptTokensPerSecond)} t/s\n" +
                            "Generación: ${st.generatedTokens} tokens, " +
                            "${"%.2f".format(st.generationTokensPerSecond)} t/s",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = { update(EnginePerfSettings()) }) { Text("Restablecer") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = onBack) { Text("Listo") }
                }
                Spacer(Modifier.padding(bottom = 20.dp))
            }
    }
}

@Composable
private fun Section(title: String) {
    NexoSectionLabel(title)
}

@Composable
private fun NumberField(
    label: String,
    value: Int,
    allowNegative: Boolean = false,
    onValue: (Int) -> Unit,
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            val clean = t.filterIndexed { i, c -> c.isDigit() || (allowNegative && i == 0 && c == '-') }
            text = clean
            clean.toIntOrNull()?.let(onValue)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = checked, onCheckedChange = onChange)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
