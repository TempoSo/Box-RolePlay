package com.google.ai.edge.gallery.ui.common.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.ScenePromptBuilder
import com.google.ai.edge.gallery.ui.common.MarkdownText

/** Colores estables por personaje; el mismo nombre conserva su color entre respuestas. */
private val SCENE_COLORS =
  listOf(
    Color(0xFF60A5FA),
    Color(0xFFF472B6),
    Color(0xFF34D399),
    Color(0xFFFBBF24),
    Color(0xFFA78BFA),
    Color(0xFFFB923C),
  )

private fun sceneColor(name: String): Color =
  SCENE_COLORS[(name.hashCode() and Int.MAX_VALUE) % SCENE_COLORS.size]

/**
 * Cuerpo de un mensaje de escena: en vez de un bloque único, pinta cada `Nombre:` con su etiqueta,
 * color estable y texto. El narrador va en cursiva y el texto de la persona conserva el color de su
 * burbuja. Si el mensaje no trae encabezados, se muestra como un bloque de narrador.
 */
@Composable
fun SceneMessageText(
  message: ChatMessageText,
  names: List<String>,
  personaName: String?,
  ooc: Boolean = false,
) {
  // En escena todos los bloques comparten color de texto; el nombre sigue teniendo su color.
  val bodyColor = MaterialTheme.colorScheme.onSurface
  // Fuera de personaje (OOC): texto normal, sin trocear por hablante ni tratarlo como narración.
  if (ooc) {
    SelectionContainer {
      MarkdownText(
        text = message.content,
        modifier = Modifier.padding(12.dp),
        textColor = bodyColor.copy(alpha = 0.85f),
        linkColor = bodyColor,
      )
    }
    return
  }
  val fallback = if (message.side == ChatSide.USER) (personaName ?: "the player") else ScenePromptBuilder.NARRATOR
  val blocks =
    remember(message.content, names, personaName) {
      ScenePromptBuilder.parseSceneBlocks(message.content, names, personaName, fallback)
    }
  SelectionContainer {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      blocks.forEachIndexed { index, block ->
        if (block.breakLine) {
          HorizontalDivider(color = bodyColor.copy(alpha = 0.25f))
          return@forEachIndexed
        }
        if (index > 0 && !blocks[index - 1].breakLine) HorizontalDivider(color = bodyColor.copy(alpha = 0.15f))
        if (block.speaker.isNotBlank()) {
          val isPersona = personaName != null && block.speaker.equals(personaName, ignoreCase = true)
          Text(
            if (block.narrator) stringResource(R.string.common_narrator) else block.speaker,
            style = MaterialTheme.typography.titleSmall,
            color =
              when {
                block.narrator -> bodyColor.copy(alpha = 0.7f)
                isPersona -> MaterialTheme.colorScheme.primary
                else -> sceneColor(block.speaker)
              },
          )
        }
        if (block.narrator) {
          // Se conservan los corchetes del narrador: el usuario los escribe y son su marca de
          // narración; antes se quitaban al pintar y parecía que se habían perdido.
          val narratorText = block.text.trim().lines().joinToString("\n") { it.trim() }
          Text(
            narratorText.ifEmpty { block.text },
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic,
            color = bodyColor.copy(alpha = 0.9f),
          )
        } else {
          MarkdownText(
            text = ScenePromptBuilder.normalizeCharacterBrackets(block.text),
            textColor = bodyColor,
            linkColor = bodyColor,
          )
        }
      }
    }
  }
}
