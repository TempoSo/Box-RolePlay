package com.google.ai.edge.gallery.ui.common.chat

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.KeyboardAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.characters.CallGuard
import com.google.ai.edge.gallery.data.characters.ScenePromptBuilder
import com.google.ai.edge.gallery.data.characters.SpeechText
import com.google.ai.edge.gallery.data.characters.TtsSettingsStore
import com.google.ai.edge.gallery.data.characters.VoiceVisualizerStyle
import com.google.ai.edge.gallery.tts.TtsManager

/**
 * Modo conversación/llamada (pro): pantalla completa de voz sobre el mismo chat.
 *
 * Empieza en **Minimal** (orbe y última frase; sin campo de texto). Tocar el orbe o deslizar hacia
 * abajo despliega el modo **Texto** con la conversación en burbujas y el campo para escribir/enviar
 * (como Grok); deslizar hacia arriba o tocar de nuevo el orbe vuelve a Minimal. El micrófono
 * reutiliza [HandsFreeButton] con barge-in: si el usuario habla mientras el personaje piensa o
 * habla, se corta la respuesta anterior y se envía la nueva pregunta.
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
  /** Corta la generación y la voz actuales (al interrumpir con voz o texto). */
  onInterrupt: () -> Unit = {},
) {
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val speaking by TtsManager.speaking.collectAsState()
  val ttsLevel by TtsManager.level.collectAsState()
  var active by remember { mutableStateOf(false) }
  var partial by remember { mutableStateOf("") }
  var status by remember { mutableStateOf("") }
  var micAmplitude by remember { mutableStateOf(0f) }
  var expanded by remember { mutableStateOf(false) }
  var voiceOn by remember { mutableStateOf(TtsManager.isModelReady(context)) }
  var draft by remember { mutableStateOf("") }
  var lastSpokeAt by remember { mutableStateOf(0L) }
  val store = remember { TtsSettingsStore(context) }
  val visualizerStyle = remember { store.callVisualizer() }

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
  LaunchedEffect(speaking) {
    if (speaking) lastSpokeAt = System.currentTimeMillis()
  }

  val loading = status.isNotBlank()
  val stateColor =
    when {
      speaking -> Color(0xFF34D399)
      inProgress || loading -> Color(0xFFFBBF24)
      !voiceOn -> Color(0xFF94A3B8)
      else -> Color(0xFF60A5FA)
    }
  val animatedColor by animateColorAsState(stateColor, tween(450), label = "callStateColor")
  val stateText =
    when {
      loading -> status
      speaking -> "Hablando…"
      inProgress -> "Pensando…"
      active -> if (voiceOn) "Escuchando…" else "Escuchando… (voz apagada)"
      else -> "Toca el micrófono para hablar"
    }
  val voiceLevel =
    when {
      speaking -> ttsLevel
      active -> micAmplitude
      else -> 0f
    }
  val currentSpeaker =
    remember(messages, sceneMode, sceneNames, scenePersonaName) {
      if (!sceneMode) model.displayName.ifBlank { model.name }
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
      transcriptLines(messages, sceneMode, sceneNames, scenePersonaName, model.displayName.ifBlank { model.name })
    }
  val assistantTexts =
    remember(transcript) { transcript.filter { !it.user }.map { it.text }.takeLast(3) }
  val lastLine = transcript.lastOrNull()
  val subtitle =
    when {
      partial.isNotBlank() -> "Tú: ${partial.trim()}"
      lastLine == null -> "Toca el orbe o desliza para ver la conversación"
      lastLine.user -> "Tú: ${lastLine.text}"
      else -> lastLine.text
    }

  fun toggleExpanded(value: Boolean) {
    if (expanded == value) return
    expanded = value
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
  }

  fun interruptIfNeeded() {
    if (inProgress || speaking) onInterrupt()
  }

  fun sendReady(text: String) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    interruptIfNeeded()
    partial = ""
    onSendMessage(listOf(ChatMessageText(content = clean, side = ChatSide.USER)))
  }

  fun sendDraft() {
    if (draft.isBlank()) return
    sendReady(draft)
    draft = ""
  }

  val acceptTranscript: (String) -> Boolean = { text ->
    val recentlySpoken =
      speaking || (lastSpokeAt > 0 && System.currentTimeMillis() - lastSpokeAt < 1_800L)
    !recentlySpoken || !CallGuard.isEchoTranscript(text, assistantTexts)
  }

  Box(modifier.fillMaxSize().background(Color(0xFF07080D))) {
    // Fondo con atmósfera: gradiente vertical + halo radial suave del color del estado.
    Box(
      Modifier
        .matchParentSize()
        .background(
          Brush.verticalGradient(
            listOf(Color(0xFF0B1020), Color(0xFF07080D), Color(0xFF04050A))
          )
        )
        .drawBehind {
          val center = Offset(size.width / 2f, size.height * if (expanded) 0.62f else 0.46f)
          val radius = size.maxDimension * 0.78f
          drawCircle(
            brush =
              Brush.radialGradient(
                colors = listOf(animatedColor.copy(alpha = 0.18f), Color.Transparent),
                center = center,
                radius = radius,
              ),
            radius = radius,
            center = center,
          )
        }
    )

    Column(
      Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding()
        .padding(horizontal = 16.dp)
    ) {
      // Barra superior limpia: cerrar, título y acceso a texto/minimal.
      Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onClose) {
          Icon(
            Icons.Rounded.Close,
            contentDescription = "Cerrar modo conversación",
            tint = Color.White.copy(alpha = 0.9f),
          )
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            if (sceneMode) currentSpeaker else "Llamada",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            currentSpeaker,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        TextButton(onClick = { toggleExpanded(!expanded) }) {
          Text(
            if (expanded) "Minimal" else "Texto",
            color = Color.White.copy(alpha = 0.8f),
          )
        }
      }

      Box(Modifier.weight(1f).fillMaxWidth()) {
        Crossfade(targetState = expanded, label = "callMode") { isExpanded ->
          if (isExpanded) {
            ExpandedCallContent(
              transcript = transcript,
              partial = partial,
              speaker = currentSpeaker,
              accent = animatedColor,
              stateText = stateText,
              speaking = speaking,
              active = active,
              loading = loading,
              voiceOn = voiceOn,
              level = voiceLevel,
              style = visualizerStyle,
              onToggleExpanded = { toggleExpanded(it) },
            )
          } else {
            MinimalCallContent(
              style = visualizerStyle,
              accent = animatedColor,
              stateText = stateText,
              subtitle = subtitle,
              speaking = speaking,
              active = active,
              loading = loading,
              voiceOn = voiceOn,
              level = voiceLevel,
              onToggleExpanded = { toggleExpanded(it) },
            )
          }
        }
      }

      if (expanded) {
        CallInputRow(
          draft = draft,
          onDraftChange = { draft = it },
          accent = animatedColor,
          onSend = { sendDraft() },
        )
        Spacer(Modifier.height(8.dp))
      }

      CallDock(
        expanded = expanded,
        voiceOn = voiceOn,
        active = active,
        speaking = speaking,
        inProgress = inProgress,
        accent = animatedColor,
        level = voiceLevel,
        onToggleVoice = { voiceOn = !voiceOn },
        onToggleExpanded = { toggleExpanded(!expanded) },
        onTranscript = { text ->
          if (text.isNotBlank()) {
            partial = ""
            interruptIfNeeded()
            onSendMessage(listOf(ChatMessageText(content = text, side = ChatSide.USER)))
          }
        },
        onPartial = { partial = it },
        onActiveChanged = { active = it },
        onStatus = { status = it },
        onAmplitude = { micAmplitude = it },
        acceptTranscript = acceptTranscript,
      )
      Spacer(Modifier.height(8.dp))
    }
  }
}

@Composable
private fun MinimalCallContent(
  style: VoiceVisualizerStyle,
  accent: Color,
  stateText: String,
  subtitle: String,
  speaking: Boolean,
  active: Boolean,
  loading: Boolean,
  voiceOn: Boolean,
  level: Float,
  onToggleExpanded: (Boolean) -> Unit,
) {
  Column(
    Modifier
      .fillMaxSize()
      .callModeGestures(expanded = false, onToggle = onToggleExpanded)
      .padding(horizontal = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Box(Modifier.size(250.dp), contentAlignment = Alignment.Center) {
      VoiceVisualizer(
        style = style,
        color = accent,
        speaking = speaking,
        listening = active,
        loading = loading,
        level = level,
        modifier = Modifier.fillMaxSize(),
      )
    }
    Spacer(Modifier.height(14.dp))
    StatePill(text = stateText, color = accent)
    if (subtitle.isNotBlank()) {
      Spacer(Modifier.height(12.dp))
      Text(
        subtitle,
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White.copy(alpha = 0.86f),
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 20.dp),
      )
    }
    if (!voiceOn) {
      Spacer(Modifier.height(8.dp))
      Text(
        "Voz apagada · pulsa el altavoz para activarla",
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFFFBBF24).copy(alpha = 0.9f),
      )
    }
    Spacer(Modifier.height(18.dp))
    Box(
      Modifier
        .width(44.dp)
        .height(4.dp)
        .clip(RoundedCornerShape(2.dp))
        .background(Color.White.copy(alpha = 0.18f))
    )
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        "Desliza hacia abajo para ver el texto",
        style = MaterialTheme.typography.labelSmall,
        color = Color.White.copy(alpha = 0.42f),
      )
      Icon(
        Icons.Rounded.ExpandMore,
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.42f),
        modifier = Modifier.size(16.dp),
      )
    }
  }
}

@Composable
private fun ExpandedCallContent(
  transcript: List<VoiceLine>,
  partial: String,
  speaker: String,
  accent: Color,
  stateText: String,
  speaking: Boolean,
  active: Boolean,
  loading: Boolean,
  voiceOn: Boolean,
  level: Float,
  style: VoiceVisualizerStyle,
  onToggleExpanded: (Boolean) -> Unit,
) {
  val listState = rememberLazyListState()
  val count = transcript.size + if (partial.isNotBlank()) 1 else 0
  LaunchedEffect(transcript.size, transcript.lastOrNull()?.text, partial) {
    if (count > 0) {
      runCatching { listState.animateScrollToItem(count - 1) }
    }
  }
  Column(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxWidth().weight(1f)) {
      if (count == 0) {
        Text(
          "Aún no hay mensajes. Habla o escribe abajo para empezar.",
          style = MaterialTheme.typography.bodyMedium,
          color = Color.White.copy(alpha = 0.45f),
          textAlign = TextAlign.Center,
          modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
        )
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          itemsIndexed(transcript) { _, line -> CallBubble(line = line, accent = accent) }
          if (partial.isNotBlank()) {
            item(key = "partial") {
              CallBubble(
                line = VoiceLine(speaker = "Tú", text = partial.trim(), user = true),
                accent = accent,
                ghost = true,
              )
            }
          }
        }
      }
    }
    Spacer(Modifier.height(6.dp))
    // Orbe compacto encima del dock; tocar o deslizar hacia arriba vuelve a Minimal.
    Row(
      Modifier
        .fillMaxWidth()
        .callModeGestures(expanded = true, onToggle = onToggleExpanded)
        .padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
        VoiceVisualizer(
          style = style,
          color = accent,
          speaking = speaking,
          listening = active,
          loading = loading,
          level = level,
          modifier = Modifier.fillMaxSize(),
        )
      }
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)) {
        StatePill(text = stateText, color = accent)
        if (!voiceOn) {
          Spacer(Modifier.height(4.dp))
          Text(
            "Voz apagada",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFBBF24).copy(alpha = 0.9f),
          )
        }
      }
      IconButton(onClick = { onToggleExpanded(false) }) {
        Icon(
          Icons.Rounded.ExpandLess,
          contentDescription = "Volver a Minimal",
          tint = Color.White.copy(alpha = 0.65f),
        )
      }
    }
  }
}

@Composable
private fun CallInputRow(
  draft: String,
  onDraftChange: (String) -> Unit,
  accent: Color,
  onSend: () -> Unit,
) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    OutlinedTextField(
      value = draft,
      onValueChange = onDraftChange,
      modifier = Modifier.weight(1f),
      placeholder = { Text("Escribe un mensaje…", color = Color.White.copy(alpha = 0.42f)) },
      textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
      singleLine = true,
      shape = RoundedCornerShape(26.dp),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
      keyboardActions = KeyboardActions(onSend = { onSend() }),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedBorderColor = accent.copy(alpha = 0.75f),
          unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
          cursorColor = accent,
          focusedContainerColor = Color.White.copy(alpha = 0.06f),
          unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
        ),
    )
    Spacer(Modifier.width(8.dp))
    IconButton(
      onClick = onSend,
      enabled = draft.isNotBlank(),
      modifier = Modifier.size(52.dp),
      colors =
        IconButtonDefaults.iconButtonColors(
          containerColor = if (draft.isNotBlank()) accent.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.08f),
          contentColor = if (draft.isNotBlank()) Color(0xFF071018) else Color.White.copy(alpha = 0.32f),
        ),
    ) {
      Icon(
        Icons.AutoMirrored.Rounded.Send,
        contentDescription = "Enviar mensaje",
        modifier = Modifier.size(24.dp),
      )
    }
  }
}

@Composable
private fun CallDock(
  expanded: Boolean,
  voiceOn: Boolean,
  active: Boolean,
  speaking: Boolean,
  inProgress: Boolean,
  accent: Color,
  level: Float,
  onToggleVoice: () -> Unit,
  onToggleExpanded: () -> Unit,
  onTranscript: (String) -> Unit,
  onPartial: (String) -> Unit,
  onActiveChanged: (Boolean) -> Unit,
  onStatus: (String) -> Unit,
  onAmplitude: (Float) -> Unit,
  acceptTranscript: (String) -> Boolean,
) {
  val shape = RoundedCornerShape(34.dp)
  Row(
    Modifier
      .fillMaxWidth()
      .clip(shape)
      .background(Color.White.copy(alpha = 0.055f))
      .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      IconButton(onClick = onToggleVoice, modifier = Modifier.size(48.dp)) {
        Icon(
          if (voiceOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
          contentDescription = if (voiceOn) "Silenciar la voz" else "Activar la voz",
          tint = if (voiceOn) Color.White.copy(alpha = 0.86f) else Color(0xFFFBBF24),
          modifier = Modifier.size(24.dp),
        )
      }
      Text(
        if (voiceOn) "Voz" else "Silencio",
        style = MaterialTheme.typography.labelSmall,
        color = if (voiceOn) Color.White.copy(alpha = 0.55f) else Color(0xFFFBBF24).copy(alpha = 0.9f),
      )
    }

    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
      val ringScale = 1f + (if (active || speaking) level.coerceIn(0f, 1f) * 0.16f else 0f)
      Box(
        Modifier
          .size(72.dp)
          .graphicsLayer {
            scaleX = ringScale
            scaleY = ringScale
          }
          .border(
            width = 2.dp,
            color = accent.copy(alpha = if (active || speaking) 0.55f else 0.18f),
            shape = CircleShape,
          )
      )
      HandsFreeButton(
        enabled = true,
        inProgress = inProgress,
        onTranscript = onTranscript,
        onPartial = onPartial,
        autoSend = true,
        autoStart = true,
        restartDelayMs = 450,
        onActiveChanged = onActiveChanged,
        onStatus = onStatus,
        onAmplitude = onAmplitude,
        bargeIn = true,
        acceptTranscript = acceptTranscript,
        buttonSize = 68.dp,
        iconSize = 30.dp,
        containerColor = if (active) accent.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.10f),
        contentColor = if (active) Color(0xFF071018) else Color.White,
      )
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      IconButton(onClick = onToggleExpanded, modifier = Modifier.size(48.dp)) {
        Icon(
          Icons.Outlined.KeyboardAlt,
          contentDescription = if (expanded) "Volver a Minimal" else "Abrir conversación de texto",
          tint = Color.White.copy(alpha = 0.86f),
          modifier = Modifier.size(24.dp),
        )
      }
      Text(
        if (expanded) "Minimal" else "Texto",
        style = MaterialTheme.typography.labelSmall,
        color = Color.White.copy(alpha = 0.55f),
      )
    }
  }
}

@Composable
private fun StatePill(text: String, color: Color) {
  val shape = RoundedCornerShape(50)
  Row(
    Modifier
      .clip(shape)
      .background(Color.White.copy(alpha = 0.065f))
      .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
      .padding(horizontal = 14.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    Spacer(Modifier.width(8.dp))
    Text(
      text,
      style = MaterialTheme.typography.labelMedium,
      color = Color.White.copy(alpha = 0.92f),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun CallBubble(line: VoiceLine, accent: Color, ghost: Boolean = false) {
  val shape =
    RoundedCornerShape(
      topStart = 18.dp,
      topEnd = 18.dp,
      bottomStart = if (line.user) 18.dp else 5.dp,
      bottomEnd = if (line.user) 5.dp else 18.dp,
    )
  Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = if (line.user) Arrangement.End else Arrangement.Start,
  ) {
    Column(
      Modifier
        .widthIn(max = 320.dp)
        .clip(shape)
        .background(
          if (line.user) Color(0xFF2563EB).copy(alpha = if (ghost) 0.18f else 0.32f)
          else Color.White.copy(alpha = 0.07f)
        )
        .border(
          1.dp,
          if (line.user) Color(0xFF93C5FD).copy(alpha = 0.20f) else Color.White.copy(alpha = 0.07f),
          shape,
        )
        .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
      Text(
        if (line.user) "Tú" else line.speaker,
        style = MaterialTheme.typography.labelSmall,
        color = if (line.user) Color(0xFFBFDBFE) else accent.copy(alpha = 0.9f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        line.text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = if (ghost) 0.56f else 0.90f),
      )
    }
  }
}

/** Tap alterna Minimal/Texto; arrastrar hacia abajo abre y hacia arriba cierra (umbral ~64 dp). */
private fun Modifier.callModeGestures(expanded: Boolean, onToggle: (Boolean) -> Unit): Modifier =
  this
    .pointerInput(expanded) {
      detectTapGestures { onToggle(!expanded) }
    }
    .pointerInput(expanded) {
      var total = 0f
      val threshold = 64.dp.toPx()
      detectVerticalDragGestures(
        onDragStart = { total = 0f },
        onVerticalDrag = { change, dragAmount ->
          total += dragAmount
          change.consume()
        },
        onDragEnd = {
          if (total > threshold) onToggle(true)
          else if (total < -threshold) onToggle(false)
          total = 0f
        },
        onDragCancel = { total = 0f },
      )
    }

/** Línea de la transcripción del modo pro (ya limpia de Markdown/símbolos para mostrar). */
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
  fun clean(raw: String): String =
    SpeechText.stripFormatting(raw.trim(), speakMarkdownMarks = false)
  for (message in texts) {
    if (message.content.isBlank()) continue
    if (!sceneMode) {
      out +=
        VoiceLine(
          speaker = if (message.side == ChatSide.USER) "Tú" else modelName,
          text = clean(message.content),
          user = message.side == ChatSide.USER,
        )
      continue
    }
    val fallback =
      if (message.side == ChatSide.USER) (scenePersonaName ?: "the player")
      else ScenePromptBuilder.NARRATOR
    val blocks =
      ScenePromptBuilder.parseSceneBlocks(message.content, sceneNames, scenePersonaName, fallback)
    for (block in blocks) {
      if (block.breakLine || block.text.isBlank()) continue
      out +=
        VoiceLine(
          speaker = if (block.narrator) "Narrador" else block.speaker.ifBlank { fallback },
          text = clean(block.text),
          user = message.side == ChatSide.USER,
        )
    }
  }
  return out
}
