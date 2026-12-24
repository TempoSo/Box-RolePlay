package com.google.ai.edge.gallery.ui.roleplay

import android.content.Context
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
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
    val context = LocalContext.current
    val budgetStrings = remember(context) { AndroidCharacterBudgetStrings(context) }
    // -1 = saludo aleatorio; si no, índice en detail.greetings.
    var greetingIdx by remember { mutableIntStateOf(-1) }
    val greetings = detail?.greetings.orEmpty()
    // Diagnóstico del contexto: se recalcula al cambiar de saludo, de modelo o al editar la ficha.
    val budget =
        remember(
            character,
            detail?.greetings,
            greetingIdx,
            userName,
            contextTokens,
            loreMaxEntries,
            budgetStrings,
        ) {
            CharacterBudget.analyze(
                card = character.toCard(),
                userName = userName,
                maxTokens = contextTokens,
                greeting = detail?.greetings?.getOrNull(greetingIdx),
                loreMaxEntries = loreMaxEntries,
                strings = budgetStrings,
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
                            Text(stringResource(R.string.rp_by_creator, character.creator), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                OutlinedButton(onClick = onGroups, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.rp_groups)) }
                if (enginePresets.isNotEmpty()) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.rp_engine_label, enginePresets.firstOrNull { it.id == enginePresetId }?.name ?: stringResource(R.string.rp_engine_config_default)))
                        }
                        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.rp_engine_from_settings)) },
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
                    StatCard("${detail?.messages ?: 0}", stringResource(R.string.rp_stat_messages_chats, detail?.chats ?: 0), Modifier.weight(1f))
                    StatCard("$memoriesCount", stringResource(R.string.rp_memories), Modifier.weight(1f), onClick = onMemories)
                }

                ContextBudgetCard(report = budget, modelName = modelName)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.rp_edit))
                    }
                    FilledTonalButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.rp_share))
                    }
                    Button(
                        onClick = onDelete,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    ) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.rp_delete))
                    }
                }

                // BUG-011: la ficha muestra las macros ya sustituidas ({{char}}/{{user}} y <BOT>/<USER>).
                // Las llaves simples ({user}) no son macros y se conservan literales, como en SillyTavern.
                val shown = { t: String -> CharacterPromptBuilder.applyMacros(t, character.name, userName) }
                ExpandableBlock(stringResource(R.string.rp_description), shown(character.description))
                ExpandableBlock(stringResource(R.string.rp_personality), shown(character.personality))
                ExpandableBlock(stringResource(R.string.rp_scenario_current), shown(character.scenario), emptyText = stringResource(R.string.rp_no_scenario))

                if (greetings.isNotEmpty()) {
                    Text(stringResource(R.string.rp_select_greeting), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    GreetingOption(stringResource(R.string.rp_random_greeting), selected = greetingIdx == -1) { greetingIdx = -1 }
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
                ) { Icon(Icons.Rounded.Forum, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.rp_continue_chat)) }
                Button(
                    onClick = { onNewChat(greetings.getOrNull(greetingIdx)) },
                    modifier = Modifier.weight(1f),
                ) { Icon(Icons.Rounded.ChatBubbleOutline, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.rp_new_chat)) }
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
                    stringResource(R.string.rp_character_context),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                if (report.maxTokens > 0) {
                    Text(
                        stringResource(R.string.rp_context_percent, report.percent),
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
                    stringResource(
                        R.string.rp_context_tokens_usage,
                        CharacterBudget.group(report.promptTokens),
                        CharacterBudget.group(report.maxTokens),
                    ) + (modelName?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (report.freeTokens > 0) {
                    Text(
                        stringResource(R.string.rp_context_tokens_left, CharacterBudget.group(report.freeTokens)),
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
                Text(if (open) stringResource(R.string.rp_hide_breakdown) else stringResource(R.string.rp_review))
            }

            if (open) {
                Text(
                    stringResource(R.string.rp_context_excludes_history),
                    style = MaterialTheme.typography.labelSmall,
                )
                report.parts.filter { it.chars > 0 }.sortedByDescending { it.tokens }.forEach { p ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(p.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text(
                            stringResource(
                                R.string.rp_part_chars_tokens,
                                CharacterBudget.group(p.chars),
                                CharacterBudget.group(p.tokens),
                            ) + (if (p.inPrompt) "" else stringResource(R.string.rp_part_outside_prompt)),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        )
                    }
                }
                if (report.loreEntries > 0) {
                    Text(
                        stringResource(
                            R.string.rp_world_entries,
                            CharacterBudget.group(report.loreEntries),
                            CharacterBudget.group(report.loreMaxEntries),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (report.greetingCount > 0) {
                    Text(
                        stringResource(
                            R.string.rp_greetings_summary,
                            CharacterBudget.group(report.greetingCount),
                            CharacterBudget.group(report.greetingChars),
                        ) + (if (report.greetingPicked) stringResource(R.string.rp_measured_selected) else stringResource(R.string.rp_measured_longest)),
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
internal fun ExpandableBlock(title: String, text: String, emptyText: String? = null) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                text.ifBlank { emptyText ?: stringResource(R.string.rp_no_data) },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (text.length > 180) {
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) stringResource(R.string.rp_show_less) else stringResource(R.string.rp_show_more)) }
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

private class AndroidCharacterBudgetStrings(private val context: Context) :
    CharacterBudget.Strings {
    override val partDescription: String
        get() = context.getString(R.string.data_budget_part_description)
    override val partPersonality: String
        get() = context.getString(R.string.data_budget_part_personality)
    override val partScenario: String
        get() = context.getString(R.string.data_budget_part_scenario)
    override val partExampleDialogue: String
        get() = context.getString(R.string.data_budget_part_example_dialogue)
    override val partSystemPrompt: String
        get() = context.getString(R.string.data_budget_part_system_prompt)
    override val partAuthorInstructions: String
        get() = context.getString(R.string.data_budget_part_author_instructions)
    override val partChosenGreeting: String
        get() = context.getString(R.string.data_budget_part_greeting_chosen)
    override val partAlternateGreetings: String
        get() = context.getString(R.string.data_budget_part_alternate_greetings)
    override val partLorebook: String
        get() = context.getString(R.string.data_budget_part_lorebook)
    override val partCreatorNotes: String
        get() = context.getString(R.string.data_budget_part_creator_notes)

    override fun warningNoModel(): String =
        context.getString(R.string.data_budget_warning_no_model)

    override fun warningOverflow(promptTokens: String, maxTokens: String, percent: Int): String =
        context.getString(
            R.string.data_budget_warning_overflow,
            promptTokens,
            maxTokens,
            percent,
        )

    override fun warningHighUsage(
        percent: Int,
        promptTokens: String,
        maxTokens: String,
        freeTokens: String,
    ): String =
        context.getString(
            R.string.data_budget_warning_high_usage,
            percent,
            promptTokens,
            maxTokens,
            freeTokens,
        )

    override fun warningHeaviestPart(
        label: String,
        chars: String,
        tokens: String,
        percent: Int,
    ): String =
        context.getString(
            R.string.data_budget_warning_heaviest,
            label,
            chars,
            tokens,
            percent,
        )

    override fun warningHugeGreeting(tokens: String, percent: Int): String =
        context.getString(R.string.data_budget_warning_huge_greeting, tokens, percent)

    override fun warningManyAlternates(count: String, chars: String): String =
        context.getString(R.string.data_budget_warning_many_alternates, count, chars)

    override fun warningExampleBlocks(blocks: String, biggest: String): String =
        context.getString(R.string.data_budget_warning_example_blocks, blocks, biggest)

    override fun warningLoreTooBig(entries: String, tokens: String, maxEntries: String): String =
        context.getString(
            R.string.data_budget_warning_lore_too_big,
            entries,
            tokens,
            maxEntries,
        )

    override fun warningLoreBig(
        entries: String,
        tokens: String,
        maxEntries: String,
        biggest: String,
    ): String =
        context.getString(
            R.string.data_budget_warning_lore_big,
            entries,
            tokens,
            maxEntries,
            biggest,
        )
}
