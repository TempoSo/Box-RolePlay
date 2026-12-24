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
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.R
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
 * Empieza en **Minimal** (solo el visualizador, el estado de la llamada y las indicaciones
 * básicas; ningún texto del personaje). Tocar el visualizador o deslizar hacia abajo despliega el
 * modo **Texto** con la conversación en burbujas y el campo para escribir/enviar (como Grok);
 * deslizar hacia arriba o tocar de nuevo vuelve a Minimal. El micrófono reutiliza
 * [HandsFreeButton] con barge-in: si el usuario habla mientras el personaje piensa o habla, se
 * corta la respuesta anterior y se envía la nueva pregunta. Los colores salen de [MaterialTheme],
 * así que la llamada sigue el tema claro/oscuro del sistema (y los colores dinámicos en Android 12+).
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
  val youLabel = stringResource(R.string.chat_you)
  val narratorLabel = stringResource(R.string.common_narrator)
  val haptic = LocalHapticFeedback.current
  val palette = callPalette()
  val scheme = MaterialTheme.colorScheme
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
      speaking -> palette.speaking
      inProgress || loading -> palette.thinking
      !voiceOn -> palette.idle
      else -> palette.listening
    }
  val animatedColor by animateColorAsState(stateColor, tween(450), label = "callStateColor")
  val stateText =
    when {
      loading -> status
      speaking -> stringResource(R.string.common_state_speaking)
      inProgress -> stringResource(R.string.common_state_thinking)
      active -> if (voiceOn) stringResource(R.string.common_state_listening) else stringResource(R.string.common_state_listening_muted)
      else -> stringResource(R.string.common_tap_mic_to_speak)
    }
  val voiceLevel =
    when {
      speaking -> ttsLevel
      active -> micAmplitude
      else -> 0f
    }
  val currentSpeaker =
    remember(messages, sceneMode, sceneNames, scenePersonaName, narratorLabel) {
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
          block == null -> narratorLabel
          block.narrator -> narratorLabel
          else -> block.speaker
        }
      }
    }
  val transcript =
    remember(messages, sceneMode, sceneNames, scenePersonaName, model.name, youLabel, narratorLabel) {
      transcriptLines(messages, sceneMode, sceneNames, scenePersonaName, model.displayName.ifBlank { model.name }, youLabel, narratorLabel)
    }
  val assistantTexts =
    remember(transcript) { transcript.filter { !it.user }.map { it.text }.takeLast(3) }
  // En Minimal no se muestra texto del LLM: solo la indicación básica adaptada al estilo cuando
  // todavía no hay conversación. En modo Texto se ve la transcripción completa en burbujas.
  val minimalHint =
    if (transcript.isEmpty()) stringResource(visualizerStyle.touchHintRes) else ""

  fun toggleExpanded(value: Boolean) {
    if (expanded == value) return
    expanded = value
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
  }

  fun interruptIfNeeded() {
    if (inProgress || speaking) onInterrupt()
  }

  // Barge-in temprano: el ASR avisa de que oye voz sostenida antes de transcribir. Si el personaje
  // está pensando, se corta de inmediato. Si está hablando, solo se corta cuando la voz es del
  // usuario (AEC activa o nivel claramente por encima del eco del TTS); si es eco, la respuesta
  // sigue hasta el final.
  val onSpeechStarted: (Boolean, Float) -> Unit = { aecActive, level ->
    if (inProgress || speaking) {
      val cortar =
        if (!speaking) true
        else if (aecActive) level > 0.10f
        else level > maxOf(0.18f, ttsLevel * 0.95f)
      if (cortar) {
        interruptIfNeeded()
      }
    }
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

  val acceptTranscript: (String, Boolean) -> Boolean = { text, riesgoEco ->
    val recentlySpoken =
      speaking || (lastSpokeAt > 0 && System.currentTimeMillis() - lastSpokeAt < 1_800L)
    if (!riesgoEco && !recentlySpoken) true
    else !CallGuard.isEchoTranscript(text, assistantTexts)
  }

  Box(
    modifier
      .fillMaxSize()
      .background(scheme.background)
  ) {
    // Fondo con atmósfera del tema: degradado horizontal/vertical + halo radial del estado.
    Box(
      Modifier
        .matchParentSize()
        .background(
          Brush.verticalGradient(
            listOf(
              scheme.surfaceContainerLow,
              scheme.background,
              scheme.surfaceContainerLowest,
            )
          )
        )
        .drawBehind {
          val center = Offset(size.width / 2f, size.height * if (expanded) 0.62f else 0.46f)
          val radius = size.maxDimension * 0.78f
          drawCircle(
            brush =
              Brush.radialGradient(
                colors =
                  listOf(
                    animatedColor.copy(alpha = if (palette.dark) 0.18f else 0.14f),
                    Color.Transparent,
                  ),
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
            contentDescription = stringResource(R.string.common_cd_close_conversation_mode),
            tint = palette.textPrimary.copy(alpha = 0.9f),
          )
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            if (sceneMode) currentSpeaker else stringResource(R.string.common_call),
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary.copy(alpha = 0.94f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            currentSpeaker,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        TextButton(onClick = { toggleExpanded(!expanded) }) {
          Text(
            if (expanded) stringResource(R.string.common_mode_minimal) else stringResource(R.string.common_mode_text),
            color = palette.textSecondary,
          )
        }
      }

      Box(Modifier.weight(1f).fillMaxWidth()) {
        Crossfade(targetState = expanded, label = "callMode") { isExpanded ->
          if (isExpanded) {
            ExpandedCallContent(
              transcript = transcript,
              partial = partial,
              accent = animatedColor,
              stateText = stateText,
              speaking = speaking,
              thinking = inProgress && !speaking,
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
              hint = minimalHint,
              speaking = speaking,
              thinking = inProgress && !speaking,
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
        onSpeechStarted = onSpeechStarted,
        acceptTranscript = acceptTranscript,
      )
      Spacer(Modifier.height(8.dp))
    }
  }
}

@Immutable
private data class CallPalette(
  val dark: Boolean,
  val textPrimary: Color,
  val textSecondary: Color,
  val panel: Color,
  val panelBorder: Color,
  val speaking: Color,
  val thinking: Color,
  val idle: Color,
  val listening: Color,
  val onAccent: Color,
  val userBubble: Color,
  val userBubbleBorder: Color,
  val userText: Color,
  val agentBubble: Color,
  val agentBubbleBorder: Color,
)

/** Paleta de la pantalla de llamada derivada del tema activo (claro/oscuro y colores dinámicos). */
@Composable
private fun callPalette(): CallPalette {
  val cs = MaterialTheme.colorScheme
  val dark = cs.background.luminance() < 0.5f
  return remember(cs, dark) {
    CallPalette(
      dark = dark,
      textPrimary = cs.onSurface,
      textSecondary = cs.onSurfaceVariant,
      panel = cs.surfaceContainerHigh.copy(alpha = if (dark) 0.72f else 0.88f),
      panelBorder = cs.outlineVariant.copy(alpha = if (dark) 0.35f else 0.55f),
      speaking = if (dark) Color(0xFF34D399) else Color(0xFF059669),
      thinking = if (dark) Color(0xFFFBBF24) else Color(0xFFD97706),
      idle = if (dark) Color(0xFF94A3B8) else Color(0xFF64748B),
      listening = if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB),
      onAccent = if (dark) Color(0xFF071018) else Color.White,
      userBubble = cs.primaryContainer.copy(alpha = if (dark) 0.55f else 0.88f),
      userBubbleBorder = cs.primary.copy(alpha = 0.35f),
      userText = cs.onPrimaryContainer,
      agentBubble = cs.surfaceContainerHigh.copy(alpha = if (dark) 0.70f else 0.92f),
      agentBubbleBorder = cs.outlineVariant.copy(alpha = 0.38f),
    )
  }
}

@Composable
private fun MinimalCallContent(
  style: VoiceVisualizerStyle,
  accent: Color,
  stateText: String,
  hint: String,
  speaking: Boolean,
  thinking: Boolean,
  active: Boolean,
  loading: Boolean,
  voiceOn: Boolean,
  level: Float,
  onToggleExpanded: (Boolean) -> Unit,
) {
  val palette = callPalette()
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
        thinking = thinking,
        modifier = Modifier.fillMaxSize(),
      )
    }
    Spacer(Modifier.height(14.dp))
    StatePill(text = stateText, color = accent)
    if (hint.isNotBlank()) {
      Spacer(Modifier.height(12.dp))
      Text(
        hint,
        style = MaterialTheme.typography.bodyMedium,
        color = palette.textSecondary.copy(alpha = 0.9f),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 20.dp),
      )
    }
    if (!voiceOn) {
      Spacer(Modifier.height(8.dp))
      Text(
        stringResource(R.string.common_voice_off_tap_speaker),
        style = MaterialTheme.typography.labelSmall,
        color = palette.thinking.copy(alpha = 0.95f),
      )
    }
    Spacer(Modifier.height(18.dp))
    Box(
      Modifier
        .width(44.dp)
        .height(4.dp)
        .clip(RoundedCornerShape(2.dp))
        .background(palette.textSecondary.copy(alpha = 0.22f))
    )
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        stringResource(R.string.common_swipe_down_for_text),
        style = MaterialTheme.typography.labelSmall,
        color = palette.textSecondary.copy(alpha = 0.75f),
      )
      Icon(
        Icons.Rounded.ExpandMore,
        contentDescription = null,
        tint = palette.textSecondary.copy(alpha = 0.75f),
        modifier = Modifier.size(16.dp),
      )
    }
  }
}

@Composable
private fun ExpandedCallContent(
  transcript: List<VoiceLine>,
  partial: String,
  accent: Color,
  stateText: String,
  speaking: Boolean,
  thinking: Boolean,
  active: Boolean,
  loading: Boolean,
  voiceOn: Boolean,
  level: Float,
  style: VoiceVisualizerStyle,
  onToggleExpanded: (Boolean) -> Unit,
) {
  val palette = callPalette()
  val youLabel = stringResource(R.string.chat_you)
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
          stringResource(R.string.common_no_messages_call),
          style = MaterialTheme.typography.bodyMedium,
          color = palette.textSecondary.copy(alpha = 0.8f),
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
                line = VoiceLine(speaker = youLabel, text = partial.trim(), user = true),
                accent = accent,
                ghost = true,
              )
            }
          }
        }
      }
    }
    Spacer(Modifier.height(6.dp))
    // Visualizador compacto encima del dock; tocar o deslizar hacia arriba vuelve a Minimal.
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
          thinking = thinking,
          modifier = Modifier.fillMaxSize(),
        )
      }
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)) {
        StatePill(text = stateText, color = accent)
        if (!voiceOn) {
          Spacer(Modifier.height(4.dp))
          Text(
            stringResource(R.string.common_voice_off),
            style = MaterialTheme.typography.labelSmall,
            color = palette.thinking.copy(alpha = 0.95f),
          )
        }
      }
      IconButton(onClick = { onToggleExpanded(false) }) {
        Icon(
          Icons.Rounded.ExpandLess,
          contentDescription = stringResource(R.string.common_cd_back_to_minimal),
          tint = palette.textSecondary,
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
  val palette = callPalette()
  val scheme = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    OutlinedTextField(
      value = draft,
      onValueChange = onDraftChange,
      modifier = Modifier.weight(1f),
      placeholder = { Text(stringResource(R.string.chat_textinput_placeholder), color = palette.textSecondary.copy(alpha = 0.75f)) },
      textStyle = TextStyle(color = palette.textPrimary, fontSize = 16.sp),
      singleLine = true,
      shape = RoundedCornerShape(26.dp),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
      keyboardActions = KeyboardActions(onSend = { onSend() }),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedBorderColor = accent.copy(alpha = 0.75f),
          unfocusedBorderColor = scheme.outline.copy(alpha = 0.5f),
          cursorColor = accent,
          focusedContainerColor = scheme.surfaceContainerHigh.copy(alpha = 0.7f),
          unfocusedContainerColor = scheme.surfaceContainerHigh.copy(alpha = 0.5f),
        ),
    )
    Spacer(Modifier.width(8.dp))
    IconButton(
      onClick = onSend,
      enabled = draft.isNotBlank(),
      modifier = Modifier.size(52.dp),
      colors =
        IconButtonDefaults.iconButtonColors(
          containerColor =
            if (draft.isNotBlank()) accent.copy(alpha = 0.88f)
            else scheme.surfaceContainerHigh.copy(alpha = 0.7f),
          contentColor = if (draft.isNotBlank()) palette.onAccent else palette.textSecondary.copy(alpha = 0.5f),
        ),
    ) {
      Icon(
        Icons.AutoMirrored.Rounded.Send,
        contentDescription = stringResource(R.string.common_cd_send_message),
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
  onSpeechStarted: (Boolean, Float) -> Unit,
  acceptTranscript: (String, Boolean) -> Boolean,
) {
  val palette = callPalette()
  val scheme = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(34.dp)
  Row(
    Modifier
      .fillMaxWidth()
      .clip(shape)
      .background(palette.panel)
      .border(1.dp, palette.panelBorder, shape)
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      IconButton(onClick = onToggleVoice, modifier = Modifier.size(48.dp)) {
        Icon(
          if (voiceOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
          contentDescription = if (voiceOn) stringResource(R.string.common_cd_mute_voice) else stringResource(R.string.common_cd_enable_voice),
          tint = if (voiceOn) palette.textSecondary else palette.thinking,
          modifier = Modifier.size(24.dp),
        )
      }
      Text(
        if (voiceOn) stringResource(R.string.common_voice) else stringResource(R.string.common_silence),
        style = MaterialTheme.typography.labelSmall,
        color = if (voiceOn) palette.textSecondary else palette.thinking,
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
        onSpeechStarted = onSpeechStarted,
        bargeIn = true,
        acceptTranscript = acceptTranscript,
        buttonSize = 68.dp,
        iconSize = 30.dp,
        containerColor = if (active) accent.copy(alpha = 0.94f) else scheme.surfaceContainerHighest.copy(alpha = 0.75f),
        contentColor = if (active) palette.onAccent else palette.textPrimary,
      )
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      IconButton(onClick = onToggleExpanded, modifier = Modifier.size(48.dp)) {
        Icon(
          Icons.Outlined.KeyboardAlt,
          contentDescription = if (expanded) stringResource(R.string.common_cd_back_to_minimal) else stringResource(R.string.common_cd_open_text_conversation),
          tint = palette.textSecondary,
          modifier = Modifier.size(24.dp),
        )
      }
      Text(
        if (expanded) stringResource(R.string.common_mode_minimal) else stringResource(R.string.common_mode_text),
        style = MaterialTheme.typography.labelSmall,
        color = palette.textSecondary,
      )
    }
  }
}

@Composable
private fun StatePill(text: String, color: Color) {
  val palette = callPalette()
  val shape = RoundedCornerShape(50)
  Row(
    Modifier
      .clip(shape)
      .background(palette.panel)
      .border(1.dp, palette.panelBorder, shape)
      .padding(horizontal = 14.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    Spacer(Modifier.width(8.dp))
    Text(
      text,
      style = MaterialTheme.typography.labelMedium,
      color = palette.textPrimary.copy(alpha = 0.92f),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun CallBubble(line: VoiceLine, accent: Color, ghost: Boolean = false) {
  val palette = callPalette()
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
          if (line.user) palette.userBubble.copy(alpha = if (ghost) 0.45f else 1f)
          else palette.agentBubble
        )
        .border(
          1.dp,
          if (line.user) palette.userBubbleBorder else palette.agentBubbleBorder,
          shape,
        )
        .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
      Text(
        if (line.user) stringResource(R.string.chat_you) else line.speaker,
        style = MaterialTheme.typography.labelSmall,
        color = if (line.user) palette.userText.copy(alpha = 0.85f) else accent.copy(alpha = 0.9f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        line.text,
        style = MaterialTheme.typography.bodyMedium,
        color =
          if (line.user) palette.userText.copy(alpha = if (ghost) 0.62f else 0.95f)
          else palette.textPrimary.copy(alpha = if (ghost) 0.62f else 0.92f),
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
  youLabel: String,
  narratorLabel: String,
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
          speaker = if (message.side == ChatSide.USER) youLabel else modelName,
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
          speaker = if (block.narrator) narratorLabel else block.speaker.ifBlank { fallback },
          text = clean(block.text),
          user = message.side == ChatSide.USER,
        )
    }
  }
  return out
}
