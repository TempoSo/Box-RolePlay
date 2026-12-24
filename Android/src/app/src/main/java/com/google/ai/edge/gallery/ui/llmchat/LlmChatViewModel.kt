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

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.DEFAULT_MAX_TOKEN
import com.google.ai.edge.gallery.data.characters.ContextWindowPlanner
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.local.ChatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.google.ai.edge.gallery.runtime.runtimeHelper
import com.google.ai.edge.gallery.security.SecurityUtils
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageAudioClip
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageError
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageLoading
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageText
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageThinking
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageType
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageWarning
import com.google.ai.edge.gallery.ui.common.chat.ChatSide
import com.google.ai.edge.gallery.ui.common.chat.ChatViewModel
import com.google.ai.edge.gallery.ui.common.chat.SwipeState
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ToolProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "AGLlmChatViewModel"

// BUG-016: el primer mensaje se encola hasta que el motor esté listo, con un límite para no
// dejar la interfaz esperando indefinidamente si la carga falló.
private const val ESPERA_MODELO_MS = 180_000L

@OptIn(ExperimentalApi::class)
open class LlmChatViewModelBase(protected val context: Context) : ChatViewModel() {
  private val ERROR_CARGA_MODELO: String
    get() = context.getString(R.string.common_model_still_loading)

  // Nexo: Chat persistence — will be injected by Hilt in concrete subclasses
  override lateinit var chatRepository: ChatRepository
  private var currentConversationId: String? = null
  private val conversationMutex = Mutex()

  // ---------------------------------------------------------------------------------------------
  // Roleplay: regenerar, swipes y editar mensajes.
  // ---------------------------------------------------------------------------------------------
  override val supportsMessageTools: Boolean = true

  private val _swipeState = MutableStateFlow(SwipeState())
  override val swipeState: StateFlow<SwipeState> = _swipeState.asStateFlow()

  // Para regenerar con los mismos ajustes del último envío.
  private var lastAllowThinking = false

  /** BUG-003/004: nombres de la escena abierta (vacío = chat 1 a 1 o normal). */
  @Volatile private var currentSceneNames: List<String> = emptyList()

  /** Si la escena abierta admite narrador (para regenerar con la misma restricción). */
  @Volatile private var currentSceneNarrator: Boolean = true

  /** Persona ligada a la escena abierta, si la hay. */
  @Volatile private var currentScenePersonaName: String? = null

  /** Personajes silenciados de la escena abierta. */
  @Volatile private var currentSceneMuted: List<String> = emptyList()

  /** Última restricción de turno aplicada; se reutiliza al regenerar. */
  @Volatile
  private var lastTurnRestriction: com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.TurnRestriction? =
    null

  /**
   * Restricción para regenerar: se reutiliza la del último turno (así el swipe no cambia de
   * personaje). Si no hay ninguna en memoria (app reabierta), se deduce del primer `Nombre:` de la
   * respuesta anterior.
   */
  private fun turnRestrictionFor(
    clue: String? = null,
  ): com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.TurnRestriction? {
    val names = currentSceneNames
    val derived =
      clue?.takeIf { names.isNotEmpty() }?.let {
        com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.restrictionForReply(
          it,
          names,
          narrator = currentSceneNarrator,
          personaName = currentScenePersonaName,
          muted = currentSceneMuted,
        )
      }
    return lastTurnRestriction ?: derived
  }

  override fun refreshMessageTools() {
    val convId = currentConversationId ?: return
    val repo = chatRepository ?: return
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val info = repo.swipeInfo(convId)
        _swipeState.value = if (info == null) SwipeState() else SwipeState(info.first, info.second)
      } catch (e: Exception) {
        Log.e(TAG, "Failed to read swipe info", e)
      }
    }
  }

  /** Índice del último mensaje de texto del usuario en pantalla, o -1. */
  private fun lastUserTextIndex(model: Model): Int =
    (uiState.value.messagesByModel[model.name] ?: emptyList()).indexOfLast {
      it.type == ChatMessageType.TEXT && it.side == ChatSide.USER
    }

  override fun regenerateLast(model: Model, onError: (String) -> Unit) {
    if (uiState.value.inProgress) return
    val messages = uiState.value.messagesByModel[model.name] ?: return
    val userIndex = lastUserTextIndex(model)
    if (userIndex < 0) return // Solo hay saludo: no hay nada que regenerar.
    val userMessage = messages[userIndex] as? ChatMessageText ?: return
    // BUG-003: al regenerar se vuelve a aplicar la restricción del turno (nunca como mensaje).
    val restriction =
      turnRestrictionFor(
        (messages.drop(userIndex + 1).lastOrNull { it is ChatMessageText && it.side == ChatSide.AGENT } as? ChatMessageText)
          ?.content
      )
    // Quita todo lo que vino después del último mensaje del usuario (respuesta, pensamiento, errores).
    while ((uiState.value.messagesByModel[model.name]?.size ?: 0) > userIndex + 1) {
      removeLastMessage(model = model)
    }
    // El motor debe volver a verse "desde el principio del turno": se invalida su estado.
    liteRtWindows.remove(model.name)
    generateResponse(
      model = model,
      input = userMessage.content,
      onError = onError,
      allowThinking = lastAllowThinking,
      persistInput = false,
      regenerate = true,
      promptSuffix = restriction?.instruction,
      sceneRestriction = restriction,
    )
  }

  /**
   * «Continuar»: recorta el final de la última respuesta del modelo y le pide que siga desde ahí.
   * El recorte se guarda en la conversación y la continuación entra como mensaje nuevo del modelo;
   * la instrucción para seguir no se muestra ni se persiste (persistInput = false).
   */
  override fun continueLast(model: Model, onError: (String) -> Unit) {
    if (uiState.value.inProgress) return
    val messages = uiState.value.messagesByModel[model.name] ?: return
    val index = messages.indexOfLast { it.type == ChatMessageType.TEXT && it.side == ChatSide.AGENT }
    val last = messages.getOrNull(index) as? ChatMessageText ?: return
    val truncated =
      com.google.ai.edge.gallery.data.characters.Continuation.cutForContinuation(last.content)
    if (truncated == null) {
      onError(context.getString(R.string.common_response_too_short_to_continue))
      return
    }
    replaceMessage(
      model = model,
      index = index,
      message =
        ChatMessageText(
          content = truncated,
          side = last.side,
          latencyMs = last.latencyMs,
          isMarkdown = last.isMarkdown,
          llmBenchmarkResult = last.llmBenchmarkResult,
          accelerator = last.accelerator,
          hideSenderLabel = last.hideSenderLabel,
          data = last.data,
        ),
    )
    // Que al reabrir el chat no reaparezca el texto completo que acabamos de recortar.
    val convId = currentConversationId
    val repo = chatRepository
    if (convId != null && repo != null) {
      val position =
        messages.subList(0, index).count {
          it.type == ChatMessageType.TEXT && it.side != ChatSide.SYSTEM
        }
      viewModelScope.launch(Dispatchers.IO) {
        runCatching {
          conversationMutex.withLock { repo.editMessageAt(convId, position, "assistant", truncated) }
        }
      }
    }
    // GGUF rearma el historial desde pantalla; LiteRT necesita invalidar su ventana.
    liteRtWindows.remove(model.name)
    generateResponse(
      model = model,
      input = "Continúa exactamente donde se cortó el mensaje anterior, sin repetir lo ya escrito.",
      onError = onError,
      allowThinking = lastAllowThinking,
      persistInput = false,
      regenerate = false,
      promptSuffix = lastTurnRestriction?.instruction,
      sceneRestriction = lastTurnRestriction,
    )
  }

  override fun swipeLast(model: Model, delta: Int, onError: (String) -> Unit) {
    if (uiState.value.inProgress) return
    val state = _swipeState.value
    // Pasar de la última versión hacia la derecha genera una nueva.
    if (delta > 0 && state.index >= state.count - 1) {
      regenerateLast(model, onError)
      return
    }
    if (delta < 0 && state.index <= 0) return
    val convId = currentConversationId ?: return
    val repo = chatRepository ?: return
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val updated = conversationMutex.withLock { repo.moveSwipe(convId, delta) } ?: return@launch
        val messages = uiState.value.messagesByModel[model.name] ?: return@launch
        val index = messages.indexOfLast { it.type == ChatMessageType.TEXT && it.side != ChatSide.SYSTEM }
        val old = messages.getOrNull(index) as? ChatMessageText ?: return@launch
        if (old.side != ChatSide.AGENT) return@launch
        replaceMessage(
          model = model,
          index = index,
          message =
            ChatMessageText(
              content = updated.content,
              side = ChatSide.AGENT,
              latencyMs = updated.latencyMs.toFloat(),
              accelerator = old.accelerator,
              isMarkdown = old.isMarkdown,
              hideSenderLabel = old.hideSenderLabel,
            ),
        )
        liteRtWindows.remove(model.name)
        refreshMessageTools()
      } catch (e: Exception) {
        Log.e(TAG, "Failed to swipe", e)
      }
    }
  }

  override fun editMessage(model: Model, message: ChatMessageText, newText: String) {
    val text = newText.trim()
    if (text.isEmpty() || text == message.content || uiState.value.inProgress) return
    val messages = uiState.value.messagesByModel[model.name] ?: return
    val index = messages.indexOf(message)
    if (index < 0) return
    // Posición entre los mensajes de usuario/asistente, para encontrar el mismo en la base de datos.
    val position =
      messages.subList(0, index).count { it.type == ChatMessageType.TEXT && it.side != ChatSide.SYSTEM }
    replaceMessage(
      model = model,
      index = index,
      message =
        ChatMessageText(
          content = text,
          side = message.side,
          latencyMs = message.latencyMs,
          accelerator = message.accelerator,
          isMarkdown = message.isMarkdown,
          hideSenderLabel = message.hideSenderLabel,
        ),
    )
    // Para GGUF el historial se rearma desde la pantalla en cada turno; LiteRT necesita invalidar.
    liteRtWindows.remove(model.name)
    val convId = currentConversationId ?: return
    val repo = chatRepository ?: return
    val role = if (message.side == ChatSide.USER) "user" else "assistant"
    viewModelScope.launch(Dispatchers.IO) {
      try {
        conversationMutex.withLock { repo.editMessageAt(convId, position, role, text) }
        refreshMessageTools()
      } catch (e: Exception) {
        Log.e(TAG, "Failed to persist edited message", e)
      }
    }
  }

  /**
   * Borra un mensaje y todo lo que vino después (incluida la respuesta del modelo), para poder
   * reeditar el turno desde ahí. Se quita primero de pantalla y luego de la conversación guardada.
   */
  override fun deleteMessage(model: Model, message: ChatMessageText, onError: (String) -> Unit) {
    if (uiState.value.inProgress) return
    val messages = uiState.value.messagesByModel[model.name] ?: return
    val index = messages.indexOf(message)
    if (index < 0) return
    val position =
      messages.subList(0, index).count { it.type == ChatMessageType.TEXT && it.side != ChatSide.SYSTEM }
    while ((uiState.value.messagesByModel[model.name]?.size ?: 0) > index) removeLastMessage(model)
    // El motor debe reconstruir el historial desde el punto en que se borró el turno.
    liteRtWindows.remove(model.name)
    refreshMessageTools()
    val convId = currentConversationId ?: return
    val repo = chatRepository ?: return
    viewModelScope.launch(Dispatchers.IO) {
      try {
        conversationMutex.withLock { repo.deleteMessagesFrom(convId, position) }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to delete messages", e)
        onError(context.getString(R.string.common_delete_message_failed, e.message ?: e.javaClass.simpleName))
      }
    }
  }

  // true si el chat abierto es de un personaje de Roleplay.
  private var isRoleplayChat = false

  // Lorebook del personaje (entradas activadas por palabras clave) y cuántas se permiten por mensaje.
  @Volatile private var loreEntries: List<com.google.ai.edge.gallery.data.characters.LoreEntry> = emptyList()
  private var loreMaxEntries = 3

  // Memoria a largo plazo: se recupera por turno, igual que el lorebook. El bloque se conserva
  // mientras no cambie su firma para no invalidar la caché de prefijo de llama.cpp.
  var memoryRepository: com.google.ai.edge.gallery.data.characters.MemoryRepository? = null
  @Volatile private var memoryCharacterId = ""
  @Volatile private var memoryCharacterName = ""
  @Volatile private var memoryConversationId = ""
  @Volatile private var memorySettings = com.google.ai.edge.gallery.data.characters.MemoryInjectionSettings()
  @Volatile private var memoryBlock = ""
  @Volatile private var memorySignature = ""
  @Volatile var lastMemoryTrace: String = ""
    private set

  fun setRoleplayChat(
    value: Boolean,
    characterId: String = "",
    loreMaxEntries: Int = 3,
    characterName: String = "",
    memorySettings: com.google.ai.edge.gallery.data.characters.MemoryInjectionSettings =
      com.google.ai.edge.gallery.data.characters.MemoryInjectionSettings(),
  ) {
    isRoleplayChat = value
    com.google.ai.edge.gallery.tts.TtsManager.currentCharacterId = if (value) characterId else ""
    this.loreMaxEntries = loreMaxEntries
    loreEntries = emptyList()
    memoryCharacterId = if (value) characterId else ""
    memoryCharacterName = if (value) characterName else ""
    this.memorySettings = memorySettings
    memoryBlock = ""
    memorySignature = ""
    lastMemoryTrace = ""
    if (value && characterId.isNotBlank()) {
      viewModelScope.launch(Dispatchers.IO) {
        try {
          loreEntries =
            com.google.ai.edge.gallery.data.characters.LorebookMatcher.parse(
              chatRepository.getCharacterBookJson(characterId)
            )
        } catch (e: Exception) {
          Log.e(TAG, "Failed to load lorebook", e)
        }
      }
    }
  }

  private val _currentSystemPrompt = MutableStateFlow("")
  val currentSystemPrompt: StateFlow<String> = _currentSystemPrompt.asStateFlow()

  fun setCurrentSystemPrompt(prompt: String) {
    _currentSystemPrompt.value = prompt
  }

  fun updateSystemPrompt(prompt: String) {
    _currentSystemPrompt.value = prompt
    val convId = currentConversationId ?: return
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val conv = chatRepository.getConversationById(convId) ?: return@launch
        chatRepository.updateConversation(conv.copy(systemPrompt = prompt))
      } catch (e: Exception) {
        Log.e(TAG, "Failed to persist system prompt", e)
      }
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Roleplay: prompt de sistema, historial y ventana deslizante de contexto.
  // Nexo guardaba el prompt de sistema pero no se lo pasaba al modelo; aquí se aplica antes de cada
  // respuesta. La ventana (como la de Layla) borra los mensajes más viejos cuando el contexto se
  // llena, para que el chat pueda seguir "infinito".
  // ---------------------------------------------------------------------------------------------

  /** Estado de la ventana de LiteRT para un modelo: qué ve el motor ahora mismo. */
  private class LiteRtWindowState(
    val instance: Any,
    val prompt: String,
    val dropped: Int,
    val previousSize: Int,
    /** Mensajes que añadió el último turno: 2 con mensaje de usuario, 1 sin él (escenas). */
    val expectedDelta: Int,
  )

  private val liteRtWindows = mutableMapOf<String, LiteRtWindowState>()

  /**
   * Modelos cuyo turno actual se detuvo a mano. Solo sirve para que el diagnóstico de LiteRT
   * distinga una cancelación de un final natural; `LlmChatModelHelper.consumeCancelled` lleva su
   * propio registro para recrear la conversación.
   */
  private val cancelledByUser = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

  /**
   * Turno vigente por modelo: un watchdog o callback de una generación ya interrumpida no debe
   * cortar ni modificar la respuesta nueva que se lanzó justo después.
   */
  private val callTurns = com.google.ai.edge.gallery.data.characters.CallTurnTracker()

  /** Contador de rendimiento del último turno ("" = aún sin datos), mostrado sobre la entrada. */
  private val _perfLine = MutableStateFlow("")
  val perfLine: StateFlow<String> = _perfLine.asStateFlow()

  private fun formatPerf(
    isGguf: Boolean,
    ttftMs: Long,
    chunks: Int,
    genMs: Long,
    totalMs: Long,
  ): String {
    val st = if (isGguf) com.google.ai.edge.gallery.data.characters.LastEnginePerf.stats else null
    return if (st != null && st.generatedTokens > 0) {
      context.getString(
        R.string.common_perf_gguf,
        st.generationTokensPerSecond,
        st.promptTokensPerSecond,
        st.promptTokens,
        st.generatedTokens,
        totalMs / 1000f,
      )
    } else if (!isGguf && com.google.ai.edge.gallery.data.characters.LiteRtPerf.kvTokens > 0) {
      // Métrica del propio motor LiteRT: no comparable con GGUF (BUG-019), pero dice si el
      // historial se releyó (prefilling alto) o si se reutilizó la caché KV de la conversación.
      val perf = com.google.ai.edge.gallery.data.characters.LiteRtPerf
      context.getString(
        R.string.common_perf_litert,
        perf.prefillTokens,
        perf.kvTokens,
        perf.timeToFirstTokenSeconds,
      )
    } else if (chunks > 0 && genMs > 0) {
      context.getString(R.string.common_perf_frag, chunks * 1000f / genMs, ttftMs / 1000f, totalMs / 1000f)
    } else ""
  }

  /** GGUF: cuántos mensajes (tras el saludo) ya salieron de la ventana de la app, y el tamaño visto. */
  private class GgufWindowState(val dropped: Int, val previousSize: Int)

  private val ggufWindows = mutableMapOf<String, GgufWindowState>()

  /** Resumen de lo ya borrado de la ventana (memoria larga), para el panel "Información del chat". */
  @Volatile var lastMemorySummary: String = ""
    private set

  private fun summaryBudget(maxTokens: Int) = (maxTokens * 0.12f).toInt().coerceIn(0, 600)

  private fun buildSummary(previous: List<ChatMessageText>, keep: Int, dropped: Int, maxTokens: Int): String {
    if (dropped <= 0) return ""
    val gone = previous.drop(keep).take(dropped).map { (it.side == ChatSide.USER) to it.content }
    return com.google.ai.edge.gallery.data.characters.MemorySummarizer.summarize(gone, summaryBudget(maxTokens))
  }

  /** Uso real del contexto (lo que el motor ve ahora), para el indicador de la pantalla. */
  fun contextUsage(model: Model): com.google.ai.edge.gallery.data.characters.ContextUsage {
    val texts =
      (uiState.value.messagesByModel[model.name] ?: emptyList())
        .filter { it.type == ChatMessageType.TEXT && it.side != ChatSide.SYSTEM }
        .filterIsInstance<ChatMessageText>()
    val keep = if (texts.firstOrNull()?.side == ChatSide.AGENT) 1 else 0
    val maxTokens =
      model.getIntConfigValue(key = ConfigKeys.MAX_TOKENS, defaultValue = DEFAULT_MAX_TOKEN)
    return com.google.ai.edge.gallery.data.characters.ContextUsage.compute(
      promptText =
        if (com.google.ai.edge.gallery.tts.TtsManager.callMode)
          com.google.ai.edge.gallery.data.characters.CallMode.appendTo(_currentSystemPrompt.value)
        else _currentSystemPrompt.value,
      texts = texts.map { it.content },
      keep = keep,
      dropped = liteRtWindows[model.name]?.dropped ?: ggufWindows[model.name]?.dropped ?: 0,
      maxTokens = maxTokens,
    )
  }

  private fun allTexts(model: Model): List<ChatMessageText> =
    (uiState.value.messagesByModel[model.name] ?: emptyList())
      .filter { it.type == ChatMessageType.TEXT && it.side != ChatSide.SYSTEM }
      .filterIsInstance<ChatMessageText>()

  /**
   * BUG-033: mensajes del usuario guardados solo como contexto (sin respuesta) y todavía sin enviar
   * al motor: los USER consecutivos del final de la conversación.
   */
  private fun trailingUserTexts(model: Model): List<ChatMessageText> =
    allTexts(model).takeLastWhile { it.side == ChatSide.USER }

  /**
   * Mensajes de texto anteriores al que se envía ahora. Normalmente se quita el último mensaje del
   * usuario (es el que se envía); si el turno va sin texto (Aleatorio / hablante forzado), se quitan
   * los [contextTail] mensajes de contexto, que viajan dentro del propio turno.
   */
  private fun previousTexts(model: Model, contextTail: Int = 0): List<ChatMessageText> {
    val texts = allTexts(model)
    if (contextTail > 0) return texts.dropLast(contextTail)
    return if (texts.lastOrNull()?.side == ChatSide.USER) texts.dropLast(1) else texts
  }

  /** BUG-033: guarda un mensaje del usuario como contexto de la escena; el modelo no responde. */
  fun saveContextMessage(model: Model, content: String) {
    persistUserMessage(model, content)
  }

  private suspend fun applySystemPromptIfNeeded(
    model: Model,
    input: String,
    contextTail: Int = 0,
    /** Mensajes que el turno añadirá al historial; evita resetear turnos sin mensaje de usuario. */
    expectedDelta: Int = 2,
    /** Modo llamada: añade el contrato de voz al final del system prompt (sin persistirlo). */
    callMode: Boolean = false,
  ) {
    val helper = model.runtimeHelper
    // Los chats antiguos tenían los recuerdos congelados en el system prompt; se quitan para no
    // duplicarlos ahora que se inyectan por turno.
    val basePrompt =
      com.google.ai.edge.gallery.data.characters.CallMode.appendTo(
        com.google.ai.edge.gallery.data.characters.MemoryRetriever.quitaBloqueAntiguo(
          _currentSystemPrompt.value
        ),
        callMode = callMode,
      )
    try {
      val previous = previousTexts(model, contextTail)
      val retriever = com.google.ai.edge.gallery.data.characters.MemoryRetriever
      val repo = memoryRepository
      val bloqueMemoria =
        if (isRoleplayChat && memorySettings.enabled && memoryCharacterId.isNotBlank() && repo != null) {
          try {
            val consulta = (previous.takeLast(2).map { it.content } + input).joinToString("\n")
            // El grafo solo afina la selección: no se mete en el prompt, así que la firma/caché
            // de prefijo sigue dependiendo únicamente de los recuerdos elegidos y del día.
            val (memorias, boosts) =
              withContext(Dispatchers.IO) {
                repo.getForRetrieval(memoryCharacterId) to repo.graphBoosts(memoryCharacterId, consulta)
              }
            // Notas puente: las 2 más recientes sobreviven a absorber y dan continuidad al chat.
            val notas =
              if (::chatRepository.isInitialized && memoryCharacterId.isNotBlank()) {
                chatRepository.recentRawMemories(memoryCharacterId)
              } else emptyList()
            val resultado =
              retriever.seleccionar(
                memorias = memorias,
                nombrePersonaje = memoryCharacterName,
                textoConsulta = consulta,
                now = System.currentTimeMillis(),
                conversacionActual = memoryConversationId,
                ajustes = memorySettings,
                notasRecientes = notas,
                boostsPorId = boosts,
              )
            // Solo se reescribe el bloque si cambian los recuerdos elegidos o el día.
            if (resultado.firma != memorySignature) {
              memoryBlock = resultado.bloque
              memorySignature = resultado.firma
            }
            lastMemoryTrace = resultado.traza
            Log.d(TAG, resultado.traza)
            if (resultado.ids.isNotEmpty()) {
              withContext(Dispatchers.IO) { repo.bumpAccess(resultado.ids, System.currentTimeMillis()) }
            }
            memoryBlock
          } catch (e: Exception) {
            Log.e(TAG, "Fallo al recuperar memoria de largo plazo", e)
            ""
          }
        } else ""

      val promptConMemoria =
        if (bloqueMemoria.isBlank()) basePrompt
        else retriever.injectIntoPrompt(basePrompt, bloqueMemoria)
      // Lorebook: canon del autor, por encima de la memoria aprendida y también por turno.
      val prompt =
        if (isRoleplayChat && loreEntries.isNotEmpty()) {
          com.google.ai.edge.gallery.data.characters.LorebookMatcher.applyToPrompt(
            prompt = promptConMemoria,
            entries = loreEntries,
            scanTexts = previous.takeLast(3).map { it.content } + input,
            maxEntries = loreMaxEntries,
          )
        } else promptConMemoria

      // GGUF (llama.cpp): el historial nativo se deja igual al de la pantalla; la ventana
      // deslizante y la caché de prefijo trabajan dentro del motor nativo.
      if (helper is com.google.ai.edge.gallery.runtime.LlamaCppModelHelper) {
        // Memoria larga: la app decide qué mensajes salen de la ventana y los resume en el prompt.
        val ctx =
          helper.contextSizeOf(model)
            ?: model.getIntConfigValue(key = ConfigKeys.MAX_TOKENS, defaultValue = DEFAULT_MAX_TOKEN)
        val gKeep = if (previous.firstOrNull()?.side == ChatSide.AGENT) 1 else 0
        val st = ggufWindows[model.name]
        var gDropped = if (st != null && previous.size >= st.previousSize) st.dropped else 0
        val reserve = if (gDropped > 0) summaryBudget(ctx) else 0
        fun plan(extraReserve: Int): Int =
          ContextWindowPlanner.planDrop(
            systemTokens = ContextWindowPlanner.estimateTokens(prompt) + extraReserve,
            history = (previous.take(gKeep) + previous.drop(gKeep + gDropped)).map { it.content },
            inputTokens = ContextWindowPlanner.estimateTokens(input),
            keep = gKeep,
            maxTokens = ctx,
          )
        var extra = plan(reserve)
        if (extra > 0 && reserve == 0) extra = plan(summaryBudget(ctx))
        gDropped += extra
        ggufWindows[model.name] = GgufWindowState(gDropped, previous.size)
        val summary = buildSummary(previous, gKeep, gDropped, ctx)
        lastMemorySummary = summary
        val window = previous.take(gKeep) + previous.drop(gKeep + gDropped)
        val history =
          window.map { (if (it.side == ChatSide.USER) "user" else "assistant") to it.content }
        // El muestreo de Roleplay solo vale en chats de personaje; los normales usan el del modelo.
        if (isRoleplayChat) helper.refreshSampler(model) else helper.resetSampler(model)
        helper.seedConversation(
          model,
          com.google.ai.edge.gallery.data.characters.MemorySummarizer.withSummary(prompt, summary),
          history,
        )
        return
      }

      // LiteRT-LM: la conversación vive dentro del motor y no se puede recortar, así que cuando
      // se llena se reinicia con el prompt del personaje + los mensajes más recientes.
      if (helper !is LlmChatModelHelper) return
      val instance = model.instance ?: return
      val maxTokens =
        model.getIntConfigValue(key = ConfigKeys.MAX_TOKENS, defaultValue = DEFAULT_MAX_TOKEN)

      val previousState = liteRtWindows[model.name]
      val sync = LiteRtSessionSync
      // I-6: si el turno anterior se detuvo a mano, la conversación de LiteRT quedó inservible
      // (devolvía vacíos en ~0 ms). Se consume aquí, una sola vez, antes de decidir el reset.
      val cancelled = helper.consumeCancelled(model)
      // Primera pasada sin el recorte de ventana: sabemos cuánto se descartó sólo si el motor
      // seguía en sincronía con la pantalla.
      val baseReason =
        sync.reason(
          previous =
            previousState?.let {
              LiteRtSessionSync.State(
                instance = it.instance,
                prompt = it.prompt,
                previousSize = it.previousSize,
                expectedDelta = it.expectedDelta,
                dropped = it.dropped,
              )
            },
          instance = instance,
          prompt = prompt,
          previousSize = previous.size,
          cancelled = cancelled,
          extraDrop = 0,
          hasPromptOrHistory = prompt.isNotBlank() || previous.isNotEmpty(),
        )
      val inSync = baseReason == LiteRtSessionSync.Reason.NONE
      // Un chat nuevo sin prompt no tiene nada que sembrar (`reason` devuelve NONE), así que
      // `previousState` puede ser null. Antes se hacía `previousState!!` y el NPE se tragaba el
      // guardado de `liteRtWindows`: el turno siguiente creía que era el primero y recreaba la
      // conversación con FIRST_TURN aunque no hiciera falta.
      val alreadyDropped = if (inSync) previousState?.dropped ?: 0 else 0

      // El saludo del personaje (primer mensaje del asistente) nunca se borra.
      val keep = if (previous.firstOrNull()?.side == ChatSide.AGENT) 1 else 0
      val visible = previous.take(keep) + previous.drop(keep + alreadyDropped)
      val extraDrop =
        ContextWindowPlanner.planDrop(
          systemTokens =
            ContextWindowPlanner.estimateTokens(prompt) +
              (if (alreadyDropped > 0) summaryBudget(maxTokens) else 0),
          history = visible.map { it.content },
          inputTokens = ContextWindowPlanner.estimateTokens(input),
          keep = keep,
          maxTokens = maxTokens,
        )
      val dropped = alreadyDropped + extraDrop
      val summary = buildSummary(previous, keep, dropped, maxTokens)
      lastMemorySummary = summary
      val reason =
        if (extraDrop > 0) LiteRtSessionSync.Reason.WINDOW_DROP else baseReason
      com.google.ai.edge.gallery.data.characters.LiteRtPerf.lastResetReason =
        if (reason == LiteRtSessionSync.Reason.NONE) "" else reason.name
      if (reason != LiteRtSessionSync.Reason.NONE) {
        Log.i(
          TAG,
          "LiteRT '${model.name}': se recrea la conversación (motivo=$reason, " +
            "historial=${previous.size}, prompt=${prompt.length} chars, descartes=$dropped)",
        )
      }

      if (reason != LiteRtSessionSync.Reason.NONE) {
        val window = previous.take(keep) + previous.drop(keep + dropped)
        helper.resetConversationWithHistory(
          model = model,
          supportImage = model.llmSupportImage,
          supportAudio = model.llmSupportAudio,
          systemInstruction =
            com.google.ai.edge.gallery.data.characters.MemorySummarizer.withSummary(prompt, summary)
              .let { if (it.isBlank()) null else Contents.of(it) },
          history = window.map { (if (it.side == ChatSide.USER) "user" else "assistant") to it.content },
        )
        if (extraDrop > 0) {
          Log.d(TAG, "Context window: dropped $extraDrop old messages (total dropped $dropped)")
        }
      }
      liteRtWindows[model.name] =
        LiteRtWindowState(
          instance = instance,
          prompt = prompt,
          dropped = dropped,
          previousSize = previous.size,
          expectedDelta = expectedDelta.coerceAtLeast(0),
        )
    } catch (e: Exception) {
      Log.e(TAG, "Failed to prepare the conversation", e)
    }
  }

  suspend fun sceneMemberNames(conversationId: String): List<String> {
    val names = chatRepository.sceneMemberNames(conversationId)
    currentSceneNames = names
    // Primero se reenlaza/reescribe el prompt (si hace falta) y después se lee la persona.
    chatRepository.rebuildScenePrompt(conversationId)?.let { prompt -> _currentSystemPrompt.value = prompt }
    val options = chatRepository.sceneOptions(conversationId)
    currentSceneNarrator = options?.narrator ?: true
    currentScenePersonaName = chatRepository.scenePersona(conversationId)?.name
    currentSceneMuted = chatRepository.sceneMutedNames(conversationId)
    return names
  }

  /** Opciones de la escena abierta (narrador, persona, respuesta al usuario); null si no es una escena. */
  suspend fun sceneOptions(conversationId: String) = chatRepository.sceneOptions(conversationId)

  /** Persona ligada a la escena, o null si la escena no usa persona. */
  suspend fun scenePersona(conversationId: String): com.google.ai.edge.gallery.data.local.entities.UserPersona? =
    chatRepository.scenePersona(conversationId)

  /** Nombres de los personajes silenciados de la escena. */
  suspend fun sceneMutedNames(conversationId: String): List<String> =
    chatRepository.sceneMutedNames(conversationId)

  /** Charlatanería por nombre de personaje (0-100); los que no aparecen usan 50. */
  suspend fun sceneTalkativeness(conversationId: String): Map<String, Int> =
    chatRepository.sceneTalkativeness(conversationId)

  /** Idioma efectivo de la escena (auto resuelto por el último mensaje, el prompt o el dispositivo). */
  suspend fun sceneLanguage(conversationId: String): String =
    chatRepository.sceneLanguage(conversationId)

  suspend fun getConversationById(conversationId: String) =
    chatRepository.getConversationById(conversationId)

  /**
   * Nexo: Set the current conversation ID for continuing an existing conversation
   */
  fun setCurrentConversationId(conversationId: String) {
    currentConversationId = conversationId
    // Se usa para no recuperar como "recuerdo" lo que acaba de pasar en este mismo chat.
    memoryConversationId = conversationId
  }

  /**
   * Nexo: Look up the most recent conversation for a model (for auto-resume).
   */
  suspend fun getLatestConversationForModel(modelName: String): com.google.ai.edge.gallery.data.local.entities.Conversation? {
    return try {
      chatRepository.getLatestConversationForModel(modelName)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to get latest conversation for model", e)
      null
    }
  }

  /**
   * Nexo: Load conversation history for continuing a conversation
   */
  suspend fun loadConversationHistory(conversationId: String): List<com.google.ai.edge.gallery.data.local.entities.Message>? {
    val repo = chatRepository ?: return null
    return try {
      repo.getMessagesSync(conversationId)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to load conversation history", e)
      null
    }
  }

  /**
   * Nexo: Persist a user message to the encrypted database.
   */
  private fun persistUserMessage(model: Model, content: String) {
    val repo = chatRepository ?: return
    Log.d(TAG, "Attempting to persist user message for model: ${model.name}")
    viewModelScope.launch(Dispatchers.IO) {
      try {
        // Use Mutex to ensure thread-safe conversation creation
        conversationMutex.withLock {
          // Get or create conversation ID
          val convId = if (currentConversationId == null) {
            Log.d(TAG, "Creating new conversation for model: ${model.name}")
            val conv = repo.createConversation(
              title = content.take(50),
              taskType = "llm_chat",
              modelName = model.name,
              systemPrompt = _currentSystemPrompt.value,
            )
            currentConversationId = conv.id
            Log.d(TAG, "Created conversation with ID: ${conv.id}")
            conv.id
          } else {
            currentConversationId!!
          }
          
          // Now save the message with the guaranteed conversation ID
          try {
            repo.saveMessage(
              conversationId = convId,
              role = "user",
              content = SecurityUtils.sanitizePrompt(content),
            )
            Log.d(TAG, "Successfully persisted user message to conversation: $convId")
          } catch (fkException: android.database.sqlite.SQLiteConstraintException) {
            Log.w(TAG, "Foreign key constraint failed, conversation might not be committed yet. Retrying...", fkException)
            // Retry after a short delay to ensure conversation is committed
            kotlinx.coroutines.delay(100)
            repo.saveMessage(
              conversationId = convId,
              role = "user",
              content = SecurityUtils.sanitizePrompt(content),
            )
            Log.d(TAG, "Successfully persisted user message to conversation on retry: $convId")
          }
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to persist user message", e)
      }
    }
  }

  /**
   * Nexo: Persist an assistant response to the encrypted database.
   */
  private fun persistAssistantMessage(
    model: Model,
    content: String,
    latencyMs: Long = 0,
    asSwipe: Boolean = false,
  ) {
    val repo = chatRepository ?: return
    Log.d(TAG, "Attempting to persist assistant message for model: ${model.name}")
    viewModelScope.launch(Dispatchers.IO) {
      try {
        // Use Mutex to ensure thread-safe message saving
        conversationMutex.withLock {
          val convId = currentConversationId
          if (convId == null) {
            Log.w(TAG, "No conversation ID available for assistant message, skipping persistence")
            return@withLock
          }
          
          if (asSwipe) {
            // Regeneración: la respuesta nueva es otra versión de la última respuesta guardada.
            if (repo.addSwipe(convId, content, latencyMs) != null) {
              refreshMessageTools()
              return@withLock
            }
          }

          try {
            repo.saveMessage(
              conversationId = convId,
              role = "assistant",
              content = content,
              latencyMs = latencyMs,
            )
            refreshMessageTools()
            // Memoria automática (sin modelo, instantánea): solo chats con personaje.
            if (isRoleplayChat) runCatching { repo.captureAutoMemory(convId) }
            Log.d(TAG, "Successfully persisted assistant message to conversation: $convId")
          } catch (fkException: android.database.sqlite.SQLiteConstraintException) {
            Log.w(TAG, "Foreign key constraint failed for assistant message, conversation might not be committed yet. Retrying...", fkException)
            // Retry after a short delay to ensure conversation is committed
            kotlinx.coroutines.delay(100)
            repo.saveMessage(
              conversationId = convId,
              role = "assistant",
              content = content,
              latencyMs = latencyMs,
            )
            Log.d(TAG, "Successfully persisted assistant message to conversation on retry: $convId")
          }
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to persist assistant message", e)
      }
    }
  }

  fun generateResponse(
    model: Model,
    input: String,
    images: List<Bitmap> = listOf(),
    audioMessages: List<ChatMessageAudioClip> = listOf(),
    onFirstToken: (Model) -> Unit = {},
    onDone: () -> Unit = {},
    // Texto final de la respuesta (para el encadenado automático de escenas).
    onAssistantReply: (String) -> Unit = {},
    onError: (String) -> Unit,
    allowThinking: Boolean = false,
    // Regenerar: el mensaje del usuario ya existe (no se guarda otra vez) y la respuesta es un swipe.
    persistInput: Boolean = true,
    regenerate: Boolean = false,
    // BUG-003: instrucción oculta del turno de escena. Se concatena al prompt del motor y no crea
    // mensaje ni se persiste. Si [input] viene vacío (botón "Aleatorio"), es lo único que se envía.
    promptSuffix: String? = null,
    // BUG-004: filtro defensivo de hablantes no permitidos en la respuesta de una escena.
    sceneRestriction: com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.TurnRestriction? = null,
    // BUG-016: si tras unos segundos el motor no está listo, se pide una (re)inicialización al
    // llamador (la pantalla, que tiene contexto y ModelManagerViewModel). Sin esto, un estado
    // "INITIALIZED" obsoleto o un motor liberado hacían esperar 180 s y fallar el envío.
    onModelStuck: (() -> Unit)? = null,
    // App de visión: tope de tokens solo para este turno (por defecto 256, como Layla). En GGUF
    // viaja como "max_response_tokens"; el motor lo restaura al terminar.
    maxResponseTokens: Int? = null,
  ) {
    // Invalida watchdogs/callbacks del turno anterior antes de arrancar este.
    val turnId = callTurns.begin(model.name)
    // BUG-033: un turno sin texto (Aleatorio / hablante forzado) lleva dentro los mensajes que el
    // usuario escribió como contexto y que el motor aún no ha visto.
    val contextTail = if (input.isBlank() && !promptSuffix.isNullOrBlank()) trailingUserTexts(model) else emptyList()
    // Modo llamada (pro): snapshot del turno. Aplica prompt de voz, tope de tokens y guardarraíles
    // aunque el usuario silencie la voz (voiceMode=false) mientras la pantalla de llamada siga abierta.
    val callMode = com.google.ai.edge.gallery.tts.TtsManager.callMode
    val effectiveMaxResponseTokens =
      when {
        maxResponseTokens != null && maxResponseTokens > 0 -> maxResponseTokens
        callMode -> com.google.ai.edge.gallery.data.characters.CallMode.MAX_RESPONSE_TOKENS
        else -> null
      }
    val engineInput =
      com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.engineInput(
        input = input,
        suffix = promptSuffix,
        contextTail = contextTail.map { it.content },
      )
    // Se recuerda el turno para que regenerar/swipe mantenga el mismo hablante (BUG-004).
    lastTurnRestriction = sceneRestriction
    val accelerator = model.getStringConfigValue(key = ConfigKeys.ACCELERATOR, defaultValue = "")
    lastAllowThinking = allowThinking
    // Si la voz sigue leyendo la respuesta anterior, se corta al enviar o regenerar.
    com.google.ai.edge.gallery.tts.TtsManager.stop()
    cancelledByUser.remove(model.name)
    viewModelScope.launch(Dispatchers.Default) {
      setInProgress(true)
      setPreparing(true)

      // Nexo: Persist user message to encrypted DB
      if (persistInput && input.isNotEmpty()) {
        persistUserMessage(model, input)
      }
      if (!callTurns.isCurrent(model.name, turnId)) {
        Log.i(TAG, "Turno $turnId ya no es el activo de '${model.name}'; se descarta antes de inferir")
        return@launch
      }

      // Loading. BUG-016: el mensaje queda encolado aquí; la espera al motor y el armado del
      // prompt se hacen justo antes de inferir (ver más abajo).
      addMessage(model = model, message = ChatMessageLoading(accelerator = accelerator))

      // Run inference.
      val audioClips: MutableList<ByteArray> = mutableListOf()
      for (audioMessage in audioMessages) {
        audioClips.add(audioMessage.genByteArrayForWav())
      }

      var firstRun = true
      val start = System.currentTimeMillis()
      var perfFirstAt = 0L
      var perfChunks = 0
      _perfLine.value = context.getString(R.string.common_status_processing)
      // Voz en vivo (opcional): habla frase a frase mientras el modelo sigue escribiendo.
      val liveText = StringBuilder()
      var liveTried = false
      var liveOn = false
      var thinkingLogged = false
      // BUG-004: texto crudo del motor para poder filtrar bloques de otros hablantes sobre el total.
      val rawAssistant = StringBuilder()
      val sceneFilter = sceneRestriction
      var agentBubbleStarted = false
      // Guardarraíles del modo llamada (prompt + código): anti-bucle/límite de caracteres sobre el
      // texto que se iba a dictar y watchdog de stream (si el modelo calla demasiado, se corta).
      val callText = StringBuilder()
      var callStopped = false
      var callTrimPending = false
      var callLoopCut: String? = null
      val callLastActivity = java.util.concurrent.atomic.AtomicLong(0L)
      val callFirstToken = java.util.concurrent.atomic.AtomicBoolean(false)
      val callFinished = java.util.concurrent.atomic.AtomicBoolean(false)
      // BUG-044 (diagnóstico): LiteRT no pasa por LlamaCppEngine, así que se registra aquí. Lo que
      // se guarda es lo que la app le da al motor (historial + mensaje); el formateo interno de
      // LiteRT no se ve desde Kotlin.
      val diagIsGguf = model.runtimeHelper is com.google.ai.edge.gallery.runtime.LlamaCppModelHelper
      val diagPrompt =
        if (!diagIsGguf && com.google.ai.edge.gallery.data.characters.DiagLog.isEnabled()) {
          runCatching {
            buildString {
              previousTexts(model, contextTail.size).forEach { appendLine("<${it.side}> ${it.content}") }
              appendLine("[MENSAJE ACTUAL]"); append(engineInput)
            }
          }.getOrDefault(engineInput)
        } else ""

      try {
        val resultListener: (String, Boolean, String?) -> Unit =
          listener@{ partialResult, done, partialThinkingResult ->
            // Los tokens/el done de un turno interrumpido no deben tocar el turno nuevo.
            if (!callTurns.isCurrent(model.name, turnId)) return@listener
            if (partialResult.startsWith("<ctrl")) {
              // Do nothing. Ignore control tokens.
            } else {
              if (partialResult.isNotEmpty()) {
                if (perfFirstAt == 0L) perfFirstAt = System.currentTimeMillis()
                perfChunks++
              }
              if (callMode) {
                callLastActivity.set(System.currentTimeMillis())
                if (done) callFinished.set(true)
                if (partialResult.isNotEmpty() && partialThinkingResult.isNullOrEmpty()) {
                  callFirstToken.set(true)
                  if (!callStopped) {
                    callText.append(partialResult)
                    val speakFull =
                      if (sceneFilter != null)
                        com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.filterReply(
                          callText.toString(),
                          sceneFilter,
                        )
                      else callText.toString()
                    val loop = com.google.ai.edge.gallery.data.characters.CallGuard.firstLoop(speakFull)
                    // Se espera a que termine la frase en curso antes de cortar por longitud; así
                    // la última frase no queda partida a medias.
                    val overLimit =
                      com.google.ai.edge.gallery.data.characters.CallGuard.shouldCutForLimit(speakFull)
                    if (loop != null || overLimit) {
                      callStopped = true
                      callTrimPending = true
                      callLoopCut =
                        if (sceneFilter == null) {
                          if (loop != null)
                            com.google.ai.edge.gallery.data.characters.CallGuard.trimLoop(speakFull)
                          else
                            com.google.ai.edge.gallery.data.characters.CallGuard.trimToLimit(speakFull)
                        } else {
                          // En escenas el texto visible lleva encabezados y filtro por hablante:
                          // se corta la generación sin reescribir el crudo.
                          null
                        }
                      val motivo =
                        if (loop != null) "bucle «${loop.repeated.take(60)}»"
                        else "límite de ${com.google.ai.edge.gallery.data.characters.CallGuard.MAX_RESPONSE_CHARS} caracteres"
                      Log.i("AGLlamaPerf", "voz: guardarraíl de llamada ($motivo); se corta respuesta y voz")
                      cancelledByUser.add(model.name)
                      com.google.ai.edge.gallery.tts.TtsManager.liveCancel()
                      model.runtimeHelper.stopResponse(model)
                    }
                  }
                }
              }
              if (!callStopped &&
                (isRoleplayChat || com.google.ai.edge.gallery.tts.TtsManager.voiceMode) &&
                partialResult.isNotEmpty() && partialThinkingResult.isNullOrEmpty()) {
                if (!liveTried) {
                  liveTried = true
                  liveOn = com.google.ai.edge.gallery.tts.TtsManager.liveBegin()
                }
                if (liveOn) {
                  liveText.append(partialResult)
                  val speak =
                    if (sceneFilter != null)
                      com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.filterReply(
                        liveText.toString(),
                        sceneFilter,
                      )
                    else liveText.toString()
                  com.google.ai.edge.gallery.tts.TtsManager.liveFeed(speak)
                }
              }
              if (done) {
                val now = System.currentTimeMillis()
                if (!diagIsGguf) {
                  val ttft = if (perfFirstAt > 0) perfFirstAt - start else -1L
                  val stoppedByUser = cancelledByUser.remove(model.name)
                  com.google.ai.edge.gallery.data.characters.DiagLog.record(
                    com.google.ai.edge.gallery.data.characters.DiagRecord(
                      engine = "LiteRT", model = model.name, params = "acelerador=$accelerator",
                      promptLabel = "SOLO PIEZAS: historial + mensaje; LiteRT arma la plantilla por dentro",
                      prompt = diagPrompt, response = rawAssistant.toString() + partialResult,
                      stopReason =
                        if (stoppedByUser) "CANCELADA (el usuario o la app la cortó)"
                        else "terminó la respuesta (LiteRT no informa el motivo)",
                      generatedTokens = perfChunks, generationSeconds = if (perfFirstAt > 0) (now - perfFirstAt) / 1000f else -1f,
                      firstTokenMs = ttft, totalMs = now - start,
                      extra = "los tokens son trozos de texto del streaming, no tokens exactos",
                    ),
                  )
                }
                _perfLine.value =
                  formatPerf(
                    isGguf = model.runtimeHelper is com.google.ai.edge.gallery.runtime.LlamaCppModelHelper,
                    ttftMs = if (perfFirstAt > 0) perfFirstAt - start else 0,
                    chunks = perfChunks,
                    genMs = if (perfFirstAt > 0) now - perfFirstAt else 0,
                    totalMs = now - start,
                  )
              }
              // Remove the last message if it is a "loading" message.
              // This will only be done once.
              val lastMessage = getLastMessage(model = model)
              val wasLoading = lastMessage?.type == ChatMessageType.LOADING
              if (wasLoading) {
                removeLastMessage(model = model)
              }

              val thinkingText = partialThinkingResult
              val isThinking = thinkingText != null && thinkingText.isNotEmpty()
              var currentLastMessage = getLastMessage(model = model)

              // If thinking is enabled, add a thinking message.
              if (isThinking) {
                if (!thinkingLogged) {
                  thinkingLogged = true
                  // La lectura en vivo se salta el pensamiento: se apunta para casar los silencios.
                  android.util.Log.i("AGLlamaPerf", "voz: el modelo piensa; la lectura en vivo espera")
                }
                if (currentLastMessage?.type != ChatMessageType.THINKING) {
                  addMessage(
                    model = model,
                    message =
                      ChatMessageThinking(
                        content = "",
                        inProgress = true,
                        side = ChatSide.AGENT,
                        accelerator = accelerator,
                        hideSenderLabel =
                          currentLastMessage?.type == ChatMessageType.COLLAPSABLE_PROGRESS_PANEL,
                      ),
                  )
                }
                updateLastThinkingMessageContentIncrementally(
                  model = model,
                  partialContent = thinkingText!!,
                )
              } else {
                if (thinkingLogged) {
                  thinkingLogged = false
                  android.util.Log.i("AGLlamaPerf", "voz: fin del pensamiento")
                }
                if (currentLastMessage?.type == ChatMessageType.THINKING) {
                  val thinkingMsg = currentLastMessage as ChatMessageThinking
                  if (thinkingMsg.inProgress) {
                    replaceLastMessage(
                      model = model,
                      message =
                        ChatMessageThinking(
                          content = thinkingMsg.content,
                          inProgress = false,
                          side = thinkingMsg.side,
                          accelerator = thinkingMsg.accelerator,
                          hideSenderLabel = thinkingMsg.hideSenderLabel,
                        ),
                      type = ChatMessageType.THINKING,
                    )
                  }
                }
                currentLastMessage = getLastMessage(model = model)
                // BUG-032: sin mensaje del usuario de por medio (Aleatorio, hablante forzado) la
                // última burbuja puede ser la respuesta anterior: cada turno abre su propia burbuja.
                if (
                  !agentBubbleStarted ||
                    currentLastMessage?.type != ChatMessageType.TEXT ||
                    currentLastMessage.side != ChatSide.AGENT
                ) {
                  agentBubbleStarted = true
                  // Add an empty message that will receive streaming results.
                  addMessage(
                    model = model,
                    message =
                      ChatMessageText(
                        content = "",
                        side = ChatSide.AGENT,
                        accelerator = accelerator,
                        hideSenderLabel =
                          currentLastMessage?.type == ChatMessageType.COLLAPSABLE_PROGRESS_PANEL ||
                            currentLastMessage?.type == ChatMessageType.THINKING,
                      ),
                  )
                }

                // Incrementally update the streamed partial results.
                val latencyMs: Long = if (done) System.currentTimeMillis() - start else -1
                val useCallCut =
                  callMode && callStopped && callTrimPending && callLoopCut != null &&
                    sceneFilter == null && !done
                val skipCallUpdate = callMode && callStopped && !callTrimPending && !done
                if (callTrimPending) callTrimPending = false
                if (useCallCut) {
                  setLastTextMessageContent(
                    model = model,
                    content = callLoopCut!!,
                    latencyMs = latencyMs.toFloat(),
                  )
                } else if (skipCallUpdate) {
                  // La respuesta quedó cortada por el guardarraíl: no se pintan más tokens.
                } else if (sceneFilter != null) {
                  // BUG-004: se guarda el texto crudo y se pinta el filtrado. Como el bloque de un
                  // hablante no permitido desaparece, el mensaje visible puede encoger: se reemplaza
                  // su contenido en vez de concatenar.
                  if (partialResult.isNotEmpty()) rawAssistant.append(partialResult)
                  if (partialResult.isNotEmpty() || wasLoading || done) {
                    setLastTextMessageContent(
                      model = model,
                      content =
                        com.google.ai.edge.gallery.data.characters.ScenePromptBuilder.filterReply(
                          rawAssistant.toString(),
                          sceneFilter,
                        ),
                      latencyMs = latencyMs.toFloat(),
                    )
                  }
                } else if (partialResult.isNotEmpty() || wasLoading || done) {
                  updateLastTextMessageContentIncrementally(
                    model = model,
                    partialContent = partialResult,
                    latencyMs = latencyMs.toFloat(),
                  )
                }
              }

              if (firstRun) {
                firstRun = false
                setPreparing(false)
                onFirstToken(model)
              }

              if (done) {
                val finalLastMessage = getLastMessage(model = model)
                if (finalLastMessage?.type == ChatMessageType.THINKING) {
                  val thinkingMsg = finalLastMessage as ChatMessageThinking
                  if (thinkingMsg.inProgress) {
                    replaceLastMessage(
                      model = model,
                      message =
                        ChatMessageThinking(
                          content = thinkingMsg.content,
                          inProgress = false,
                          side = thinkingMsg.side,
                          accelerator = thinkingMsg.accelerator,
                          hideSenderLabel = thinkingMsg.hideSenderLabel,
                        ),
                      type = ChatMessageType.THINKING,
                    )
                  }
                }
                setInProgress(false)
                onDone()

                // Nexo: Persist assistant response to encrypted DB
                val assistantMsg = getLastMessageWithTypeAndSide(model, ChatMessageType.TEXT, ChatSide.AGENT)
                if (!callStopped &&
                  (isRoleplayChat || com.google.ai.edge.gallery.tts.TtsManager.voiceMode) &&
                  assistantMsg is ChatMessageText && assistantMsg.content.isNotEmpty()) {
                  if (liveOn) com.google.ai.edge.gallery.tts.TtsManager.liveEnd(assistantMsg.content)
                  else com.google.ai.edge.gallery.tts.TtsManager.autoSpeak(assistantMsg.content)
                }
                if (assistantMsg is ChatMessageText && assistantMsg.content.isNotEmpty()) {
                  persistAssistantMessage(
                    model,
                    assistantMsg.content,
                    assistantMsg.latencyMs.toLong(),
                    asSwipe = regenerate,
                  )
                  onAssistantReply(assistantMsg.content)
                }
              }
            }
          }

        val cleanUpListener: () -> Unit = {
          callFinished.set(true)
          if (callTurns.isCurrent(model.name, turnId)) {
            setInProgress(false)
            setPreparing(false)
            clearWaitingPerfLine()
          }
        }

        val errorListener: (String) -> Unit = { message ->
          callFinished.set(true)
          if (callTurns.isCurrent(model.name, turnId)) {
            Log.e(TAG, "Error occurred while running inference")
            com.google.ai.edge.gallery.tts.TtsManager.liveCancel()
            setInProgress(false)
            setPreparing(false)
            clearWaitingPerfLine()
            onError(message)
          } else {
            Log.i(TAG, "Error de un turno anterior ignorado (${model.name}): $message")
          }
        }

        val enableThinking =
          allowThinking &&
            model.getBooleanConfigValue(key = ConfigKeys.ENABLE_THINKING, defaultValue = false)
        val extraContext =
          buildMap {
            if (enableThinking) put("enable_thinking", "true")
            // El tope auxiliar solo lo entiende el motor GGUF; LiteRT gestiona su propio límite
            // (y su visión integrada) con sus opciones, así que no se le manda esta clave.
            if (effectiveMaxResponseTokens != null &&
              effectiveMaxResponseTokens > 0 &&
              model.runtimeHelper is com.google.ai.edge.gallery.runtime.LlamaCppModelHelper
            ) {
              put("max_response_tokens", "$effectiveMaxResponseTokens")
            }
          }.ifEmpty { null }

        // BUG-016 (vía A): no inferir mientras el modelo recién seleccionado se está cargando.
        // `model.instance` puede apuntar todavía al motor anterior durante el cambio, así que se
        // pregunta al runtime (isModelReady) en vez de mirar solo esa referencia.
        _perfLine.value = context.getString(R.string.common_status_loading_model)
        val esperaInicio = System.currentTimeMillis()
        var pedidosDeCarga = 0
        var ultimoAviso = 0L
        while (!model.runtimeHelper.isModelReady(model)) {
          val transcurrido = System.currentTimeMillis() - esperaInicio
          if (transcurrido > ESPERA_MODELO_MS) {
            Log.e(TAG, "Timeout esperando a que cargue ${model.name}")
            errorListener(context.getString(R.string.common_model_still_loading_detail, ERROR_CARGA_MODELO, model.name))
            return@launch
          }
          // BUG-016: a los 15 s, y como máximo 3 veces, pedir que se (re)inicie el modelo. Si ya
          // hay una carga en curso, initializeModel la ignora; si el estado era obsoleto, la relanza.
          if (onModelStuck != null && transcurrido >= 15_000 && pedidosDeCarga < 3) {
            val tramo = transcurrido / 15_000
            if (tramo > ultimoAviso) {
              ultimoAviso = tramo
              pedidosDeCarga++
              Log.w(
                TAG,
                "El modelo ${model.name} no está listo tras ${transcurrido / 1000} s " +
                  "(instancia=${model.instance != null}, inicializando=${model.initializing}); se pide reinicializar",
              )
              onModelStuck()
            }
          }
          delay(100)
        }
        // I-6: terminada la espera, la línea de estado vuelve a "procesando…"; antes se quedaba en
        // "⏳ cargando modelo…" durante toda la generación (no se actualiza hasta el `done`).
        _perfLine.value = context.getString(R.string.common_status_processing)
        delay(500)
        // Un turno con mensaje nuevo suma usuario + asistente; sin él (escenas, continuation)
        // sólo suma la burbuja del asistente. Saberlo evita reseteos falsos por desincronización.
        val delta = if (persistInput && engineInput.isNotBlank()) 2 else 1
        applySystemPromptIfNeeded(model, engineInput, contextTail.size, delta, callMode)

        // El usuario interrumpió mientras se preparaba el turno (p. ej. en pleno reset de la
        // conversación) o ya empezó otro: no lanzar la inferencia.
        if (!callTurns.isCurrent(model.name, turnId)) {
          Log.i(TAG, "Turno anterior cancelado antes de inferir '${model.name}'; no se envía")
          callFinished.set(true)
          return@launch
        }
        if (cancelledByUser.contains(model.name)) {
          Log.i(TAG, "Turno cancelado antes de inferir '${model.name}'; no se envía")
          callFinished.set(true)
          setInProgress(false)
          setPreparing(false)
          if (getLastMessage(model = model) is ChatMessageLoading) removeLastMessage(model = model)
          return@launch
        }

        callLastActivity.set(System.currentTimeMillis())
        if (callMode) {
          viewModelScope.launch {
            while (!callFinished.get()) {
              delay(1000)
              if (callFinished.get()) break
              if (!callTurns.isCurrent(model.name, turnId)) {
                Log.i(TAG, "Voz: watchdog de un turno anterior detenido; no corta la respuesta actual")
                break
              }
              val idle = System.currentTimeMillis() - callLastActivity.get()
              val limite =
                if (callFirstToken.get())
                  com.google.ai.edge.gallery.data.characters.CallMode.WATCHDOG_IDLE_MS
                else
                  com.google.ai.edge.gallery.data.characters.CallMode.WATCHDOG_FIRST_TOKEN_MS
              if (idle > limite) {
                if (!callTurns.isCurrent(model.name, turnId)) break
                Log.w(
                  TAG,
                  "Voz: watchdog de llamada (${idle / 1000} s sin texto); se corta la respuesta y la voz",
                )
                callFinished.set(true)
                stopResponse(model)
                break
              }
            }
          }
        }

        model.runtimeHelper.runInference(
          model = model,
          input = engineInput,
          images = images,
          audioClips = audioClips,
          resultListener = resultListener,
          cleanUpListener = cleanUpListener,
          onError = errorListener,
          coroutineScope = viewModelScope,
          extraContext = extraContext,
        )
      } catch (e: Exception) {
        callFinished.set(true)
        if (callTurns.isCurrent(model.name, turnId)) {
          Log.e(TAG, "Error occurred while running inference", e)
          setInProgress(false)
          setPreparing(false)
          clearWaitingPerfLine()
          onError(e.message ?: "")
        } else {
          Log.i(TAG, "Error de un turno anterior ignorado (${model.name}): ${e.message}")
        }
      }
    }
  }

  fun stopResponse(model: Model) {
    Log.d(TAG, "Stopping response for model ${model.name}...")
    // Invalida el turno actual: su watchdog y sus callbacks ya no podrán tocar nada.
    callTurns.cancel(model.name)
    if (getLastMessage(model = model) is ChatMessageLoading) {
      removeLastMessage(model = model)
    }
    // I-6: al cancelar se limpian también el indicador de preparación y el "⏳ cargando/procesando…";
    // antes quedaban pegados y el chat parecía seguir ocupado ("cargando modelo…").
    setInProgress(false)
    setPreparing(false)
    clearWaitingPerfLine()
    cancelledByUser.add(model.name)
    com.google.ai.edge.gallery.tts.TtsManager.liveCancel()
    model.runtimeHelper.stopResponse(model)
    Log.d(TAG, "Done stopping response")
  }

  /** I-6: quita el "⏳ …" de estado si sigue en pantalla; no toca las métricas reales del turno. */
  private fun clearWaitingPerfLine() {
    if (_perfLine.value.startsWith("⏳")) _perfLine.value = ""
  }

  fun resetSession(
    task: Task,
    model: Model,
    systemInstruction: Contents? = null,
    tools: List<ToolProvider> = listOf(),
    supportImage: Boolean = false,
    supportAudio: Boolean = false,
    onDone: () -> Unit = {},
    enableConversationConstrainedDecoding: Boolean = false,
  ) {
    viewModelScope.launch(Dispatchers.Default) {
      setIsResettingSession(true)
      clearAllMessages(model = model)
      stopResponse(model = model)

      while (true) {
        try {
          model.runtimeHelper.resetConversation(
            model = model,
            supportImage = supportImage,
            supportAudio = supportAudio,
            systemInstruction = systemInstruction,
            tools = tools,
            enableConversationConstrainedDecoding = enableConversationConstrainedDecoding,
          )
          break
        } catch (e: Exception) {
          Log.d(TAG, "Failed to reset session. Trying again")
        }
        delay(200)
      }
      setIsResettingSession(false)
      onDone()
    }
  }

  fun runAgain(
    model: Model,
    message: ChatMessageText,
    onError: (String) -> Unit,
    allowThinking: Boolean = false,
  ) {
    viewModelScope.launch(Dispatchers.Default) {
      // BUG-016: generateResponse ya espera a que el motor esté listo; este bucle solo miraba
      // model.instance y podía seguir con una instancia obsoleta durante un cambio de modelo.
      // Clone the clicked message and add it.
      addMessage(model = model, message = message.clone())

      // BUG-003/004: se reaplica la restricción de escena del último turno, sin crear mensajes.
      val restriction = turnRestrictionFor()
      // Run inference.
      generateResponse(
        model = model,
        input = message.content,
        onError = onError,
        allowThinking = allowThinking,
        promptSuffix = restriction?.instruction,
        sceneRestriction = restriction,
      )
    }
  }

  fun handleError(
    context: Context,
    task: Task,
    model: Model,
    modelManagerViewModel: ModelManagerViewModel,
    errorMessage: String,
  ) {
    // Remove the "loading" message.
    if (getLastMessage(model = model) is ChatMessageLoading) {
      removeLastMessage(model = model)
    }
    // I-6: LiteRT puede entregar un mensaje sin contenido antes de cerrar el turno; esa burbuja
    // vacía no debe quedarse en el chat cuando el turno acaba en error.
    val lastAfterLoading = getLastMessage(model = model)
    if (lastAfterLoading is ChatMessageText && lastAfterLoading.content.isBlank()) {
      removeLastMessage(model = model)
    }

    // Show error message.
    addMessage(model = model, message = ChatMessageError(content = errorMessage))

    // BUG-016: si el error es solo "todavía está cargando", limpiar y reinicializar aquí empeoraría
    // la carrera (el modelo ya se está cargando). Se muestra el aviso y se deja la carga en curso.
    if (errorMessage.startsWith(ERROR_CARGA_MODELO)) return

    // Clean up and re-initialize.
    viewModelScope.launch(Dispatchers.Default) {
      modelManagerViewModel.cleanupModel(
        context = context,
        task = task,
        model = model,
        onDone = {
          modelManagerViewModel.initializeModel(context = context, task = task, model = model)

          // Add a warning message for re-initializing the session.
          addMessage(
            model = model,
            message = ChatMessageWarning(content = context.getString(R.string.common_session_restarted)),
          )
        },
      )
    }
  }
}

@HiltViewModel class LlmChatViewModel @Inject constructor(
  @ApplicationContext context: Context,
  repo: ChatRepository,
  memoryRepo: com.google.ai.edge.gallery.data.characters.MemoryRepository,
) : LlmChatViewModelBase(context) {
  init {
    chatRepository = repo
    memoryRepository = memoryRepo
  }
}

@HiltViewModel class LlmAskImageViewModel @Inject constructor(
  @ApplicationContext context: Context,
  repo: ChatRepository
) : LlmChatViewModelBase(context) {
  init { chatRepository = repo }
}

@HiltViewModel class LlmAskAudioViewModel @Inject constructor(
  @ApplicationContext context: Context,
  repo: ChatRepository
) : LlmChatViewModelBase(context) {
  init { chatRepository = repo }
}
