package com.google.ai.edge.gallery.ui.llmchat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.ScenePromptBuilder

/**
 * Barra de escena sobre el campo de texto. Los tres controles de escena (Aleatorio, Narrador y
 * Sugerir) van juntos, solo con su icono para no comerse la fila, y separados por una línea de los
 * hablantes (persona y personajes). El nombre de cada control aparece al mantenerlo pulsado (y lo
 * lee TalkBack).
 * [selected]: null = la persona del usuario; [ScenePromptBuilder.NARRATOR] = narrador; si no, el
 * nombre del personaje.
 */
@Composable
fun SceneSpeakerBar(
    names: List<String>,
    narrator: Boolean,
    selected: String?,
    onSelect: (String?) -> Unit,
    onRandom: () -> Unit,
    onSuggest: () -> Unit,
    enabled: Boolean,
    showMe: Boolean = true,
    personaName: String? = null,
    muted: Set<String> = emptySet(),
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // Los chips de Material ocupan 48 dp de alto (objetivo táctil) aunque la pastilla visible
        // sea de 32 dp. Sin esto, el separador se alinea arriba y la línea aparece en la mitad
        // superior; centrado, coincide con el centro de los chips.
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            SceneActionChip(
                title = stringResource(R.string.common_scene_random),
                description = stringResource(R.string.common_scene_random_desc),
                icon = Icons.Rounded.Casino,
                enabled = enabled,
                onClick = onRandom,
            )
        }
        if (narrator) {
            item {
                SceneActionChip(
                    title = stringResource(R.string.common_narrator),
                    description = stringResource(R.string.common_scene_narrator_desc),
                    icon = Icons.Rounded.AutoStories,
                    selected = selected == ScenePromptBuilder.NARRATOR,
                    enabled = enabled,
                    onClick = { onSelect(ScenePromptBuilder.NARRATOR) },
                )
            }
            item {
                SceneActionChip(
                    title = stringResource(R.string.common_scene_suggest),
                    description = stringResource(R.string.common_scene_suggest_desc),
                    icon = Icons.Rounded.AutoAwesome,
                    enabled = enabled,
                    onClick = onSuggest,
                )
            }
        }
        if (showMe || names.isNotEmpty()) {
            item {
                // Al estar los ítems centrados en el LazyRow, la línea queda centrada con los chips.
                Box(
                    Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }
        if (showMe) {
            item {
                FilterChip(
                    selected = selected == null,
                    onClick = { onSelect(null) },
                    enabled = enabled,
                    label = { Text(personaName?.trim()?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.common_scene_me)) },
                )
            }
        }
        items(names, key = { it }) { n ->
            FilterChip(
                selected = selected == n,
                onClick = { onSelect(n) },
                enabled = enabled,
                label = { Text(n) },
                trailingIcon =
                    if (n in muted) {
                        {
                            Icon(
                                Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = stringResource(R.string.common_scene_muted),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else null,
            )
        }
    }
}

/**
 * Chip de acción de la escena (Aleatorio, Narrador, Sugerir). Solo muestra el icono para no ocupar
 * media fila; al mantenerlo pulsado aparece un globo con su nombre y para qué sirve. El
 * [contentDescription] del icono mantiene la etiqueta para TalkBack.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SceneActionChip(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean? = null,
) {
    val tooltipState = rememberTooltipState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        state = tooltipState,
        onDismissRequest = { tooltipState.dismiss() },
        tooltip = {
            PlainTooltip {
                Column {
                    Text(title, style = MaterialTheme.typography.labelMedium)
                    Text(description, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
    ) {
        val iconContent: @Composable () -> Unit = {
            Icon(icon, contentDescription = title, modifier = Modifier.size(18.dp))
        }
        if (selected == null) {
            AssistChip(
                onClick = onClick,
                enabled = enabled,
                leadingIcon = iconContent,
                label = {},
            )
        } else {
            FilterChip(
                selected = selected,
                onClick = onClick,
                enabled = enabled,
                leadingIcon = iconContent,
                label = {},
            )
        }
    }
}
