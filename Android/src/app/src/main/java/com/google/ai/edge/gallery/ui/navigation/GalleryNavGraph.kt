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

package com.google.ai.edge.gallery.ui.navigation

import android.os.Bundle
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.EaseOutExpo
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.google.ai.edge.gallery.GalleryEvent
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.customtasks.common.CustomTaskDataForBuiltinTask
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.isLegacyTasks
import com.google.ai.edge.gallery.data.isGguf
import com.google.ai.edge.gallery.firebaseAnalytics
import com.google.ai.edge.gallery.ui.common.ErrorDialog
import com.google.ai.edge.gallery.ui.common.ModelPageAppBar
import com.google.ai.edge.gallery.ui.common.chat.ModelDownloadStatusInfoPanel
import com.google.ai.edge.gallery.ui.home.NexoHomeScreen
import com.google.ai.edge.gallery.ui.modelmanager.GlobalModelManager
import com.google.ai.edge.gallery.ui.modelmanager.ModelInitializationStatusType
import com.google.ai.edge.gallery.ui.modelmanager.ModelManager
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "AGGalleryNavGraph"
private const val ROUTE_HOMESCREEN = "homepage"
private const val ROUTE_MODEL_LIST = "model_list"
private const val ROUTE_MODEL = "route_model"
private const val ROUTE_MODEL_MANAGER = "model_manager"
private const val ROUTE_CHAT_HISTORY = "chat_history"

/** Pestaña «Mis modelos» (gestor) de la app Modelos. */
private const val MODELS_TAB_INSTALLED = 0

/** Pestaña «Catálogo» (recomendados y Hugging Face) de la app Modelos. */
private const val MODELS_TAB_CATALOG = 1

/** Ruta de la app Modelos, con su pestaña inicial y el diálogo de importar si hace falta. */
private fun modelsRoute(tab: Int = MODELS_TAB_INSTALLED, startImport: Boolean = false) =
  "$ROUTE_MODEL_MANAGER?startImport=$startImport&tab=$tab"

private const val ROUTE_ROLEPLAY = "roleplay"
private const val ROUTE_SCENARIOS = "nexo_scenarios"
private const val ROUTE_MEMORY = "nexo_memory"
private const val ROUTE_HF = "nexo_hf"
private const val ROUTE_SCENARIO_EDIT = "nexo_scenario_edit"
private const val ROUTE_ROLEPLAY_EDIT = "roleplay_edit"
private const val ROUTE_SETTINGS = "nexo_settings"
private const val ROUTE_APPS = "nexo_apps"
private const val ROUTE_APP_TTS = "nexo_app_tts"
private const val ROUTE_APP_STT = "nexo_app_stt"
private const val ROUTE_APP_VOICE_STUDIO = "nexo_app_voice_studio"
private const val ROUTE_APP_STORE = "nexo_app_store"
private const val ROUTE_APP_VISION = "nexo_app_vision"
private const val ROUTE_APP_BENCH = "nexo_app_bench"
private const val ROUTE_INFERENCE = "nexo_inference"
private const val ENTER_ANIMATION_DURATION_MS = 500
private val ENTER_ANIMATION_EASING = EaseOutExpo
private const val ENTER_ANIMATION_DELAY_MS = 100

private const val EXIT_ANIMATION_DURATION_MS = 500
private val EXIT_ANIMATION_EASING = EaseOutExpo

private fun enterTween(): FiniteAnimationSpec<IntOffset> {
  return tween(
    ENTER_ANIMATION_DURATION_MS,
    easing = ENTER_ANIMATION_EASING,
    delayMillis = ENTER_ANIMATION_DELAY_MS,
  )
}

private fun exitTween(): FiniteAnimationSpec<IntOffset> {
  return tween(EXIT_ANIMATION_DURATION_MS, easing = EXIT_ANIMATION_EASING)
}

private fun AnimatedContentTransitionScope<*>.slideEnter(): EnterTransition {
  return slideIntoContainer(
    animationSpec = enterTween(),
    towards = AnimatedContentTransitionScope.SlideDirection.Left,
  )
}

private fun AnimatedContentTransitionScope<*>.slideExit(): ExitTransition {
  return slideOutOfContainer(
    animationSpec = exitTween(),
    towards = AnimatedContentTransitionScope.SlideDirection.Right,
  )
}

private fun AnimatedContentTransitionScope<*>.slideUpEnter(): EnterTransition {
  return slideIntoContainer(
    animationSpec = enterTween(),
    towards = AnimatedContentTransitionScope.SlideDirection.Up,
  )
}

private fun AnimatedContentTransitionScope<*>.slideDownExit(): ExitTransition {
  return slideOutOfContainer(
    animationSpec = exitTween(),
    towards = AnimatedContentTransitionScope.SlideDirection.Down,
  )
}

/** Navigation routes. */
@Composable
fun GalleryNavHost(
  navController: NavHostController,
  modifier: Modifier = Modifier,
  modelManagerViewModel: ModelManagerViewModel,
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  var showModelManager by remember { mutableStateOf(false) }
  var pickedTask by remember { mutableStateOf<Task?>(null) }
  var enableHomeScreenAnimation by remember { mutableStateOf(false) }
  var enableModelListAnimation by remember { mutableStateOf(true) }
  var lastNavigatedModelName = remember { "" }

  // Track whether app is in foreground.
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START,
        Lifecycle.Event.ON_RESUME -> {
          modelManagerViewModel.setAppInForeground(foreground = true)
        }
        Lifecycle.Event.ON_STOP,
        Lifecycle.Event.ON_PAUSE -> {
          modelManagerViewModel.setAppInForeground(foreground = false)
        }
        else -> {
          /* Do nothing for other events */
        }
      }
    }

    lifecycleOwner.lifecycle.addObserver(observer)

    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  NavHost(
    navController = navController,
    // La app es de Roleplay: abre en la biblioteca de personajes. El menú clásico (chat libre,
    // modelos, historial) queda a un toque, desde el botón de menú de Roleplay.
    startDestination = ROUTE_HOMESCREEN,
    enterTransition = { EnterTransition.None },
    exitTransition = { ExitTransition.None },
  ) {
    // Home screen.
    composable(route = ROUTE_HOMESCREEN) {
      val homeContext = LocalContext.current
      val homeState by modelManagerViewModel.uiState.collectAsState()
      val homeStore = remember { com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore(homeContext) }
      val llmTask = modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)
      val usable =
        llmTask?.models
          ?.filter {
            homeState.modelDownloadStatus[it.name]?.status ==
              com.google.ai.edge.gallery.data.ModelDownloadStatusType.SUCCEEDED
          }
          ?.distinctBy { it.name } ?: emptyList()
      // El modelo elegido en Configuración de inferencia; si no hay (o ya no existe), el primero.
      val chosen = usable.firstOrNull { it.name == homeStore.defaultModel() } ?: usable.firstOrNull()
      val openApp: (String) -> Unit = { id ->
        fun openTask(taskId: String) {
          pickedTask = modelManagerViewModel.getTaskById(taskId)
          enableModelListAnimation = true
          navController.navigate(ROUTE_MODEL_LIST)
        }
        when (id) {
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.ROLEPLAY -> navController.navigate(ROUTE_ROLEPLAY)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.SCENARIOS -> navController.navigate(ROUTE_SCENARIOS)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.CHAT -> {
            if (chosen != null) {
              lastNavigatedModelName = ""
              navController.navigate("$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/${chosen.name}?autoResume=false")
            } else navController.navigate(ROUTE_INFERENCE)
          }
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.TTS -> navController.navigate(ROUTE_APP_TTS)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.VOICE_STUDIO -> navController.navigate(ROUTE_APP_VOICE_STUDIO)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.STORE -> navController.navigate(ROUTE_APP_STORE)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.VISION -> navController.navigate(ROUTE_APP_VISION)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.IMAGE_GEN -> openTask(BuiltInTaskId.IMAGE_GEN)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.STT -> navController.navigate(ROUTE_APP_STT)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.PROMPT_LAB -> openTask(BuiltInTaskId.LLM_PROMPT_LAB)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.BENCHMARK -> navController.navigate(ROUTE_APP_BENCH)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.MODELS -> navController.navigate(modelsRoute())
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.HISTORY -> navController.navigate(ROUTE_CHAT_HISTORY)
          else -> Unit
        }
      }
      NexoHomeScreen(
        onApps = { navController.navigate(ROUTE_APPS) },
        onOpenApp = { openApp(it) },
        modelLabel = chosen?.let { it.displayName.ifBlank { it.name } },
        onChat = {
          if (chosen != null) {
            lastNavigatedModelName = ""
            navController.navigate("$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/${chosen.name}?autoResume=false")
          } else {
            navController.navigate(ROUTE_INFERENCE)
          }
        },
        onCharacters = { navController.navigate(ROUTE_ROLEPLAY) },
        onHistory = { navController.navigate(ROUTE_CHAT_HISTORY) },
        onSettings = { navController.navigate(ROUTE_SETTINGS) },
        onMemory = { navController.navigate(ROUTE_MEMORY) },
        onOpenConversation = { c ->
          val model = c.modelName.ifBlank { chosen?.name ?: "" }
          if (model.isBlank()) navController.navigate(ROUTE_INFERENCE)
          else {
            lastNavigatedModelName = ""
            navController.navigate(
              "$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/$model?conversationId=${c.id}&autoResume=false"
            )
          }
        },
      )
    }

    composable(route = ROUTE_HF) {
      val hfContext = LocalContext.current
      com.google.ai.edge.gallery.ui.modelmanager.HfBrowserScreen(
        onBack = { navController.navigateUp() },
        onModelReady = { fileName, size, supportImage ->
          // BUG-046: antes se registraba siempre con supportImage=false, por lo que un modelo
          // multimodal bajado desde HF nunca aparecía en Visión. Ahora se respeta la elección.
          modelManagerViewModel.addImportedLlmModel(
            com.google.ai.edge.gallery.proto.ImportedModel.newBuilder()
              .setFileName(fileName)
              .setFileSize(size)
              .setLlmConfig(
                com.google.ai.edge.gallery.proto.LlmConfig.newBuilder()
                  .addAllCompatibleAccelerators(listOf("CPU", "GPU"))
                  .setDefaultMaxTokens(4096)
                  .setDefaultTopk(com.google.ai.edge.gallery.data.DEFAULT_TOPK)
                  .setDefaultTopp(com.google.ai.edge.gallery.data.DEFAULT_TOPP)
                  .setDefaultTemperature(com.google.ai.edge.gallery.data.DEFAULT_TEMPERATURE)
                  .setSupportImage(supportImage)
                  .setSupportAudio(false)
                  .setSupportMobileActions(false)
                  .setSupportThinking(false)
                  .build()
              )
              .build()
          )
        },
        onAddLink = { link, start ->
          val store = com.google.ai.edge.gallery.data.downloads.DownloadLinkStore
          store.attach(hfContext)
          if (start) {
            // «Descargar»: un solo productor (WorkManager) y progreso compartido con Descargas.
            com.google.ai.edge.gallery.data.downloads.DownloadLinkLauncher.start(hfContext, link)
          } else {
            // «Añadir a Descargas»: solo guardar; no resetear un enlace ya conocido.
            if (store.snapshot().none { it.id == link.id }) store.upsert(link)
            navController.navigate(modelsRoute(tab = MODELS_TAB_CATALOG))
          }
        },
        onCancelLink = { link ->
          com.google.ai.edge.gallery.data.downloads.DownloadLinkLauncher.cancel(hfContext, link)
        },
      )
    }

    composable(route = ROUTE_MEMORY) {
      val memCtx = androidx.compose.ui.platform.LocalContext.current
      val memAbsorber =
        androidx.compose.runtime.remember {
          com.google.ai.edge.gallery.ui.memory.MemoryAbsorber(
            context = memCtx.applicationContext,
            modelManager = modelManagerViewModel,
            scope = modelManagerViewModel.viewModelScope,
          )
        }
      com.google.ai.edge.gallery.ui.memory.MemoryScreen(
        onBack = { navController.navigateUp() },
        absorber = memAbsorber,
        preferredModel = com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore(memCtx).defaultModel(),
      )
    }

    composable(route = ROUTE_APPS) {
      val appsContext = LocalContext.current
      com.google.ai.edge.gallery.ui.apps.NexoAppsScreen(
        onBack = { navController.navigateUp() },
        onOpenApp = { id ->
          fun openTask(taskId: String) {
            pickedTask = modelManagerViewModel.getTaskById(taskId)
            enableModelListAnimation = true
            navController.navigate(ROUTE_MODEL_LIST)
          }
          val appsStore = com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore(appsContext)
          val llmTask = modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)
          val chat = llmTask?.models?.firstOrNull { it.name == appsStore.defaultModel() } ?: llmTask?.models?.firstOrNull()
          when (id) {
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.ROLEPLAY -> navController.navigate(ROUTE_ROLEPLAY)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.SCENARIOS -> navController.navigate(ROUTE_SCENARIOS)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.CHAT ->
              if (chat != null) {
                lastNavigatedModelName = ""
                navController.navigate("$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/${chat.name}?autoResume=false")
              } else navController.navigate(ROUTE_INFERENCE)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.TTS -> navController.navigate(ROUTE_APP_TTS)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.VOICE_STUDIO -> navController.navigate(ROUTE_APP_VOICE_STUDIO)
          com.google.ai.edge.gallery.ui.apps.NexoAppIds.STORE -> navController.navigate(ROUTE_APP_STORE)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.VISION -> navController.navigate(ROUTE_APP_VISION)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.IMAGE_GEN -> openTask(BuiltInTaskId.IMAGE_GEN)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.STT -> navController.navigate(ROUTE_APP_STT)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.PROMPT_LAB -> openTask(BuiltInTaskId.LLM_PROMPT_LAB)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.BENCHMARK -> navController.navigate(ROUTE_APP_BENCH)
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.MODELS -> navController.navigate(modelsRoute())
            com.google.ai.edge.gallery.ui.apps.NexoAppIds.HISTORY -> navController.navigate(ROUTE_CHAT_HISTORY)
            else -> Unit
          }
        },
      )
    }

    composable(route = ROUTE_APP_STORE) {
      com.google.ai.edge.gallery.ui.apps.CharacterStoreScreen(onBack = { navController.navigateUp() })
    }

    composable(route = ROUTE_APP_TTS) {
      com.google.ai.edge.gallery.ui.apps.TtsAppScreen(onBack = { navController.navigateUp() })
    }

    composable(route = ROUTE_APP_STT) {
      com.google.ai.edge.gallery.ui.apps.SttAppScreen(
        modelManagerViewModel = modelManagerViewModel,
        onBack = { navController.navigateUp() },
        onOpenAudioChat = { modelName ->
          lastNavigatedModelName = ""
          navController.navigate(
            "$ROUTE_MODEL/${BuiltInTaskId.LLM_ASK_AUDIO}/$modelName?autoResume=false"
          )
        },
        onOpenModels = { navController.navigate(modelsRoute(tab = MODELS_TAB_CATALOG)) },
      )
    }

    composable(route = ROUTE_APP_VOICE_STUDIO) {
      com.google.ai.edge.gallery.ui.apps.VoiceStudioScreen(onBack = { navController.navigateUp() })
    }

    composable(route = ROUTE_APP_VISION) {
      com.google.ai.edge.gallery.ui.apps.VisionScreen(
        modelManagerViewModel = modelManagerViewModel,
        onBack = { navController.navigateUp() },
      )
    }

    composable(route = ROUTE_APP_BENCH) {
      com.google.ai.edge.gallery.ui.apps.BenchmarkAppScreen(
        modelManagerViewModel = modelManagerViewModel,
        onBack = { navController.navigateUp() },
      )
    }

    composable(route = ROUTE_SETTINGS) {
      val settingsContext = LocalContext.current
      val settingsState by modelManagerViewModel.uiState.collectAsState()
      val settingsStore =
        remember { com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore(settingsContext) }
      val settingsModels =
        modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)?.models
          ?.filter {
            settingsState.modelDownloadStatus[it.name]?.status ==
              com.google.ai.edge.gallery.data.ModelDownloadStatusType.SUCCEEDED
          }
          ?.distinctBy { it.name } ?: emptyList()
      val activeModel =
        settingsModels.firstOrNull { it.name == settingsStore.defaultModel() }
          ?: settingsModels.firstOrNull()
      com.google.ai.edge.gallery.ui.home.NexoSettingsScreen(
        onBack = { navController.navigateUp() },
        onOpenInference = { navController.navigate(ROUTE_INFERENCE) },
        activeModelIsGguf = activeModel?.isGguf() == true,
      )
    }

    composable(route = ROUTE_INFERENCE) {
      val infContext = LocalContext.current
      val infState by modelManagerViewModel.uiState.collectAsState()
      val infStore = remember { com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore(infContext) }
      var selected by remember { mutableStateOf(infStore.defaultModel()) }
      val infModels =
        modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)?.models
          ?.filter {
            infState.modelDownloadStatus[it.name]?.status ==
              com.google.ai.edge.gallery.data.ModelDownloadStatusType.SUCCEEDED
          }
          ?.distinctBy { it.name } ?: emptyList()
      // Si no hay predeterminado guardado (o el guardado ya no existe), deja el primero en firme.
      val effectiveSelected =
        selected?.takeIf { name -> infModels.any { it.name == name } } ?: infModels.firstOrNull()?.name
      LaunchedEffect(effectiveSelected) {
        if (effectiveSelected != null && effectiveSelected != infStore.defaultModel()) {
          infStore.setDefaultModel(effectiveSelected)
          selected = effectiveSelected
        }
      }
      com.google.ai.edge.gallery.ui.home.NexoInferenceScreen(
        models = infModels,
        selectedModel = effectiveSelected,
        onSelectModel = {
          infStore.setDefaultModel(it)
          selected = it
        },
        onAddModel = { navController.navigate(modelsRoute(startImport = true)) },
        onOpenCatalog = { navController.navigate(modelsRoute(tab = MODELS_TAB_CATALOG)) },
        onAddMmproj = { navController.navigate(modelsRoute(startImport = true)) },
        onBack = { navController.navigateUp() },
      )
    }

    // Model list.
    composable(
      route = ROUTE_MODEL_LIST,
      enterTransition = {
        if (initialState.destination.route == ROUTE_HOMESCREEN) {
          slideEnter()
        } else {
          EnterTransition.None
        }
      },
      exitTransition = {
        if (targetState.destination.route == ROUTE_HOMESCREEN) {
          slideExit()
        } else {
          ExitTransition.None
        }
      },
    ) {
      pickedTask?.let {
        ModelManager(
          viewModel = modelManagerViewModel,
          task = it,
          enableAnimation = enableModelListAnimation,
          onModelClicked = { model ->
            // "Probar modelo": chat nuevo, sin reanudar la última conversación del modelo
            // (que podría ser el chat de un personaje de Roleplay).
            navController.navigate("$ROUTE_MODEL/${it.id}/${model.name}?autoResume=false")
          },
          navigateUp = {
            enableHomeScreenAnimation = false
            navController.navigateUp()
          },
        )
      }
    }

    // Model page.
    composable(
      route = "$ROUTE_MODEL/{taskId}/{modelName}?conversationId={conversationId}&autoResume={autoResume}",
      arguments =
        listOf(
          navArgument("taskId") { type = NavType.StringType },
          navArgument("modelName") { type = NavType.StringType },
          navArgument("conversationId") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          },
          navArgument("autoResume") {
            type = NavType.BoolType
            defaultValue = true
          },
        ),
      enterTransition = { slideEnter() },
      exitTransition = { slideExit() },
    ) { backStackEntry ->
      val modelName = backStackEntry.arguments?.getString("modelName") ?: ""
      val taskId = backStackEntry.arguments?.getString("taskId") ?: ""
      val conversationId = backStackEntry.arguments?.getString("conversationId")
      val autoResume = backStackEntry.arguments?.getBoolean("autoResume") ?: true
      val scope = rememberCoroutineScope()
      val context = LocalContext.current

      modelManagerViewModel.getModelByName(name = modelName)?.let { initialModel ->
        if (lastNavigatedModelName != modelName) {
          modelManagerViewModel.selectModel(initialModel)
          lastNavigatedModelName = modelName
        }

        val customTask = modelManagerViewModel.getCustomTaskByTaskId(id = taskId)
        if (customTask != null) {
          if (isLegacyTasks(customTask.task.id)) {
            customTask.MainScreen(
              data =
                CustomTaskDataForBuiltinTask(
                  modelManagerViewModel = modelManagerViewModel,
                  onNavUp = {
                    enableModelListAnimation = false
                    lastNavigatedModelName = ""
                    navController.navigateUp()
                  },
                  conversationId = conversationId,
                  autoResumeConversation = autoResume,
                )
            )
          } else {
            var disableAppBarControls by remember { mutableStateOf(false) }
            var hideTopBar by remember { mutableStateOf(false) }
            var customNavigateUpCallback by remember { mutableStateOf<(() -> Unit)?>(null) }
            CustomTaskScreen(
              task = customTask.task,
              modelManagerViewModel = modelManagerViewModel,
              onNavigateUp = {
                if (customNavigateUpCallback != null) {
                  customNavigateUpCallback?.invoke()
                } else {
                  enableModelListAnimation = false
                  lastNavigatedModelName = ""
                  navController.navigateUp()

                  // clean up all models.
                  for (curModel in customTask.task.models) {
                    val instanceToCleanUp = curModel.instance
                    scope.launch(Dispatchers.Default) {
                      modelManagerViewModel.cleanupModel(
                        context = context,
                        task = customTask.task,
                        model = curModel,
                        instanceToCleanUp = instanceToCleanUp,
                      )
                    }
                  }
                }
              },
              disableAppBarControls = disableAppBarControls,
              hideTopBar = hideTopBar,
              useThemeColor = customTask.task.useThemeColor,
            ) { bottomPadding ->
              customTask.MainScreen(
                data =
                  CustomTaskData(
                    modelManagerViewModel = modelManagerViewModel,
                    bottomPadding = bottomPadding,
                    setAppBarControlsDisabled = { disableAppBarControls = it },
                    setTopBarVisible = { hideTopBar = !it },
                    conversationId = conversationId,
                    setCustomNavigateUpCallback = { customNavigateUpCallback = it },
                  )
              )
            }
          }
        }
      }
    }

    // App Modelos: «Mis modelos» y «Catálogo» en una sola pantalla con dos pestañas.
    composable(
      route = "$ROUTE_MODEL_MANAGER?startImport={startImport}&tab={tab}",
      arguments = listOf(
        navArgument("startImport") { type = NavType.BoolType; defaultValue = false },
        navArgument("tab") { type = NavType.IntType; defaultValue = MODELS_TAB_INSTALLED },
      ),
      enterTransition = {
        if (initialState.destination.route?.startsWith(ROUTE_MODEL) == true) {
          null
        } else {
          slideUpEnter()
        }
      },
      exitTransition = {
        if (targetState.destination.route?.startsWith(ROUTE_MODEL) == true) {
          null
        } else {
          slideDownExit()
        }
      },
    ) { backStackEntry ->
      val startImport = backStackEntry.arguments?.getBoolean("startImport") ?: false
      val tab = backStackEntry.arguments?.getInt("tab") ?: MODELS_TAB_INSTALLED
      GlobalModelManager(
        viewModel = modelManagerViewModel,
        navigateUp = {
          enableHomeScreenAnimation = false
          navController.navigateUp()
        },
        onModelSelected = { task, model ->
          // "Probar modelo" desde la pantalla de descarga/importación: siempre chat nuevo.
          navController.navigate("$ROUTE_MODEL/${task.id}/${model.name}?autoResume=false")
        },
        onTryModel = { model ->
          // «Probar» abre un chat nuevo con ese modelo sin cambiar el modelo predeterminado.
          lastNavigatedModelName = ""
          navController.navigate(
            "$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/${model.name}?autoResume=false"
          )
        },
        startImport = startImport,
        initialTab = tab,
        onSearchHf = { navController.navigate(ROUTE_HF) },
        onTryMmproj = { navController.navigate(ROUTE_APP_VISION) },
      )
    }

    // Roleplay: lista de personajes.
    composable(route = ROUTE_ROLEPLAY) {
      val llmChatTask = modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)
      val roleplayUiState by modelManagerViewModel.uiState.collectAsState()
      // Solo los modelos ya descargados o importados se pueden usar para chatear.
      val downloadedModelObjects =
        llmChatTask?.models
          ?.filter {
            roleplayUiState.modelDownloadStatus[it.name]?.status ==
              com.google.ai.edge.gallery.data.ModelDownloadStatusType.SUCCEEDED
          }
          ?: emptyList()
      val downloadedModels = downloadedModelObjects.map { it.name }.distinct()
      // Contexto efectivo de cada modelo: el elegido en «Mis modelos → Editar» (o el recomendado
      // por RAM/tamaño). Es el mismo número que usa el chat y el motor.
      val modelContextTokens =
        downloadedModelObjects.associate {
          it.name to
            it.getIntConfigValue(
              key = com.google.ai.edge.gallery.data.ConfigKeys.MAX_TOKENS,
              defaultValue = com.google.ai.edge.gallery.data.DEFAULT_MAX_TOKEN,
            )
        }
      com.google.ai.edge.gallery.ui.roleplay.RoleplayScreen(
        navigateUp = { navController.navigateUp() },
        availableModels = downloadedModels,
        modelContextTokens = modelContextTokens,
        onOpenChat = { modelName, conversationId ->
          lastNavigatedModelName = ""
          navController.navigate(
            "$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/$modelName?conversationId=$conversationId&autoResume=false"
          )
        },
        onEditCharacter = { id -> navController.navigate("$ROUTE_ROLEPLAY_EDIT/$id") },
        onOpenInference = { navController.navigate(ROUTE_INFERENCE) },
      )
    }

    // Escenarios: lista de escenas multipersonaje.
    composable(route = ROUTE_SCENARIOS) {
      val scCtx = androidx.compose.ui.platform.LocalContext.current
      val scState by modelManagerViewModel.uiState.collectAsState()
      val scModels =
        modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)?.models
          ?.filter {
            scState.modelDownloadStatus[it.name]?.status ==
              com.google.ai.edge.gallery.data.ModelDownloadStatusType.SUCCEEDED
          }
          ?.map { it.name }
          ?.distinct() ?: emptyList()
      com.google.ai.edge.gallery.ui.scenarios.ScenariosScreen(
        onBack = { navController.navigateUp() },
        availableModels = scModels,
        defaultModel = com.google.ai.edge.gallery.data.characters.RoleplaySettingsStore(scCtx).defaultModel(),
        onEdit = { id -> navController.navigate("$ROUTE_SCENARIO_EDIT/$id") },
        onOpenChat = { modelName, conversationId ->
          lastNavigatedModelName = ""
          navController.navigate(
            "$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/$modelName?conversationId=$conversationId&autoResume=false"
          )
        },
        onNeedModel = { navController.navigate("nexo_inference") },
      )
    }

    composable(
      route = "$ROUTE_SCENARIO_EDIT/{scenarioId}",
      arguments = listOf(navArgument("scenarioId") { type = NavType.StringType }),
    ) { backStackEntry ->
      com.google.ai.edge.gallery.ui.scenarios.ScenarioEditorScreen(
        scenarioId = backStackEntry.arguments?.getString("scenarioId") ?: "new",
        onBack = { navController.navigateUp() },
      )
    }

    // Roleplay: crear o editar un personaje ("new" = personaje nuevo).
    composable(
      route = "$ROUTE_ROLEPLAY_EDIT/{characterId}",
      arguments = listOf(navArgument("characterId") { type = NavType.StringType }),
    ) { backStackEntry ->
      val editorUiState by modelManagerViewModel.uiState.collectAsState()
      val editorModels =
        modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)?.models
          ?.filter {
            editorUiState.modelDownloadStatus[it.name]?.status ==
              com.google.ai.edge.gallery.data.ModelDownloadStatusType.SUCCEEDED
          }
          ?.map { it.name }
          ?.distinct() ?: emptyList()
      com.google.ai.edge.gallery.ui.roleplay.CharacterEditorScreen(
        characterId = backStackEntry.arguments?.getString("characterId") ?: "new",
        navigateUp = { navController.navigateUp() },
        availableModels = editorModels,
      )
    }

    // Nexo: Chat history page.
    composable(
      route = ROUTE_CHAT_HISTORY,
      enterTransition = { slideUpEnter() },
      exitTransition = { slideDownExit() },
    ) {
      com.google.ai.edge.gallery.ui.home.ChatHistoryScreen(
        navigateUp = {
          enableHomeScreenAnimation = false
          navController.navigateUp()
        },
        navController = navController,
        modelManagerViewModel = modelManagerViewModel,
      )
    }
  }

  // Handle incoming intents for deep links
  val intent = androidx.activity.compose.LocalActivity.current?.intent
  val data = intent?.data
  if (data != null) {
    intent.data = null
    Log.d(TAG, "navigation link clicked: $data")
    if (data.toString().startsWith("com.google.ai.edge.gallery://model/")) {
      if (data.pathSegments.size >= 2) {
        val taskId = data.pathSegments.get(data.pathSegments.size - 2)
        val modelName = data.pathSegments.last()
        modelManagerViewModel.getModelByName(name = modelName)?.let { model ->
          navController.navigate("$ROUTE_MODEL/${taskId}/${model.name}")
        }
      } else {
        Log.e(TAG, "Malformed deep link URI received: $data")
      }
    } else if (data.toString() == "com.google.ai.edge.gallery://global_model_manager") {
      navController.navigate(modelsRoute())
    }
  }
}

@Composable
private fun CustomTaskScreen(
  task: Task,
  modelManagerViewModel: ModelManagerViewModel,
  disableAppBarControls: Boolean,
  hideTopBar: Boolean,
  useThemeColor: Boolean,
  onNavigateUp: () -> Unit,
  content: @Composable (bottomPadding: Dp) -> Unit,
) {
  val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()
  val selectedModel = modelManagerUiState.selectedModel
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  var navigatingUp by remember { mutableStateOf(false) }
  var showErrorDialog by remember { mutableStateOf(false) }
  var appBarHeight by remember { mutableIntStateOf(0) }

  val handleNavigateUp = {
    navigatingUp = true
    onNavigateUp()
  }

  // Handle system's edge swipe.
  BackHandler { handleNavigateUp() }

  // Initialize model when model/download state changes.
  val curDownloadStatus = modelManagerUiState.modelDownloadStatus[selectedModel.name]
  LaunchedEffect(curDownloadStatus, selectedModel.name) {
    if (!navigatingUp) {
      if (curDownloadStatus?.status == ModelDownloadStatusType.SUCCEEDED) {
        Log.d(
          TAG,
          "Initializing model '${selectedModel.name}' from CustomTaskScreen launched effect",
        )
        modelManagerViewModel.initializeModel(context, task = task, model = selectedModel)
      }
    }
  }

  val modelInitializationStatus = modelManagerUiState.modelInitializationStatus[selectedModel.name]
  LaunchedEffect(modelInitializationStatus) {
    showErrorDialog = modelInitializationStatus?.status == ModelInitializationStatusType.ERROR
  }

  Scaffold(
    topBar = {
      AnimatedVisibility(
        !hideTopBar,
        enter = slideInVertically { -it },
        exit = slideOutVertically { -it },
      ) {
        ModelPageAppBar(
          task = task,
          model = selectedModel,
          modelManagerViewModel = modelManagerViewModel,
          inProgress = disableAppBarControls,
          modelPreparing = disableAppBarControls,
          canShowResetSessionButton = false,
          useThemeColor = useThemeColor,
          modifier =
            Modifier.onGloballyPositioned { coordinates -> appBarHeight = coordinates.size.height },
          hideModelSelector = task.models.size <= 1,
          onConfigChanged = { _, _ -> },
          onBackClicked = { handleNavigateUp() },
          onModelSelected = { prevModel, newSelectedModel ->
            val instanceToCleanUp = prevModel.instance
            scope.launch(Dispatchers.Default) {
              // Clean up prev model.
              if (prevModel.name != newSelectedModel.name) {
                modelManagerViewModel.cleanupModel(
                  context = context,
                  task = task,
                  model = prevModel,
                  instanceToCleanUp = instanceToCleanUp,
                )
              }

              // Update selected model.
              Log.d(TAG, "from model picker. new: ${newSelectedModel.name}")
              modelManagerViewModel.selectModel(model = newSelectedModel)
            }
          },
        )
      }
    }
  ) { innerPadding ->
    // Calculate the target height in Dp for the content's top padding.
    val targetPaddingDp =
      if (!hideTopBar && appBarHeight > 0) {
        // Convert measured pixel height to Dp
        with(LocalDensity.current) { appBarHeight.toDp() }
      } else {
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
      }

    // Animate the actual top padding value.
    val animatedTopPadding by
      animateDpAsState(
        targetValue = targetPaddingDp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "TopPaddingAnimation",
      )

    Box(
      modifier =
        Modifier.padding(
          top = if (!hideTopBar) innerPadding.calculateTopPadding() else animatedTopPadding,
          start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
          end = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
        )
    ) {
      val curModelDownloadStatus = modelManagerUiState.modelDownloadStatus[selectedModel.name]
      AnimatedContent(
        targetState = curModelDownloadStatus?.status == ModelDownloadStatusType.SUCCEEDED
      ) { targetState ->
        when (targetState) {
          // Main UI when model is downloaded.
          true -> content(innerPadding.calculateBottomPadding())
          // Model download
          false ->
            ModelDownloadStatusInfoPanel(
              model = selectedModel,
              task = task,
              modelManagerViewModel = modelManagerViewModel,
            )
        }
      }
    }
  }

  if (showErrorDialog) {
    ErrorDialog(
      error = modelInitializationStatus?.error ?: "",
      onDismiss = {
        showErrorDialog = false
        onNavigateUp()
      },
    )
  }
}
