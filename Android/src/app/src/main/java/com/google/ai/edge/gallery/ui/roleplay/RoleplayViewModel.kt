package com.google.ai.edge.gallery.ui.roleplay

import android.content.Context
import android.net.Uri
import com.google.ai.edge.gallery.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.data.characters.BackupContents
import com.google.ai.edge.gallery.data.characters.BackupRepository
import com.google.ai.edge.gallery.data.characters.BackupSection
import com.google.ai.edge.gallery.data.characters.CharacterCardException
import com.google.ai.edge.gallery.data.characters.CharacterRepository
import com.google.ai.edge.gallery.data.characters.PersonaRepository
import com.google.ai.edge.gallery.data.characters.Scenario
import com.google.ai.edge.gallery.data.characters.ScenarioStore
import com.google.ai.edge.gallery.data.local.entities.RoleplayCharacter
import com.google.ai.edge.gallery.data.local.entities.UserPersona
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Roleplay: lista de personajes, importar/exportar, guardar y abrir un chat. */
@HiltViewModel
class RoleplayViewModel @Inject constructor(
    private val repository: CharacterRepository,
    private val personaRepository: PersonaRepository,
    private val memoryRepository: com.google.ai.edge.gallery.data.characters.MemoryRepository,
    scenarioStore: ScenarioStore,
    private val backup: BackupRepository,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    /** BUG-006: etiquetas de escenas para los chips del editor de personajes. */
    val scenarios: StateFlow<List<Scenario>> = scenarioStore.scenarios

    val characters: StateFlow<List<RoleplayCharacter>> = repository
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personas: StateFlow<List<UserPersona>> = personaRepository
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    /** Mensaje corto para mostrar al usuario (error o confirmación). */
    val message: StateFlow<String?> = _message.asStateFlow()

    // --- Memoria a largo plazo ---
    fun memories(characterId: String) = memoryRepository.observe(characterId)

    fun saveMemory(memory: com.google.ai.edge.gallery.data.local.entities.CharacterMemory) {
        viewModelScope.launch {
            val charName = characters.value.firstOrNull { it.id == memory.characterId }?.name.orEmpty()
            val userName = personaRepository.getActive()?.name.orEmpty()
            val anterior = memoryRepository.getAll(memory.characterId).firstOrNull()?.id.orEmpty()
            memoryRepository.saveStructured(
                memory = memory,
                rawText = memory.content,
                userName = userName,
                charName = charName,
                anteriorId = anterior,
            )
        }
    }

    fun deleteMemory(memory: com.google.ai.edge.gallery.data.local.entities.CharacterMemory) {
        viewModelScope.launch { memoryRepository.delete(memory) }
    }

    fun clearMemories(characterId: String) {
        viewModelScope.launch { memoryRepository.deleteAll(characterId) }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            try {
                val list = repository.importAnyFromUri(uri)
                _message.value =
                    if (list.size == 1) appContext.getString(R.string.rp_msg_imported_one, list[0].name)
                    else appContext.getString(R.string.rp_msg_imported_many, list.size)
            } catch (e: CharacterCardException) {
                _message.value = e.message ?: appContext.getString(R.string.rp_msg_import_failed_card)
            } catch (e: Exception) {
                _message.value =
                    appContext.getString(
                        R.string.rp_msg_import_failed,
                        e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                    )
            }
        }
    }

    /** Resultado de abrir un archivo para restaurar: ya hecho (tarjeta suelta) o hay que elegir qué recuperar. */
    sealed class RestorePlan {
        class Done(val message: String) : RestorePlan()
        class Choose(val bytes: ByteArray, val contents: BackupContents) : RestorePlan()
    }

    /**
     * BUG-038: una tarjeta .json/.png se importa tal cual; un .zip se inspecciona y devuelve sus
     * secciones para que el usuario elija. Restaurar fusiona: lo idéntico no se duplica, lo editado
     * se conserva y la versión de la copia se añade como personaje nuevo; nada se borra.
     */
    suspend fun prepareRestore(uri: Uri): RestorePlan =
        try {
            val bytes = repository.readBackupBytes(uri)
            if (!backup.isZip(bytes)) {
                RestorePlan.Done(
                    appContext.getString(
                        R.string.rp_msg_imported_one,
                        repository.importFromBytes(bytes).name,
                    )
                )
            } else {
                val contents = backup.inspect(bytes)
                if (contents.sections.isEmpty()) {
                    RestorePlan.Done(appContext.getString(R.string.rp_msg_restore_nothing))
                } else RestorePlan.Choose(bytes, contents)
            }
        } catch (e: CharacterCardException) {
            RestorePlan.Done(e.message ?: appContext.getString(R.string.rp_msg_import_failed_card))
        } catch (e: Exception) {
            RestorePlan.Done(
                appContext.getString(
                    R.string.rp_msg_restore_failed,
                    e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                )
            )
        }

    suspend fun restoreBackup(bytes: ByteArray, selected: Set<BackupSection>): String =
        try {
            backup.restore(bytes, selected)
        } catch (e: Exception) {
            appContext.getString(
                R.string.rp_msg_restore_failed,
                e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
            )
        }

    fun save(character: RoleplayCharacter, onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                repository.save(character)
                onDone()
            } catch (e: Exception) {
                _message.value =
                    appContext.getString(
                        R.string.rp_msg_save_failed,
                        e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                    )
            }
        }
    }

    fun savePersona(persona: UserPersona) {
        viewModelScope.launch {
            try {
                personaRepository.save(persona)
            } catch (e: Exception) {
                _message.value =
                    appContext.getString(
                        R.string.rp_msg_save_persona_failed,
                        e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                    )
            }
        }
    }

    fun selectPersona(persona: UserPersona) {
        viewModelScope.launch {
            try {
                personaRepository.setActive(persona)
            } catch (e: Exception) {
                _message.value =
                    appContext.getString(
                        R.string.rp_msg_select_persona_failed,
                        e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                    )
            }
        }
    }

    fun deletePersona(persona: UserPersona) {
        viewModelScope.launch {
            try {
                personaRepository.delete(persona)
            } catch (e: Exception) {
                _message.value =
                    appContext.getString(
                        R.string.rp_msg_delete_persona_failed,
                        e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                    )
            }
        }
    }

    /** Crea una copia editable del personaje y devuelve su id para abrir el editor. */
  fun duplicate(character: RoleplayCharacter, onDone: (String) -> Unit) {
    viewModelScope.launch {
      try {
        val copy = repository.duplicate(character)
        onDone(copy.id)
      } catch (e: Exception) {
        _message.value =
          appContext.getString(
            R.string.rp_msg_duplicate_failed,
            e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
          )
      }
    }
  }

  fun delete(character: RoleplayCharacter) {
        viewModelScope.launch {
            try {
                repository.delete(character)
            } catch (e: Exception) {
                _message.value =
                    appContext.getString(
                        R.string.rp_msg_delete_failed,
                        e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                    )
            }
        }
    }

    suspend fun getById(id: String): RoleplayCharacter? = repository.getById(id)

    /** Copia de seguridad de todos los personajes (.zip) lista para compartir. */
    suspend fun backupZip(): ByteArray = backup.exportZip()

    fun exportJson(character: RoleplayCharacter): String = repository.exportJson(character)

    /** Datos para la hoja de detalle: saludos, último chat y estadísticas. */
    class CharacterDetail(
        val greetings: List<String>,
        val latestConversationId: String?,
        val latestModel: String?,
        val chats: Int,
        val messages: Int,
    )

    fun loadDetail(character: RoleplayCharacter, onLoaded: (CharacterDetail) -> Unit) {
        viewModelScope.launch {
            try {
                val persona = personaRepository.getActive()
                val greetings = repository.greetingsFor(character, persona)
                val last = repository.latestChat(character.id)
                val (chats, msgs) = repository.chatStats(character.id)
                onLoaded(CharacterDetail(greetings, last?.id, last?.modelName, chats, msgs))
            } catch (e: Exception) {
                _message.value =
                    appContext.getString(
                        R.string.rp_msg_load_failed,
                        e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                    )
            }
        }
    }

    /** Crea el chat y devuelve el id de la conversación (null si falló). */
    fun startChat(
        character: RoleplayCharacter,
        modelName: String,
        greetingOverride: String? = null,
        onReady: (String) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val conversation = repository.startChat(character, modelName, personaRepository.getActive(), greetingOverride = greetingOverride)
                onReady(conversation.id)
            } catch (e: Exception) {
                _message.value =
                    appContext.getString(
                        R.string.rp_msg_open_chat_failed,
                        e.message ?: appContext.getString(R.string.rp_msg_unknown_error),
                    )
            }
        }
    }
}
