package com.google.ai.edge.gallery.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.ai.edge.gallery.data.characters.LogExporter
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.roleplay.EnginePerfScreen
import com.google.ai.edge.gallery.ui.roleplay.RestoreBackupDialog
import com.google.ai.edge.gallery.ui.roleplay.RoleplayViewModel
import com.google.ai.edge.gallery.ui.roleplay.SamplerScreen
import com.google.ai.edge.gallery.ui.roleplay.TtsSettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Configuración: cada fila abre su pantalla o su ajuste. */
@Composable
fun NexoSettingsScreen(
  onBack: () -> Unit,
  onOpenInference: () -> Unit,
  activeModelIsGguf: Boolean = false,
  viewModel: RoleplayViewModel = hiltViewModel(),
  modelManagerViewModel: ModelManagerViewModel = hiltViewModel(),
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var showTts by remember { mutableStateOf(false) }
  var showAppearance by remember { mutableStateOf(false) }
  var showSampler by remember { mutableStateOf(false) }
  var showPerf by remember { mutableStateOf(false) }
  var status by remember { mutableStateOf<String?>(null) }
  var clearLogsStatus by remember { mutableStateOf<String?>(null) }
  var showClearLogs by remember { mutableStateOf(false) }
  var diagOn by remember { mutableStateOf(com.google.ai.edge.gallery.data.characters.DiagLog.isEnabled(context)) }
  // BUG-023: el backend de restauración ya existe; solo faltaba la UI. Estado propio de Ajustes.
  var restoreStatus by remember { mutableStateOf<String?>(null) }
  var restorePlan by remember { mutableStateOf<RoleplayViewModel.RestorePlan.Choose?>(null) }
  val restoreLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        scope.launch {
          when (val plan = viewModel.prepareRestore(uri)) {
            is RoleplayViewModel.RestorePlan.Done -> restoreStatus = plan.message
            is RoleplayViewModel.RestorePlan.Choose -> restorePlan = plan
          }
        }
      }
    }
  restorePlan?.let { plan ->
    RestoreBackupDialog(
      contents = plan.contents,
      onDismiss = { restorePlan = null },
      onConfirm = { sections ->
        restorePlan = null
        scope.launch { restoreStatus = viewModel.restoreBackup(plan.bytes, sections) }
      },
    )
  }

  if (showClearLogs) {
    AlertDialog(
      onDismissRequest = { showClearLogs = false },
      title = { Text("Borrar registros guardados") },
      text = {
        Text(
          "Se borrarán las sesiones de log guardadas, las últimas generaciones del modo " +
            "diagnóstico y el último cierre inesperado. No se tocan chats, personajes, modelos " +
            "ni ajustes. Las pruebas nuevas empezarán limpias."
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showClearLogs = false
            scope.launch {
              val result = withContext(Dispatchers.IO) { runCatching { LogExporter.clearStoredLogs(context) } }
              clearLogsStatus =
                result.fold(
                  { "Registros borrados; la próxima prueba empieza limpia." },
                  { "No se pudieron borrar: ${it.message}" },
                )
            }
          }
        ) { Text("Borrar") }
      },
      dismissButton = { TextButton(onClick = { showClearLogs = false }) { Text("Cancelar") } },
    )
  }

  when {
    showAppearance -> NexoAppearanceScreen(onBack = { showAppearance = false }, modelManagerViewModel = modelManagerViewModel)
    showTts -> TtsSettingsScreen(onBack = { showTts = false })
    showSampler -> SamplerScreen(onBack = { showSampler = false })
    showPerf -> EnginePerfScreen(onBack = { showPerf = false })
    else -> NexoScaffold(title = "Configuración", subtitle = "Preferencias, copias de seguridad y soporte", onBack = onBack) {
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    ) {
      NexoActionCard(
        icon = Icons.Rounded.Memory,
        title = "Configuración de inferencia",
        subtitle = "Modelo, visión, personas y motores guardados",
        onClick = onOpenInference,
      )
      NexoActionCard(
        icon = Icons.Rounded.RecordVoiceOver,
        title = "Configuración de texto a voz",
        subtitle = "Modelos de voz (Pocket TTS, Kokoro), voces y lectura automática",
        onClick = { showTts = true },
      )
      NexoActionCard(
        icon = Icons.Rounded.Palette,
        title = "Apariencia",
        subtitle = "Tema claro/oscuro y paleta de colores (Material You o paletas Nexo)",
        onClick = { showAppearance = true },
      )
      // Muestreo y rendimiento solo se aplican a modelos GGUF (llama.cpp): con un LiteRT-LM activo
      // no tienen efecto, así que se ocultan igual que «Visión LLM (solo GGUF)» en Inferencia.
      if (activeModelIsGguf) {
        NexoActionCard(
          icon = Icons.Rounded.Tune,
          title = "Muestreo",
          subtitle = "Temperatura, Min-P, XTC, DRY y ajustes guardados",
          onClick = { showSampler = true },
        )
        NexoActionCard(
          icon = Icons.Rounded.Speed,
          title = "Rendimiento del motor",
          subtitle = "Hilos, batch, flash attention y visión",
          onClick = { showPerf = true },
        )
      }

      NexoSectionLabel("Soporte y datos")
      NexoActionCard(
        icon = Icons.Rounded.Backup,
        title = "Copia de seguridad",
        subtitle = status ?: "Personajes, recuerdos, personas, ajustes guardados y escenas en un .zip (sin chats)",
        onClick = {
          scope.launch {
            runCatching {
              val zip = viewModel.backupZip()
              val dir = java.io.File(context.cacheDir, "backup").apply { mkdirs() }
              dir.listFiles()?.forEach { it.delete() }
              val f = java.io.File(dir, "nexo-copia.zip").apply { writeBytes(zip) }
              val uri =
                androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.provider", f)
              val send =
                android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                  type = "application/zip"
                  putExtra(android.content.Intent.EXTRA_STREAM, uri)
                  addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
              context.startActivity(android.content.Intent.createChooser(send, "Guardar copia de seguridad"))
            }
              .onFailure { status = "No se pudo crear la copia: ${it.message}" }
          }
        },
      )
      NexoActionCard(
        icon = Icons.Rounded.Backup,
        title = "Restaurar copia",
        subtitle = restoreStatus ?: "Elige qué recuperar de un .zip (fusiona sin perder tus cambios) o importa una tarjeta .json/.png",
        onClick = {
          restoreLauncher.launch(arrayOf("application/zip", "application/json", "image/png"))
        },
      )
      NexoActionCard(
        icon = Icons.Rounded.BugReport,
        title = "Exportar registros",
        subtitle = "Para reportar errores: registro de las últimas sesiones, equipo, último cierre y modo diagnóstico",
        onClick = {
          scope.launch(Dispatchers.IO) { runCatching { LogExporter.share(context) } }
        },
      )
      NexoActionCard(
        icon = Icons.Rounded.Delete,
        title = "Borrar registros guardados",
        subtitle = clearLogsStatus
          ?: "Limpia las sesiones de registro y el diagnóstico anterior sin borrar chats ni modelos (para pruebas limpias)",
        onClick = { showClearLogs = true },
      )
      NexoActionCard(
        icon = Icons.Rounded.BugReport,
        title = "Modo diagnóstico",
        subtitle = "Guarda en el registro la instrucción exacta, la respuesta sin procesar, los tokens/s y por qué paró cada respuesta (últimas 30). Incluye tus chats: revisa el informe antes de compartirlo.",
        onClick = {
          diagOn = !diagOn
          com.google.ai.edge.gallery.data.characters.DiagLog.setEnabled(context, diagOn)
        },
        trailing = {
          androidx.compose.material3.Switch(
            checked = diagOn,
            onCheckedChange = {
              diagOn = it
              com.google.ai.edge.gallery.data.characters.DiagLog.setEnabled(context, it)
            },
          )
        },
      )
      // Ajustes originales de Nexo, recuperados: privacidad y cifrado.
      var screenshotsOn by remember {
        mutableStateOf(com.google.ai.edge.gallery.security.AppLockManager.isScreenshotsEnabled())
      }
      NexoActionCard(
        icon = Icons.Rounded.BugReport,
        title = "Permitir capturas de pantalla",
        subtitle = "Deja que la app salga en capturas y grabaciones. Desactivado por defecto por privacidad.",
        onClick = {
          screenshotsOn = !screenshotsOn
          com.google.ai.edge.gallery.security.AppLockManager.setScreenshotsEnabled(context, screenshotsOn)
        },
        trailing = {
          androidx.compose.material3.Switch(
            checked = screenshotsOn,
            onCheckedChange = {
              screenshotsOn = it
              com.google.ai.edge.gallery.security.AppLockManager.setScreenshotsEnabled(context, it)
            },
          )
        },
      )
      BiometricEncryptionSection(context)
      androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 24.dp))
    }
  }
  }
}
