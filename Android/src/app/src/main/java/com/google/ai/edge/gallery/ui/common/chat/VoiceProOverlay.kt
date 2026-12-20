package com.google.ai.edge.gallery.ui.common.chat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.characters.ScenePromptBuilder
import com.google.ai.edge.gallery.tts.TtsManager

/**
 * Modo conversación (pro): pantalla completa de voz sobre el mismo chat. No crea otra conversación:
 * el micrófono reutiliza el bucle de [HandsFreeButton], los mensajes van al chat de debajo y al
 * cerrar siguen ahí. Por defecto muestra la transcripción; «Minimal» la oculta y deja solo el orbe.
 */
@Composable
fun VoiceProOverlay(
  model: Model,
  messages: List<ChatMessage>,
  inProgress: Boolean,
  onSendMessage: (List<ChatMessage>) -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
  sceneMode: Boolean = false,
  sceneNames: List<String> = emptyList(),
  scenePersonaName: String? = null,
) {
  val context = LocalContext.current
  val speaking by TtsManager.speaking.collectAsState()
  var active by remember { mutableStateOf(false) }
  var partial by remember { mutableStateOf("") }
  var status by remember { mutableStateOf("") }
  var amplitude by remember { mutableStateOf(0f) }
  var showText by remember { mutableStateOf(true) }
  var voiceOn by remember { mutableStateOf(TtsManager.isModelReady(context)) }

  DisposableEffect(Unit) {
    TtsManager.appContext = context.applicationContext
    TtsManager.setCallMode(true)
    TtsManager.setVoiceMode(voiceOn)
    // El motor de voz se carga al entrar en la llamada, no en el primer mensaje.
    if (voiceOn) TtsManager.precalentar(context)
    onDispose {
      TtsManager.setCallMode(false)
      TtsManager.setVoiceMode(false)
      TtsManager.stop()
    }
  }
  LaunchedEffect(voiceOn) {
    TtsManager.setVoiceMode(voiceOn)
    if (voiceOn) TtsManager.precalentar(context) else TtsManager.stop()
  }

  val loading = status.isNotBlank()
  val stateColor =
    when {
      speaking -> Color(0xFF34D399)
      inProgress || loading -> Color(0xFFFBBF24)
      else -> Color(0xFF60A5FA)
    }
  val stateText =
    when {
      loading -> status
      speaking -> "Hablando…"
      inProgress -> "Pensando…"
      active -> "Escuchando…"
      else -> "Toca el micrófono"
    }
  val currentSpeaker =
    remember(messages, sceneMode, sceneNames, scenePersonaName) {
      if (!sceneMode) model.name
      else {
        val last =
          messages.lastOrNull { it is ChatMessageText && it.side == ChatSide.AGENT } as? ChatMessageText
        val block =
          last?.let {
            ScenePromptBuilder
              .parseSceneBlocks(
                it.content,
                sceneNames,
                scenePersonaName,
                ScenePromptBuilder.NARRATOR,
              )
              .firstOrNull { b -> b.speaker.isNotBlank() }
          }
        when {
          block == null -> "Narrador"
          block.narrator -> "Narrador"
          else -> block.speaker
        }
      }
    }
  val transcript =
    remember(messages, sceneMode, sceneNames, scenePersonaName, model.name) {
      transcriptLines(messages, sceneMode, sceneNames, scenePersonaName, model.name)
    }

  Box(modifier.fillMaxSize().background(Color(0xFF07080D))) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
      // Barra superior: cerrar y minimal.
      Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(onClick = onClose) {
          Icon(Icons.Rounded.Close, contentDescription = "Cerrar modo conversación", tint = Color.White)
        }
        Text(
          currentSpeaker,
          style = MaterialTheme.typography.titleMedium,
          color = Color.White.copy(alpha = 0.9f),
        )
        TextButton(onClick = { showText = !showText }) {
          Text(if (showText) "Minimal" else "Texto", color = Color.White.copy(alpha = 0.85f))
        }
      }

      if (showText) {
        Column(
          Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          transcript.forEach { line ->
            Text(
              line.speaker,
              style = MaterialTheme.typography.labelMedium,
              color = if (line.user) Color(0xFF93C5FD) else stateColor.copy(alpha = 0.9f),
            )
            Text(
              line.text,
              style = MaterialTheme.typography.bodyMedium,
              color = Color.White.copy(alpha = 0.86f),
            )
          }
        }
      } else {
        Spacer(Modifier.weight(1f))
      }

      // Orbe y estado.
      Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Orb(
          color = stateColor,
          speaking = speaking,
          listening = active,
          amplitude = amplitude,
          loading = loading,
        )
        Spacer(Modifier.size(18.dp))
        Text(
          stateText,
          style = MaterialTheme.typography.titleMedium,
          color = Color.White.copy(alpha = 0.92f),
        )
        if (partial.isNotBlank()) {
          Text(
            partial,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.5f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
          )
        }
      }
      if (!showText) Spacer(Modifier.weight(1f))

      // Controles: dictado/conversación, altavoz y teclado.
      Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        HandsFreeButton(
          enabled = true,
          inProgress = inProgress,
          onTranscript = { text ->
            if (text.isNotBlank()) {
              onSendMessage(listOf(ChatMessageText(content = text, side = ChatSide.USER)))
            }
          },
          onPartial = { partial = it },
          autoSend = true,
          autoStart = true,
          restartDelayMs = 900,
          onActiveChanged = { active = it },
          onStatus = { status = it },
          onAmplitude = { amplitude = it },
        )
        Spacer(Modifier.size(12.dp))
        IconButton(onClick = { voiceOn = !voiceOn }) {
          Icon(
            if (voiceOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
            contentDescription = if (voiceOn) "Silenciar la voz" else "Activar la voz",
            tint = Color.White,
          )
        }
        Spacer(Modifier.size(12.dp))
        IconButton(onClick = onClose) {
          Icon(Icons.Outlined.KeyboardAlt, contentDescription = "Volver al texto", tint = Color.White)
        }
      }
    }
  }
}

/** Línea de la transcripción del modo pro. */
private data class VoiceLine(val speaker: String, val text: String, val user: Boolean)

private fun transcriptLines(
  messages: List<ChatMessage>,
  sceneMode: Boolean,
  sceneNames: List<String>,
  scenePersonaName: String?,
  modelName: String,
): List<VoiceLine> {
  val out = mutableListOf<VoiceLine>()
  val texts = messages.filterIsInstance<ChatMessageText>().takeLast(8)
  for (message in texts) {
    if (message.content.isBlank()) continue
    if (!sceneMode) {
      out +=
        VoiceLine(
          speaker = if (message.side == ChatSide.USER) "Tú" else modelName,
          text = message.content.trim(),
          user = message.side == ChatSide.USER,
        )
      continue
    }
    val fallback =
      if (message.side == ChatSide.USER) (scenePersonaName ?: "the player")
      else ScenePromptBuilder.NARRATOR
    val blocks = ScenePromptBuilder.parseSceneBlocks(message.content, sceneNames, scenePersonaName, fallback)
    for (block in blocks) {
      if (block.breakLine || block.text.isBlank()) continue
      out +=
        VoiceLine(
          speaker = if (block.narrator) "Narrador" else block.speaker.ifBlank { fallback },
          text = block.text.trim(),
          user = message.side == ChatSide.USER,
        )
    }
  }
  return out
}

@Composable
private fun Orb(
  color: Color,
  speaking: Boolean,
  listening: Boolean,
  amplitude: Float,
  loading: Boolean,
) {
  val transition = rememberInfiniteTransition(label = "orb")
  val pulse by
    transition.animateFloat(
      initialValue = if (listening || speaking) 0.96f else 0.94f,
      targetValue = if (speaking) 1.04f else if (listening) 1.00f else 0.97f,
      animationSpec =
        infiniteRepeatable(
          animation =
            tween(
              durationMillis = if (speaking) 900 else if (loading) 2200 else 1600,
              easing = FastOutSlowInEasing,
            ),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "orbPulse",
    )
  // La voz real manda: el orbe crece con la amplitud del micrófono y, si no hay voz, respira suave.
  val scale = pulse + amplitude.coerceIn(0f, 1f) * 0.18f
  Box(
    Modifier
      .size(230.dp)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = when {
          loading -> 0.55f
          listening || speaking -> 1f
          else -> 0.65f
        }
      }
      .clip(CircleShape)
      .background(
        Brush.radialGradient(
          colors = listOf(color.copy(alpha = 0.95f), color.copy(alpha = 0.35f), Color.Transparent),
        )
      ),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier
        .size(90.dp)
        .clip(CircleShape)
        .background(color.copy(alpha = 0.9f))
    )
  }
}
