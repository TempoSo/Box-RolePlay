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

package com.google.ai.edge.gallery.ui.modelmanager

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResult
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.AppLifecycleProvider
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.common.ProjectConfig
import com.google.ai.edge.gallery.common.isAICoreSupported
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.CategoryInfo
import com.google.ai.edge.gallery.data.Config
import com.google.ai.edge.gallery.data.ConfigKey
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.DataStoreRepository
import com.google.ai.edge.gallery.data.DownloadRepository
import com.google.ai.edge.gallery.data.EMPTY_MODEL
import com.google.ai.edge.gallery.data.IMPORTS_DIR
import com.google.ai.edge.gallery.data.SD_IMPORTS_DIR
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelAllowlist
import com.google.ai.edge.gallery.data.ModelDownloadStatus
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.NumberSliderConfig
import com.google.ai.edge.gallery.data.RuntimeType
import com.google.ai.edge.gallery.data.SOC
import com.google.ai.edge.gallery.data.TMP_FILE_EXT
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.ValueType
import com.google.ai.edge.gallery.data.createLlmChatConfigs
import com.google.ai.edge.gallery.data.characters.EnginePerfStore
import com.google.ai.edge.gallery.data.characters.EnginePresetStore
import com.google.ai.edge.gallery.data.characters.MmprojFiles
import com.google.ai.edge.gallery.data.characters.ModelOverridesStore
import com.google.ai.edge.gallery.data.characters.RecommendedContext
import com.google.ai.edge.gallery.data.downloads.DownloadLinkStore
import com.google.ai.edge.gallery.data.downloads.LinkState
import com.google.ai.edge.gallery.data.downloads.ProjectorInfo
import com.google.ai.edge.gallery.data.downloads.ProjectorLinks
import com.google.ai.edge.gallery.data.downloads.ResidueReport
import com.google.ai.edge.gallery.data.downloads.ResidueScanner
import com.google.ai.edge.gallery.proto.AccessTokenData
import com.google.ai.edge.gallery.proto.ImportedModel
import com.google.ai.edge.gallery.proto.Theme
import com.google.ai.edge.gallery.runtime.aicore.AICoreModelHelper
import com.google.ai.edge.gallery.runtime.runtimeHelper
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import kotlin.collections.sortedWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.ResponseTypeValues

private const val TAG = "AGModelManagerViewModel"
private const val TEXT_INPUT_HISTORY_MAX_SIZE = 50
private const val MODEL_ALLOWLIST_FILENAME = "model_allowlist.json"
private const val MODEL_ALLOWLIST_TEST_FILENAME = "model_allowlist_test.json"
private const val ALLOWLIST_BASE_URL =
  "https://raw.githubusercontent.com/google-ai-edge/gallery/refs/heads/main/model_allowlists"

/** Tiempo en segundo plano tras el cual se libera el modelo (10 min). */
private const val IDLE_UNLOAD_MS = 10L * 60 * 1000

private const val TEST_MODEL_ALLOW_LIST = ""

/**
 * Clave del «backend» ya cargado para un modelo: motor del texto + motor del codificador de imagen.
 * Si el usuario cambia cualquiera de los dos en «Editar», la clave deja de coincidir y la próxima
 * vez que se use el modelo se recarga con el motor nuevo.
 */
private fun backendKey(model: Model): String {
  val main =
    model.getStringConfigValue(key = ConfigKeys.ACCELERATOR, defaultValue = Accelerator.GPU.label)
  val vision =
    model.getStringConfigValue(
      key = ConfigKeys.VISION_ACCELERATOR,
      defaultValue = model.visionAccelerator.label,
    )
  return "$main/$vision"
}

data class ModelInitializationStatus(
  val status: ModelInitializationStatusType,
  var error: String = "",
  var initializedBackends: Set<String> = setOf(),
) {
  fun isFirstInitialization(model: Model): Boolean {
    return !initializedBackends.contains(backendKey(model))
  }
}

enum class ModelInitializationStatusType {
  NOT_INITIALIZED,
  INITIALIZING,
  INITIALIZED,
  ERROR,
}

enum class TokenStatus {
  NOT_STORED,
  EXPIRED,
  NOT_EXPIRED,
}

enum class TokenRequestResultType {
  FAILED,
  SUCCEEDED,
  USER_CANCELLED,
}

data class TokenStatusAndData(val status: TokenStatus, val data: AccessTokenData?)

data class TokenRequestResult(val status: TokenRequestResultType, val errorMessage: String? = null)

data class ModelManagerUiState(
  /** A list of tasks available in the application. */
  val tasks: List<Task>,

  /** Tasks grouped by category. */
  val tasksByCategory: Map<String, List<Task>>,

  /** A map that tracks the download status of each model, indexed by model name. */
  val modelDownloadStatus: Map<String, ModelDownloadStatus>,

  /** A map that tracks the initialization status of each model, indexed by model name. */
  val modelInitializationStatus: Map<String, ModelInitializationStatus>,

  /** Whether the app is loading and processing the model allowlist. */
  val loadingModelAllowlist: Boolean = true,

  /** The error message when loading the model allowlist. */
  val loadingModelAllowlistError: String = "",

  /** The currently selected model. */
  val selectedModel: Model = EMPTY_MODEL,

  /** The history of text inputs entered by the user. */
  val textInputHistory: List<String> = listOf(),
  val configValuesUpdateTrigger: Long = 0L,
  // Updated when model is imported of an imported model is deleted.
  val modelImportingUpdateTrigger: Long = 0L,
) {
  fun isModelInitialized(model: Model): Boolean {
    return modelInitializationStatus[model.name]?.status ==
      ModelInitializationStatusType.INITIALIZED
  }

  fun isModelInitializing(model: Model): Boolean {
    return modelInitializationStatus[model.name]?.status ==
      ModelInitializationStatusType.INITIALIZING
  }
}

private val RESET_CONVERSATION_TURN_COUNT_CONFIG =
  NumberSliderConfig(
    key = ConfigKeys.RESET_CONVERSATION_TURN_COUNT,
    sliderMin = 1f,
    sliderMax = 30f,
    defaultValue = 3f,
    valueType = ValueType.INT,
  )

private val PREDEFINED_LLM_TASK_ORDER =
  listOf(
    BuiltInTaskId.LLM_ASK_IMAGE,
    BuiltInTaskId.LLM_ASK_AUDIO,
    BuiltInTaskId.LLM_CHAT,
    BuiltInTaskId.LLM_AGENT_CHAT,
    BuiltInTaskId.LLM_PROMPT_LAB,
    BuiltInTaskId.LLM_MOBILE_ACTIONS,
  )

/**
 * ViewModel responsible for managing models, their download status, and initialization.
 *
 * This ViewModel handles model-related operations such as downloading, deleting, initializing, and
 * cleaning up models. It also manages the UI state for model management, including the list of
 * tasks, models, download statuses, and initialization statuses.
 */
@HiltViewModel
open class ModelManagerViewModel
@Inject
constructor(
  private val downloadRepository: DownloadRepository,
  val dataStoreRepository: DataStoreRepository,
  private val lifecycleProvider: AppLifecycleProvider,
  private val customTasks: Set<@JvmSuppressWildcards CustomTask>,
  @ApplicationContext private val context: Context,
) : ViewModel() {
  private val externalFilesDir = context.getExternalFilesDir(null)
  protected val _uiState = MutableStateFlow(createEmptyUiState())
  val uiState = _uiState.asStateFlow()

  /** Ajustes de capacidades/motor elegidos en «Modelos → Editar». */
  private val modelOverridesStore by lazy { ModelOverridesStore(context) }

  val authService = AuthorizationService(context)
  var curAccessToken: String = ""

  override fun onCleared() {
    authService.dispose()
  }

  fun getTaskById(id: String): Task? {
    return uiState.value.tasks.find { it.id == id }
  }

  fun getTasksByIds(ids: Set<String>): List<Task> {
    return uiState.value.tasks.filter { ids.contains(it.id) }
  }

  fun getCustomTaskByTaskId(id: String): CustomTask? {
    return getActiveCustomTasks().find { it.task.id == id }
  }

  fun getActiveCustomTasks(): List<CustomTask> {
    return customTasks.toList()
  }

  fun getSelectedModel(): Model? {
    return uiState.value.selectedModel
  }

  fun getModelByName(name: String): Model? {
    for (task in uiState.value.tasks) {
      for (model in task.models) {
        if (model.name == name) {
          return model
        }
      }
    }
    return null
  }

  fun getAllModels(): List<Model> {
    // Por nombre: Model es data class con campos mutables (configValues, instance...) y su
    // equals/hashCode cambia, así que un Set<Model> no garantiza deduplicar bien.
    val allModels = linkedMapOf<String, Model>()
    for (task in uiState.value.tasks) {
      for (model in task.models) {
        allModels[model.name] = model
      }
    }
    return allModels.values.sortedBy { it.displayName.ifEmpty { it.name } }
  }

  fun getAllDownloadedModels(): List<Model> {
    return getAllModels().filter {
      uiState.value.modelDownloadStatus[it.name]?.status == ModelDownloadStatusType.SUCCEEDED &&
        it.isLlm
    }
  }

  fun processTasks() {
    val curTasks = getActiveCustomTasks().map { it.task }
    for (task in curTasks) {
      for (model in task.models) {
        model.preProcess()
        applyModelOverrides(model)
      }
      // Move the model that is best for this task to the front.
      val bestModel = task.models.find { it.bestForTaskIds.contains(task.id) }
      if (bestModel != null) {
        task.models.remove(bestModel)
        task.models.add(0, bestModel)
      }
    }
  }

  fun updateConfigValuesUpdateTrigger() {
    _uiState.update { _uiState.value.copy(configValuesUpdateTrigger = System.currentTimeMillis()) }
  }

  /**
   * Reaplica sobre una instancia recién creada los ajustes guardados con «Modelos → Editar». La
   * allowlist y los modelos importados se releen en cada arranque, así que sin esto la edición se
   * perdería.
   */
  private fun applyModelOverrides(model: Model) {
    val overrides = modelOverridesStore.load(model.name)
    overrides?.supportImage?.let { model.llmSupportImage = it }
    overrides?.supportAudio?.let { model.llmSupportAudio = it }
    overrides?.supportThinking?.let { model.llmSupportThinking = it }
    overrides?.supportMobileActions?.let { model.llmSupportMobileActions = it }
    overrides?.accelerator?.let { label ->
      if (model.accelerators.any { it.label == label }) {
        model.configValues = model.configValues + (ConfigKeys.ACCELERATOR.label to label)
      }
    }
    // Motor del codificador de imagen: solo CPU/GPU (es lo que admite LiteRT para visión).
    overrides?.visionAccelerator?.let { label ->
      if (label.equals(Accelerator.CPU.label, true) || label.equals(Accelerator.GPU.label, true)) {
        model.configValues = model.configValues + (ConfigKeys.VISION_ACCELERATOR.label to label)
      }
    }
    // Contexto: el elegido en «Editar» o el recomendado por RAM/tamaño. Ya no se usa el máximo del
    // JSON ni el ajuste global de Rendimiento; así descargados e importados siguen el mismo camino.
    if (model.isLlm) {
      val contextTokens =
        overrides?.contextTokens ?: RecommendedContext.forDevice(deviceRamGb(), model.sizeInBytes)
      // `llmMaxToken` es val (solo se usa al crear las configs); el valor vigente viaja en
      // configValues, que es lo que leen el motor, el planeador y el indicador del chat.
      model.configValues = model.configValues + (ConfigKeys.MAX_TOKENS.label to contextTokens)
    }
  }

  /** RAM total del dispositivo en GB, para el contexto recomendado. */
  private fun deviceRamGb(): Int {
    val info = ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
    return (info.totalMem / (1024L * 1024L * 1024L)).toInt()
  }

  /** Ajustes guardados de un modelo, o `null` si el usuario nunca lo ha editado. */
  fun loadModelOverrides(model: Model): ModelOverridesStore.Overrides? =
    modelOverridesStore.load(model.name)

  /** Guarda y aplica al momento las capacidades y el motor elegidos para un modelo. */
  fun saveModelOverrides(model: Model, overrides: ModelOverridesStore.Overrides) {
    modelOverridesStore.save(model.name, overrides)
    applyModelOverrides(model)
    syncCapabilityTasks(model)
    // Refresca las pantallas que ya tuvieran abierto el modelo (chat, inferencia…).
    updateConfigValuesUpdateTrigger()
    _uiState.update { it.copy(modelImportingUpdateTrigger = System.currentTimeMillis()) }
  }

  /**
   * Añade o quita el modelo de las apps que dependen de una capacidad (Visión, Audio, Mobile
   * Actions) para que «Editar» tenga efecto sin reiniciar.
   */
  private fun syncCapabilityTasks(model: Model) {
    val capabilities =
      mapOf(
        BuiltInTaskId.LLM_ASK_IMAGE to model.llmSupportImage,
        BuiltInTaskId.LLM_ASK_AUDIO to model.llmSupportAudio,
        BuiltInTaskId.LLM_MOBILE_ACTIONS to model.llmSupportMobileActions,
      )
    for ((taskId, supported) in capabilities) {
      val task = getTaskById(taskId) ?: continue
      val present = task.models.any { it.name == model.name }
      if (supported && !present) {
        task.models.add(model)
        model.preProcess()
      } else if (!supported && present) {
        task.models.removeAll { it.name == model.name }
      }
      task.updateTrigger.value = System.currentTimeMillis()
    }
  }

  fun selectModel(model: Model) {
    if (_uiState.value.selectedModel.name != model.name) {
      _uiState.update { _uiState.value.copy(selectedModel = model) }
    }
  }

  fun downloadModel(task: Task?, model: Model) {
    // Update status.
    setDownloadStatus(
      curModel = model,
      status = ModelDownloadStatus(status = ModelDownloadStatusType.IN_PROGRESS),
    )

    // TODO: b/494029782 - Both litertlm and aicore download and storage should be unified into a
    // model repository.
    if (model.runtimeType == RuntimeType.AICORE) {
      AICoreModelHelper.downloadModel(
        context = context,
        coroutineScope = viewModelScope,
        model = model,
        onProgress = { downloaded: Long, total: Long ->
          setDownloadStatus(
            curModel = model,
            status =
              ModelDownloadStatus(
                status = ModelDownloadStatusType.IN_PROGRESS,
                receivedBytes = downloaded,
                totalBytes = total,
              ),
          )
        },
        onDone = {
          setDownloadStatus(
            curModel = model,
            status =
              ModelDownloadStatus(
                status = ModelDownloadStatusType.SUCCEEDED,
                receivedBytes = model.sizeInBytes,
                totalBytes = model.sizeInBytes,
              ),
          )
        },
        onError = { error: String ->
          setDownloadStatus(
            curModel = model,
            status =
              ModelDownloadStatus(status = ModelDownloadStatusType.FAILED, errorMessage = error),
          )
        },
      )
      return
    }

    // Delete the model files first.
    deleteModel(model = model)

    // Start to send download request.
    downloadRepository.downloadModel(
      task = task,
      model = model,
      onStatusUpdated = this::setDownloadStatus,
    )
  }

  fun cancelDownloadModel(model: Model) {
    // TODO: b/494029782 - Both litertlm and aicore download and storage should be unified into a
    // model repository.
    // AICore models cannot be deleted from the download repository within the app.
    if (model.runtimeType == RuntimeType.AICORE) {
      return
    }
    downloadRepository.cancelDownloadModel(model)
    deleteModel(model = model)
  }

  fun deleteModel(model: Model, alsoDeleteProjector: Boolean = false) {
    // El proyector se calcula ANTES de quitar el modelo de las listas: así sabemos qué otros
    // modelos instalados lo comparten. `cancelDownloadModel` llama a esta función sin el flag y
    // nunca se lleva por delante un proyector.
    val projector =
      if (alsoDeleteProjector) projectorFor(model)?.takeIf { it.canDelete } else null

    modelOverridesStore.clear(model.name)
    val catalogFileName = model.downloadFileName.substringAfterLast('/')
    if (model.imported) {
      deleteFilesFromImportDir(model.downloadFileName)
    } else {
      deleteDirFromExternalFilesDir(model.normalizedName)
      // Los modelos recomendados descargados desde el catálogo viven en `__imports`.
      if (catalogFileName.isNotBlank()) {
        deleteFilesFromImportDir("$IMPORTS_DIR${File.separator}$catalogFileName")
      }
    }
    // Si quedó un registro antiguo del mismo archivo como importado, se elimina también.
    if (!model.imported && catalogFileName.isNotBlank()) {
      val stored = dataStoreRepository.readImportedModels()
      val cleaned = stored.filterNot { it.fileName.equals(catalogFileName, ignoreCase = true) }
      if (cleaned.size != stored.size) {
        dataStoreRepository.saveImportedModels(importedModels = cleaned)
      }
    }
    // Si el archivo venía del catálogo, la tarjeta tiene que dejar de decir «Instalado».
    markCatalogLinkAsDeleted(model)

    // Update model download status to NotDownloaded.
    val curModelDownloadStatus = uiState.value.modelDownloadStatus.toMutableMap()
    curModelDownloadStatus[model.name] =
      ModelDownloadStatus(status = ModelDownloadStatusType.NOT_DOWNLOADED)

    // Delete model from the list if model is imported as a local model.
    if (model.imported) {
      for (curTask in uiState.value.tasks) {
        val index = curTask.models.indexOf(model)
        if (index >= 0) {
          curTask.models.removeAt(index)
        }
        curTask.updateTrigger.value = System.currentTimeMillis()
      }
      curModelDownloadStatus.remove(model.name)

      // Update data store.
      val importedModels = dataStoreRepository.readImportedModels().toMutableList()
      val importedModelIndex = importedModels.indexOfFirst { it.fileName == model.name }
      if (importedModelIndex >= 0) {
        importedModels.removeAt(importedModelIndex)
      }
      dataStoreRepository.saveImportedModels(importedModels = importedModels)
    }
    val newUiState =
      uiState.value.copy(
        modelDownloadStatus = curModelDownloadStatus,
        tasks = uiState.value.tasks.toList(),
        modelImportingUpdateTrigger = System.currentTimeMillis(),
      )
    _uiState.update { newUiState }

    if (projector != null) deleteProjectorFile(projector.fileName)
  }

  /**
   * Proyector de visión que acompaña a un modelo del catálogo, con el detalle de quién más lo usa.
   * `null` si el modelo no vino del catálogo, no tiene proyector o el archivo ya no está en disco.
   */
  fun projectorFor(model: Model): ProjectorInfo? {
    DownloadLinkStore.attach(context)
    val modelFile = model.downloadFileName.substringAfterLast('/')
    if (modelFile.isBlank()) return null
    val info =
      ProjectorLinks.forModel(
        links = DownloadLinkStore.snapshot(),
        installedModelFiles = installedModelFiles(),
        modelFile = modelFile,
        activeMmproj = EnginePerfStore(context).load().mmproj,
        presetMmprojs = EnginePresetStore(context).all().map { it.mmproj },
      ) ?: return null
    return info.takeIf { File(MmprojFiles.dir(context), it.fileName).exists() }
  }

  /** Borra un proyector de visión desde el gestor de mmproj de la app Modelos. */
  fun deleteMmproj(fileName: String) = deleteProjectorFile(fileName)

  /**
   * Borra el archivo del proyector, devuelve su enlace del catálogo a «sin descargar» y, si era el
   * que usa el motor, lo deselecciona para que no quede apuntando a un archivo inexistente.
   */
  private fun deleteProjectorFile(fileName: String) {
    File(MmprojFiles.dir(context), fileName).delete()
    markCatalogLinkAsDeleted(fileName = fileName)
    val perfStore = EnginePerfStore(context)
    if (perfStore.load().mmproj == fileName) {
      perfStore.save(perfStore.load().copy(mmproj = ""))
    }
  }

  /**
   * Nombres de archivo de los modelos que están instalados de verdad: los registrados en cada tarea
   * (incluidos sus auxiliares) y los importados a mano. Es la lista que decide qué proyectores
   * siguen en uso; los enlaces del catálogo, por sí solos, no cuentan.
   */
  private fun installedModelFiles(): Set<String> {
    val registered =
      uiState.value.tasks.flatMap { task ->
        task.models.flatMap { model ->
          listOf(model.downloadFileName.substringAfterLast('/')) +
            model.extraDataFiles.map { it.downloadFileName.substringAfterLast('/') }
        }
      }
    val imported = dataStoreRepository.readImportedModels().map { it.fileName }
    return (registered + imported).filter { it.isNotBlank() }.toSet()
  }

  /**
   * Al desinstalar desde «Mis modelos», el enlace del catálogo que apuntaba a ese archivo vuelve a
   * «sin descargar». Antes la tarjeta seguía mostrando «Instalado» hasta reiniciar la app.
   */
  private fun markCatalogLinkAsDeleted(model: Model) {
    markCatalogLinkAsDeleted(fileName = model.downloadFileName.substringAfterLast('/'))
  }

  /** Igual que [markCatalogLinkAsDeleted] pero por nombre de archivo (también sirve al proyector). */
  private fun markCatalogLinkAsDeleted(fileName: String) {
    if (fileName.isBlank()) return
    DownloadLinkStore.attach(context)
    DownloadLinkStore.snapshot()
      .filter { it.fileName == fileName && it.state == LinkState.COMPLETED }
      .forEach { link ->
        DownloadLinkStore.update(link.id) {
          it.copy(
            state = LinkState.IDLE,
            receivedBytes = 0L,
            bytesPerSecond = 0L,
            remainingMs = 0L,
            error = "",
          )
        }
      }
  }

  fun initializeModel(
    context: Context,
    task: Task,
    model: Model,
    force: Boolean = false,
    onDone: () -> Unit = {},
  ) {
    viewModelScope.launch(Dispatchers.Default) {
      // BUG-016: el estado puede decir INITIALIZED aunque el motor ya no esté cargado (p. ej. tras
      // una limpieza o un cambio de modelo). Hasta ahora se saltaba la carga y el chat esperaba
      // 180 s para acabar en "El modelo sigue cargando". Se comprueba también el runtime.
      val status = uiState.value.modelInitializationStatus[model.name]?.status
      if (
        !force &&
          status == ModelInitializationStatusType.INITIALIZED &&
          model.runtimeHelper.isModelReady(model)
      ) {
        Log.d(TAG, "Model '${model.name}' has been initialized. Skipping.")
        return@launch
      }
      if (!force && status == ModelInitializationStatusType.INITIALIZED) {
        Log.w(TAG, "Model '${model.name}' figura como INITIALIZED pero el motor no está listo: se recarga")
      }

      // BUG-017: comprobar «ya se está cargando» y marcar «cargando» debe ser UN solo paso. Antes, dos
      // llamadas casi simultáneas (la pantalla y la selección del modelo) pasaban las dos la
      // comprobación y el modelo se cargaba dos veces a la vez (visto en el log: «[GGUF] cargando»
      // duplicado con la misma hora). Ahora la segunda llamada espera y ve que ya se está cargando.
      synchronized(model) {
        // Skip if initialization is in progress.
        if (model.initializing) {
          model.cleanUpAfterInit = false
          Log.d(TAG, "Model '${model.name}' is being initialized. Skipping.")
          return@launch
        }

        // Libera cualquier OTRO modelo de la tarea que siga cargado: dos motores grandes a la vez
        // (el viejo cerrándose mientras el nuevo reserva su caché, p. ej. al subir el contexto de
        // 2048 a 8192) pueden agotar memoria o chocar dentro del código nativo.
        for (other in task.models) {
          if (other.name != model.name && other.instance != null) {
            Log.d(TAG, "Releasing '${other.name}' before initializing '${model.name}'")
            cleanupModel(context = context, task = task, model = other)
          }
        }

        // Clean up.
        cleanupModel(context = context, task = task, model = model)

        // Start initialization.
        Log.d(TAG, "Initializing model '${model.name}'...")
        model.initializing = true
        updateModelInitializationStatus(
          model = model,
          status = ModelInitializationStatusType.INITIALIZING,
        )
      }

      val onDoneFn: (error: String) -> Unit = { error ->
        model.initializing = false
        if (model.instance != null) {
          Log.d(TAG, "Model '${model.name}' initialized successfully")
          updateModelInitializationStatus(
            model = model,
            status = ModelInitializationStatusType.INITIALIZED,
          )
          if (model.cleanUpAfterInit) {
            Log.d(TAG, "Model '${model.name}' needs cleaning up after init.")
            cleanupModel(context = context, task = task, model = model)
          }
          onDone()
        } else if (error.isNotEmpty()) {
          Log.d(TAG, "Model '${model.name}' failed to initialize")
          updateModelInitializationStatus(
            model = model,
            status = ModelInitializationStatusType.ERROR,
            error = error,
          )
        }
      }

      // Call the model initialization function.
      getCustomTaskByTaskId(id = task.id)
        ?.initializeModelFn(
          context = context,
          coroutineScope = viewModelScope,
          model = model,
          onDone = onDoneFn,
        )
    }
  }

  fun cleanupModel(
    context: Context,
    task: Task,
    model: Model,
    instanceToCleanUp: Any? = model.instance,
    onDone: () -> Unit = {},
  ) {
    if (instanceToCleanUp != null && instanceToCleanUp !== model.instance) {
      Log.d(TAG, "Stale cleanup request for ${model.name}. Aborting.")
      onDone()
      return
    }

    if (model.instance != null) {
      model.cleanUpAfterInit = false
      Log.d(TAG, "Cleaning up model '${model.name}'...")
      val onDoneFn: () -> Unit = {
        model.instance = null
        model.initializing = false
        updateModelInitializationStatus(
          model = model,
          status = ModelInitializationStatusType.NOT_INITIALIZED,
        )
        Log.d(TAG, "Clean up model '${model.name}' done")
        onDone()
      }
      getCustomTaskByTaskId(id = task.id)
        ?.cleanUpModelFn(
          context = context,
          coroutineScope = viewModelScope,
          model = model,
          onDone = onDoneFn,
        )
    } else {
      // When model is being initialized and we are trying to clean it up at same time, we mark it
      // to clean up and it will be cleaned up after initialization is done.
      if (model.initializing) {
        Log.d(
          TAG,
          "Model '${model.name}' is still initializing.. Will clean up after it is done initializing",
        )
        model.cleanUpAfterInit = true
      }
    }
  }

  fun setDownloadStatus(curModel: Model, status: ModelDownloadStatus) {
    // Update model download progress.
    val curModelDownloadStatus = uiState.value.modelDownloadStatus.toMutableMap()
    curModelDownloadStatus[curModel.name] = status
    val newUiState = uiState.value.copy(modelDownloadStatus = curModelDownloadStatus)

    // Delete downloaded file if status is failed or not_downloaded.
    if (
      status.status == ModelDownloadStatusType.FAILED ||
        status.status == ModelDownloadStatusType.NOT_DOWNLOADED
    ) {
      deleteFileFromExternalFilesDir(curModel.downloadFileName)
    }

    _uiState.update { newUiState }
  }

  fun setInitializationStatus(model: Model, status: ModelInitializationStatus) {
    val curStatus = uiState.value.modelInitializationStatus.toMutableMap()
    if (curStatus.containsKey(model.name)) {
      val initializedBackends = curStatus[model.name]?.initializedBackends ?: setOf()
      val backend = backendKey(model)
      val newInitializedBackends =
        if (status.status == ModelInitializationStatusType.INITIALIZED) {
          initializedBackends + backend
        } else {
          initializedBackends
        }
      curStatus[model.name] = status.copy(initializedBackends = newInitializedBackends)
      _uiState.update { _uiState.value.copy(modelInitializationStatus = curStatus) }
    }
  }

  fun addTextInputHistory(text: String) {
    if (uiState.value.textInputHistory.indexOf(text) < 0) {
      val newHistory = uiState.value.textInputHistory.toMutableList()
      newHistory.add(0, text)
      if (newHistory.size > TEXT_INPUT_HISTORY_MAX_SIZE) {
        newHistory.removeAt(newHistory.size - 1)
      }
      _uiState.update { _uiState.value.copy(textInputHistory = newHistory) }
      dataStoreRepository.saveTextInputHistory(_uiState.value.textInputHistory)
    } else {
      promoteTextInputHistoryItem(text)
    }
  }

  fun promoteTextInputHistoryItem(text: String) {
    val index = uiState.value.textInputHistory.indexOf(text)
    if (index >= 0) {
      val newHistory = uiState.value.textInputHistory.toMutableList()
      newHistory.removeAt(index)
      newHistory.add(0, text)
      _uiState.update { _uiState.value.copy(textInputHistory = newHistory) }
      dataStoreRepository.saveTextInputHistory(_uiState.value.textInputHistory)
    }
  }

  fun deleteTextInputHistory(text: String) {
    val index = uiState.value.textInputHistory.indexOf(text)
    if (index >= 0) {
      val newHistory = uiState.value.textInputHistory.toMutableList()
      newHistory.removeAt(index)
      _uiState.update { _uiState.value.copy(textInputHistory = newHistory) }
      dataStoreRepository.saveTextInputHistory(_uiState.value.textInputHistory)
    }
  }

  fun clearTextInputHistory() {
    _uiState.update { _uiState.value.copy(textInputHistory = mutableListOf()) }
    dataStoreRepository.saveTextInputHistory(_uiState.value.textInputHistory)
  }

  fun readThemeOverride(): Theme {
    return dataStoreRepository.readTheme()
  }

  fun saveThemeOverride(theme: Theme) {
    dataStoreRepository.saveTheme(theme = theme)
  }

  fun getModelUrlResponse(model: Model, accessToken: String? = null): Int {
    try {
      val url = URL(model.url)
      val connection = url.openConnection() as HttpURLConnection
      if (accessToken != null) {
        connection.setRequestProperty("Authorization", "Bearer $accessToken")
      }
      connection.connect()

      // Report the result.
      return connection.responseCode
    } catch (e: Exception) {
      Log.e(TAG, "$e")
      return -1
    }
  }

  /**
   * Registra en la lista de modelos los enlaces que ya terminaron de descargarse. Se llama desde
   * Descargas (y al usar un modelo) para que un archivo bajado en segundo plano aparezca también
   * en Visión cuando corresponde, sin depender de que la pantalla siga abierta.
   */
  /**
   * Allowlist oficial (assets y luego caché en disco) para heredar la configuración de los modelos
   * LiteRT que llegan desde Descargas. Se lee una sola vez por sesión de la app.
   */
  private val allowlistForDownloads: ModelAllowlist? by lazy {
    readModelAllowlistFromAssets() ?: readModelAllowlistFromDisk()
  }

  /** Nombres de archivo (en minúsculas) de los modelos recomendados del allowlist. */
  private val allowlistFileNames: Set<String> by lazy {
    allowlistForDownloads?.models?.map { it.modelFile.lowercase() }?.toSet() ?: emptySet()
  }

  /**
   * True si el archivo corresponde a un modelo del allowlist (recomendado). Esos archivos los usa
   * el modelo oficial —aunque se hayan descargado desde el catálogo a `__imports`— y no deben
   * registrarse como un modelo importado extra (antes salían duplicados y el recomendado parecía
   * no instalado, p. ej. en «Entender audio»).
   */
  private fun isAllowlistModelFile(fileName: String): Boolean =
    fileName.isNotBlank() && fileName.lowercase() in allowlistFileNames

  /** Marca como instalado el modelo recomendado cuyo archivo está en `__imports`. */
  private fun markAllowlistFileInstalled(fileName: String, sizeBytes: Long) {
    val matching =
      uiState.value.tasks.flatMap { it.models }.filter {
        it.downloadFileName.substringAfterLast('/').equals(fileName, ignoreCase = true)
      }
    if (matching.isEmpty()) return
    val statuses = uiState.value.modelDownloadStatus.toMutableMap()
    matching.forEach { model ->
      statuses[model.name] =
        ModelDownloadStatus(
          status = ModelDownloadStatusType.SUCCEEDED,
          receivedBytes = sizeBytes,
          totalBytes = sizeBytes,
        )
    }
    uiState.value.tasks.forEach { it.updateTrigger.value = System.currentTimeMillis() }
    _uiState.update {
      it.copy(
        modelDownloadStatus = statuses,
        modelImportingUpdateTrigger = System.currentTimeMillis(),
      )
    }
  }

  fun syncDownloadLinks() {
    val store = com.google.ai.edge.gallery.data.downloads.DownloadLinkStore
    store.attach(context)
    // Limpia registros antiguos de archivos recomendados que se hubieran guardado como importados.
    val storedImported = dataStoreRepository.readImportedModels()
    val cleanedImported =
      storedImported.filterNot { isAllowlistModelFile(it.fileName) }
    if (cleanedImported.size != storedImported.size) {
      dataStoreRepository.saveImportedModels(importedModels = cleanedImported)
    }
    val known = cleanedImported.map { it.fileName }.toSet()
    // Los modelos oficiales (LiteRT) traen su ajuste fino en el allowlist: mismos tokens máximos,
    // topK/topP/temperatura, visión, audio y «pensamiento» que si se descargaran desde el catálogo
    // de la app. Los GGUF siguen con el ajuste genérico.
    val allowedByFile =
      allowlistForDownloads?.models?.associateBy { it.modelFile.lowercase() } ?: emptyMap()
    store
      .snapshot()
      .filter {
        it.state == com.google.ai.edge.gallery.data.downloads.LinkState.COMPLETED &&
          it.kind == com.google.ai.edge.gallery.data.downloads.LinkKind.MODEL &&
          it.fileName !in known
      }
      .forEach { link ->
        if (isAllowlistModelFile(link.fileName)) {
          // El archivo ya es el del modelo recomendado: se marca instalado en lugar de duplicarlo.
          markAllowlistFileInstalled(link.fileName, link.sizeBytes)
          return@forEach
        }
        val allowed = allowedByFile[link.fileName.lowercase()]
        val tuning = allowed?.defaultConfig
        // CPU primero: el acelerador por defecto es el primer elemento de la lista. Los modelos
        // descargados (LiteRT oficiales, conversiones abliteradas y GGUF) arrancan en CPU, que es
        // lo que funciona de forma estable en este dispositivo. GPU sigue disponible para quien
        // quiera activarla desde «Editar» o en la configuración del modelo.
        val accelerators =
          listOf(Accelerator.CPU.label, Accelerator.GPU.label)
        addImportedLlmModel(
          ImportedModel.newBuilder()
            .setFileName(link.fileName)
            .setFileSize(link.sizeBytes)
            .setLlmConfig(
              com.google.ai.edge.gallery.proto.LlmConfig.newBuilder()
                .addAllCompatibleAccelerators(accelerators)
                .setDefaultMaxTokens(tuning?.maxTokens ?: 4096)
                .setDefaultTopk(tuning?.topK ?: com.google.ai.edge.gallery.data.DEFAULT_TOPK)
                .setDefaultTopp(tuning?.topP ?: com.google.ai.edge.gallery.data.DEFAULT_TOPP)
                .setDefaultTemperature(
                  tuning?.temperature ?: com.google.ai.edge.gallery.data.DEFAULT_TEMPERATURE
                )
                .setSupportImage(link.vision || allowed?.llmSupportImage == true)
                .setSupportAudio(allowed?.llmSupportAudio == true)
                .setSupportMobileActions(allowed?.llmSupportMobileActions == true)
                .setSupportThinking(allowed?.llmSupportThinking == true)
                .build()
            )
            .build()
        )
      }
  }

  /** Relee el disco y devuelve a «sin descargar» los enlaces cuyo archivo ya no está. */
  fun reconcileDownloadLinks() {
    DownloadLinkStore.attach(context)
    DownloadLinkStore.reconcileFiles(context)
  }

  /**
   * Archivos que no le sirven a ningún modelo: descargas a medias, modelos que ya no están
   * registrados y proyectores de visión sin modelo. Solo analiza; no borra nada hasta que el
   * usuario confirma en «Limpiar residuos».
   */
  fun scanResidues(): ResidueReport {
    DownloadLinkStore.attach(context)
    val links = DownloadLinkStore.snapshot()
    // Todos los archivos que la app cree que forman parte de un modelo (principal y auxiliares):
    // nunca se proponen como huérfanos. Un split de LiteRT usa varios archivos y borrar uno lo
    // rompería.
    val registeredFiles =
      uiState.value.tasks.flatMap { task ->
        task.models.flatMap { model ->
          listOf(model.downloadFileName.substringAfterLast('/')) +
            model.extraDataFiles.map { it.downloadFileName.substringAfterLast('/') }
        }
      }
    val knownModelNames =
      dataStoreRepository.readImportedModels().map { it.fileName }.toSet() +
        links.map { it.fileName } +
        registeredFiles
    // Un proyector solo cuenta como «en uso» si su modelo sigue instalado, si es el que usa el
    // motor ahora mismo o si lo referencia un motor guardado. Antes bastaba con que existiera el
    // enlace del catálogo: el archivo nunca se ofrecía como residuo y se quedaba para siempre.
    val mmprojInUse =
      ProjectorLinks.inUse(
        links = links,
        installedModelFiles = installedModelFiles(),
        activeMmproj = EnginePerfStore(context).load().mmproj,
        presetMmprojs = EnginePresetStore(context).all().map { it.mmproj },
      )
    // Una descarga en marcha, en pausa o fallida conserva su `.part` para poder reanudarse: no es
    // un residuo y borrarlo rompería la descarga mientras el worker sigue escribiendo.
    val activePartials =
      links
        .filter {
          it.state == LinkState.DOWNLOADING ||
            it.state == LinkState.PAUSED ||
            it.state == LinkState.FAILED
        }
        .map { DownloadLinkStore.pathFor(context, it).name + ResidueScanner.PART_SUFFIX }
        .toSet()
    return ResidueScanner.scan(
      importsDir = File(externalFilesDir, IMPORTS_DIR),
      mmprojDir = MmprojFiles.dir(context),
      knownModelNames = knownModelNames,
      mmprojInUse = mmprojInUse.filter { it.isNotBlank() }.toSet(),
      activePartialNames = activePartials,
    )
  }

  /** Borra los residuos ya analizados y devuelve los bytes liberados. */
  fun cleanResidues(report: ResidueReport): Long = report.deleteAll()

  fun addImportedLlmModel(info: ImportedModel) {
    Log.d(TAG, "adding imported llm model: $info")

    // Si el archivo es el de un modelo recomendado (p. ej. importado a mano), el allowlist ya lo
    // representa y lee el archivo de `__imports`: no se crea un modelo importado duplicado.
    if (isAllowlistModelFile(info.fileName)) {
      markAllowlistFileInstalled(info.fileName, info.fileSize)
      return
    }

    // Create model.
    val model = createModelFromImportedModelInfo(info = info)

    val setOfTasks =
      mutableSetOf(
        BuiltInTaskId.LLM_CHAT,
        BuiltInTaskId.LLM_ASK_IMAGE,
        BuiltInTaskId.LLM_ASK_AUDIO,
        BuiltInTaskId.LLM_PROMPT_LAB,
        BuiltInTaskId.LLM_MOBILE_ACTIONS,
        BuiltInTaskId.LLM_AGENT_CHAT,
      )
    for (task in getTasksByIds(ids = setOfTasks)) {
      // Remove duplicated imported model if existed.
      if (task.models.removeAll { info.fileName == it.name && it.imported }) {
        Log.d(TAG, "duplicated imported model found in task. Removing it first")
      }
      if (
        (task.id == BuiltInTaskId.LLM_ASK_IMAGE && model.llmSupportImage) ||
          (task.id == BuiltInTaskId.LLM_ASK_AUDIO && model.llmSupportAudio) ||
          (task.id == BuiltInTaskId.LLM_MOBILE_ACTIONS && model.llmSupportMobileActions) ||
          (task.id != BuiltInTaskId.LLM_ASK_IMAGE &&
            task.id != BuiltInTaskId.LLM_ASK_AUDIO &&
            task.id != BuiltInTaskId.LLM_MOBILE_ACTIONS)
      ) {
        task.models.add(model)
        model.preProcess()
      }
      task.updateTrigger.value = System.currentTimeMillis()
    }

    // Add initial status and states.
    val modelDownloadStatus = uiState.value.modelDownloadStatus.toMutableMap()
    val modelInstances = uiState.value.modelInitializationStatus.toMutableMap()
    modelDownloadStatus[model.name] =
      ModelDownloadStatus(
        status = ModelDownloadStatusType.SUCCEEDED,
        receivedBytes = info.fileSize,
        totalBytes = info.fileSize,
      )
    modelInstances[model.name] =
      ModelInitializationStatus(status = ModelInitializationStatusType.NOT_INITIALIZED)

    // Update ui state.
    _uiState.update {
      uiState.value.copy(
        tasks = uiState.value.tasks.toList(),
        modelDownloadStatus = modelDownloadStatus,
        modelInitializationStatus = modelInstances,
        modelImportingUpdateTrigger = System.currentTimeMillis(),
      )
    }

    // Add to data store.
    val importedModels = dataStoreRepository.readImportedModels().toMutableList()
    if (importedModels.removeAll { info.fileName == it.fileName }) {
      Log.d(TAG, "duplicated imported model found in data store. Removing it first")
    }
    importedModels.add(info)
    dataStoreRepository.saveImportedModels(importedModels = importedModels)
  }

  fun addImportedSdModel(fileName: String, fileSize: Long) {
    val model = createImportedSdModel(fileName = fileName, fileSize = fileSize)

    val task = getTasksByIds(ids = setOf(BuiltInTaskId.IMAGE_GEN)).firstOrNull() ?: return
    val existingIndex = task.models.indexOfFirst { it.name == model.name && it.imported }
    if (existingIndex >= 0) task.models.removeAt(existingIndex)
    task.models.add(model)
    model.preProcess()
    task.updateTrigger.value = System.currentTimeMillis()

    val modelDownloadStatus = uiState.value.modelDownloadStatus.toMutableMap()
    val modelInstances = uiState.value.modelInitializationStatus.toMutableMap()
    modelDownloadStatus[model.name] = ModelDownloadStatus(
      status = ModelDownloadStatusType.SUCCEEDED,
      receivedBytes = fileSize,
      totalBytes = fileSize,
    )
    modelInstances[model.name] =
      ModelInitializationStatus(status = ModelInitializationStatusType.NOT_INITIALIZED)

    _uiState.update {
      uiState.value.copy(
        tasks = uiState.value.tasks.toList(),
        modelDownloadStatus = modelDownloadStatus,
        modelInitializationStatus = modelInstances,
        modelImportingUpdateTrigger = System.currentTimeMillis(),
      )
    }
  }

  private fun createImportedSdModel(fileName: String, fileSize: Long): Model =
    Model(
      name = fileName,
      info = context.getString(R.string.misc1_sd_model_info),
      url = "",
      sizeInBytes = fileSize,
      downloadFileName = "$SD_IMPORTS_DIR/$fileName",
      configs = mutableListOf(
        NumberSliderConfig(
          key = ConfigKey("sd_steps", context.getString(R.string.misc1_sd_steps_label)),
          sliderMin = 1f, sliderMax = 50f, defaultValue = 20f,
          valueType = ValueType.INT, needReinitialization = false,
        ),
        NumberSliderConfig(
          key = ConfigKey("sd_cfg", context.getString(R.string.misc1_sd_cfg_label)),
          sliderMin = 1f, sliderMax = 20f, defaultValue = 7.5f,
          valueType = ValueType.FLOAT, needReinitialization = false,
        ),
      ),
      showBenchmarkButton = false,
      showRunAgainButton = false,
      imported = true,
    ).also { it.preProcess() }

  fun getTokenStatusAndData(): TokenStatusAndData {
    // Try to load token data from DataStore.
    var tokenStatus = TokenStatus.NOT_STORED
    Log.d(TAG, "Reading token data from data store...")
    val tokenData = dataStoreRepository.readAccessTokenData()

    // Token exists.
    if (tokenData != null && tokenData.accessToken.isNotEmpty()) {
      Log.d(TAG, "Token exists and loaded.")

      // Check expiration (with 5-minute buffer).
      val curTs = System.currentTimeMillis()
      val expirationTs = tokenData.expiresAtMs - 5 * 60
      Log.d(
        TAG,
        "Checking whether token has expired or not. Current ts: $curTs, expires at: $expirationTs",
      )
      if (curTs >= expirationTs) {
        Log.d(TAG, "Token expired!")
        tokenStatus = TokenStatus.EXPIRED
      } else {
        Log.d(TAG, "Token not expired.")
        tokenStatus = TokenStatus.NOT_EXPIRED
        curAccessToken = tokenData.accessToken
      }
    } else {
      Log.d(TAG, "Token doesn't exists.")
    }

    return TokenStatusAndData(status = tokenStatus, data = tokenData)
  }

  fun getAuthorizationRequest(): AuthorizationRequest {
    return AuthorizationRequest.Builder(
        ProjectConfig.authServiceConfig,
        ProjectConfig.clientId,
        ResponseTypeValues.CODE,
        ProjectConfig.redirectUri.toUri(),
      )
      .setScope("read-repos")
      .build()
  }

  fun handleAuthResult(result: ActivityResult, onTokenRequested: (TokenRequestResult) -> Unit) {
    val dataIntent = result.data
    if (dataIntent == null) {
      onTokenRequested(
        TokenRequestResult(
          status = TokenRequestResultType.FAILED,
          errorMessage = "Empty auth result",
        )
      )
      return
    }

    val response = AuthorizationResponse.fromIntent(dataIntent)
    val exception = AuthorizationException.fromIntent(dataIntent)

    when {
      response?.authorizationCode != null -> {
        // Authorization successful, exchange the code for tokens
        var errorMessage: String? = null
        authService.performTokenRequest(response.createTokenExchangeRequest()) {
          tokenResponse,
          tokenEx ->
          if (tokenResponse != null) {
            if (tokenResponse.accessToken == null) {
              errorMessage = "Empty access token"
            } else if (tokenResponse.refreshToken == null) {
              errorMessage = "Empty refresh token"
            } else if (tokenResponse.accessTokenExpirationTime == null) {
              errorMessage = "Empty expiration time"
            } else {
              // Token exchange successful. Store the tokens securely
              Log.d(TAG, "Token exchange successful. Storing tokens...")
              saveAccessToken(
                accessToken = tokenResponse.accessToken!!,
                refreshToken = tokenResponse.refreshToken!!,
                expiresAt = tokenResponse.accessTokenExpirationTime!!,
              )
              curAccessToken = tokenResponse.accessToken!!
              Log.d(TAG, "Token successfully saved.")
            }
          } else if (tokenEx != null) {
            errorMessage = "Token exchange failed: ${tokenEx.message}"
          } else {
            errorMessage = "Token exchange failed"
          }
          if (errorMessage == null) {
            onTokenRequested(TokenRequestResult(status = TokenRequestResultType.SUCCEEDED))
          } else {
            onTokenRequested(
              TokenRequestResult(
                status = TokenRequestResultType.FAILED,
                errorMessage = errorMessage,
              )
            )
          }
        }
      }

      exception != null -> {
        onTokenRequested(
          TokenRequestResult(
            status =
              if (exception.message == "User cancelled flow") TokenRequestResultType.USER_CANCELLED
              else TokenRequestResultType.FAILED,
            errorMessage = exception.message,
          )
        )
      }

      else -> {
        onTokenRequested(TokenRequestResult(status = TokenRequestResultType.USER_CANCELLED))
      }
    }
  }

  fun saveAccessToken(accessToken: String, refreshToken: String, expiresAt: Long) {
    dataStoreRepository.saveAccessTokenData(
      accessToken = accessToken,
      refreshToken = refreshToken,
      expiresAt = expiresAt,
    )
  }

  fun clearAccessToken() {
    dataStoreRepository.clearAccessTokenData()
  }

  // TODO: b/494029782 - Both litertlm and aicore download and storage should be unified into a
  // model repository.
  private fun checkAICoreModelStatuses() {
    viewModelScope.launch(Dispatchers.Main) {
      val aicoreModels =
        uiState.value.tasks
          .flatMap { it.models }
          .filter { it.runtimeType == RuntimeType.AICORE }
          .distinctBy { it.name }

      // Proactively attempt AICore model download upon app startup.
      for (model in aicoreModels) {
        downloadModel(task = null, model = model)
      }
    }
  }

  private fun processPendingDownloads() {
    // Cancel all pending downloads for the retrieved models.
    downloadRepository.cancelAll {
      Log.d(TAG, "All workers are cancelled.")

      viewModelScope.launch(Dispatchers.Main) {
        val checkedModelNames = mutableSetOf<String>()
        val tokenStatusAndData = getTokenStatusAndData()
        for (task in uiState.value.tasks) {
          for (model in task.models) {
            if (checkedModelNames.contains(model.name)) {
              continue
            }

            // Start download for partially downloaded models.
            val downloadStatus = uiState.value.modelDownloadStatus[model.name]?.status
            if (downloadStatus == ModelDownloadStatusType.PARTIALLY_DOWNLOADED) {
              if (
                tokenStatusAndData.status == TokenStatus.NOT_EXPIRED &&
                  tokenStatusAndData.data != null
              ) {
                model.accessToken = tokenStatusAndData.data.accessToken
              }
              Log.d(TAG, "Sending a new download request for '${model.name}'")
              downloadRepository.downloadModel(
                task = task,
                model = model,
                onStatusUpdated = this@ModelManagerViewModel::setDownloadStatus,
              )
            }

            checkedModelNames.add(model.name)
          }
        }
      }
    }
  }

  fun loadModelAllowlist() {
    _uiState.update {
      uiState.value.copy(loadingModelAllowlist = true, loadingModelAllowlistError = "")
    }

    viewModelScope.launch(Dispatchers.IO) {
      try {
        // Load model allowlist json.
        var modelAllowlist: ModelAllowlist? = null

        // Try to read the test allowlist first.
        Log.d(TAG, "Loading test model allowlist.")
        modelAllowlist = readModelAllowlistFromDisk(fileName = MODEL_ALLOWLIST_TEST_FILENAME)

        // Local test only.
        if (TEST_MODEL_ALLOW_LIST.isNotEmpty()) {
          Log.d(TAG, "Loading local model allowlist for testing.")
          val gson = Gson()
          try {
            modelAllowlist = gson.fromJson(TEST_MODEL_ALLOW_LIST, ModelAllowlist::class.java)
          } catch (e: JsonSyntaxException) {
            Log.e(TAG, "Failed to parse local test json", e)
          }
        }

        if (modelAllowlist == null) {
          // Always use bundled assets first so app-version-controlled URLs take effect immediately.
          Log.d(TAG, "Loading model allowlist from assets")
          modelAllowlist = readModelAllowlistFromAssets()

          if (modelAllowlist == null) {
            // Fall back to disk cache if assets somehow fails.
            Log.w(TAG, "Failed to load model allowlist from assets. Trying disk cache")
            modelAllowlist = readModelAllowlistFromDisk()
          }
        }

        if (modelAllowlist == null) {
          _uiState.update {
            uiState.value.copy(
              loadingModelAllowlist = false,
              loadingModelAllowlistError = context.getString(R.string.misc1_allowlist_load_failed)
            )
          }
          return@launch
        }

        Log.d(TAG, "Allowlist: $modelAllowlist")

        val isAICoreAvailable by lazy {
          // Build a fast-lookup set of all supported device models.
          // This extracts the models from all allowed groups, flattens them into a single stream,
          // lowercases them for case-insensitive matching, and stores them in a Set.
          val allowedDeviceModelsSet =
            modelAllowlist.aicoreRequirements
              ?.allowedDeviceGroups
              ?.asSequence()
              ?.flatMap { it.deviceModels }
              ?.map { it.lowercase() }
              ?.toSet()
          isAICoreSupported(allowedDeviceModelsSet)
        }

        // Convert models in the allowlist.
        val curTasks = getActiveCustomTasks().map { it.task }
        val nameToModel = mutableMapOf<String, Model>()
        for (allowedModel in modelAllowlist.models) {
          if (allowedModel.disabled == true) {
            continue
          }

          if (allowedModel.runtimeType == RuntimeType.AICORE && !isAICoreAvailable) {
            continue
          }

          // Ignore the allowedModel if its accelerator is only npu and this device's soc is not in
          // its socToModelFiles.
          val accelerators = allowedModel.defaultConfig.accelerators ?: ""
          val acceleratorList = accelerators.split(",").map { it.trim() }.filter { it.isNotEmpty() }
          if (acceleratorList.size == 1 && acceleratorList[0] == "npu") {
            val socToModelFiles = allowedModel.socToModelFiles
            if (socToModelFiles != null && !socToModelFiles.containsKey(SOC)) {
              Log.d(
                TAG,
                "Ignoring model '${allowedModel.name}' because it's NPU-only and not supported on SOC: $SOC",
              )
              continue
            }
          }

          val model = allowedModel.toModel()
          nameToModel.put(model.name, model)
          for (taskType in allowedModel.taskTypes) {
            val task = curTasks.find { it.id == taskType }
            // Guard against duplicates when loadModelAllowlist() is called more than once
            // (e.g. activity recreation). Tasks like WhisperTask/ImageGenTask pre-populate
            // their models list in the constructor, so we must not clear it wholesale.
            if (task != null && task.models.none { it.name == model.name }) {
              task.models.add(model)
            }

            if (task?.id == BuiltInTaskId.LLM_TINY_GARDEN) {
              val newConfigs = model.configs.toMutableList()
              newConfigs.add(RESET_CONVERSATION_TURN_COUNT_CONFIG)
              model.configs = newConfigs
            }
          }
        }

        // Find models from allowlist if a task's `modelNames` field is not empty.
        for (task in curTasks) {
          if (task.modelNames.isNotEmpty()) {
            for (modelName in task.modelNames) {
              val model = nameToModel[modelName]
              if (model == null) {
                Log.w(TAG, "Model '${modelName}' in task '${task.label}' not found in allowlist.")
                continue
              }
              if (task.models.none { it.name == model.name }) {
                task.models.add(model)
              }
            }
          }
        }

        // Process all tasks.
        processTasks()

        // Update UI state.
        _uiState.update {
          createUiState()
            .copy(
              loadingModelAllowlist = false,
              tasks = curTasks,
              tasksByCategory = groupTasksByCategory(),
            )
        }

        // Process pending downloads.
        processPendingDownloads()

        // Wait for AICore models statuses and update download indicators
        checkAICoreModelStatuses()
      } catch (e: Exception) {
        e.printStackTrace()
        _uiState.update {
          uiState.value.copy(
            loadingModelAllowlist = false,
            loadingModelAllowlistError =
              context.getString(R.string.misc1_allowlist_unexpected_error)
          )
        }
      }
    }
  }

  fun clearLoadModelAllowlistError() {
    val curTasks = getActiveCustomTasks().map { it.task }
    processTasks()
    _uiState.update {
      createUiState()
        .copy(
          loadingModelAllowlist = false,
          tasks = curTasks,
          loadingModelAllowlistError = "",
          tasksByCategory = groupTasksByCategory(),
        )
    }
  }

  private var idleUnloadJob: Job? = null

  /**
   * Ligereza: si la app pasa un rato en segundo plano (sin estar generando), se libera el modelo
   * para devolver la RAM al sistema. Al volver al chat se recarga solo (ver ChatView).
   */
  fun setAppInForeground(foreground: Boolean) {
    lifecycleProvider.isAppInForeground = foreground
    idleUnloadJob?.cancel()
    idleUnloadJob = null
    if (foreground) return
    idleUnloadJob =
      viewModelScope.launch(Dispatchers.Default) {
        delay(IDLE_UNLOAD_MS)
        if (lifecycleProvider.isAppInForeground) return@launch
        for (task in uiState.value.tasks) {
          for (model in task.models) {
            val inst = model.instance ?: continue
            if (inst is com.google.ai.edge.gallery.engine.LlamaCppEngine && inst.isGenerating) continue
            Log.d(TAG, "Liberando '${model.name}' por inactividad en segundo plano")
            cleanupModel(context = context, task = task, model = model)
          }
        }
      }
  }

  private fun saveModelAllowlistToDisk(modelAllowlistContent: String) {
    try {
      Log.d(TAG, "Saving model allowlist to disk...")
      val file = File(externalFilesDir, MODEL_ALLOWLIST_FILENAME)
      file.writeText(modelAllowlistContent)
      Log.d(TAG, "Done: saving model allowlist to disk.")
    } catch (e: Exception) {
      Log.e(TAG, "failed to write model allowlist to disk", e)
    }
  }

  private fun readModelAllowlistFromDisk(
    fileName: String = MODEL_ALLOWLIST_FILENAME
  ): ModelAllowlist? {
    try {
      Log.d(TAG, "Reading model allowlist from disk: $fileName")
      val baseDir =
        if (fileName == MODEL_ALLOWLIST_TEST_FILENAME) File("/data/local/tmp") else externalFilesDir
      val file = File(baseDir, fileName)
      if (file.exists()) {
        val content = file.readText()
        Log.d(TAG, "Model allowlist content from local file: $content")

        val gson = Gson()
        return gson.fromJson(content, ModelAllowlist::class.java)
      }
    } catch (e: Exception) {
      Log.e(TAG, "failed to read model allowlist from disk", e)
      return null
    }

    return null
  }

  private fun readModelAllowlistFromAssets(): ModelAllowlist? {
    try {
      Log.d(TAG, "Reading model allowlist from assets...")
      val content = context.assets.open(MODEL_ALLOWLIST_FILENAME).bufferedReader().use { it.readText() }
      Log.d(TAG, "Model allowlist content from assets: $content")
      val gson = Gson()
      return gson.fromJson(content, ModelAllowlist::class.java)
    } catch (e: Exception) {
      Log.e(TAG, "failed to read model allowlist from assets", e)
      return null
    }
  }

  private fun isModelPartiallyDownloaded(model: Model): Boolean {
    if (model.localModelFilePathOverride.isNotEmpty()) {
      return false
    }

    // A model is partially downloaded when the tmp file exists.
    val tmpFilePath =
      model.getPath(context = context, fileName = "${model.downloadFileName}.$TMP_FILE_EXT")
    return File(tmpFilePath).exists()
  }

  private fun createEmptyUiState(): ModelManagerUiState {
    return ModelManagerUiState(
      tasks = listOf(),
      tasksByCategory = mapOf(),
      modelDownloadStatus = mapOf(),
      modelInitializationStatus = mapOf(),
    )
  }

  private fun createUiState(): ModelManagerUiState {
    val modelDownloadStatus: MutableMap<String, ModelDownloadStatus> = mutableMapOf()
    val modelInstances: MutableMap<String, ModelInitializationStatus> = mutableMapOf()
    val tasks: MutableMap<String, Task> = mutableMapOf()
    val checkedModelNames = mutableSetOf<String>()
    for (customTask in getActiveCustomTasks()) {
      val task = customTask.task
      tasks.put(key = task.id, value = task)
      for (model in task.models) {
        if (checkedModelNames.contains(model.name)) {
          continue
        }
        modelDownloadStatus[model.name] = getModelDownloadStatus(model = model)
        modelInstances[model.name] =
          ModelInitializationStatus(status = ModelInitializationStatusType.NOT_INITIALIZED)
        checkedModelNames.add(model.name)
      }
    }

    // Load imported models.
    // distinctBy: evita entradas repetidas si el mismo archivo se importó varias veces.
    for (importedModel in dataStoreRepository.readImportedModels().distinctBy { it.fileName }) {
      // Los archivos de modelos recomendados los representa el allowlist; si quedó un registro
      // antiguo de cuando se descargaron desde el catálogo, no se añade como extra duplicado.
      if (isAllowlistModelFile(importedModel.fileName)) {
        continue
      }
      Log.d(TAG, "stored imported model: $importedModel")

      // Create model.
      val model = createModelFromImportedModelInfo(info = importedModel)
      // Los ajustes de «Editar» se aplican antes de repartir el modelo por tareas: así, si el
      // usuario activó imagen/audio/Mobile Actions, el modelo aparece en esas apps desde el arranque.
      applyModelOverrides(model)

      // Reemplaza el importado previo con el mismo nombre en cada tarea. `loadModelAllowlist()` se
      // vuelve a llamar al recrear la actividad (cambio de idioma, rotación...) y el ViewModel
      // conserva las mismas tareas: sin quitar el anterior, el modelo importado se duplicaba en
      // `task.models` y Compose crasheaba por clave repetida en la lista.
      fun putImported(taskId: String) {
        val task = tasks.get(key = taskId) ?: return
        task.models.removeAll { it.imported && it.name == model.name }
        task.models.add(model)
      }
      putImported(BuiltInTaskId.LLM_CHAT)
      putImported(BuiltInTaskId.LLM_PROMPT_LAB)
      putImported(BuiltInTaskId.LLM_AGENT_CHAT)
      if (model.llmSupportImage) putImported(BuiltInTaskId.LLM_ASK_IMAGE)
      if (model.llmSupportAudio) putImported(BuiltInTaskId.LLM_ASK_AUDIO)
      if (model.llmSupportMobileActions) putImported(BuiltInTaskId.LLM_MOBILE_ACTIONS)

      // Update status.
      modelDownloadStatus[model.name] =
        ModelDownloadStatus(
          status = ModelDownloadStatusType.SUCCEEDED,
          receivedBytes = importedModel.fileSize,
          totalBytes = importedModel.fileSize,
        )
    }

    // Load imported SD models by scanning the sd imports directory.
    val sdImportsDir = File(externalFilesDir, SD_IMPORTS_DIR)
    if (sdImportsDir.exists()) {
      for (file in sdImportsDir.listFiles { _, name -> name.endsWith(".gguf") } ?: emptyArray()) {
        val model = createImportedSdModel(fileName = file.name, fileSize = file.length())
        tasks.get(key = BuiltInTaskId.IMAGE_GEN)?.let { task ->
          task.models.removeAll { it.imported && it.name == model.name }
          task.models.add(model)
        }
        modelDownloadStatus[model.name] = ModelDownloadStatus(
          status = ModelDownloadStatusType.SUCCEEDED,
          receivedBytes = file.length(),
          totalBytes = file.length(),
        )
        modelInstances[model.name] =
          ModelInitializationStatus(status = ModelInitializationStatusType.NOT_INITIALIZED)
      }
    }

    val textInputHistory = dataStoreRepository.readTextInputHistory()
    Log.d(TAG, "text input history: $textInputHistory")

    Log.d(TAG, "model download status: $modelDownloadStatus")
    return ModelManagerUiState(
      tasks = getActiveCustomTasks().map { it.task }.toList(),
      tasksByCategory = mapOf(),
      modelDownloadStatus = modelDownloadStatus,
      modelInitializationStatus = modelInstances,
      textInputHistory = textInputHistory,
    )
  }

  private fun createModelFromImportedModelInfo(info: ImportedModel): Model {
    val accelerators: MutableList<Accelerator> =
      info.llmConfig.compatibleAcceleratorsList
        .mapNotNull { acceleratorLabel ->
          when (acceleratorLabel.trim()) {
            Accelerator.GPU.label -> Accelerator.GPU
            Accelerator.CPU.label -> Accelerator.CPU
            Accelerator.NPU.label -> Accelerator.NPU
            else -> null // Ignore unknown accelerator labels
          }
        }
        .toMutableList()
    // CPU primero: el primer acelerador de la lista es el que se usa por defecto. Los modelos
    // descargados o importados arrancan en CPU (estable en este dispositivo); GPU sigue disponible
    // para activarla a mano en «Editar» o en la configuración del modelo.
    if (!accelerators.contains(Accelerator.CPU)) {
      accelerators.add(0, Accelerator.CPU)
    }
    accelerators.sortBy { if (it == Accelerator.CPU) 0 else 1 }
    val llmMaxToken = info.llmConfig.defaultMaxTokens
    val llmSupportImage = info.llmConfig.supportImage
    val llmSupportAudio = info.llmConfig.supportAudio
    val llmSupportTinyGarden = info.llmConfig.supportTinyGarden
    val llmSupportMobileActions = info.llmConfig.supportMobileActions
    val llmSupportThinking = info.llmConfig.supportThinking
    val configs: MutableList<Config> =
      createLlmChatConfigs(
          defaultMaxToken = llmMaxToken,
          defaultTopK = info.llmConfig.defaultTopk,
          defaultTopP = info.llmConfig.defaultTopp,
          defaultTemperature = info.llmConfig.defaultTemperature,
          accelerators = accelerators,
          supportThinking = llmSupportThinking,
        )
        .toMutableList()
    val model =
      Model(
        name = info.fileName,
        url = "",
        configs = configs,
        sizeInBytes = info.fileSize,
        downloadFileName = "$IMPORTS_DIR/${info.fileName}",
        showBenchmarkButton = false,
        showRunAgainButton = false,
        imported = true,
        llmSupportImage = llmSupportImage,
        llmSupportAudio = llmSupportAudio,
        llmSupportTinyGarden = llmSupportTinyGarden,
        llmSupportMobileActions = llmSupportMobileActions,
        llmSupportThinking = llmSupportThinking,
        llmMaxToken = llmMaxToken,
        accelerators = accelerators,
        // We assume all imported models are LLM for now.
        isLlm = true,
        runtimeType = RuntimeType.LITERT_LM,
      )
    model.preProcess()

    return model
  }

  private fun groupTasksByCategory(): Map<String, List<Task>> {
    val tasks = getActiveCustomTasks().map { it.task }

    val categoryMap: Map<String, CategoryInfo> =
      tasks.associateBy { it.category.id }.mapValues { it.value.category }

    val groupedTasks = tasks.groupBy { it.category.id }
    val groupedSortedTasks: MutableMap<String, List<Task>> = mutableMapOf()
    // Sort the tasks in categories by pre-defined order. Sort other tasks by label.
    for (categoryId in groupedTasks.keys) {
      val sortedTasks =
        groupedTasks[categoryId]!!.sortedWith { a, b ->
          if (categoryId == Category.LLM.id) {
            val order: List<String> =
              when (categoryId) {
                Category.LLM.id -> PREDEFINED_LLM_TASK_ORDER
                else -> listOf()
              }
            val indexA = order.indexOf(a.id)
            val indexB = order.indexOf(b.id)
            if (indexA != -1 && indexB != -1) {
              indexA.compareTo(indexB)
            } else if (indexA != -1) {
              -1
            } else if (indexB != -1) {
              1
            } else {
              val ca = categoryMap[a.id]!!
              val cb = categoryMap[b.id]!!
              val caLabel = getCategoryLabel(context = context, category = ca)
              val cbLabel = getCategoryLabel(context = context, category = cb)
              caLabel.compareTo(cbLabel)
            }
          } else {
            a.label.compareTo(b.label)
          }
        }
      for ((index, task) in sortedTasks.withIndex()) {
        task.index = index
      }
      groupedSortedTasks[categoryId] = sortedTasks
    }

    return groupedSortedTasks
  }

  private fun getCategoryLabel(context: Context, category: CategoryInfo): String {
    val stringRes = category.labelStringRes
    val label = category.label
    if (stringRes != null) {
      return context.getString(stringRes)
    } else if (label != null) {
      return label
    }
    return context.getString(R.string.category_unlabeled)
  }

  /**
   * Retrieves the download status of a model.
   *
   * This function determines the download status of a given model by checking if it's fully
   * downloaded, partially downloaded, or not downloaded at all. It also retrieves the received and
   * total bytes for partially downloaded models.
   */
  private fun getModelDownloadStatus(model: Model): ModelDownloadStatus {
    Log.d(TAG, "Checking model ${model.name} download status...")

    if (model.localFileRelativeDirPathOverride.isNotEmpty()) {
      Log.d(TAG, "Model has localFileRelativeDirPathOverride set. Set status to SUCCEEDED")
      return ModelDownloadStatus(
        status = ModelDownloadStatusType.SUCCEEDED,
        receivedBytes = 0,
        totalBytes = 0,
      )
    }

    var status = ModelDownloadStatusType.NOT_DOWNLOADED
    var receivedBytes = 0L
    var totalBytes = 0L

    // Partially downloaded.
    if (isModelPartiallyDownloaded(model = model)) {
      status = ModelDownloadStatusType.PARTIALLY_DOWNLOADED
      val tmpFilePath =
        model.getPath(context = context, fileName = "${model.downloadFileName}.$TMP_FILE_EXT")
      val tmpFile = File(tmpFilePath)
      receivedBytes = tmpFile.length()
      totalBytes = model.totalBytes
      Log.d(TAG, "${model.name} is partially downloaded. $receivedBytes/$totalBytes")
    }
    // Fully downloaded.
    else if (isModelDownloaded(model = model)) {
      status = ModelDownloadStatusType.SUCCEEDED
      Log.d(TAG, "${model.name} has been downloaded.")
    }
    // Not downloaded.
    else {
      Log.d(TAG, "${model.name} has not been downloaded.")
    }

    return ModelDownloadStatus(
      status = status,
      receivedBytes = receivedBytes,
      totalBytes = totalBytes,
    )
  }

  private fun isFileInExternalFilesDir(fileName: String): Boolean {
    if (externalFilesDir != null) {
      val file = File(externalFilesDir, fileName)
      return file.exists()
    } else {
      return false
    }
  }

  private fun isFileInDataLocalTmpDir(fileName: String): Boolean {
    val file = File("/data/local/tmp", fileName)
    return file.exists()
  }

  private fun deleteFileFromExternalFilesDir(fileName: String) {
    if (isFileInExternalFilesDir(fileName)) {
      val file = File(externalFilesDir, fileName)
      file.delete()
    }
  }

  /**
   * Deletes files from the the model imports directory whose absolute paths start with a given
   * prefix.
   */
  private fun deleteFilesFromImportDir(fileName: String) {
    val dir = context.getExternalFilesDir(null) ?: return

    val prefixAbsolutePath = "${context.getExternalFilesDir(null)}${File.separator}$fileName"
    val filesToDelete =
      File(dir, IMPORTS_DIR).listFiles { dirFile, name ->
        File(dirFile, name).absolutePath.startsWith(prefixAbsolutePath)
      } ?: arrayOf()
    for (file in filesToDelete) {
      Log.d(TAG, "Deleting file: ${file.name}")
      file.delete()
    }
  }

  private fun deleteDirFromExternalFilesDir(dir: String) {
    if (isFileInExternalFilesDir(dir)) {
      val file = File(externalFilesDir, dir)
      file.deleteRecursively()
    }
  }

  private fun updateModelInitializationStatus(
    model: Model,
    status: ModelInitializationStatusType,
    error: String = "",
  ) {
    val curModelInstance = uiState.value.modelInitializationStatus.toMutableMap()
    val initializedBackends = curModelInstance[model.name]?.initializedBackends ?: setOf()
    val backend = backendKey(model)
    val newInitializedBackends =
      if (status == ModelInitializationStatusType.INITIALIZED) {
        initializedBackends + backend
      } else {
        initializedBackends
      }
    curModelInstance[model.name] =
      ModelInitializationStatus(
        status = status,
        error = error,
        initializedBackends = newInitializedBackends,
      )
    val newUiState = uiState.value.copy(modelInitializationStatus = curModelInstance)
    _uiState.update { newUiState }
  }

  private fun isModelDownloaded(model: Model): Boolean {
    val modelRelativePath =
      listOf(model.normalizedName, model.version, model.downloadFileName)
        .joinToString(File.separator)
    val catalogFileName = model.downloadFileName.substringAfterLast('/')
    // Los modelos recomendados descargados desde el catálogo viven en `__imports/<archivo>`.
    val inImportsDir =
      catalogFileName.isNotEmpty() &&
        isFileInExternalFilesDir(listOf(IMPORTS_DIR, catalogFileName).joinToString(File.separator))
    val downloadedFileExists =
      model.downloadFileName.isNotEmpty() &&
        ((model.localModelFilePathOverride.isEmpty() &&
          (isFileInExternalFilesDir(modelRelativePath) || inImportsDir)) ||
          (model.localModelFilePathOverride.isNotEmpty() &&
            File(model.localModelFilePathOverride).exists()))

    val unzippedDirectoryExists =
      model.isZip &&
        model.unzipDir.isNotEmpty() &&
        isFileInExternalFilesDir(
          listOf(model.normalizedName, model.version, model.unzipDir).joinToString(File.separator)
        )

    return downloadedFileExists || unzippedDirectoryExists
  }
}

private fun getAllowlistUrl(version: String): String {
  return "$ALLOWLIST_BASE_URL/${version}.json"
}
