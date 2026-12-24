/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.ai.edge.gallery.ui.common.chat

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.characters.ScenePromptBuilder
import com.google.ai.edge.gallery.ui.common.AudioAnimation
import com.google.ai.edge.gallery.ui.common.ErrorDialog
import com.google.ai.edge.gallery.ui.common.FloatingBanner
import com.google.ai.edge.gallery.ui.common.RotationalLoader
import com.google.ai.edge.gallery.ui.modelmanager.ModelInitializationStatusType
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.theme.customColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Composable function for the main chat panel, displaying messages and handling user input. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatPanel(
  modelManagerViewModel: ModelManagerViewModel,
  task: Task,
  selectedModel: Model,
  viewModel: ChatViewModel,
  innerPadding: PaddingValues,
  onSendMessage: (Model, List<ChatMessage>) -> Unit,
  onRunAgainClicked: (Model, ChatMessage) -> Unit,
  onBenchmarkClicked: (Model, ChatMessage, warmUpIterations: Int, benchmarkIterations: Int) -> Unit,
  navigateUp: () -> Unit,
  modifier: Modifier = Modifier,
  onStreamImageMessage: (Model, ChatMessageImage) -> Unit = { _, _ -> },
  onStreamEnd: (Int) -> Unit = {},
  onStopButtonClicked: () -> Unit = {},
  onSkillClicked: () -> Unit = {},
  onImageSelected: (bitmaps: List<Bitmap>, selectedBitmapIndex: Int) -> Unit = { _, _ -> },
  showStopButtonInInputWhenInProgress: Boolean = false,
  showImagePicker: Boolean = false,
  showAudioPicker: Boolean = false,
  allowEmptySend: Boolean = false,
  allowImageOnlySend: Boolean = false,
  emptyStateComposable: @Composable (Model) -> Unit = {},
  aboveInputComposable: @Composable (Model) -> Unit = {},
  /** Personaje de roleplay cuyo fondo se dibuja detrás de los mensajes (vacío = fondo normal). */
  backgroundCharacterId: String = "",
  /** Escena de roleplay: todos los mensajes van a la izquierda, como un guion. */
  sceneMode: Boolean = false,
  /** Nombres de los personajes de la escena, para trocear cada `Nombre:` al pintar. */
  sceneNames: List<String> = emptyList(),
  /** Nombre de la persona de la escena (para colorear su bloque). */
  scenePersonaName: String? = null,
) {
  val uiState by viewModel.uiState.collectAsState()
  val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()
  val messages = uiState.messagesByModel[selectedModel.name] ?: listOf()
  // En roleplay los botones del último intercambio están siempre visibles; en los mensajes
  // anteriores se muestran al mantener pulsado (para no llenar la pantalla de botones).
  val lastUserText = messages.lastOrNull { it.type == ChatMessageType.TEXT && it.side == ChatSide.USER }
  val lastAgentText = messages.lastOrNull { it.type == ChatMessageType.TEXT && it.side == ChatSide.AGENT }
  // Roleplay: editar mensajes y swipes (solo el chat LLM los activa).
  val swipeState by viewModel.swipeState.collectAsState()
  var editTarget by remember { mutableStateOf<ChatMessageText?>(null) }
  var editText by remember { mutableStateOf("") }
  var deleteTarget by remember { mutableStateOf<ChatMessageText?>(null) }
  LaunchedEffect(messages.size, uiState.inProgress) {
    if (!uiState.inProgress) viewModel.refreshMessageTools()
  }
  val streamingMessage = uiState.streamingMessagesByModel[selectedModel.name]
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val clipboardManager = LocalClipboardManager.current
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val ttsSpeaking by com.google.ai.edge.gallery.tts.TtsManager.speaking.collectAsState()
  val imageCountToLastConfigChange =
    remember(messages) {
      var imageCount = 0
      for (message in messages.reversed()) {
        if (message is ChatMessageConfigValuesChange) {
          break
        }
        if (message is ChatMessageImage) {
          imageCount += message.bitmaps.size
        }
      }
      imageCount
    }

  var curMessage by remember { mutableStateOf("") } // Correct state
  var voicePro by remember { mutableStateOf(false) }
  var dictating by remember { mutableStateOf(false) }
  val focusManager = LocalFocusManager.current

  // Remember the LazyListState to control scrolling
  val listState = rememberLazyListState()
  val density = LocalDensity.current
  var showBenchmarkConfigsDialog by remember { mutableStateOf(false) }
  val benchmarkMessage: MutableState<ChatMessage?> = remember { mutableStateOf(null) }

  var showErrorDialog by remember { mutableStateOf(false) }

  var showAudioRecorder by remember { mutableStateOf(false) }
  var curAmplitude by remember { mutableIntStateOf(0) }
  var pickedImagesCount by remember { mutableIntStateOf(0) }
  var pickedAudioClipsCount by remember { mutableIntStateOf(0) }

  var showImageLimitBanner by remember { mutableStateOf(false) }

  LaunchedEffect(showImageLimitBanner) {
    if (showImageLimitBanner) {
      delay(3000) // 3 seconds
      showImageLimitBanner = false
    }
  }

  // Keep track of the last message and last message content.
  val lastMessage: MutableState<ChatMessage?> = remember { mutableStateOf(null) }
  val lastMessageContent: MutableState<String> = remember { mutableStateOf("") }
  if (messages.isNotEmpty()) {
    val tmpLastMessage = messages.last()
    lastMessage.value = tmpLastMessage
    if (tmpLastMessage is ChatMessageText) {
      lastMessageContent.value = tmpLastMessage.content
    }
  }

  // Scroll to bottom when IME is toggled.
  LaunchedEffect(WindowInsets.ime.getBottom(density)) {
    scrollToBottom(listState = listState, animate = true)
  }

  // Auto-scroll to bottom when a new message is added or message type changes.
  LaunchedEffect(messages.size, lastMessage.value?.type) {
    if (messages.isNotEmpty()) {
      scrollToBottom(listState = listState, animate = true)
    }
  }

  // Scroll to keep up with streaming, ONLY if we are already at the bottom.
  LaunchedEffect(lastMessage.value, lastMessageContent.value, lastMessage.value?.latencyMs) {
    if (messages.isNotEmpty()) {
      val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()
      if (lastVisibleItem != null) {
        // Determines if an automatic scroll is necessary. It is true if the scroll position is
        // close to the bottom (within 90 pixels of the end offset. 90 is slightly taller than
        // the "show stats" chip).
        val canScroll =
          lastVisibleItem.index == messages.size - 1 &&
            lastVisibleItem.offset + lastVisibleItem.size - listState.layoutInfo.viewportEndOffset <
              90
        if (canScroll) {
          scrollToBottom(listState = listState, animate = true)
        }
      }
    }
  }

  val nestedScrollConnection = remember {
    object : NestedScrollConnection {
      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // If downward scroll, clear the focus from any currently focused composable.
        // This is useful for dismissing software keyboards or hiding text input fields
        // when the user starts scrolling down a list.
        if (available.y > 0) {
          focusManager.clearFocus()
        }
        // Let LazyColumn handle the scroll
        return Offset.Zero
      }
    }
  }

  val modelInitializationStatus = modelManagerUiState.modelInitializationStatus[selectedModel.name]

  LaunchedEffect(modelInitializationStatus) {
    showErrorDialog = modelInitializationStatus?.status == ModelInitializationStatusType.ERROR
  }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
    // Audio record animation.
    AnimatedVisibility(
      showAudioRecorder,
      enter =
        slideInVertically(
          animationSpec =
            spring(
              stiffness = Spring.StiffnessLow,
              visibilityThreshold = IntOffset.VisibilityThreshold,
            )
        ) {
          it
        } + fadeIn(animationSpec = spring(stiffness = Spring.StiffnessLow)),
      exit = fadeOut(),
      modifier = Modifier.graphicsLayer { alpha = 0.8f },
    ) {
      AudioAnimation(bgColor = MaterialTheme.colorScheme.surface, amplitude = curAmplitude)
    }

    Column(
      modifier = modifier.padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()
    ) {
      Box(contentAlignment = Alignment.BottomCenter, modifier = Modifier.weight(1f)) {
        CharacterChatBackground(backgroundCharacterId)
        val cdChatPanel = stringResource(R.string.cd_chat_panel)
        LazyColumn(
          modifier =
            Modifier.fillMaxSize().nestedScroll(nestedScrollConnection).semantics {
              contentDescription = cdChatPanel
            },
          state = listState,
          verticalArrangement = Arrangement.Top,
        ) {
          itemsIndexed(messages) { index, message ->
            val imageHistoryCurIndex = remember { mutableIntStateOf(0) }
            var showCopyButton by remember { mutableStateOf(false) }
            // OOC: `(( ... ))` del usuario y la respuesta que le sigue se pintan como texto normal.
            val ooc = sceneMode && isSceneOoc(messages, index)
            var hAlign: Alignment.Horizontal = Alignment.End
            var backgroundColor: Color = MaterialTheme.customColors.userBubbleBgColor
            var hardCornerAtLeftOrRight = false
            var extraPaddingStart = 48.dp
            var extraPaddingEnd = 0.dp
            if (message.side == ChatSide.AGENT) {
              hAlign = Alignment.Start
              backgroundColor = MaterialTheme.customColors.agentBubbleBgColor
              hardCornerAtLeftOrRight = true
              extraPaddingStart = 0.dp
              if (
                message.type !== ChatMessageType.LOADING &&
                  message.type !== ChatMessageType.WEBVIEW &&
                  message.type !== ChatMessageType.COLLAPSABLE_PROGRESS_PANEL
              ) {
                extraPaddingEnd = 48.dp
              }
            } else if (message.side == ChatSide.SYSTEM) {
              extraPaddingStart = 24.dp
              extraPaddingEnd = 24.dp
              if (message.type == ChatMessageType.PROMPT_TEMPLATES) {
                extraPaddingStart = 12.dp
                extraPaddingEnd = 12.dp
              }
            }
            if (message.type == ChatMessageType.IMAGE) {
              backgroundColor = Color.Transparent
            }
            if (sceneMode && message.side == ChatSide.USER) {
              // En escena no hay «tu lado»: el turno del usuario va con los demás, a la izquierda y
              // con el mismo color de burbuja que la IA (estilo guion, sin el tinte de 1 a 1).
              hAlign = Alignment.Start
              backgroundColor = MaterialTheme.customColors.agentBubbleBgColor
              hardCornerAtLeftOrRight = true
              extraPaddingStart = 0.dp
              extraPaddingEnd = 48.dp
            }
            if (sceneMode && message.side == ChatSide.SYSTEM) {
              hAlign = Alignment.CenterHorizontally
            }
            val bubbleBorderRadius = dimensionResource(R.dimen.chat_bubble_corner_radius)

            Column(
              modifier =
                Modifier.fillMaxWidth()
                  .padding(
                    start = 12.dp + extraPaddingStart,
                    end = 12.dp + extraPaddingEnd,
                    top = 6.dp,
                    bottom = 6.dp,
                  ),
              horizontalAlignment = hAlign,
            ) messageColumn@{
              // Sender row.
              var agentName = stringResource(task.agentNameRes)
              if (message.accelerator.isNotEmpty()) {
                agentName = "$agentName on ${message.accelerator}"
              }
              if (!message.hideSenderLabel) {
                MessageSender(
                  message = message,
                  agentName = agentName,
                  imageHistoryCurIndex = imageHistoryCurIndex.intValue,
                  sceneMode = sceneMode,
                )
              }

              // Message body.
              when (message) {
                // Loading.
                is ChatMessageLoading -> MessageBodyLoading(message = message)

                // Info.
                is ChatMessageInfo -> MessageBodyInfo(message = message)

                // Warning
                is ChatMessageWarning -> MessageBodyWarning(message = message)

                // Error
                is ChatMessageError -> MessageBodyError(message = message)

                // Config values change.
                is ChatMessageConfigValuesChange -> MessageBodyConfigUpdate(message = message)

                // Prompt templates.
                is ChatMessagePromptTemplates ->
                  MessageBodyPromptTemplates(
                    message = message,
                    task = task,
                    onPromptClicked = { template ->
                      onSendMessage(
                        selectedModel,
                        listOf(ChatMessageText(content = template.prompt, side = ChatSide.USER)),
                      )
                    },
                  )

                // Non-system messages.
                else -> {
                  // The bubble shape around the message body.
                  var messageBubbleModifier: Modifier = Modifier
                  if (!message.disableBubbleShape) {
                    // Use a rounded rectangle clip for multi-image image message.
                    if (message is ChatMessageImage && message.bitmaps.size > 1) {
                      messageBubbleModifier = messageBubbleModifier.clip(RoundedCornerShape(6.dp))
                    }
                    // For other messages, use a bubble shape to clip.
                    else {
                      messageBubbleModifier =
                        messageBubbleModifier.clip(
                          MessageBubbleShape(
                            radius = bubbleBorderRadius,
                            hardCornerAtLeftOrRight = hardCornerAtLeftOrRight,
                          )
                        )
                    }
                    messageBubbleModifier = messageBubbleModifier.background(backgroundColor)
                  }
                  if (
                    message is ChatMessageText &&
                      (message.side == ChatSide.AGENT ||
                        (viewModel.supportsMessageTools && message.side == ChatSide.USER))
                  ) {
                    messageBubbleModifier = messageBubbleModifier.combinedClickable(
                      onClick = { showCopyButton = false },
                      onLongClick = {
                        showCopyButton = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                      },
                    )
                  }
                  Box(modifier = messageBubbleModifier) {
                    when (message) {
                      // Text
                      is ChatMessageText ->
                        if (sceneMode) {
                          SceneMessageText(
                            message = message,
                            names = sceneNames,
                            personaName = scenePersonaName,
                            ooc = ooc,
                          )
                        } else {
                          MessageBodyText(message = message, inProgress = uiState.inProgress)
                        }

                      // Image
                      is ChatMessageImage -> {
                        MessageBodyImage(message = message, onImageClicked = onImageSelected)
                      }

                      // Image with history (for image gen)
                      is ChatMessageImageWithHistory ->
                        MessageBodyImageWithHistory(
                          message = message,
                          imageHistoryCurIndex = imageHistoryCurIndex,
                        )

                      // Audio clip.
                      is ChatMessageAudioClip -> MessageBodyAudioClip(message = message)

                      // Classification result
                      is ChatMessageClassification ->
                        MessageBodyClassification(
                          message = message,
                          modifier =
                            Modifier.width(message.maxBarWidth ?: CLASSIFICATION_BAR_MAX_WIDTH),
                        )

                      // Benchmark result.
                      is ChatMessageBenchmarkResult -> MessageBodyBenchmark(message = message)

                      // Benchmark LLM result.
                      is ChatMessageBenchmarkLlmResult ->
                        MessageBodyBenchmarkLlm(
                          message = message,
                          modifier = Modifier.wrapContentWidth(),
                        )

                      // Webview.
                      is ChatMessageWebView -> MessageBodyWebview(message = message)

                      // Collapsable progress panel.
                      is ChatMessageCollapsableProgressPanel ->
                        MessageBodyCollapsableProgressPanel(message = message)

                      // Thinking
                      is ChatMessageThinking ->
                        MessageBodyThinking(
                          thinkingText = message.content,
                          inProgress = message.inProgress,
                        )

                      else -> {}
                    }
                  }

                  if (message.side == ChatSide.AGENT) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      LatencyText(message = message)
                      if (
                        viewModel.supportsMessageTools &&
                          message is ChatMessageText &&
                          message.content.isNotEmpty() &&
                          !uiState.inProgress
                      ) {
                        val lastText =
                          messages.lastOrNull {
                            it.type == ChatMessageType.TEXT && it.side != ChatSide.SYSTEM
                          }
                        // Swipes solo en la última respuesta, y solo si hay un mensaje tuyo antes.
                        val hasUserBefore =
                          messages.any { it.type == ChatMessageType.TEXT && it.side == ChatSide.USER }
                        if (message === lastText && hasUserBefore) {
                          Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                          ) {
                            Text(
                              "‹",
                              modifier =
                                Modifier.clickable(enabled = swipeState.index > 0) {
                                    viewModel.swipeLast(selectedModel, -1) { }
                                  }
                                  .padding(horizontal = 10.dp, vertical = 2.dp),
                              style = MaterialTheme.typography.titleLarge,
                              color =
                                if (swipeState.index > 0) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                            )
                            Text(
                              "${swipeState.index + 1}/${swipeState.count}",
                              style = MaterialTheme.typography.labelMedium,
                            )
                            // En la última versión, "›" genera una respuesta nueva.
                            Text(
                              "›",
                              modifier =
                                Modifier.clickable { viewModel.swipeLast(selectedModel, 1) { } }
                                  .padding(horizontal = 10.dp, vertical = 2.dp),
                              style = MaterialTheme.typography.titleLarge,
                              color = MaterialTheme.colorScheme.primary,
                            )
                          }
                        }
                      }
                    }
                    val toolsVisible =
                      viewModel.supportsMessageTools &&
                        message is ChatMessageText &&
                        message.content.isNotEmpty() &&
                        !uiState.inProgress &&
                        (showCopyButton || message === lastAgentText)
                    if (toolsVisible) {
                      val ttsContext = androidx.compose.ui.platform.LocalContext.current
                      MessageActions(
                        acciones =
                          listOf(
                            MessageAction(
                              etiqueta = if (ttsSpeaking) stringResource(R.string.common_stop) else stringResource(R.string.common_speak),
                              icono = if (ttsSpeaking) Icons.Outlined.Stop else Icons.Outlined.VolumeUp,
                              onClick = {
                                if (ttsSpeaking) com.google.ai.edge.gallery.tts.TtsManager.stop()
                                else com.google.ai.edge.gallery.tts.TtsManager.speak(ttsContext, message.content)
                              },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.copy),
                              icono = Icons.Outlined.ContentCopy,
                              onClick = {
                                clipboardManager.setText(AnnotatedString(message.content))
                                showCopyButton = false
                                scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.common_copied)) }
                              },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.common_regenerate),
                              icono = Icons.Rounded.Refresh,
                              onClick = {
                                viewModel.regenerateLast(selectedModel) { error ->
                                  scope.launch { snackbarHostState.showSnackbar(error) }
                                }
                              },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.edit),
                              icono = Icons.Outlined.Edit,
                              onClick = {
                                editText = message.content
                                editTarget = message
                                showCopyButton = false
                              },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.continue_button_label),
                              icono = Icons.Rounded.PlayArrow,
                              onClick = {
                                viewModel.continueLast(selectedModel) { error ->
                                  scope.launch { snackbarHostState.showSnackbar(error) }
                                }
                              },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.delete),
                              icono = Icons.Rounded.Delete,
                              onClick = { deleteTarget = message },
                            ),
                          ),
                      )
                    }
                  } else if (message.side == ChatSide.USER) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      // Run again button (modelos no LLM, que no usan las herramientas de roleplay).
                      if (selectedModel.showRunAgainButton && !viewModel.supportsMessageTools) {
                        MessageActionButton(
                          label = stringResource(R.string.run_again),
                          icon = Icons.Rounded.Refresh,
                          onClick = { onRunAgainClicked(selectedModel, message) },
                          enabled = !uiState.inProgress,
                        )
                      }

                      // Benchmark button
                      if (selectedModel.showBenchmarkButton) {
                        MessageActionButton(
                          label = stringResource(R.string.run_benchmark),
                          icon = Icons.Outlined.Timer,
                          onClick = {
                            showBenchmarkConfigsDialog = true
                            benchmarkMessage.value = message
                          },
                          enabled = !uiState.inProgress,
                        )
                      }
                    }
                    val toolsVisible =
                      viewModel.supportsMessageTools &&
                        message is ChatMessageText &&
                        message.content.isNotEmpty() &&
                        !uiState.inProgress &&
                        (showCopyButton || message === lastUserText)
                    if (toolsVisible) {
                      val ttsContext = androidx.compose.ui.platform.LocalContext.current
                      // Equivale a regenerar la respuesta a partir de este mensaje. Continuar
                      // no se ofrece aquí: no tiene sentido sobre un mensaje del usuario.
                      MessageActions(
                        acciones =
                          listOf(
                            MessageAction(
                              etiqueta = if (ttsSpeaking) stringResource(R.string.common_stop) else stringResource(R.string.common_speak),
                              icono = if (ttsSpeaking) Icons.Outlined.Stop else Icons.Outlined.VolumeUp,
                              onClick = {
                                if (ttsSpeaking) com.google.ai.edge.gallery.tts.TtsManager.stop()
                                else com.google.ai.edge.gallery.tts.TtsManager.speak(ttsContext, message.content)
                              },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.copy),
                              icono = Icons.Outlined.ContentCopy,
                              onClick = {
                                clipboardManager.setText(AnnotatedString(message.content))
                                showCopyButton = false
                                scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.common_copied)) }
                              },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.common_regenerate),
                              icono = Icons.Rounded.Refresh,
                              onClick = { onRunAgainClicked(selectedModel, message) },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.edit),
                              icono = Icons.Outlined.Edit,
                              onClick = {
                                editText = message.content
                                editTarget = message
                                showCopyButton = false
                              },
                            ),
                            MessageAction(
                              etiqueta = stringResource(R.string.delete),
                              icono = Icons.Rounded.Delete,
                              onClick = { deleteTarget = message },
                            ),
                          ),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(vertical = 4.dp))

        // Show empty state.
        if (messages.isEmpty() && pickedImagesCount == 0 && pickedAudioClipsCount == 0) {
          emptyStateComposable(selectedModel)
        }
        // Loading screen when model is initialized for that first time.
        val isFirstInitializing =
          modelInitializationStatus?.status == ModelInitializationStatusType.INITIALIZING &&
            modelInitializationStatus.isFirstInitialization(selectedModel)
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          AnimatedVisibility(
            isFirstInitializing,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
          ) {
            Box(modifier = Modifier.background(MaterialTheme.colorScheme.surface).fillMaxSize()) {
              Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                RotationalLoader(size = 32.dp)
                Text(
                  stringResource(R.string.aichat_initializing_title),
                  style =
                    MaterialTheme.typography.headlineLarge.copy(
                      fontSize = 24.sp,
                      fontWeight = FontWeight.Bold,
                    ),
                )
                Text(
                  stringResource(R.string.aichat_initializing_content),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        }

        FloatingBanner(
          visible = showImageLimitBanner,
          text = stringResource(R.string.aicore_image_limit_message),
          modifier =
            Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }

      aboveInputComposable(selectedModel)

      MessageInputText(
        task = task,
        modelManagerViewModel = modelManagerViewModel,
        curMessage = curMessage,
        inProgress = uiState.inProgress,
        isResettingSession = uiState.isResettingSession,
        modelPreparing = uiState.preparing,
        imageCount = imageCountToLastConfigChange,
        audioClipMessageCount = 0,
        modelInitializing =
          modelInitializationStatus?.status == ModelInitializationStatusType.INITIALIZING,
        textFieldPlaceHolderRes = task.textInputPlaceHolderRes,
        onValueChanged = { curMessage = it },
        onSendMessage = {
          onSendMessage(selectedModel, it)
          curMessage = ""
          // Hide software keyboard.
          focusManager.clearFocus()
        },
        onOpenPromptTemplatesClicked = {
          onSendMessage(
            selectedModel,
            listOf(
              ChatMessagePromptTemplates(
                templates = selectedModel.llmPromptTemplates,
                showMakeYourOwn = false,
              )
            ),
          )
        },
        onStopButtonClicked = onStopButtonClicked,
        onSetAudioRecorderVisible = { start ->
          showAudioRecorder = start
          if (!showAudioRecorder) {
            curAmplitude = 0
          }
        },
        onAmplitudeChanged = { curAmplitude = it },
        onSkillsClicked = onSkillClicked,
        onPickedImagesChanged = { pickedImagesCount = it.size },
        onPickedAudioClipsChanged = { pickedAudioClipsCount = it.size },
        showPromptTemplatesInMenu = false,
        showSkillsPicker = task.id === BuiltInTaskId.LLM_AGENT_CHAT,
        showImagePicker =
          selectedModel.llmSupportImage &&
            showImagePicker &&
            com.google.ai.edge.gallery.runtime.visionAvailable(
              androidx.compose.ui.platform.LocalContext.current,
              selectedModel,
            ),
        showAudioPicker = selectedModel.llmSupportAudio && showAudioPicker,
        showDocumentPicker = task.id == BuiltInTaskId.LLM_CHAT,
        allowEmptySend = allowEmptySend,
        allowImageOnlySend = allowImageOnlySend,
        showStopButtonWhenInProgress = showStopButtonInInputWhenInProgress,
        onImageLimitExceeded = { showImageLimitBanner = true },
        onVoiceProClicked =
          if (viewModel.supportsMessageTools && !dictating) {
            { voicePro = true }
          } else null,
        handsFreeComposable = {
          if (viewModel.supportsMessageTools) {
            HandsFreeButton(
              enabled = !uiState.inProgress && !uiState.isResettingSession,
              inProgress = uiState.inProgress,
              onPartial = { curMessage = it },
              onDictation = { texto -> curMessage = texto },
              autoSend = false,
              onTranscript = {},
              onActiveChanged = { dictating = it },
            )
          }
        },
      )
    }
  }

  // Error dialog.
  editTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { editTarget = null },
      title = { Text(stringResource(R.string.common_edit_message)) },
      text = {
        OutlinedTextField(
          value = editText,
          onValueChange = { editText = it },
          modifier = Modifier.fillMaxWidth(),
          minLines = 3,
          maxLines = 12,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.editMessage(selectedModel, target, editText)
            editTarget = null
          }
        ) {
          Text(stringResource(R.string.save))
        }
      },
      dismissButton = { TextButton(onClick = { editTarget = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }

  deleteTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { deleteTarget = null },
      title = { Text(stringResource(R.string.common_delete_message_title)) },
      text = {
        Text(
          stringResource(R.string.common_delete_message_desc),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.deleteMessage(selectedModel, target) { error ->
              scope.launch { snackbarHostState.showSnackbar(error) }
            }
            deleteTarget = null
          },
        ) { Text(stringResource(R.string.delete)) }
      },
      dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }

  if (showErrorDialog) {
    ErrorDialog(
      error = modelInitializationStatus?.error ?: "",
      onDismiss = { showErrorDialog = false },
    )
  }

  // Benchmark config dialog.
  if (showBenchmarkConfigsDialog) {
    BenchmarkConfigDialog(
      onDismissed = { showBenchmarkConfigsDialog = false },
      messageToBenchmark = benchmarkMessage.value,
      onBenchmarkClicked = { message, warmUpIterations, benchmarkIterations ->
        onBenchmarkClicked(selectedModel, message, warmUpIterations, benchmarkIterations)
      },
    )
  }

  // Modo conversación (pro): pantalla completa sobre el mismo chat.
  if (voicePro) {
    Dialog(
      onDismissRequest = { voicePro = false },
      properties =
        DialogProperties(usePlatformDefaultWidth = false),
    ) {
      VoiceProOverlay(
        model = selectedModel,
        messages = messages,
        inProgress = uiState.inProgress,
        onSendMessage = { list -> onSendMessage(selectedModel, list) },
        onClose = { voicePro = false },
        sceneMode = sceneMode,
        sceneNames = sceneNames,
        scenePersonaName = scenePersonaName,
        onInterrupt = onStopButtonClicked,
      )
    }
  }
}

private suspend fun scrollToBottom(listState: LazyListState, animate: Boolean = false) {
  val itemCount = listState.layoutInfo.totalItemsCount
  if (itemCount > 0) {
    if (animate) {
      listState.animateScrollToItem(itemCount - 1, scrollOffset = 1000000)
    } else {
      listState.scrollToItem(itemCount - 1, scrollOffset = 1000000)
    }
  }
}

/**
 * Un mensaje está fuera de personaje (OOC) si es `(( ... ))` o si es la respuesta de la IA al
 * mensaje OOC inmediatamente anterior. Se evalúa solo en escenas; el chat 1 a 1 no cambia.
 */
private fun isSceneOoc(messages: List<ChatMessage>, index: Int): Boolean {
  val message = messages.getOrNull(index) as? ChatMessageText ?: return false
  if (ScenePromptBuilder.isOoc(message.content)) return true
  if (message.side != ChatSide.AGENT) return false
  for (i in index - 1 downTo 0) {
    val previous = messages[i]
    if (previous is ChatMessageText) {
      return previous.side == ChatSide.USER && ScenePromptBuilder.isOoc(previous.content)
    }
  }
  return false
}
