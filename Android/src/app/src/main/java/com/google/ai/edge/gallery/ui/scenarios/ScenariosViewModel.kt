package com.google.ai.edge.gallery.ui.scenarios

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.CharacterRepository
import com.google.ai.edge.gallery.data.characters.PersonaRepository
import com.google.ai.edge.gallery.data.characters.Scenario
import com.google.ai.edge.gallery.data.characters.ScenarioStore
import com.google.ai.edge.gallery.data.characters.ScenePromptBuilder
import com.google.ai.edge.gallery.data.local.ChatRepository
import com.google.ai.edge.gallery.data.local.entities.RoleplayCharacter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Escenas de roleplay con varios personajes: lista, edición y apertura del chat de la escena. */
@HiltViewModel
class ScenariosViewModel @Inject constructor(
    private val store: ScenarioStore,
    characterRepository: CharacterRepository,
    private val personaRepository: PersonaRepository,
    private val chatRepository: ChatRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    /**
     * BUG-005: la lista y el editor son destinos distintos, pero comparten este store singleton.
     * Al guardar desde el editor, [ScenarioStore.scenarios] cambia y la lista se repinta sola.
     */
    val scenarios: StateFlow<List<Scenario>> = store.scenarios

    val characters: StateFlow<List<RoleplayCharacter>> =
        characterRepository.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personas: StateFlow<List<com.google.ai.edge.gallery.data.local.entities.UserPersona>> =
        personaRepository.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activePersona: StateFlow<com.google.ai.edge.gallery.data.local.entities.UserPersona?> =
        personaRepository.observeActive().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    fun get(id: String): Scenario? = store.get(id)

    fun save(s: Scenario) {
        viewModelScope.launch(Dispatchers.IO) { store.save(s) }
    }

    fun delete(id: String) {
        viewModelScope.launch(Dispatchers.IO) { store.delete(id) }
    }

    /** Crea el chat de la escena y devuelve el id de la conversación. */
    fun startScene(scenario: Scenario, modelName: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val chars = characters.value.filter { it.id in scenario.participantIds }
                if (chars.isEmpty()) {
                    _message.value = context.getString(R.string.misc1_scene_no_chars)
                    return@launch
                }
                // BUG-035: con «Usar mi persona» apagado la escena no la menciona ni la liga a la conversación.
                val persona = if (scenario.usePersona) personaRepository.getActive() else null
                val mutedNames =
                    chars.filter { it.id in scenario.mutedParticipantIds }.map { it.name }
                val prompt = ScenePromptBuilder.build(
                    sceneName = scenario.name,
                    scenePrompt = scenario.prompt,
                    members = chars.map { ScenePromptBuilder.Member(it.name, it.description, it.personality) },
                    userName = persona?.name ?: "the player",
                    userDescription = persona?.description ?: "",
                    narrator = scenario.narrator,
                    persona = persona?.let { ScenePromptBuilder.Member(it.name, it.description) },
                    muted = mutedNames,
                )
                val conv = withContext(Dispatchers.IO) {
                    chatRepository.createConversation(
                        title = scenario.name.ifBlank { context.getString(R.string.misc1_scene_default_title) },
                        taskType = "llm_chat",
                        modelName = modelName,
                        systemPrompt = prompt,
                        characterId = "scene:${scenario.id}",
                        personaId = persona?.id ?: "",
                    )
                }
                onReady(conv.id)
            } catch (e: Exception) {
                _message.value =
                    context.getString(
                        R.string.misc1_scene_open_failed,
                        e.message ?: context.getString(R.string.misc1_unknown_error),
                    )
            }
        }
    }
}
