package com.google.ai.edge.gallery.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.ui.home.NexoScaffold

/**
 * Una mini-app de Nexo: funciona por sí sola (voz, visión, transcripción, benchmark…)
 * o combinada dentro de Roleplay. Para añadir una app nueva basta agregarla a [NexoAppRegistry]
 * y manejar su id en la navegación (GalleryNavGraph, `onOpenApp`).
 */
data class NexoApp(
    val id: String,
    val nameRes: Int,
    val descriptionRes: Int,
    val icon: ImageVector,
    val colorA: Color,
    val colorB: Color,
)

object NexoAppIds {
    const val ROLEPLAY = "roleplay"
    const val SCENARIOS = "scenarios"
    const val CHAT = "chat"
    const val TTS = "tts"
    const val VOICE_STUDIO = "voice_studio"
    const val STORE = "store"
    const val VISION = "vision"
    const val IMAGE_GEN = "image_gen"
    const val STT = "stt"
    const val PROMPT_LAB = "prompt_lab"
    const val BENCHMARK = "benchmark"
    const val MODELS = "models"
    const val HISTORY = "history"
}

object NexoAppRegistry {
    val all: List<NexoApp> = listOf(
        NexoApp(NexoAppIds.ROLEPLAY, R.string.app_apps_personajes_name, R.string.app_apps_personajes_desc, Icons.Rounded.Forum, Color(0xFF7B52E0), Color(0xFF2E2F7A)),
        NexoApp(NexoAppIds.SCENARIOS, R.string.app_apps_scenarios_name, R.string.app_apps_scenarios_desc, Icons.Rounded.Groups, Color(0xFFE05297), Color(0xFF7A2E55)),
        NexoApp(NexoAppIds.STORE, R.string.app_apps_store_name, R.string.app_apps_store_desc, Icons.Rounded.Storefront, Color(0xFFF59E0B), Color(0xFF92400E)),
        NexoApp(NexoAppIds.CHAT, R.string.app_apps_chat_name, R.string.app_apps_chat_desc, Icons.Rounded.Chat, Color(0xFF3B82F6), Color(0xFF1E3A8A)),
        NexoApp(NexoAppIds.TTS, R.string.app_apps_tts_name, R.string.app_apps_tts_desc, Icons.Rounded.RecordVoiceOver, Color(0xFF2DD4BF), Color(0xFF0F766E)),
        NexoApp(NexoAppIds.VOICE_STUDIO, R.string.app_apps_voice_studio_name, R.string.app_apps_voice_studio_desc, Icons.Rounded.Mic, Color(0xFFA78BFA), Color(0xFF5B21B6)),
        NexoApp(NexoAppIds.VISION, R.string.app_apps_vision_name, R.string.app_apps_vision_desc, Icons.Rounded.RemoveRedEye, Color(0xFFF97316), Color(0xFF9A3412)),
        NexoApp(NexoAppIds.IMAGE_GEN, R.string.app_apps_imagegen_name, R.string.app_apps_imagegen_desc, Icons.Rounded.Image, Color(0xFFEC4899), Color(0xFF9D174D)),
        NexoApp(NexoAppIds.STT, R.string.app_apps_stt_name, R.string.app_apps_stt_desc, Icons.Rounded.Subtitles, Color(0xFF8B5CF6), Color(0xFF4C1D95)),
        NexoApp(NexoAppIds.PROMPT_LAB, R.string.app_apps_promptlab_name, R.string.app_apps_promptlab_desc, Icons.Rounded.Science, Color(0xFFEAB308), Color(0xFF854D0E)),
        NexoApp(NexoAppIds.BENCHMARK, R.string.app_apps_bench_name, R.string.app_apps_bench_desc, Icons.Rounded.Speed, Color(0xFFEF4444), Color(0xFF7F1D1D)),
        NexoApp(NexoAppIds.MODELS, R.string.app_apps_models_name, R.string.app_apps_models_desc, Icons.Rounded.Memory, Color(0xFF06B6D4), Color(0xFF155E75)),
        NexoApp(NexoAppIds.HISTORY, R.string.app_apps_history_name, R.string.app_apps_history_desc, Icons.Rounded.History, Color(0xFF64748B), Color(0xFF1E293B)),
    )

    /** Apps fijadas en el inicio (en este orden). */
    val pinned: List<String> = listOf(NexoAppIds.ROLEPLAY, NexoAppIds.SCENARIOS, NexoAppIds.TTS, NexoAppIds.VISION)

    fun byId(id: String): NexoApp? = all.firstOrNull { it.id == id }

    /**
     * Apps visibles en el grid. El generador de imágenes y el laboratorio de prompts quedan
     * ocultos (pero sus tareas y rutas siguen existiendo) mientras no se trabajen.
     */
    val visible: List<NexoApp> =
      all.filterNot { it.id == NexoAppIds.IMAGE_GEN || it.id == NexoAppIds.PROMPT_LAB }
}

/** Icono de app: cuadrado redondeado con degradado y el símbolo en blanco. */
@Composable
fun NexoAppIcon(app: NexoApp, size: androidx.compose.ui.unit.Dp = 84.dp) {
    val name = stringResource(app.nameRes)
    Box(
        Modifier.size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .background(Brush.linearGradient(listOf(app.colorA, app.colorB))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(app.icon, contentDescription = name, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun NexoAppTile(app: NexoApp, onClick: () -> Unit, iconSize: androidx.compose.ui.unit.Dp = 84.dp) {
    val name = stringResource(app.nameRes)
    Column(
        Modifier.clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NexoAppIcon(app, iconSize)
        Spacer(Modifier.height(8.dp))
        Text(
            name,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Pantalla "Apps": cuadrícula con búsqueda; cada app se abre por separado. */
@Composable
fun NexoAppsScreen(onBack: () -> Unit, onOpenApp: (String) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val shown = NexoAppRegistry.visible.filter {
        query.isBlank() ||
            context.getString(it.nameRes).contains(query, ignoreCase = true) ||
            context.getString(it.descriptionRes).contains(query, ignoreCase = true)
    }
    NexoScaffold(
        title = stringResource(R.string.app_apps_title),
        subtitle = stringResource(R.string.app_apps_subtitle),
        onBack = onBack,
    ) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.app_apps_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                // weight en vez de fillMaxSize: dentro de la Column, fillMaxSize empujaba la
                // cuadrícula por debajo del borde y recortaba la última fila de apps.
                modifier = Modifier.weight(1f),
            ) {
                items(shown, key = { it.id }) { app ->
                    NexoAppTile(app, onClick = { onOpenApp(app.id) }, iconSize = 92.dp)
                }
            }
        }
    }
}
