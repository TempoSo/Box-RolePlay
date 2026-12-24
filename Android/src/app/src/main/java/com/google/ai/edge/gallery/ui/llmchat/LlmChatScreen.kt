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

package com.google.ai.edge.gallery.ui.llmchat

import androidx.hilt.navigation.compose.hiltViewModel

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import com.google.ai.edge.gallery.GalleryEvent
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.RuntimeType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.characters.VisionStore
import com.google.ai.edge.gallery.firebaseAnalytics
import com.google.ai.edge.gallery.ui.apps.VisionSettingsDialog
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageAudioClip
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageImage
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageText
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageType
import com.google.ai.edge.gallery.ui.common.chat.ChatSide
import com.google.ai.edge.gallery.ui.common.chat.ChatView
import com.google.ai.edge.gallery.ui.common.chat.SendMessageTrigger
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.theme.emptyStateContent
import com.google.ai.edge.gallery.ui.theme.emptyStateTitle

private const val TAG = "AGLlmChatScreen"

@Composable
fun LlmChatScreen(
  modelManagerViewModel: ModelManagerViewModel,
  navigateUp: () -> Unit,
  modifier: Modifier = Modifier,
  taskId: String = BuiltInTaskId.LLM_CHAT,
  onFirstToken: (Model) -> Unit = {},
  onGenerateResponseDone: (Model) -> Unit = {},
  onSkillClicked: () -> Unit = {},
  onResetSessionClickedOverride: ((Task, Model) -> Unit)? = null,
  composableBelowMessageList: @Composable (Model) -> Unit = {},
  viewModel: LlmChatViewModel = hiltViewModel(),
  allowEditingSystemPrompt: Boolean = false,
  curSystemPrompt: String = "",
  onSystemPromptChanged: (String) -> Unit = {},
  emptyStateComposable: @Composable (Model) -> Unit = {},
  aboveInputComposable: @Composable (Model) -> Unit = {},
  sendMessageTrigger: SendMessageTrigger? = null,
  showImagePicker: Boolean = false,
  showAudioPicker: Boolean = false,
  conversationId: String? = null,
  autoResumeConversation: Boolean = true,
) {
  ChatViewWrapper(
    viewModel = viewModel,
    modelManagerViewModel = modelManagerViewModel,
    taskId = taskId,
    navigateUp = navigateUp,
    modifier = modifier,
    onSkillClicked = onSkillClicked,
    onFirstToken = onFirstToken,
    onGenerateResponseDone = onGenerateResponseDone,
    onResetSessionClickedOverride = onResetSessionClickedOverride,
    composableBelowMessageList = composableBelowMessageList,
    allowEditingSystemPrompt = allowEditingSystemPrompt,
    curSystemPrompt = curSystemPrompt,
    onSystemPromptChanged = onSystemPromptChanged,
    emptyStateComposable = emptyStateComposable,
    aboveInputComposable = aboveInputComposable,
    sendMessageTrigger = sendMessageTrigger,
    showImagePicker = showImagePicker,
    showAudioPicker = showAudioPicker,
    conversationId = conversationId,
    autoResumeConversation = autoResumeConversation,
  )
}

@Composable
fun LlmAskImageScreen(
  modelManagerViewModel: ModelManagerViewModel,
  navigateUp: () -> Unit,
  modifier: Modifier = Modifier,
  viewModel: LlmAskImageViewModel = hiltViewModel(),
) {
  // Ajustes propios de la app de visión (Layla / MobileVLM): no afectan al chat ni al roleplay.
  val context = LocalContext.current
  val visionStore = remember { VisionStore(context) }
  var visionSettings by remember { mutableStateOf(visionStore.load()) }
  var showVisionSettings by remember { mutableStateOf(false) }

  // Cada pantalla tiene su propio ViewModel, así que este prompt del sistema no toca el de los
  // personajes ni el de las escenas.
  LaunchedEffect(visionSettings.systemPrompt) {
    viewModel.updateSystemPrompt(visionSettings.systemPrompt)
  }

  ChatViewWrapper(
    viewModel = viewModel,
    modelManagerViewModel = modelManagerViewModel,
    taskId = BuiltInTaskId.LLM_ASK_IMAGE,
    navigateUp = navigateUp,
    modifier = modifier,
    showImagePicker = true,
    showAudioPicker = false,
    allowImageOnlySend = true,
    imageOnlyPrompt = visionSettings.imageInstruction,
    maxResponseTokens = visionSettings.maxResponseTokens.takeIf { it > 0 },
    aboveInputComposable = {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(onClick = { showVisionSettings = true }) {
          val tope =
            if (visionSettings.maxResponseTokens > 0) "${visionSettings.maxResponseTokens} tok"
            else stringResource(R.string.common_no_limit)
          Text(stringResource(R.string.common_vision_settings_with_limit, tope))
        }
      }
    },
    emptyStateComposable = { model ->
      Box(modifier = Modifier.fillMaxSize()) {
        Column(
          modifier =
            Modifier.align(Alignment.Center).padding(horizontal = 48.dp).padding(bottom = 48.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(stringResource(R.string.askimage_emptystate_title), style = emptyStateTitle)
          val contentRes =
            if (model.runtimeType == RuntimeType.AICORE) R.string.askimage_emptystate_content_aicore
            else R.string.askimage_emptystate_content
          Text(
            stringResource(contentRes),
            style = emptyStateContent,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    },
  )

  if (showVisionSettings) {
    VisionSettingsDialog(
      initial = visionSettings,
      onDismiss = { showVisionSettings = false },
      onSaved = { saved ->
        visionSettings = saved
        showVisionSettings = false
      },
    )
  }
}

@Composable
fun LlmAskAudioScreen(
  modelManagerViewModel: ModelManagerViewModel,
  navigateUp: () -> Unit,
  modifier: Modifier = Modifier,
  viewModel: LlmAskAudioViewModel = hiltViewModel(),
) {
  ChatViewWrapper(
    viewModel = viewModel,
    modelManagerViewModel = modelManagerViewModel,
    taskId = BuiltInTaskId.LLM_ASK_AUDIO,
    navigateUp = navigateUp,
    modifier = modifier,
    showImagePicker = false,
    showAudioPicker = true,
    emptyStateComposable = {
      Box(modifier = Modifier.fillMaxSize()) {
        Column(
          modifier =
            Modifier.align(Alignment.Center).padding(horizontal = 48.dp).padding(bottom = 48.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(stringResource(R.string.askaudio_emptystate_title), style = emptyStateTitle)
          Text(
            stringResource(R.string.askaudio_emptystate_content),
            style = emptyStateContent,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    },
  )
}

@Composable
fun ChatViewWrapper(
  viewModel: LlmChatViewModelBase,
  modelManagerViewModel: ModelManagerViewModel,
  taskId: String,
  navigateUp: () -> Unit,
  modifier: Modifier = Modifier,
  onSkillClicked: () -> Unit = {},
  onFirstToken: (Model) -> Unit = {},
  onGenerateResponseDone: (Model) -> Unit = {},
  onResetSessionClickedOverride: ((Task, Model) -> Unit)? = null,
  composableBelowMessageList: @Composable (Model) -> Unit = {},
  emptyStateComposable: @Composable (Model) -> Unit = {},
  aboveInputComposable: @Composable (Model) -> Unit = {},
  allowEditingSystemPrompt: Boolean = false,
  curSystemPrompt: String = "",
  onSystemPromptChanged: (String) -> Unit = {},
  sendMessageTrigger: SendMessageTrigger? = null,
  showImagePicker: Boolean = false,
  showAudioPicker: Boolean = false,
  conversationId: String? = null,
  autoResumeConversation: Boolean = true,
  // App de visión dedicada: envío con solo imagen, instrucción de imagen y tope de tokens.
  allowImageOnlySend: Boolean = false,
  imageOnlyPrompt: String? = null,
  maxResponseTokens: Int? = null,
) {
  val context = LocalContext.current
  val task = modelManagerViewModel.getTaskById(id = taskId)!!
  val allowThinking = task.allowThinking()

  // Wire per-conversation system prompt from viewModel state.
  val vmSystemPrompt by viewModel.currentSystemPrompt.collectAsState()
  val effectiveCurSystemPrompt = vmSystemPrompt.ifEmpty { curSystemPrompt }
  val effectiveOnSystemPromptChanged: (String) -> Unit = { sp ->
    viewModel.updateSystemPrompt(sp)
    onSystemPromptChanged(sp)
  }

  // Escenas de roleplay: con quién escribe el usuario y botón "Aleatorio".
  var sceneNames by remember(conversationId) { mutableStateOf<List<String>>(emptyList()) }
  var sceneSpeaker by remember(conversationId) { mutableStateOf<String?>(null) }
  var lastRandomSpeaker by remember(conversationId) { mutableStateOf<String?>(null) }
  // BUG-033/035: opciones de la escena (narrador, persona del usuario, si el modelo responde al enviar).
  var sceneNarrator by remember(conversationId) { mutableStateOf(true) }
  var sceneUsesPersona by remember(conversationId) { mutableStateOf(true) }
  var scenePersonaName by remember(conversationId) { mutableStateOf<String?>(null) }
  var sceneMuted by remember(conversationId) { mutableStateOf<Set<String>>(emptySet()) }
  var sceneSpoken by remember(conversationId) { mutableStateOf<Set<String>>(emptySet()) }
  // Charlatanería por nombre (0-100); vacío = todos 50.
  var sceneTalkativeness by remember(conversationId) { mutableStateOf<Map<String, Int>>(emptyMap()) }
  // Idioma: [sceneLanguageOption] es lo que dice la escena (auto/es/en) y [sceneLanguage] el
  // efectivo (auto ya resuelto) para forzar el idioma en los turnos sin texto.
  var sceneLanguageOption by remember(conversationId) { mutableStateOf(com.google.ai.edge.gallery.data.characters.SceneLanguage.AUTO) }
  var sceneLanguage by remember(conversationId) { mutableStateOf(com.google.ai.edge.gallery.data.characters.SceneLanguage.AUTO) }
  // Turnos de grupo tras un mensaje del usuario (0-3), configurables por escena.
  var sceneGroupTurns by remember(conversationId) { mutableStateOf(1) }
  var sceneReplies by remember(conversationId) { mutableStateOf(false) }
  var localTrigger by remember { mutableStateOf<SendMessageTrigger?>(null) }
  androidx.compose.runtime.LaunchedEffect(conversationId) {
    sceneNames =
      if (conversationId == null) emptyList()
      else runCatching { viewModel.sceneMemberNames(conversationId) }.getOrDefault(emptyList())
    val options = if (conversationId == null) null else runCatching { viewModel.sceneOptions(conversationId) }.getOrNull()
    if (options != null) {
      sceneNarrator = options.narrator
      sceneUsesPersona = options.usePersona
      sceneReplies = options.replyToUser
      scenePersonaName =
        if (!options.usePersona) null
        else runCatching { viewModel.scenePersona(conversationId!!) }.getOrNull()?.name
      sceneMuted =
        if (conversationId == null) emptySet()
        else runCatching { viewModel.sceneMutedNames(conversationId) }.getOrDefault(emptyList()).toSet()
      sceneTalkativeness =
        if (conversationId == null) emptyMap()
        else runCatching { viewModel.sceneTalkativeness(conversationId) }.getOrDefault(emptyMap())
      sceneLanguageOption = options.language
      sceneGroupTurns = options.groupTurns.coerceIn(0, 3)
      sceneLanguage =
        if (conversationId == null) com.google.ai.edge.gallery.data.characters.SceneLanguage.AUTO
        else
          runCatching { viewModel.sceneLanguage(conversationId) }
            .getOrDefault(com.google.ai.edge.gallery.data.characters.SceneLanguage.AUTO)
      // Sin persona no existe «Yo»: se empieza escribiendo como el narrador o el primer personaje.
      if (!options.usePersona && sceneSpeaker == null) {
        sceneSpeaker = if (options.narrator) com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.NARRATOR else sceneNames.firstOrNull()
      }
    }
  }

  // Los turnos sin texto (🎲, sugerir, enviar vacío) no dan idioma al modelo: se fuerza aquí.
  val triggerLanguageSuffix =
    if (sceneLanguage != com.google.ai.edge.gallery.data.characters.SceneLanguage.AUTO)
      " Write the reply in ${com.google.ai.edge.gallery.data.characters.SceneLanguage.name(sceneLanguage)}."
    else ""

  // Encadenado Natural: tras la respuesta de un personaje, si pregunta a otro, ese otro recibe un
  // turno automático en un mensaje NUEVO (como una conversación real), sin pulsar 🎲 ni enviar vacío.
  var groupTurnsRemaining by remember(conversationId) { mutableStateOf(0) }
  var autoChainText by remember { mutableStateOf<String?>(null) }
  var autoChainModel by remember { mutableStateOf<Model?>(null) }
  var autoChainNext by remember { mutableStateOf<String?>(null) }
  var autoChainAddressed by remember { mutableStateOf(false) }
  val sceneInProgress = viewModel.uiState.collectAsState().value.inProgress

  fun pickNextGroupSpeaker(primary: String?): String? {
    val eligible =
      sceneNames.filter {
        it != primary &&
          it != sceneSpeaker &&
          it !in sceneMuted &&
          (sceneTalkativeness[it]
            ?: com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.DEFAULT_TALKATIVENESS) > 0
      }
    if (eligible.isEmpty()) return null
    val fresh = eligible.filter { it !in sceneSpoken }
    val pool = fresh.ifEmpty { eligible }
    return com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.pickWeighted(
      pool,
      sceneTalkativeness,
      primary,
    )
  }

  fun queueAutoChain(model: Model, reply: String) {
    if (!sceneReplies || groupTurnsRemaining <= 0 || sceneNames.isEmpty()) return
    val primary =
      com.google.ai.edge.gallery.data.characters.ScenePromptBuilder
        .parseSceneBlocks(reply, sceneNames, scenePersonaName, sceneSpeaker)
        .firstOrNull { it.speaker.isNotBlank() }
        ?.speaker
    // El sugerir del narrador no debe encadenar personajes.
    if (primary.equals(com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.NARRATOR, ignoreCase = true)) return
    val addressed =
      com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.nextAddressedSpeaker(
        reply = reply,
        primary = primary,
        names = sceneNames,
        muted = sceneMuted.toList(),
        userCharacter = sceneSpeaker,
        talkativeness = sceneTalkativeness,
      )
    // Si no se dirige a nadie, reacciona otro por su cuenta (pooled + charlatanería).
    val next = addressed ?: pickNextGroupSpeaker(primary) ?: return
    groupTurnsRemaining -= 1
    autoChainText = reply
    autoChainModel = model
    autoChainNext = next
    autoChainAddressed = addressed != null
  }

  androidx.compose.runtime.LaunchedEffect(autoChainText, sceneInProgress) {
    val model = autoChainModel
    val next = autoChainNext
    if (autoChainText != null && model != null && next != null && !sceneInProgress) {
      val addressed = autoChainAddressed
      autoChainText = null
      autoChainModel = null
      autoChainNext = null
      autoChainAddressed = false
      val restriction =
        com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.restriction(
          speaker = com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.Speaker.Character(next),
          names = sceneNames,
          narrator = sceneNarrator,
          personaName = scenePersonaName,
          muted = sceneMuted.toList(),
        )
      if (restriction != null) {
        lastRandomSpeaker = next
        sceneSpoken = sceneSpoken + next
        viewModel.generateResponse(
          model = model,
          input = "",
          onFirstToken = onFirstToken,
          onDone = { onGenerateResponseDone(model) },
          onAssistantReply = { reply -> queueAutoChain(model, reply) },
          onError = { errorMessage ->
            viewModel.handleError(
              context = context,
              task = task,
              model = model,
              errorMessage = errorMessage,
              modelManagerViewModel = modelManagerViewModel,
            )
          },
          allowThinking = allowThinking,
          promptSuffix =
            restriction.instruction +
              (if (addressed) " (The previous message addresses you directly; answer it.)"
               else " (React to the previous message in one or two sentences; you may address another character.)") +
              triggerLanguageSuffix,
          sceneRestriction = restriction,
          maxResponseTokens = maxResponseTokens,
        )
      }
    }
  }

  ChatView(
    task = task,
    viewModel = viewModel,
    modelManagerViewModel = modelManagerViewModel,
    onSendMessage = { model, rawMessages ->
      // BUG-003: "Aleatorio" viaja en el trigger (instrucción oculta) y no crea mensajes visibles.
      val trigger = localTrigger?.takeIf { it.model.name == model.name }
      if (trigger != null) localTrigger = null
      val hasPayload = rawMessages.any { !(it is ChatMessageText && it.content.isBlank()) }
      val userText =
        rawMessages.filterIsInstance<ChatMessageText>().firstOrNull { it.content.isNotBlank() }?.content
      // OOC: `((texto))` es una pregunta fuera de personaje; responde el modelo sin seguir la escena.
      val ooc =
        sceneNames.isNotEmpty() &&
          userText?.let { com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.isOoc(it) } == true
      // En automático, el idioma de la escena sigue al último mensaje del jugador; así los turnos
      // vacíos posteriores (🎲, enviar sin texto) no vuelven al idioma de las fichas.
      if (
        sceneLanguageOption == com.google.ai.edge.gallery.data.characters.SceneLanguage.AUTO &&
          userText != null
      ) {
        com.google.ai.edge.gallery.data.characters.SceneLanguage.detect(userText)?.let { sceneLanguage = it }
      }
      // Un turno del usuario reinicia el «pooled» y el encadenado: vuelven a contar todos.
      if (hasPayload && sceneNames.isNotEmpty()) {
        sceneSpoken = emptySet()
        autoChainText = null
        groupTurnsRemaining = if (sceneReplies) sceneGroupTurns else 0
      }
      // BUG-034: enviar con el campo vacío y un hablante elegido = ese hablante escribe el siguiente
      // mensaje (sin azar). Se relanza como turno forzado, igual que «Aleatorio».
      if (trigger == null && sceneNames.isNotEmpty() && !hasPayload) {
        // Un turno manual (🎲 o chip + vacío) también puede llevar reacciones de grupo.
        if (sceneReplies) groupTurnsRemaining = sceneGroupTurns
        val forcedSpeaker =
          when {
            sceneSpeaker == com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.NARRATOR ->
              com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.Speaker.Narrator
            sceneSpeaker != null ->
              com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.Speaker.Character(sceneSpeaker!!)
            sceneUsesPersona && !scenePersonaName.isNullOrBlank() ->
              com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.Speaker.Persona(scenePersonaName!!)
            else -> null
          }
        if (forcedSpeaker != null) {
          if (forcedSpeaker is com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.Speaker.Character) {
            sceneSpoken = sceneSpoken + forcedSpeaker.name
          }
          val forced =
            com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.restriction(
              speaker = forcedSpeaker,
              names = sceneNames,
              narrator = sceneNarrator,
              personaName = scenePersonaName,
              muted = sceneMuted.toList(),
            )
          if (forced != null) {
            localTrigger =
              SendMessageTrigger(
                model = model,
                messages = emptyList(),
                promptSuffix = forced.instruction + triggerLanguageSuffix,
                restriction = forced,
              )
          }
        }
        return@ChatView
      }
      // Natural: al responder a tu mensaje contesta UN solo personaje (el que nombres o, si no,
      // uno por charlatanería). Nunca habla por todos: eso era el bug del modo libre.
      val naturalSpeaker =
        if (trigger == null && sceneNames.isNotEmpty() && !ooc && sceneReplies && userText != null)
          com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.naturalSpeaker(
            text = userText,
            names = sceneNames,
            narrator = sceneNarrator,
            muted = sceneMuted.toList(),
            talkativeness = sceneTalkativeness,
            writingAs = sceneSpeaker,
            last = lastRandomSpeaker,
          )
        else null
      // La restricción se inyecta al prompt del turno, nunca como mensaje ni se persiste.
      val restriction =
        trigger?.restriction
          ?: if (sceneNames.isEmpty() || ooc) null
          else
            naturalSpeaker?.let {
              com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.restriction(
                speaker = it,
                names = sceneNames,
                narrator = sceneNarrator,
                personaName = scenePersonaName,
                muted = sceneMuted.toList(),
              )
            }
      // Idioma: se manda en todos los turnos. En automático [sceneLanguage] ya es el idioma del
      // último mensaje (o el de la escena si no hay texto), así el modelo no cae al inglés de las
      // fichas cuando el system prompt no basta.
      val languageSuffix =
        if (!ooc && sceneLanguage != com.google.ai.edge.gallery.data.characters.SceneLanguage.AUTO)
          " Write the reply in ${com.google.ai.edge.gallery.data.characters.SceneLanguage.name(sceneLanguage)}."
        else ""
      val promptSuffix =
        when {
          trigger != null -> trigger.promptSuffix
          ooc -> com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.OOC_INSTRUCTION
          else -> restriction?.instruction?.let { it + languageSuffix }
        }
      // Escena: el texto del usuario lleva delante el nombre del hablante elegido (o el de su persona).
      // OOC va sin firma: es una pregunta fuera de la escena.
      val speakerPrefix =
        if (ooc) null
        else
          when {
            sceneSpeaker == com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.NARRATOR -> context.getString(R.string.common_narrator_prefix)
            sceneSpeaker != null -> "$sceneSpeaker: "
            sceneUsesPersona && !scenePersonaName.isNullOrBlank() -> "$scenePersonaName: "
            else -> null
          }
      val messages =
        if (sceneNames.isEmpty() || speakerPrefix == null) rawMessages
        else
          rawMessages.map { m ->
            if (m is ChatMessageText && m.side == com.google.ai.edge.gallery.ui.common.chat.ChatSide.USER &&
              !m.content.startsWith("(Next message")
            ) ChatMessageText(content = speakerPrefix + m.content, side = m.side)
            else m
          }
      // Sin visión activada (p. ej. GGUF sin mmproj) no se envía la imagen al chat: el modelo se
      // quedaría sin responder. Se quita el adjunto y se avisa; el texto del mensaje sí se envía.
      val visionOk = com.google.ai.edge.gallery.runtime.visionAvailable(context, model)
      val droppedImages = !visionOk && messages.any { it is ChatMessageImage }
      val outboundMessages =
        if (visionOk) messages else messages.filter { it !is ChatMessageImage }
      if (droppedImages) {
        android.widget.Toast.makeText(
          context,
          context.getString(R.string.common_vision_disabled_image_not_sent),
          android.widget.Toast.LENGTH_LONG,
        ).show()
      }
      // BUG-033: en una escena lo que escribes es contexto: se guarda y se ve, pero el modelo no
      // responde (habla quien tú elijas con «Aleatorio» o enviando vacío). El texto llega al motor
      // dentro del siguiente turno. OOC es la excepción: pregunta fuera de personaje y sí responde.
      // Con «responder a mis mensajes» responde Natural: un solo personaje; si no hay ninguno
      // disponible, el mensaje queda como contexto y se avisa.
      val noResponder =
        trigger == null &&
          sceneNames.isNotEmpty() &&
          !ooc &&
          sceneReplies &&
          userText != null &&
          naturalSpeaker == null
      if (
        trigger == null &&
          sceneNames.isNotEmpty() &&
          (!sceneReplies || noResponder) &&
          !ooc &&
          outboundMessages.all { it is ChatMessageText }
      ) {
        if (noResponder) {
          android.widget.Toast.makeText(
            context,
            context.getString(R.string.common_no_one_can_reply_scene),
            android.widget.Toast.LENGTH_LONG,
          ).show()
        }
        for (message in outboundMessages) {
          viewModel.addMessage(model = model, message = message)
          if (message is ChatMessageText && message.content.isNotBlank()) viewModel.saveContextMessage(model, message.content)
        }
        return@ChatView
      }
      // Natural: recuerda quién respondió para no repetirlo en el turno siguiente.
      if (naturalSpeaker is com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.Speaker.Character) {
        lastRandomSpeaker = naturalSpeaker.name
        sceneSpoken = sceneSpoken + naturalSpeaker.name
      }
      for (message in outboundMessages) {
        viewModel.addMessage(model = model, message = message)
      }

      var text = ""
      val images: MutableList<Bitmap> = mutableListOf()
      val audioMessages: MutableList<ChatMessageAudioClip> = mutableListOf()
      for (message in outboundMessages) {
        if (message is ChatMessageText) {
          text = message.content
        } else if (message is ChatMessageImage) {
          images.addAll(message.bitmaps)
        } else if (message is ChatMessageAudioClip) {
          audioMessages.add(message)
        }
      }
      // App de visión: si se envía solo una imagen, el turno lleva la instrucción configurada
      // como texto (equivalente al botón «Procesar imagen» de Layla).
      val imageOnlyText =
        if (text.isEmpty() && images.isNotEmpty() && !imageOnlyPrompt.isNullOrBlank()) imageOnlyPrompt
        else null
      val effectiveText = imageOnlyText ?: text
      if (effectiveText.isNotEmpty() || audioMessages.isNotEmpty() || trigger != null) {
        if (imageOnlyText != null) {
          viewModel.addMessage(
            model = model,
            message = ChatMessageText(content = imageOnlyText, side = ChatSide.USER),
          )
        }
        if (text.isNotEmpty()) {
          modelManagerViewModel.addTextInputHistory(text)
        }
        viewModel.generateResponse(
          model = model,
          input = effectiveText,
          images = images,
          audioMessages = audioMessages,
          onFirstToken = onFirstToken,
          onDone = { onGenerateResponseDone(model) },
          onAssistantReply = { reply -> if (!ooc) queueAutoChain(model, reply) },
          onError = { errorMessage ->
            viewModel.handleError(
              context = context,
              task = task,
              model = model,
              errorMessage = errorMessage,
              modelManagerViewModel = modelManagerViewModel,
            )
          },
          allowThinking = allowThinking,
          // Con "Aleatorio" no hay texto: el sufijo es todo el prompt del turno.
          promptSuffix = promptSuffix,
          sceneRestriction = restriction,
          // BUG-016: si el modelo no arranca solo, el ViewModel nos pide relanzar la carga.
          onModelStuck = {
            modelManagerViewModel.initializeModel(context = context, task = task, model = model)
          },
          maxResponseTokens = maxResponseTokens,
        )

        firebaseAnalytics?.logEvent(
          GalleryEvent.GENERATE_ACTION.id,
          bundleOf("capability_name" to task.id, "model_id" to model.name),
        )
      }
    },
    onRunAgainClicked = { model, message ->
      if (message is ChatMessageText) {
        viewModel.runAgain(
          model = model,
          message = message,
          onError = { errorMessage ->
            viewModel.handleError(
              context = context,
              task = task,
              model = model,
              errorMessage = errorMessage,
              modelManagerViewModel = modelManagerViewModel,
            )
          },
          allowThinking = allowThinking,
        )
      }
    },
    onBenchmarkClicked = { _, _, _, _ -> },
    onResetSessionClicked = { model ->
      if (onResetSessionClickedOverride != null) {
        onResetSessionClickedOverride(task, model)
      } else {
        viewModel.resetSession(
          task = task,
          model = model,
          supportImage = showImagePicker,
          supportAudio = showAudioPicker,
        )
      }
    },
    showStopButtonInInputWhenInProgress = true,
    onStopButtonClicked = { model -> viewModel.stopResponse(model = model) },
    onSkillClicked = onSkillClicked,
    navigateUp = navigateUp,
    modifier = modifier,
    composableBelowMessageList = composableBelowMessageList,
    showImagePicker = showImagePicker,
    allowEmptySend = sceneNames.isNotEmpty() &&
      (sceneSpeaker != null || (sceneUsesPersona && !scenePersonaName.isNullOrBlank())),
    allowImageOnlySend = allowImageOnlySend,
    emptyStateComposable = emptyStateComposable,
    aboveInputComposable = { model ->
      ContextWindowIndicator(model = model, viewModel = viewModel)
      if (sceneNames.isNotEmpty()) {
        val busy = viewModel.uiState.collectAsState().value.inProgress
        SceneSpeakerBar(
          names = sceneNames,
          narrator = sceneNarrator,
          showMe = sceneUsesPersona && !scenePersonaName.isNullOrBlank(),
          personaName = scenePersonaName,
          muted = sceneMuted,
          selected = sceneSpeaker,
          onSelect = { sceneSpeaker = it },
          enabled = !busy,
          onSuggest = {
            val restriction =
              com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.restriction(
                speaker = com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.Speaker.Narrator,
                names = sceneNames,
                narrator = sceneNarrator,
                personaName = scenePersonaName,
                muted = sceneMuted.toList(),
              )
            val instruction =
              com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.suggestionInstruction(
                scenePersonaName,
                sceneNarrator,
              )
            if (restriction != null && instruction != null) {
              localTrigger =
                SendMessageTrigger(
                  model = model,
                  messages = emptyList(),
                  promptSuffix = instruction + triggerLanguageSuffix,
                  restriction = restriction,
                )
            }
          },
          onRandom = {
            // Un turno manual también puede llevar reacciones de grupo.
            if (sceneReplies) groupTurnsRemaining = sceneGroupTurns
            // Pooled: primero los que no han hablado desde tu último mensaje; el peso de
            // charlatanería decide entre ellos. Los de 0 solo hablan si los fuerzas con su chip.
            val eligible =
              sceneNames.filter {
                it != sceneSpeaker &&
                  it !in sceneMuted &&
                  (sceneTalkativeness[it]
                    ?: com.google.ai.edge.gallery.data.characters.ScenePromptBuilder
                      .DEFAULT_TALKATIVENESS) > 0
              }
            val fresh = eligible.filter { it !in sceneSpoken }
            val pool = fresh.ifEmpty { eligible }
            val pick =
              com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.pickWeighted(
                pool,
                sceneTalkativeness,
                lastRandomSpeaker,
              )
            if (pick != null) {
              lastRandomSpeaker = pick
              sceneSpoken = sceneSpoken + pick
              // BUG-003/004: turno sin mensaje visible; la instrucción y el filtro van al motor.
              val restriction =
                com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.restriction(
                  speaker =
                    com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.Speaker.Character(
                      pick
                    ),
                  names = sceneNames,
                  narrator = sceneNarrator,
                  personaName = scenePersonaName,
                  muted = sceneMuted.toList(),
                )
              localTrigger =
                SendMessageTrigger(
                  model = model,
                  messages = emptyList(),
                  promptSuffix = restriction?.instruction?.let { it + triggerLanguageSuffix },
                  restriction = restriction,
                )
            } else {
              android.widget.Toast.makeText(
                context,
                context.getString(R.string.common_no_one_can_talk_random_scene),
                android.widget.Toast.LENGTH_LONG,
              ).show()
            }
          },
        )
      }
      aboveInputComposable(model)
    },
    allowEditingSystemPrompt = allowEditingSystemPrompt,
    curSystemPrompt = effectiveCurSystemPrompt,
    onSystemPromptChanged = effectiveOnSystemPromptChanged,
    sendMessageTrigger = localTrigger ?: sendMessageTrigger,
    showAudioPicker = showAudioPicker,
    conversationId = conversationId,
    autoResumeConversation = autoResumeConversation,
    sceneMode = sceneNames.isNotEmpty(),
    sceneNames = sceneNames,
    scenePersonaName = scenePersonaName,
  )
}

@Composable
private fun ContextWindowIndicator(model: Model, viewModel: LlmChatViewModelBase) {
  val uiState by viewModel.uiState.collectAsState()
  val messages = uiState.messagesByModel[model.name] ?: return
  if (messages.none { it.type == ChatMessageType.TEXT }) return

  // Se recalcula cuando cambian los mensajes. Cuenta solo lo que el motor ve ahora: los mensajes
  // que ya salieron de la ventana deslizante no suman, y llenarse no es un error (se desliza).
  val usage = viewModel.contextUsage(model)
  if (usage.usedTokens == 0) return

  val color =
    if (usage.fraction > 0.9f) MaterialTheme.colorScheme.tertiary
    else MaterialTheme.colorScheme.primary
  val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
  val perf by viewModel.perfLine.collectAsState()
  var showInfo by remember { mutableStateOf(false) }

  if (showInfo) {
    val summary = viewModel.lastMemorySummary
    AlertDialog(
      onDismissRequest = { showInfo = false },
      confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) } },
      title = { Text(stringResource(R.string.common_chat_info_title)) },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          Text(stringResource(R.string.common_context_usage, usage.usedTokens, usage.maxTokens, usage.percent))
          Text(
            if (usage.windowActive) stringResource(R.string.common_sliding_window_active)
            else stringResource(R.string.common_sliding_window_inactive),
            style = MaterialTheme.typography.bodySmall,
            color = muted,
          )
          Text(stringResource(R.string.common_chat_memory_summary_header), style = MaterialTheme.typography.titleSmall)
          Text(
            if (summary.isBlank()) stringResource(R.string.common_nothing_to_summarize) else summary,
            style = MaterialTheme.typography.bodySmall,
          )
          Text(stringResource(R.string.common_memory_retrieval_header), style = MaterialTheme.typography.titleSmall)
          Text(
            viewModel.lastMemoryTrace.ifBlank { stringResource(R.string.common_no_memory_retrieval) },
            style = MaterialTheme.typography.bodySmall,
            color = muted,
          )
          Text(stringResource(R.string.common_character_instruction_header), style = MaterialTheme.typography.titleSmall)
          Text(
            viewModel.currentSystemPrompt.value.ifBlank { stringResource(R.string.common_empty_parentheses) },
            style = MaterialTheme.typography.bodySmall,
          )
        }
      },
    )
  }

  Column(
    modifier =
      Modifier.fillMaxWidth().clickable { showInfo = true }
        .padding(horizontal = 16.dp, vertical = 2.dp),
  ) {
    LinearProgressIndicator(
      progress = { usage.fraction },
      modifier = Modifier.fillMaxWidth(),
      color = color,
      trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        if (usage.windowActive) stringResource(R.string.common_context_window_active, usage.maxTokens)
        else stringResource(R.string.common_context_window_usage, usage.maxTokens, usage.percent),
        style = MaterialTheme.typography.labelSmall,
        color = muted,
      )
      Text(
        "~${usage.usedTokens} / ${usage.maxTokens}",
        style = MaterialTheme.typography.labelSmall,
        color = muted,
      )
    }
    if (perf.isNotBlank()) {
      Text(perf, style = MaterialTheme.typography.labelSmall, color = muted)
    }
  }
}
