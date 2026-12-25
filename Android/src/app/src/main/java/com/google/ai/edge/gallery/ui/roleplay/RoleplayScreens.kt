package com.google.ai.edge.gallery.ui.roleplay

import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.CharacterAppearance
import com.google.ai.edge.gallery.data.characters.CharacterAppearanceStore
import com.google.ai.edge.gallery.data.characters.toJsonArrayString
import com.google.ai.edge.gallery.data.characters.toStringList
import com.google.ai.edge.gallery.data.local.entities.RoleplayCharacter
import com.google.ai.edge.gallery.ui.common.TagChips
import java.io.File
import java.util.UUID

/** Lista de personajes: importar tarjeta (.json/.png), crear, editar, compartir, borrar y chatear. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoleplayScreen(
    navigateUp: () -> Unit,
    /** Si no es null, la barra muestra un botón de menú (la app abre en Roleplay) en vez de volver. */
    onMenuClicked: (() -> Unit)? = null,
    /** Nombres de los modelos descargados que se pueden usar para chatear. */
    availableModels: List<String>,
    /** Contexto (tokens) de cada modelo descargado, para medir la ficha del personaje. */
    modelContextTokens: Map<String, Int> = emptyMap(),
    onOpenChat: (modelName: String, conversationId: String) -> Unit,
    onEditCharacter: (id: String) -> Unit,
    /** Abre Configuración de inferencia cuando todavía no hay modelo elegido para chatear. */
    onOpenInference: () -> Unit,
    viewModel: RoleplayViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val characters by viewModel.characters.collectAsState()
    val message by viewModel.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var toDelete by remember { mutableStateOf<RoleplayCharacter?>(null) }
    var groupsFor by remember { mutableStateOf<RoleplayCharacter?>(null) }
    val personas by viewModel.personas.collectAsState()
    // BUG-011: las macros {{user}} de las fichas deben mostrar la persona activa, no "User".
    val activePersonaName = personas.firstOrNull { it.isActive }?.name
        ?: com.google.ai.edge.gallery.data.characters.CharacterPromptBuilder.DEFAULT_USER_NAME
    var showPersonas by remember { mutableStateOf(false) }
    var memoryFor by remember { mutableStateOf<RoleplayCharacter?>(null) }
    var detailFor by remember { mutableStateOf<RoleplayCharacter?>(null) }
    var detail by remember { mutableStateOf<RoleplayViewModel.CharacterDetail?>(null) }
    val settingsStore = remember { com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore(context) }
    val defaultModel = settingsStore.defaultModel()
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.import(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.rpmain_characters_title)) },
                navigationIcon = {
                    if (onMenuClicked != null) {
                        IconButton(onClick = onMenuClicked) {
                            Icon(Icons.Rounded.Menu, contentDescription = stringResource(R.string.rpmain_menu))
                        }
                    } else {
                        IconButton(onClick = navigateUp) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.rpmain_back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { onEditCharacter("new") }) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.rpmain_create))
                    }
                    IconButton(onClick = {
                        // Las tarjetas suelen ser .json o .png; algunos gestores no reconocen
                        // el tipo, así que se aceptan todos.
                        picker.launch(arrayOf("application/json", "image/png", "text/plain", "*/*"))
                    }) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = stringResource(R.string.rpmain_import))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
        PersonaBar(activeName = personas.firstOrNull { it.isActive }?.name, onClick = { showPersonas = true })
        if (characters.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.rpmain_no_characters_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.rpmain_no_characters_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            CharacterLibrary(
                characters = characters,
                userName = activePersonaName,
                modifier = Modifier.fillMaxWidth().weight(1f),
                onOpen = { c ->
                    detailFor = c
                    detail = null
                    viewModel.loadDetail(c) { detail = it }
                },
                onEdit = { c -> onEditCharacter(c.id) },
                onDuplicate = { c -> viewModel.duplicate(c) { newId -> onEditCharacter(newId) } },
                onShare = { c ->
                    CharacterShare.shareJson(context, c.name, viewModel.exportJson(c))
                },
                onDelete = { c -> toDelete = c },
                onMemories = { c -> memoryFor = c },
            )
        }
        }
    }

    detailFor?.let { c ->
        val mems by viewModel.memories(c.id).collectAsState(initial = emptyList())
        // Prioridad: modelo del personaje, luego el predeterminado de Roleplay.
        val engineStore = remember { com.google.ai.edge.gallery.data.characters.CharacterEngineStore(context) }
        val enginePresets = remember(c.id) { com.google.ai.edge.gallery.data.characters.EnginePresetStore(context).all() }
        var enginePresetId by remember(c.id) { mutableStateOf(engineStore.get(c.id)) }
        val enginePreset = enginePresets.firstOrNull { it.id == enginePresetId }
        // Aplica visión, muestreo y persona del motor de este personaje antes de abrir el chat.
        fun applyEngine() {
            val pr = enginePreset ?: return
            com.google.ai.edge.gallery.data.characters.EngineApply.applyBasics(context, pr)
            viewModel.personas.value.firstOrNull { it.id == pr.personaId }?.let { viewModel.selectPersona(it) }
        }
        // Prioridad: motor del personaje, modelo del personaje, predeterminado de Roleplay.
        val chatModel = com.google.ai.edge.gallery.data.characters.RoleplayModelResolver.resolve(
            characterModel = enginePreset?.model?.takeIf { it.isNotBlank() } ?: c.modelName,
            defaultModel = defaultModel,
            available = availableModels,
        )
        // Contexto para el diagnóstico de la ficha: el efectivo del modelo («Mis modelos →
        // Editar» o el recomendado por RAM/tamaño). Los presets de motor ya no guardan contexto.
        val contextTokens = chatModel?.let { modelContextTokens[it] } ?: 0
        val loreMaxEntries = remember(c.id) { settingsStore.characterLoreMaxEntries(c.id) }
        CharacterDetailSheet(
            character = c,
            detail = detail,
            userName = activePersonaName,
            memoriesCount = mems.size,
            contextTokens = contextTokens,
            modelName = chatModel,
            loreMaxEntries = loreMaxEntries,
            onDismiss = { detailFor = null },
            onEdit = { detailFor = null; onEditCharacter(c.id) },
            onShare = {
                CharacterShare.shareJson(context, c.name, viewModel.exportJson(c))
            },
            onDelete = { detailFor = null; toDelete = c },
            onMemories = { detailFor = null; memoryFor = c },
            enginePresets = enginePresets,
            enginePresetId = enginePresetId,
            onPickEngine = { id -> enginePresetId = id; engineStore.set(c.id, id) },
            onGroups = { groupsFor = c },
            onContinue = {
                applyEngine()
                val d = detail
                val convId = d?.latestConversationId
                val model = d?.latestModel?.takeIf { it in availableModels } ?: chatModel
                if (convId != null && model != null) {
                    detailFor = null
                    onOpenChat(model, convId)
                } else if (model == null) {
                    detailFor = null
                    onOpenInference()
                }
            },
            onNewChat = { greeting ->
                if (chatModel != null) {
                    applyEngine()
                    detailFor = null
                    viewModel.startChat(c, chatModel, greeting) { convId -> onOpenChat(chatModel, convId) }
                } else {
                    // Todavía no hay modelo elegido: se abre Configuración de inferencia.
                    detailFor = null
                    onOpenInference()
                }
            },
        )
    }

    groupsFor?.let { c ->
        CharacterGroupsDialog(characterId = c.id, characterName = c.name, onDismiss = { groupsFor = null })
    }

    memoryFor?.let { c ->
        MemoryDialog(character = c, viewModel = viewModel, onDismiss = { memoryFor = null })
    }

    if (showPersonas) {
        PersonaManagerDialog(
            personas = personas,
            onDismiss = { showPersonas = false },
            onSelect = { viewModel.selectPersona(it) },
            onSave = { viewModel.savePersona(it) },
            onDelete = { viewModel.deletePersona(it) },
        )
    }

    toDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.rpmain_delete_character_title, c.name)) },
            text = { Text(stringResource(R.string.rpmain_delete_character_body)) },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(c); toDelete = null }) { Text(stringResource(R.string.rpmain_delete)) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.rpmain_cancel)) } },
        )
    }
}

/** Franja bajo la barra superior: con qué persona (perfil tuyo) vas a chatear. */
@Composable
private fun PersonaBar(activeName: String?, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.rpmain_chat_as), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(activeName ?: stringResource(R.string.rpmain_no_persona), style = MaterialTheme.typography.titleSmall)
            }
            Text(stringResource(R.string.rpmain_change), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CharacterRow(
    character: RoleplayCharacter,
    onChat: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onMemories: () -> Unit,
    modelAvailable: Boolean,
) {
    val avatar = remember(character.avatarPath) {
        if (character.avatarPath.isEmpty()) null
        else try {
            val f = File(character.avatarPath)
            if (f.exists()) {
                // Se reduce al leer para no gastar memoria con PNG enormes.
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(f.absolutePath, opts)?.asImageBitmap()
            } else null
        } catch (_: Exception) {
            null
        }
    }
    Card(modifier = Modifier.fillMaxWidth().clickable(enabled = modelAvailable, onClick = onChat)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (avatar != null) {
                    Image(avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(character.name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(character.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = character.description.ifBlank { character.personality }.ifBlank { stringResource(R.string.rpmain_no_description) }
                Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!modelAvailable) {
                    Text(stringResource(R.string.rpmain_need_model), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error)
                }
            }
            IconButton(onClick = onMemories) { Icon(Icons.Rounded.Psychology, contentDescription = stringResource(R.string.rpmain_memory)) }
            IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.rpmain_edit)) }
            IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.rpmain_share)) }
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.rpmain_delete)) }
        }
    }
}

/** "Crear personaje" con pestañas Core Info / Appearance / Avanzado, como en Layla. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterEditorScreen(
    characterId: String,
    navigateUp: () -> Unit,
    /** Modelos descargados, para elegir uno propio del personaje. */
    availableModels: List<String> = emptyList(),
    viewModel: RoleplayViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val characters by viewModel.characters.collectAsState()
    val scenarios by viewModel.scenarios.collectAsState()
    // BUG-006: mismos chips que en el editor de escenas, con las etiquetas ya usadas.
    val tagSuggestions =
        remember(characters, scenarios) {
            TagChips.collect(characters.flatMap { it.tagsJson.toStringList() }, scenarios.flatMap { it.tags })
        }
    var loaded by remember { mutableStateOf(characterId == "new") }
    var original by remember { mutableStateOf<RoleplayCharacter?>(null) }

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var personality by remember { mutableStateOf("") }
    var scenario by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var firstMessage by remember { mutableStateOf("") }
    val greetings = remember { mutableStateListOf<String>() }
    var exampleMessages by remember { mutableStateOf("") }
    var systemPrompt by remember { mutableStateOf("") }
    var postHistory by remember { mutableStateOf("") }
    var creatorNotes by remember { mutableStateOf("") }
    var creator by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var modelName by remember { mutableStateOf("") }
    var loreMax by remember { mutableStateOf("3") }
    var enginePresetId by remember { mutableStateOf("") }
    val roleplayStore = remember { com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore(context) }
    val engineStore = remember { com.google.ai.edge.gallery.data.characters.CharacterEngineStore(context) }
    val enginePresets = remember { com.google.ai.edge.gallery.data.characters.EnginePresetStore(context).all() }
    val defaultInferenceModel = remember { roleplayStore.defaultModel() }
    // Apariencia: se guarda en preferencias (no en la tarjeta) para no migrar la base de datos.
    // Un personaje nuevo ya necesita id para guardar su imagen de fondo antes del primer «Guardar».
    val editorId = remember(characterId) { if (characterId == "new") UUID.randomUUID().toString() else characterId }
    val appearanceStore = remember { CharacterAppearanceStore(context) }
    var wallpaperId by remember { mutableStateOf("") }
    var customImagePath by remember { mutableStateOf("") }
    var expression by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val backgroundPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val ok =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            if (bytes == null) false
                            else {
                                CharacterAppearanceStore.imageFile(context, editorId).writeBytes(bytes)
                                true
                            }
                        }.getOrDefault(false)
                    }
                if (ok) {
                    customImagePath = CharacterAppearanceStore.imageFile(context, editorId).absolutePath
                    wallpaperId = CharacterAppearanceStore.CUSTOM
                } else {
                    Toast.makeText(context, context.getString(R.string.rpmain_cannot_read_image), Toast.LENGTH_SHORT).show()
                }
            }
        }
    // Lorebook: entradas editables. Solo se reescribe el character_book si se tocó algo.
    val lore = remember { mutableStateListOf<com.google.ai.edge.gallery.data.characters.LoreEntry>() }
    val loreKeyText = remember { mutableStateListOf<String>() }
    var loreDirty by remember { mutableStateOf(false) }

    LaunchedEffect(characterId) {
        if (characterId != "new") {
            val c = viewModel.getById(characterId)
            if (c != null) {
                original = c
                loreMax = roleplayStore.characterLoreMaxEntries(c.id).toString()
                enginePresetId = engineStore.get(c.id)
                name = c.name
                description = c.description
                personality = c.personality
                scenario = c.scenario
                tags = c.tagsJson.toStringList().joinToString(", ")
                firstMessage = c.firstMessage
                greetings.clear()
                greetings.addAll(c.alternateGreetingsJson.toStringList())
                exampleMessages = c.exampleMessages
                systemPrompt = c.systemPrompt
                postHistory = c.postHistoryInstructions
                creatorNotes = c.creatorNotes
                creator = c.creator
                modelName = c.modelName
                lore.clear()
                loreKeyText.clear()
                com.google.ai.edge.gallery.data.characters.LorebookMatcher.parse(c.characterBookJson).forEach {
                    lore.add(it)
                    loreKeyText.add(com.google.ai.edge.gallery.data.characters.LorebookMatcher.formatKeys(it.keys))
                }
            }
            loaded = true
        } else {
            loreMax = roleplayStore.loreMaxEntries().toString()
        }
        val look = appearanceStore.load(editorId)
        wallpaperId = look.wallpaperId
        customImagePath = look.imagePath
        expression = look.expression
    }

    fun build(): RoleplayCharacter {
        val base = original ?: RoleplayCharacter(name = name)
        return base.copy(
            id = editorId,
            modelName = modelName,
            name = name.trim(),
            description = description,
            personality = personality,
            scenario = scenario,
            tagsJson = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toJsonArrayString(),
            firstMessage = firstMessage,
            alternateGreetingsJson = greetings.map { it.trim() }.filter { it.isNotEmpty() }.toJsonArrayString(),
            exampleMessages = exampleMessages,
            systemPrompt = systemPrompt,
            postHistoryInstructions = postHistory,
            creatorNotes = creatorNotes,
            creator = creator,
            characterBookJson =
                if (loreDirty) com.google.ai.edge.gallery.data.characters.LorebookMatcher.encode(lore.toList(), base.characterBookJson)
                else base.characterBookJson,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (characterId == "new") stringResource(R.string.rpmain_create_character) else stringResource(R.string.rpmain_edit_character)) },
                navigationIcon = {
                    IconButton(onClick = navigateUp) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.rpmain_back))
                    }
                },
            )
        },
    ) { padding ->
        if (!loaded) return@Scaffold
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                listOf(
                    stringResource(R.string.rpmain_tab_main),
                    stringResource(R.string.rpmain_tab_appearance),
                    stringResource(R.string.rpmain_tab_world),
                    stringResource(R.string.rpmain_tab_advanced),
                ).forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    0 -> {
                        OutlinedTextField(
                            value = name, onValueChange = { name = it; nameError = false },
                            label = { Text(stringResource(R.string.rpmain_field_name)) }, isError = nameError,
                            supportingText = if (nameError) ({ Text(stringResource(R.string.rpmain_name_required)) }) else null,
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                        BigField(stringResource(R.string.rpmain_field_description), description, { description = it }, 6)
                        BigField(stringResource(R.string.rpmain_field_personality), personality, { personality = it }, 4)
                        BigField(stringResource(R.string.rpmain_field_scenario), scenario, { scenario = it }, 4)
                        TagChips(suggestions = tagSuggestions, value = tags, onValueChange = { tags = it })
                        OutlinedTextField(
                            value = tags, onValueChange = { tags = it },
                            label = { Text(stringResource(R.string.rpmain_field_tags)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            stringResource(R.string.rpmain_greetings_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        BigField(stringResource(R.string.rpmain_field_first_greeting), firstMessage, { firstMessage = it }, 5)
                        greetings.forEachIndexed { i, g ->
                            Row(verticalAlignment = Alignment.Top) {
                                OutlinedTextField(
                                    value = g, onValueChange = { greetings[i] = it },
                                    label = { Text(stringResource(R.string.rpmain_alt_greeting, i + 1)) },
                                    minLines = 3, modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { greetings.removeAt(i) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.rpmain_remove_greeting))
                                }
                            }
                        }
                        OutlinedButton(onClick = { greetings.add("") }) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.rpmain_add))
                        }
                        Text(
                            stringResource(R.string.rpmain_macros_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    1 -> {
                        AppearanceEditor(
                            wallpaperId = wallpaperId,
                            onWallpaper = { wallpaperId = it },
                            customImagePath = customImagePath,
                            onPickImage = { backgroundPicker.launch(arrayOf("image/*")) },
                            expression = expression,
                            onExpression = { expression = it },
                        )
                    }
                    2 -> {
                        Text(
                            stringResource(R.string.rpmain_lore_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = loreMax,
                            onValueChange = { t -> if (t.length <= 2 && t.all { it.isDigit() }) loreMax = t },
                            label = { Text(stringResource(R.string.rpmain_lore_max_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        lore.forEachIndexed { i, e ->
                            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(
                                            value = e.comment,
                                            onValueChange = { lore[i] = e.copy(comment = it); loreDirty = true },
                                            label = { Text(stringResource(R.string.rpmain_lore_title_label)) },
                                            singleLine = true, modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = {
                                            lore.removeAt(i); loreKeyText.removeAt(i); loreDirty = true
                                        }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.rpmain_remove_entry))
                                        }
                                    }
                                    OutlinedTextField(
                                        value = loreKeyText.getOrElse(i) { "" },
                                        onValueChange = {
                                            if (i < loreKeyText.size) loreKeyText[i] = it
                                            lore[i] = e.copy(keys = com.google.ai.edge.gallery.data.characters.LorebookMatcher.parseKeys(it))
                                            loreDirty = true
                                        },
                                        label = { Text(stringResource(R.string.rpmain_lore_keys_label)) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    BigField(stringResource(R.string.rpmain_lore_content), e.content, { lore[i] = e.copy(content = it); loreDirty = true }, 3)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        androidx.compose.material3.Switch(
                                            checked = e.enabled,
                                            onCheckedChange = { lore[i] = e.copy(enabled = it); loreDirty = true },
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.rpmain_lore_active), style = MaterialTheme.typography.bodyMedium)
                                        Spacer(Modifier.width(16.dp))
                                        androidx.compose.material3.Switch(
                                            checked = e.constant,
                                            onCheckedChange = { lore[i] = e.copy(constant = it); loreDirty = true },
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.rpmain_lore_always_active), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        OutlinedButton(onClick = {
                            lore.add(com.google.ai.edge.gallery.data.characters.LoreEntry(keys = emptyList(), content = "", insertionOrder = lore.size))
                            loreKeyText.add("")
                            loreDirty = true
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.rpmain_add_entry))
                        }
                    }
                    else -> {
                        if (enginePresets.isNotEmpty()) {
                            Text(stringResource(R.string.rpmain_engine_saved_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.rpmain_engine_saved_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val engineOptions =
                                listOf("" to stringResource(R.string.rpmain_engine_default_option)) +
                                    enginePresets.map { it.id to it.name }
                            engineOptions.forEach { (id, label) ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { enginePresetId = id },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    androidx.compose.material3.RadioButton(
                                        selected = enginePresetId == id,
                                        onClick = { enginePresetId = id },
                                    )
                                    Text(label, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        Text(stringResource(R.string.rpmain_character_model_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.rpmain_character_model_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val defaultLabel =
                            defaultInferenceModel
                                ?.takeIf { it.isNotBlank() && it in availableModels }
                                ?.let { stringResource(R.string.rpmain_default_inference_with_model, it) }
                                ?: stringResource(R.string.rpmain_default_inference)
                        // Un modelo guardado que ya no está descargado se muestra, para poder cambiarlo.
                        val options = listOf("") + availableModels + listOfNotNull(modelName.takeIf { it.isNotEmpty() && it !in availableModels })
                        options.forEach { opt ->
                            Row(
                                Modifier.fillMaxWidth().clickable { modelName = opt },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.RadioButton(selected = modelName == opt, onClick = { modelName = opt })
                                Text(
                                    when {
                                        opt.isEmpty() -> defaultLabel
                                        opt !in availableModels -> stringResource(R.string.rpmain_model_unavailable, opt)
                                        else -> opt
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        CharacterVoiceRow(editorId)
                        BigField(stringResource(R.string.rpmain_field_example_dialogue), exampleMessages, { exampleMessages = it }, 6)
                        BigField(stringResource(R.string.rpmain_field_system_prompt), systemPrompt, { systemPrompt = it }, 4)
                        BigField(stringResource(R.string.rpmain_field_post_history), postHistory, { postHistory = it }, 3)
                        BigField(stringResource(R.string.rpmain_field_creator_notes), creatorNotes, { creatorNotes = it }, 3)
                        OutlinedTextField(
                            value = creator, onValueChange = { creator = it },
                            label = { Text(stringResource(R.string.rpmain_field_creator)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (name.isBlank()) { nameError = true; tab = 0; return@OutlinedButton }
                        CharacterShare.shareJson(context, name.trim(), viewModel.exportJson(build()))
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.rpmain_share)) }
                Button(
                    onClick = {
                        if (name.isBlank()) { nameError = true; tab = 0; return@Button }
                        viewModel.save(
                            build(),
                            onDone = {
                                appearanceStore.save(
                                    editorId,
                                    CharacterAppearance(wallpaperId, customImagePath, expression),
                                )
                                roleplayStore.setCharacterLoreMaxEntries(editorId, loreMax.toIntOrNull()?.coerceIn(0, 20) ?: 3)
                                engineStore.set(editorId, enginePresetId)
                                navigateUp()
                            },
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.rpmain_save)) }
            }
        }
    }
}

@Composable
private fun BigField(label: String, value: String, onChange: (String) -> Unit, lines: Int) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        minLines = lines,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Fondo y expresión del personaje. La expresión se guarda ya, pero hoy no se inyecta en el prompt. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceEditor(
    wallpaperId: String,
    onWallpaper: (String) -> Unit,
    customImagePath: String,
    onPickImage: () -> Unit,
    expression: String,
    onExpression: (String) -> Unit,
) {
    Text(stringResource(R.string.rpmain_chat_background), style = MaterialTheme.typography.titleSmall)
    Text(
        stringResource(R.string.rpmain_chat_background_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val appearanceContext = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val choices =
            listOf("" to stringResource(R.string.rpmain_none)) +
                CharacterAppearanceStore.PRESETS.map { it to CharacterAppearanceStore.labelsFor(appearanceContext, it) } +
                listOf(CharacterAppearanceStore.CUSTOM to stringResource(R.string.rpmain_custom_image))
        choices.forEach { (id, label) ->
            FilterChip(selected = wallpaperId == id, onClick = { onWallpaper(id) }, label = { Text(label) })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onPickImage) {
            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.rpmain_choose_image))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (customImagePath.isNotBlank()) stringResource(R.string.rpmain_image_ready) else stringResource(R.string.rpmain_no_custom_image),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.size(8.dp))
    Text(stringResource(R.string.rpmain_expression), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CharacterAppearanceStore.EXPRESSIONS.forEach { label ->
            FilterChip(
                selected = expression == label,
                onClick = { onExpression(if (expression == label) "" else label) },
                label = { Text(CharacterAppearanceStore.expressionLabel(appearanceContext, label)) },
            )
        }
    }
    Text(
        stringResource(R.string.rpmain_expression_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
