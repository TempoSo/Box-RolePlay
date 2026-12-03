package com.google.ai.edge.gallery.ui.roleplay

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.characters.CharacterBudget
import com.google.ai.edge.gallery.data.characters.CharacterPromptBuilder
import com.google.ai.edge.gallery.data.characters.toCard
import com.google.ai.edge.gallery.data.local.entities.RoleplayCharacter
import com.google.ai.edge.gallery.ui.common.sheetNestedScroll
import java.io.File

/**
 * Resumen del personaje (al tocar su tarjeta): estadísticas, acciones, descripción, escenario,
 * elección de saludo y los botones "Continuar chat" / "Nuevo chat".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterDetailSheet(
    character: RoleplayCharacter,
    detail: RoleplayViewModel.CharacterDetail?,
    /** Nombre de la persona activa: sustituye `{{user}}` en la ficha (BUG-011). */
    userName: String = CharacterPromptBuilder.DEFAULT_USER_NAME,
    memoriesCount: Int,
    /** Contexto del modelo activo, en tokens. 0 = sin modelo: el diagnóstico lo explica. */
    contextTokens: Int = 0,
    /** Modelo con el que se abriría el chat (solo informativo en el diagnóstico). */
    modelName: String? = null,
    /** Entradas de lorebook que caben por turno (ajuste de Roleplay). */
    loreMaxEntries: Int = 3,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onMemories: () -> Unit,
    /** Motores guardados disponibles y el elegido para este personaje ("" = el de Configuración). */
    enginePresets: List<com.google.ai.edge.gallery.data.characters.EnginePreset> = emptyList(),
    enginePresetId: String = "",
    onPickEngine: (String) -> Unit = {},
    onGroups: () -> Unit = {},
    onContinue: () -> Unit,
    /** greeting = null → uno al azar. */
    onNewChat: (greeting: String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()
    // -1 = saludo aleatorio; si no, índice en detail.greetings.
    var greetingIdx by remember { mutableIntStateOf(-1) }
    val greetings = detail?.greetings.orEmpty()
    // Diagnóstico del contexto: se recalcula al cambiar de saludo, de modelo o al editar la ficha.
    val budget = remember(character, detail?.greetings, greetingIdx, userName, contextTokens, loreMaxEntries) {
        CharacterBudget.analyze(
            card = character.toCard(),
            userName = userName,
            maxTokens = contextTokens,
            greeting = detail?.greetings?.getOrNull(greetingIdx),
            loreMaxEntries = loreMaxEntries,
        )
    }
    val avatar = remember(character.avatarPath) {
        if (character.avatarPath.isEmpty()) null
        else runCatching {
            val f = File(character.avatarPath)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 4 })
                ?.asImageBitmap() else null
        }.getOrNull()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // El gesto hacia arriba se consume al fondo del scroll para que el sheet no rebote.
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).sheetNestedScroll(scrollState)) {
            Column(
                // Sin overscroll propio: si la ficha es corta, el estiramiento del scroll
                // competia con el drag del sheet y hacia que oscilara al arrastrar hacia abajo.
                Modifier.weight(1f, fill = false).verticalScroll(scrollState, overscrollEffect = null),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(56.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                        if (avatar != null) {
                            Image(avatar, character.name, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp))
                        } else {
                            Text(character.name.take(1).uppercase(), style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    Column {
                        Text(character.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (character.creator.isNotBlank()) {
                            Text("por ${character.creator}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                OutlinedButton(onClick = onGroups, modifier = Modifier.fillMaxWidth()) { Text("Grupos") }
                if (enginePresets.isNotEmpty()) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Motor: " + (enginePresets.firstOrNull { it.id == enginePresetId }?.name ?: "el de Configuración"))
                        }
                        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("El de Configuración") },
                                onClick = { menu = false; onPickEngine("") },
                            )
                            enginePresets.forEach { pr ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(pr.name) },
                                    onClick = { menu = false; onPickEngine(pr.id) },
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("${detail?.messages ?: 0}", "Mensajes · ${detail?.chats ?: 0} chats", Modifier.weight(1f))
                    StatCard("$memoriesCount", "Recuerdos", Modifier.weight(1f), onClick = onMemories)
                }

                ContextBudgetCard(report = budget, modelName = modelName)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Editar")
                    }
                    FilledTonalButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Compartir")
                    }
                    Button(
                        onClick = onDelete,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    ) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Borrar")
                    }
                }

                // BUG-011: la ficha muestra las macros ya sustituidas ({{char}}/{{user}} y <BOT>/<USER>).
                // Las llaves simples ({user}) no son macros y se conservan literales, como en SillyTavern.
                val shown = { t: String -> CharacterPromptBuilder.applyMacros(t, character.name, userName) }
                ExpandableBlock("Descripción", shown(character.description))
                ExpandableBlock("Personalidad", shown(character.personality))
                ExpandableBlock("Escenario actual", shown(character.scenario), emptyText = "No hay escenario establecido.")

                if (greetings.isNotEmpty()) {
                    Text("SELECCIONAR SALUDO", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    GreetingOption("Saludo aleatorio", selected = greetingIdx == -1) { greetingIdx = -1 }
                    greetings.forEachIndexed { i, g ->
                        GreetingOption(g, selected = greetingIdx == i) { greetingIdx = i }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onContinue,
                    enabled = detail?.latestConversationId != null,
                    modifier = Modifier.weight(1f),
                ) { Icon(Icons.Rounded.Forum, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Continuar chat") }
                Button(
                    onClick = { onNewChat(greetings.getOrNull(greetingIdx)) },
                    modifier = Modifier.weight(1f),
                ) { Icon(Icons.Rounded.ChatBubbleOutline, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Nuevo chat") }
            }
        }
    }
}

@Composable
private fun ContextBudgetCard(report: CharacterBudget.Report, modelName: String?) {
    var open by remember { mutableStateOf(false) }
    val container = when (report.level) {
        CharacterBudget.Severity.CRITICAL -> MaterialTheme.colorScheme.errorContainer
        CharacterBudget.Severity.WARNING -> MaterialTheme.colorScheme.secondaryContainer
        CharacterBudget.Severity.OK -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = when (report.level) {
        CharacterBudget.Severity.CRITICAL -> MaterialTheme.colorScheme.onErrorContainer
        CharacterBudget.Severity.WARNING -> MaterialTheme.colorScheme.onSecondaryContainer
        CharacterBudget.Severity.OK -> MaterialTheme.colorScheme.onSurface
    }
    val bar = when (report.level) {
        CharacterBudget.Severity.CRITICAL -> MaterialTheme.colorScheme.error
        CharacterBudget.Severity.WARNING -> MaterialTheme.colorScheme.secondary
        CharacterBudget.Severity.OK -> MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "CONTEXTO DEL PERSONAJE",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                if (report.maxTokens > 0) {
                    Text(
                        "~${report.percent} %",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (report.maxTokens > 0) {
                Box(
                    Modifier.fillMaxWidth().height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(content.copy(alpha = 0.18f))
                ) {
                    Box(
                        Modifier.fillMaxWidth(report.fraction.coerceIn(0.02f, 1f))
                            .height(6.dp)
                            .background(bar)
                    )
                }
                Text(
                    "~${CharacterBudget.group(report.promptTokens)} de " +
                        "${CharacterBudget.group(report.maxTokens)} tokens" +
                        (modelName?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (report.freeTokens > 0) {
                    Text(
                        "Quedan ~${CharacterBudget.group(report.freeTokens)} tokens para la conversación.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            report.warnings.firstOrNull()?.let { w ->
                Text(
                    w.text,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (w.severity == CharacterBudget.Severity.CRITICAL) FontWeight.Bold
                    else FontWeight.Normal,
                )
            }

            TextButton(onClick = { open = !open }, contentPadding = PaddingValues(0.dp)) {
                Text(if (open) "Ocultar desglose" else "Revisar")
            }

            if (open) {
                Text(
                    "No incluye el historial del chat ni los recuerdos: esos crecen con cada turno.",
                    style = MaterialTheme.typography.labelSmall,
                )
                report.parts.filter { it.chars > 0 }.sortedByDescending { it.tokens }.forEach { p ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(p.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text(
                            "${CharacterBudget.group(p.chars)} car. · ~${CharacterBudget.group(p.tokens)} tok" +
                                (if (p.inPrompt) "" else " · fuera del prompt"),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        )
                    }
                }
                if (report.loreEntries > 0) {
                    Text(
                        "Lorebook: ${CharacterBudget.group(report.loreEntries)} entradas · entran hasta " +
                            "${CharacterBudget.group(report.loreMaxEntries)} por turno.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (report.greetingCount > 0) {
                    Text(
                        "Saludos: ${CharacterBudget.group(report.greetingCount)} · " +
                            "${CharacterBudget.group(report.greetingChars)} caracteres en total" +
                            (if (report.greetingPicked) " (medido el elegido)." else " (medido el más largo)."),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                report.warnings.drop(1).forEach { w ->
                    Text("• ${w.text}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Card(
        modifier = modifier.let { if (onClick != null) it.clickable(onClick = onClick) else it },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ExpandableBlock(title: String, text: String, emptyText: String = "Sin datos.") {
    var expanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                text.ifBlank { emptyText },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (text.length > 180) {
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Mostrar menos" else "Mostrar más") }
            }
        }
    }
}

@Composable
private fun GreetingOption(text: String, selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.surfaceContainerHigh
        ),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = onClick)
            Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
