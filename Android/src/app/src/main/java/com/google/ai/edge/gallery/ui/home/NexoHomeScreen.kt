package com.google.ai.edge.gallery.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Menu
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R

/** Etiqueta de sección (MAYÚSCULAS pequeñas), como en las pantallas de ajustes. */
@Composable
fun NexoSectionLabel(text: String) {
  Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp),
  )
}

/** Tarjeta de acción: icono, título, subtítulo y flecha. Sirve para menús y para elegir opciones. */
@Composable
fun NexoActionCard(
  icon: ImageVector,
  title: String,
  subtitle: String? = null,
  onClick: () -> Unit,
  selected: Boolean = false,
  dashed: Boolean = false,
  enabled: Boolean = true,
  trailing: @Composable (() -> Unit)? = null,
) {
  val shape = RoundedCornerShape(18.dp)
  Card(
    modifier =
      Modifier.fillMaxWidth().padding(vertical = 4.dp).let { if (enabled) it.clickable(onClick = onClick) else it },
    shape = shape,
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
          else MaterialTheme.colorScheme.surfaceContainerHigh
      ),
    border =
      when {
        selected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        dashed -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
        else -> null
      },
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Icon(
        icon,
        contentDescription = null,
        tint =
          if (!enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
          else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(26.dp),
      )
      Column(Modifier.weight(1f)) {
        Text(
          title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color =
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
          Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (trailing != null) trailing()
      else if (enabled && !selected) {
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

/** Barra superior con flecha de volver, título y subtítulo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NexoScaffold(
  title: String,
  subtitle: String? = null,
  onBack: () -> Unit,
  content: @Composable () -> Unit,
) {
  // El botón atrás del teléfono en una mini-app vuelve siempre a la pantalla anterior (no deja que
  // el sistema cierre la Activity y pinte la ventana encogiéndose).
  BackHandler { onBack() }
  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
              Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
              )
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.home_action_back))
          }
        },
      )
    }
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding)) { content() }
  }
}

/**
 * Pantalla de inicio: un toque para abrir un chat libre con el modelo elegido (como el chat
 * normal de Nexo), y accesos a Personajes, Historial y Configuración.
 */
@Composable
fun NexoHomeScreen(
  modelLabel: String?,
  onChat: () -> Unit,
  onCharacters: () -> Unit,
  onHistory: () -> Unit,
  onSettings: () -> Unit,
  onApps: () -> Unit = {},
  onOpenApp: (String) -> Unit = {},
  onMemory: () -> Unit = {},
  onOpenConversation: (com.google.ai.edge.gallery.data.local.entities.Conversation) -> Unit = {},
) {
  val drawerState = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
  val drawerScope = androidx.compose.runtime.rememberCoroutineScope()
  fun closeThen(action: () -> Unit): () -> Unit = {
    drawerScope.launch { drawerState.close() }
    action()
  }
  androidx.compose.material3.ModalNavigationDrawer(
    drawerState = drawerState,
    drawerContent = {
      androidx.compose.material3.ModalDrawerSheet {
        NexoDrawerContent(
          onCharacters = closeThen(onCharacters),
          onApps = closeThen(onApps),
          onMemory = closeThen(onMemory),
          onSettings = closeThen(onSettings),
          onOpenConversation = { c -> drawerScope.launch { drawerState.close() }; onOpenConversation(c) },
        )
      }
    },
  ) {
  Box(Modifier.fillMaxSize()) {
  Column(
    modifier =
      Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Spacer(Modifier.height(28.dp))
    Text(
      "NEXO",
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      letterSpacing = androidx.compose.ui.unit.TextUnit(3f, androidx.compose.ui.unit.TextUnitType.Sp),
    )
    Spacer(Modifier.height(6.dp))
    Text(
      stringResource(R.string.home_tap_to_chat),
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.clickable(onClick = onChat).padding(8.dp),
    )
    Image(
      painter = painterResource(R.drawable.ic_nexo_mascot),
      contentDescription = stringResource(R.string.home_tap_to_chat),
      modifier = Modifier.size(190.dp).clickable(onClick = onChat),
    )
    Text(
      if (modelLabel != null) stringResource(R.string.home_model_label, modelLabel) else stringResource(R.string.home_no_model),
      style = MaterialTheme.typography.bodyMedium,
      color =
        if (modelLabel != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
    )
    Text(
      stringResource(R.string.home_pinned_apps),
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
      com.google.ai.edge.gallery.ui.apps.NexoAppRegistry.pinned.mapNotNull {
        com.google.ai.edge.gallery.ui.apps.NexoAppRegistry.byId(it)
      }.forEach { app ->
        com.google.ai.edge.gallery.ui.apps.NexoAppTile(app, onClick = { onOpenApp(app.id) }, iconSize = 64.dp)
      }
    }
    Spacer(Modifier.height(8.dp))
    NexoActionCard(
      icon = Icons.Rounded.People,
      title = stringResource(R.string.home_card_characters_title),
      subtitle = stringResource(R.string.home_card_characters_subtitle),
      onClick = onCharacters,
    )
    NexoActionCard(
      icon = Icons.Rounded.Apps,
      title = stringResource(R.string.home_card_apps_title),
      subtitle = stringResource(R.string.home_card_apps_subtitle),
      onClick = onApps,
    )
    NexoActionCard(
      icon = Icons.Rounded.History,
      title = stringResource(R.string.home_history_title),
      subtitle = stringResource(R.string.home_card_history_subtitle),
      onClick = onHistory,
    )
    NexoActionCard(
      icon = Icons.Rounded.Settings,
      title = stringResource(R.string.home_settings_title),
      subtitle = stringResource(R.string.home_card_settings_subtitle),
      onClick = onSettings,
    )
    Spacer(Modifier.height(24.dp))
  }
  // BUG-009: el botón va DESPUÉS de la Column para quedar encima; con la Column (fillMaxSize +
  // verticalScroll) dibujada encima, se tragaba los toques y solo funcionaba el gesto de deslizar.
  androidx.compose.material3.IconButton(
    onClick = { drawerScope.launch { drawerState.open() } },
    modifier = Modifier.systemBarsPadding().padding(start = 8.dp, top = 8.dp).align(Alignment.TopStart),
  ) { Icon(Icons.Rounded.Menu, stringResource(R.string.home_menu)) }
  }
  }
}
