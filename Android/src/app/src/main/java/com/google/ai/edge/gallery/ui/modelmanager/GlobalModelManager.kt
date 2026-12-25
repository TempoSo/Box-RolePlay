/*
 * Copyright 2026 Google LLC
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

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.TaskText
import com.google.ai.edge.gallery.data.characters.EnginePerfStore
import com.google.ai.edge.gallery.data.characters.MmprojFiles
import com.google.ai.edge.gallery.data.downloads.DownloadLinkFormat
import com.google.ai.edge.gallery.data.downloads.ResidueKind
import com.google.ai.edge.gallery.data.downloads.ResidueReport
import com.google.ai.edge.gallery.proto.ImportedModel
import com.google.ai.edge.gallery.ui.common.TaskIcon
import com.google.ai.edge.gallery.ui.common.modelitem.ModelItem
import com.google.ai.edge.gallery.ui.downloads.DownloadsCatalog
import com.google.ai.edge.gallery.ui.home.NexoSectionLabel
import com.google.ai.edge.gallery.ui.theme.customColors
import java.io.File
import kotlin.text.endsWith
import kotlin.text.lowercase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AGGlobalMM"

/** Pestañas de la app Modelos: los modelos ya instalados y el catálogo para descargar más. */
private const val TAB_INSTALLED = 0
private const val TAB_CATALOG = 1

/**
 * App «Modelos»: una sola pantalla con dos pestañas. «Mis modelos» es el gestor de siempre (usar,
 * importar, borrar y benchmark) y «Catálogo» es el catálogo de recomendados con Hugging Face. Los
 * datos siguen en almacenes separados; aquí solo se unifica la navegación.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalModelManager(
  viewModel: ModelManagerViewModel,
  navigateUp: () -> Unit,
  onModelSelected: (Task, Model) -> Unit,
  onTryModel: (Model) -> Unit,
  modifier: Modifier = Modifier,
  startImport: Boolean = false,
  initialTab: Int = TAB_INSTALLED,
  onSearchHf: () -> Unit = {},
  onTryMmproj: () -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsState()
  var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
  val builtInModels = remember { mutableStateListOf<Model>() }
  val importedModels = remember { mutableStateListOf<Model>() }
  val taskCandidates = remember { mutableStateListOf<Task>() }
  var modelForTaskCandidate by remember { mutableStateOf<Model?>(null) }
  var showTaskSelectorBottomSheet by remember { mutableStateOf(false) }
  var showImportModelSheet by remember { mutableStateOf(false) }
  var showUnsupportedFileTypeDialog by remember { mutableStateOf(false) }
  var showUnsupportedWebModelDialog by remember { mutableStateOf(false) }
  val selectedLocalModelFileUri = remember { mutableStateOf<Uri?>(null) }
  val selectedImportedModelInfo = remember { mutableStateOf<ImportedModel?>(null) }
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showImportDialog by remember { mutableStateOf(false) }
  var showImportingDialog by remember { mutableStateOf(false) }
  var modelToEdit by remember { mutableStateOf<Model?>(null) }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val perfStore = remember { EnginePerfStore(context) }
  val snackbarHostState = remember { SnackbarHostState() }
  val modelItemExpandedStates = remember { mutableStateMapOf<String, Boolean>() }
  // Residuos del almacenamiento (descargas a medias, modelos huérfanos, proyectores sin modelo).
  var residues by remember { mutableStateOf(ResidueReport(emptyList())) }
  var showResiduesDialog by remember { mutableStateOf(false) }
  // Proyectores de visión (mmproj) importados o descargados con el catálogo.
  var mmprojRefresh by remember { mutableIntStateOf(0) }
  var importingMmproj by remember { mutableStateOf(false) }
  val mmprojFiles = remember(mmprojRefresh) { MmprojFiles.list(context) }
  val activeMmproj = remember(mmprojRefresh) { perfStore.load().mmproj }

  val promoId = "gm4_banner"
  var showPromo by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    showPromo = !viewModel.dataStoreRepository.hasViewedPromo(promoId = promoId)
  }

  LaunchedEffect(startImport) {
    if (startImport) showImportModelSheet = true
  }

  // Al volver de Visión o de Inferencia, el proyector activo pudo cambiar: se refresca la lista.
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) mmprojRefresh++
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Recalcula los residuos al entrar en «Mis modelos» y cuando cambian modelos o descargas. El
  // catálogo se reconcilia al entrar para que lo desinstalado deje de salir como «Instalado».
  LaunchedEffect(
    selectedTab,
    uiState.modelImportingUpdateTrigger,
    uiState.modelDownloadStatus,
  ) {
    if (selectedTab == TAB_INSTALLED) {
      residues = withContext(Dispatchers.IO) { viewModel.scanResidues() }
    } else {
      viewModel.reconcileDownloadLinks()
    }
  }

  val filePickerLauncher: ActivityResultLauncher<Intent> =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      if (result.resultCode == android.app.Activity.RESULT_OK) {
        result.data?.data?.let { uri ->
          val fileName = getFileName(context = context, uri = uri)
          Log.d(TAG, "Selected file: $fileName")
          // Show warning for model file types other than .task, .litertlm, and .gguf.
          if (fileName != null && !fileName.endsWith(".task") && !fileName.endsWith(".litertlm") && !fileName.endsWith(".gguf", ignoreCase = true)) {
            showUnsupportedFileTypeDialog = true
          }
          // Show warning for web-only model (by checking if the file name has "-web" in it).
          else if (fileName != null && fileName.lowercase().contains("-web")) {
            showUnsupportedWebModelDialog = true
          } else {
            selectedLocalModelFileUri.value = uri
            showImportDialog = true
          }
        } ?: run { Log.d(TAG, "No file selected or URI is null.") }
      } else {
        Log.d(TAG, "File picking cancelled.")
      }
    }

  val mmprojPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        importingMmproj = true
        scope.launch {
          val name =
            withContext(Dispatchers.IO) { runCatching { MmprojFiles.import(context, uri) }.getOrNull() }
          importingMmproj = false
          if (name == null) {
            snackbarHostState.showSnackbar(
              context.getString(R.string.misc1_mmproj_import_failed)
            )
          } else {
            perfStore.setMmproj(name)
            mmprojRefresh++
            val message =
              if (!name.contains("mmproj", ignoreCase = true)) {
                context.getString(R.string.misc1_mmproj_import_warning, name)
              } else {
                context.getString(R.string.misc1_mmproj_imported, name)
              }
            snackbarHostState.showSnackbar(message)
          }
        }
      }
    }

  LaunchedEffect(uiState.modelImportingUpdateTrigger, uiState.modelDownloadStatus) {
    // Por nombre: Model tiene campos mutables y su equals/hashCode cambia; un Set<Model> podía
    // dejar pasar dos instancias con el mismo nombre y romper las claves de la LazyColumn.
    val allModelsByName = linkedMapOf<String, Model>()
    for (task in uiState.tasks) {
      for (model in task.models) {
        allModelsByName[model.name] = model
      }
    }
    // «Mis modelos» solo lista lo que ya está instalado (descargado o importado); lo que falta por
    // bajar vive en la pestaña «Catálogo».
    fun isInstalled(model: Model) =
      uiState.modelDownloadStatus[model.name]?.status == ModelDownloadStatusType.SUCCEEDED

    val sortedModels =
      allModelsByName.values.sortedBy { it.displayName.ifEmpty { it.name } }
    builtInModels.clear()
    builtInModels.addAll(sortedModels.filter { !it.imported && isInstalled(it) })
    importedModels.clear()
    importedModels.addAll(sortedModels.filter { it.imported && isInstalled(it) })
  }

  val handleClickModel: (Model) -> Unit = { model ->
    val tasks = viewModel.uiState.value.tasks
    val tasksForModel = tasks.filter { task -> task.models.any { it.name == model.name } }
    // If there is only one task for the model, navigate to the model directly.
    if (tasksForModel.size == 1) {
      onModelSelected(tasksForModel[0], model)
    }
    // If there are multiple tasks for the model, show a bottom sheet for the user to choose which
    // task to use.
    else if (tasksForModel.size > 1) {
      taskCandidates.clear()
      taskCandidates.addAll(tasksForModel)
      modelForTaskCandidate = model
      showTaskSelectorBottomSheet = true
    }
  }

  // Handle system's edge swipe.
  BackHandler { navigateUp() }

  Scaffold(
    modifier = modifier,
    topBar = {
      Column {
        CenterAlignedTopAppBar(
          title = {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                Icons.AutoMirrored.Rounded.ListAlt,
                modifier = Modifier.size(20.dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = stringResource(R.string.misc1_models_title),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
              )
            }
          },
          // The "action" component at the right.
          actions = {
            IconButton(onClick = { navigateUp() }) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close_icon),
                tint = MaterialTheme.colorScheme.onSurface,
              )
            }
          },
          modifier = modifier,
        )
        PrimaryTabRow(selectedTabIndex = selectedTab) {
          Tab(
            selected = selectedTab == TAB_INSTALLED,
            onClick = { selectedTab = TAB_INSTALLED },
            text = {
              Text(
                stringResource(
                  R.string.misc1_tab_my_models,
                  builtInModels.size + importedModels.size,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
          )
          Tab(
            selected = selectedTab == TAB_CATALOG,
            onClick = { selectedTab = TAB_CATALOG },
            text = { Text(stringResource(R.string.misc1_tab_catalog), maxLines = 1) },
          )
        }
      }
    },
    floatingActionButton = {
      // El botón de importar solo tiene sentido en «Mis modelos»; el catálogo tiene su buscador.
      if (selectedTab == TAB_INSTALLED) {
        // A floating action button to show "import model" bottom sheet.
        val cdImportModelFab = stringResource(R.string.cd_import_model_button)
        SmallFloatingActionButton(
          onClick = { showImportModelSheet = true },
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.semantics { contentDescription = cdImportModelFab },
        ) {
          Icon(Icons.Filled.Add, contentDescription = null)
        }
      }
    },
  ) { innerPadding ->
    if (selectedTab == TAB_CATALOG) {
      DownloadsCatalog(
        onSearchHf = onSearchHf,
        onOpenInstalledModels = { selectedTab = TAB_INSTALLED },
        modelManagerViewModel = viewModel,
        modifier = Modifier.padding(innerPadding),
      )
      return@Scaffold
    }

    // El fondo cubre toda el área de contenido: antes iba en el LazyColumn y este se encogía al
    // alto de la lista, así que con pocos modelos (o ninguno) el verde se cortaba a media pantalla.
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
      LazyColumn(
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = innerPadding.calculateTopPadding()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding =
          PaddingValues(top = 16.dp, bottom = innerPadding.calculateBottomPadding() + 80.dp),
      ) {
        if (!residues.isEmpty) {
          item(key = "residues") {
            ResiduesCard(report = residues, onClean = { showResiduesDialog = true })
          }
        }

        item(key = "promo") {
          AnimatedVisibility(
            visible = showPromo,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it / 2 }) + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
          ) {
            // Gemma 4 banner removed for Nexo app
            /*
            PromoBannerGm4(
              onDismiss = {
                showPromo = false
                viewModel.dataStoreRepository.addViewedPromoId(promoId = promoId)
              }
            )
            */
          }
        }

        items(builtInModels, key = { "model_${it.name}" }) { model ->
          val expanded = modelItemExpandedStates.getOrDefault(model.name, true)
          ModelItem(
            model = model,
            task = null,
            modelManagerViewModel = viewModel,
            onModelClicked = handleClickModel,
            expanded = expanded,
            onTryModel = if (model.isLlm) onTryModel else null,
            onEditModel = if (model.isLlm) ({ updated: Model -> modelToEdit = updated }) else null,
            onExpanded = { modelItemExpandedStates[model.name] = it },
          )
        }

        // Imported models.
        if (importedModels.isNotEmpty()) {
          item(key = "imported_models_label") {
            Text(
              stringResource(R.string.model_list_imported_models_title),
              color = MaterialTheme.colorScheme.onSurface,
              style = MaterialTheme.typography.labelLarge,
              modifier = Modifier.padding(horizontal = 16.dp).padding(top = 32.dp, bottom = 8.dp),
            )
          }
        }
        items(importedModels, key = { "imported_${it.name}" }) { model ->
          ModelItem(
            model = model,
            task = null,
            modelManagerViewModel = viewModel,
            onModelClicked = handleClickModel,
            expanded = true,
            onTryModel = if (model.isLlm) onTryModel else null,
            onEditModel = if (model.isLlm) ({ updated: Model -> modelToEdit = updated }) else null,
          )
        }

        item(key = "mmproj_manager") {
          NexoSectionLabel(stringResource(R.string.misc1_mmproj_section))
        }
        if (mmprojFiles.isEmpty()) {
          item(key = "mmproj_empty") {
            Text(
              stringResource(R.string.misc1_mmproj_empty),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
          }
        } else {
          items(mmprojFiles, key = { "mmproj_$it" }) { fileName ->
            MmprojCard(
              fileName = fileName,
              sizeBytes = File(MmprojFiles.dir(context), fileName).length(),
              isActive = fileName == activeMmproj,
              onTry = {
                perfStore.setMmproj(fileName)
                mmprojRefresh++
                onTryMmproj()
              },
              onDelete = {
                viewModel.deleteMmproj(fileName)
                mmprojRefresh++
                scope.launch {
                  snackbarHostState.showSnackbar(
                    context.getString(R.string.misc1_mmproj_deleted, fileName)
                  )
                }
              },
            )
          }
        }
      }

      SnackbarHost(
        hostState = snackbarHostState,
        // Por encima del FAB de importar: antes el botón tapaba el aviso.
        modifier =
          Modifier.align(alignment = Alignment.BottomCenter)
            .padding(bottom = innerPadding.calculateBottomPadding() + 72.dp),
      )

      // Gradient overlay at the bottom.
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(innerPadding.calculateBottomPadding())
            .background(
              Brush.verticalGradient(
                colors = listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainer)
              )
            )
            .align(Alignment.BottomCenter)
      )
    }
  }

  if (showTaskSelectorBottomSheet) {
    ModalBottomSheet(
      onDismissRequest = { showTaskSelectorBottomSheet = false },
      sheetState = sheetState,
    ) {
      Column(
        modifier = Modifier.padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          stringResource(R.string.model_manager_select_task_title),
          color = MaterialTheme.colorScheme.onSurface,
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.padding(bottom = 8.dp).padding(start = 16.dp),
        )
        for (task in taskCandidates) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier =
              Modifier.fillMaxWidth()
                .clickable {
                  val model = modelForTaskCandidate
                  if (model != null) {
                    onModelSelected(task, model)
                  }
                  scope.launch {
                    sheetState.hide()
                    showTaskSelectorBottomSheet = false
                  }
                }
                .padding(horizontal = 16.dp, vertical = 4.dp),
          ) {
            Text(
              TaskText.label(task),
              color = MaterialTheme.colorScheme.onSurface,
              style = MaterialTheme.typography.titleMedium,
            )
            TaskIcon(task = task, width = 40.dp)
          }
        }
      }
    }
  }

  // Importar: modelo o proyector de visión (mmproj).
  if (showImportModelSheet) {
    ModalBottomSheet(onDismissRequest = { showImportModelSheet = false }, sheetState = sheetState) {
      Text(
        stringResource(R.string.misc1_import),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(vertical = 4.dp, horizontal = 16.dp),
      )
      ImportOptionRow(
        icon = Icons.AutoMirrored.Outlined.NoteAdd,
        title = stringResource(R.string.misc1_import_model),
        subtitle = stringResource(R.string.misc1_import_model_subtitle),
      ) {
        scope.launch {
          // Give it sometime to show the click effect.
          delay(200)
          showImportModelSheet = false

          // Show file picker.
          val intent =
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
              addCategory(Intent.CATEGORY_OPENABLE)
              type = "*/*"
              // Single select.
              putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
            }
          filePickerLauncher.launch(intent)
        }
      }
      ImportOptionRow(
        icon = Icons.Rounded.RemoveRedEye,
        title =
          if (importingMmproj) stringResource(R.string.misc1_import_mmproj_in_progress)
          else stringResource(R.string.misc1_import_mmproj),
        subtitle = stringResource(R.string.misc1_import_mmproj_subtitle),
        enabled = !importingMmproj,
      ) {
        scope.launch {
          delay(200)
          showImportModelSheet = false
          mmprojPicker.launch(arrayOf("*/*"))
        }
      }
      Spacer(Modifier.height(16.dp))
    }
  }

  // Import dialog
  if (showImportDialog) {
    selectedLocalModelFileUri.value?.let { uri ->
      ModelImportDialog(
        uri = uri,
        onDismiss = { showImportDialog = false },
        onDone = { info ->
          selectedImportedModelInfo.value = info
          showImportDialog = false
          showImportingDialog = true
        },
      )
    }
  }

  // Importing in progress dialog.
  if (showImportingDialog) {
    selectedLocalModelFileUri.value?.let { uri ->
      selectedImportedModelInfo.value?.let { info ->
        ModelImportingDialog(
          uri = uri,
          info = info,
          onDismiss = { showImportingDialog = false },
          onDone = {
            viewModel.addImportedLlmModel(info = it)
            showImportingDialog = false

            // Show a snack bar for successful import.
            scope.launch {
              snackbarHostState.showSnackbar(context.getString(R.string.misc1_model_imported_ok))
            }
          },
        )
      }
    }
  }

  // Edit capabilities and engine of an installed model.
  modelToEdit?.let { model ->
    ModelEditDialog(
      model = model,
      savedOverrides = viewModel.loadModelOverrides(model),
      onDismiss = { modelToEdit = null },
      onSave = { overrides ->
        viewModel.saveModelOverrides(model, overrides)
        modelToEdit = null
        scope.launch {
          snackbarHostState.showSnackbar(context.getString(R.string.misc1_changes_saved))
        }
      },
    )
  }

  // Limpieza de archivos que no sirven a ningún modelo.
  if (showResiduesDialog) {
    ResiduesDialog(
      report = residues,
      onDismiss = { showResiduesDialog = false },
      onConfirm = {
        showResiduesDialog = false
        scope.launch {
          val freed = withContext(Dispatchers.IO) { viewModel.cleanResidues(residues) }
          // Primero se recalcula la lista y luego se enseña el aviso: `showSnackbar` suspende hasta
          // que el aviso desaparece, y antes la tarjeta seguía ahí varios segundos hasta cambiar de
          // pestaña y volver.
          residues = withContext(Dispatchers.IO) { viewModel.scanResidues() }
          snackbarHostState.showSnackbar(
            context.getString(R.string.misc1_residues_freed, DownloadLinkFormat.size(freed))
          )
        }
      },
    )
  }

  // Alert dialog for unsupported file type.
  if (showUnsupportedFileTypeDialog) {
    AlertDialog(
      icon = {
        Icon(
          Icons.Rounded.Error,
          contentDescription = stringResource(R.string.cd_error),
          tint = MaterialTheme.colorScheme.error,
        )
      },
      onDismissRequest = { showUnsupportedFileTypeDialog = false },
      title = { Text(stringResource(R.string.misc1_unsupported_file_title)) },
      text = { Text(stringResource(R.string.misc1_unsupported_file_body)) },
      confirmButton = {
        Button(onClick = { showUnsupportedFileTypeDialog = false }) {
          Text(stringResource(R.string.ok))
        }
      },
    )
  }

  // Alert dialog for unsupported web model.
  if (showUnsupportedWebModelDialog) {
    AlertDialog(
      icon = {
        Icon(
          Icons.Rounded.Error,
          contentDescription = stringResource(R.string.cd_error),
          tint = MaterialTheme.colorScheme.error,
        )
      },
      onDismissRequest = { showUnsupportedWebModelDialog = false },
      title = { Text(stringResource(R.string.misc1_unsupported_web_title)) },
      text = { Text(stringResource(R.string.misc1_unsupported_web_body)) },
      confirmButton = {
        Button(onClick = { showUnsupportedWebModelDialog = false }) {
          Text(stringResource(R.string.ok))
        }
      },
    )
  }
}

/** Fila de opción del diálogo «Importar»: modelo o proyector de visión. */
@Composable
private fun ImportOptionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    modifier =
      Modifier.fillMaxWidth()
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 20.dp, vertical = 14.dp),
  ) {
    Icon(
      icon,
      contentDescription = null,
      tint =
        if (enabled) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
      modifier = Modifier.size(26.dp),
    )
    Column(Modifier.weight(1f)) {
      Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color =
          if (enabled) MaterialTheme.colorScheme.onSurface
          else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Tarjeta de un proyector de visión (`mmproj`) en «Mis modelos», con el mismo aspecto que la de un
 * modelo: nombre, tamaño, papelera y botón «Probar», que lo elige y abre la app Visión.
 */
@Composable
private fun MmprojCard(
  fileName: String,
  sizeBytes: Long,
  isActive: Boolean,
  onTry: () -> Unit,
  onDelete: () -> Unit,
) {
  var showConfirmDelete by remember(fileName) { mutableStateOf(false) }
  Box(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.customColors.taskCardBgColor)
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier = Modifier.semantics { isTraversalGroup = true },
        contentAlignment = Alignment.CenterStart,
      ) {
        Column(Modifier.fillMaxWidth()) {
          Text(
            fileName,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(end = 64.dp),
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 4.dp),
          ) {
            Icon(
              Icons.Rounded.RemoveRedEye,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
            Text(
              if (isActive) {
                stringResource(R.string.misc1_mmproj_in_use_size, DownloadLinkFormat.size(sizeBytes))
              } else {
                DownloadLinkFormat.size(sizeBytes)
              },
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.align(Alignment.TopEnd)) {
          IconButton(
            onClick = { showConfirmDelete = true },
            modifier = Modifier.offset(y = (-12).dp, x = 12.dp),
          ) {
            Icon(
              Icons.Outlined.Delete,
              contentDescription = stringResource(R.string.misc1_delete_projector),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.alpha(0.6f),
            )
          }
        }
      }
      Button(
        onClick = onTry,
        modifier = Modifier.fillMaxWidth().height(42.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
      ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
        Text(
          stringResource(R.string.misc1_try),
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(start = 6.dp),
        )
      }
    }
  }

  if (showConfirmDelete) {
    AlertDialog(
      onDismissRequest = { showConfirmDelete = false },
      title = { Text(stringResource(R.string.misc1_delete_projector)) },
      text = { Text(stringResource(R.string.misc1_delete_projector_confirm, fileName)) },
      confirmButton = {
        Button(
          onClick = {
            showConfirmDelete = false
            onDelete()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
          Text(stringResource(R.string.misc1_delete))
        }
      },
      dismissButton = {
        TextButton(onClick = { showConfirmDelete = false }) { Text(stringResource(R.string.misc1_cancel)) }
      },
    )
  }
}

// Helper function to get the file name from a URI
private fun getFileName(context: Context, uri: Uri): String? {
  if (uri.scheme == "content") {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex != -1) {
          return cursor.getString(nameIndex)
        }
      }
    }
  } else if (uri.scheme == "file") {
    return uri.lastPathSegment
  }
  return null
}

/** Tarjeta de «Limpiar residuos»: solo se pinta si hay archivos que no usa ningún modelo. */
@Composable
private fun ResiduesCard(report: ResidueReport, onClean: () -> Unit) {
  Card(modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        stringResource(R.string.misc1_residues_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        stringResource(
          R.string.misc1_residues_card_body,
          DownloadLinkFormat.size(report.totalBytes),
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      TextButton(onClick = onClean) {
        Text(
          stringResource(
            R.string.misc1_clean_residues_button,
            DownloadLinkFormat.size(report.totalBytes),
          )
        )
      }
    }
  }
}

@Composable
private fun ResiduesDialog(report: ResidueReport, onDismiss: () -> Unit, onConfirm: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.misc1_clean_residues_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.misc1_residues_dialog_intro))
        ResidueLine(
          kind = ResidueKind.PARTIAL,
          report = report,
          label = stringResource(R.string.misc1_residue_partial),
        )
        ResidueLine(
          kind = ResidueKind.ORPHAN_MODEL,
          report = report,
          label = stringResource(R.string.misc1_residue_orphan_model),
        )
        ResidueLine(
          kind = ResidueKind.ORPHAN_MMPROJ,
          report = report,
          label = stringResource(R.string.misc1_residue_orphan_mmproj),
        )
        Text(
          stringResource(R.string.misc1_residues_kept),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(onClick = onConfirm) {
        Text(
          stringResource(
            R.string.misc1_residues_clean_button,
            DownloadLinkFormat.size(report.totalBytes),
          )
        )
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.misc1_cancel)) } },
  )
}

@Composable
private fun ResidueLine(kind: ResidueKind, report: ResidueReport, label: String) {
  val bytes = report.bytesOf(kind)
  if (bytes <= 0L) return
  Text(
    stringResource(R.string.misc1_residue_line, label, report.countOf(kind), DownloadLinkFormat.size(bytes)),
    style = MaterialTheme.typography.bodyMedium,
  )
}
