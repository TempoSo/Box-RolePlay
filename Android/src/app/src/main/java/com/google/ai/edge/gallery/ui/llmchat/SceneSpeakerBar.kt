package com.google.ai.edge.gallery.ui.llmchat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.characters.ScenePromptBuilder

/**
 * Barra de escena sobre el campo de texto. Los tres controles de escena (Aleatorio, Narrador y
 * Sugerir) van juntos con su icono y separados por una línea de los hablantes (persona y personajes).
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
            AssistChip(
                onClick = onRandom,
                enabled = enabled,
                leadingIcon = { Icon(Icons.Rounded.Casino, null, Modifier.size(18.dp)) },
                label = { Text("Aleatorio") },
            )
        }
        if (narrator) {
            item {
                FilterChip(
                    selected = selected == ScenePromptBuilder.NARRATOR,
                    onClick = { onSelect(ScenePromptBuilder.NARRATOR) },
                    leadingIcon = { Icon(Icons.Rounded.AutoStories, null, Modifier.size(18.dp)) },
                    label = { Text("Narrador") },
                )
            }
            item {
                AssistChip(
                    onClick = onSuggest,
                    enabled = enabled,
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp)) },
                    label = { Text("Sugerir") },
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
                    label = { Text(personaName?.trim()?.takeIf { it.isNotEmpty() } ?: "Yo") },
                )
            }
        }
        items(names, key = { it }) { n ->
            FilterChip(
                selected = selected == n,
                onClick = { onSelect(n) },
                label = { Text(n) },
                trailingIcon =
                    if (n in muted) {
                        {
                            Icon(
                                Icons.Rounded.VolumeOff,
                                contentDescription = "Silenciado",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else null,
            )
        }
    }
}
