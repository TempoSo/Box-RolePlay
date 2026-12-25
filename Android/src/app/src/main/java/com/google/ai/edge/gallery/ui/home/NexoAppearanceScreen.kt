package com.google.ai.edge.gallery.ui.home

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.proto.Theme
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.theme.NexoPalette
import com.google.ai.edge.gallery.ui.theme.NexoPaletteMode
import com.google.ai.edge.gallery.ui.theme.NexoThemeSupport
import com.google.ai.edge.gallery.ui.theme.ThemeSettings
import kotlin.math.roundToInt
import kotlin.random.Random

/** Aspecto: tema claro/oscuro y paleta de colores (Material You o paletas propias). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NexoAppearanceScreen(
  onBack: () -> Unit,
  modelManagerViewModel: ModelManagerViewModel,
) {
  val context = LocalContext.current
  var themeChoice by remember { mutableStateOf(modelManagerViewModel.readThemeOverride()) }
  val paletteMode = ThemeSettings.paletteMode.value
  var customHue by remember { mutableStateOf(ThemeSettings.customHue.value) }
  var customSat by remember { mutableStateOf(ThemeSettings.customSat.value) }
  val materialAvailable = remember { NexoThemeSupport.hasMaterialYou(context) }
  val systemDark = isSystemInDarkTheme()
  val darkPreview =
    when (themeChoice) {
      Theme.THEME_LIGHT -> false
      Theme.THEME_DARK -> true
      else -> systemDark
    }
  val previewScheme = NexoThemeSupport.resolveScheme(context, darkPreview)

  fun applyTheme(theme: Theme) {
    themeChoice = theme
    ThemeSettings.themeOverride.value = theme
    modelManagerViewModel.saveThemeOverride(theme)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val uiModeManager =
        context.applicationContext.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
      uiModeManager.setApplicationNightMode(
        when (theme) {
          Theme.THEME_AUTO -> UiModeManager.MODE_NIGHT_AUTO
          Theme.THEME_LIGHT -> UiModeManager.MODE_NIGHT_NO
          else -> UiModeManager.MODE_NIGHT_YES
        }
      )
    }
  }

  val themeOptions =
    listOf(
      Theme.THEME_AUTO to stringResource(R.string.home_theme_auto),
      Theme.THEME_LIGHT to stringResource(R.string.home_theme_light),
      Theme.THEME_DARK to stringResource(R.string.home_theme_dark),
    )

  NexoScaffold(
    title = stringResource(R.string.home_appearance_title),
    subtitle = stringResource(R.string.home_appearance_subtitle),
    onBack = onBack,
  ) {
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    ) {
      NexoSectionLabel(stringResource(R.string.home_theme_title))
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        themeOptions.forEachIndexed { index, (theme, label) ->
          SegmentedButton(
            shape = SegmentedButtonDefaults.itemShape(index = index, count = themeOptions.size),
            selected = themeChoice == theme,
            onClick = { applyTheme(theme) },
            label = { Text(label) },
          )
        }
      }

      NexoSectionLabel(stringResource(R.string.home_appearance_palette_section))
      Text(
        stringResource(R.string.home_appearance_palette_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
      )

      // Material You solo se ofrece si el sistema expone colores dinámicos reales.
      if (materialAvailable) {
        NexoActionCard(
          icon = Icons.Rounded.Palette,
          title = stringResource(R.string.home_appearance_material_you_title),
          subtitle = stringResource(R.string.home_appearance_material_you_subtitle),
          selected = paletteMode == NexoPaletteMode.MATERIAL_YOU,
          onClick = { ThemeSettings.setPaletteMode(context, NexoPaletteMode.MATERIAL_YOU) },
        )
      } else {
        NexoActionCard(
          icon = Icons.Rounded.Palette,
          title = stringResource(R.string.home_appearance_material_unavailable_title),
          subtitle = stringResource(R.string.home_appearance_material_unavailable_subtitle),
          enabled = false,
          onClick = {},
        )
      }

      NexoActionCard(
        icon = Icons.Rounded.AutoAwesome,
        title = stringResource(R.string.home_theme_auto),
        subtitle =
          if (materialAvailable) stringResource(R.string.home_appearance_auto_subtitle_material)
          else stringResource(R.string.home_appearance_auto_subtitle_no_material),
        selected = paletteMode == NexoPaletteMode.AUTO,
        onClick = { ThemeSettings.setPaletteMode(context, NexoPaletteMode.AUTO) },
      )

      NexoPaletteMode.entries
        .filter { it != NexoPaletteMode.AUTO && it != NexoPaletteMode.MATERIAL_YOU && it != NexoPaletteMode.CUSTOM }
        .forEach { preset ->
          NexoActionCard(
            icon = Icons.Rounded.Palette,
            title = stringResource(preset.labelRes),
            selected = paletteMode == preset,
            onClick = { ThemeSettings.setPaletteMode(context, preset) },
          )
        }

      NexoActionCard(
        icon = Icons.Rounded.Colorize,
        title = stringResource(R.string.home_appearance_custom_color_title),
        subtitle = stringResource(R.string.home_appearance_custom_color_subtitle),
        selected = paletteMode == NexoPaletteMode.CUSTOM,
        onClick = {
          ThemeSettings.setCustomColor(context, customHue, customSat)
        },
      )

      if (paletteMode == NexoPaletteMode.CUSTOM) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          listOf(
            stringResource(R.string.home_appearance_color_primary) to previewScheme.primary,
            stringResource(R.string.home_appearance_color_container) to previewScheme.primaryContainer,
            stringResource(R.string.home_appearance_color_secondary) to previewScheme.secondary,
            stringResource(R.string.home_appearance_color_tertiary) to previewScheme.tertiary,
          ).forEach { (_, color) ->
            Box(
              Modifier.size(38.dp).clip(CircleShape).background(color).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
          }
          Text(
            stringResource(R.string.home_appearance_preview),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Text(
          stringResource(R.string.home_appearance_hue, customHue.roundToInt()),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(start = 4.dp),
        )
        Box(
          Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(
            Brush.horizontalGradient(
              listOf(
                Color.hsl(0f, 0.75f, 0.5f),
                Color.hsl(60f, 0.75f, 0.5f),
                Color.hsl(120f, 0.75f, 0.5f),
                Color.hsl(180f, 0.75f, 0.5f),
                Color.hsl(240f, 0.75f, 0.5f),
                Color.hsl(300f, 0.75f, 0.5f),
                Color.hsl(360f, 0.75f, 0.5f),
              )
            )
          )
        )
        Slider(
          value = customHue,
          onValueChange = {
            customHue = it
            ThemeSettings.setCustomColor(context, it, customSat)
          },
          valueRange = 0f..360f,
        )

        Text(
          stringResource(R.string.home_appearance_saturation, (customSat * 100).roundToInt()),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(start = 4.dp),
        )
        Slider(
          value = customSat,
          onValueChange = {
            customSat = it
            ThemeSettings.setCustomColor(context, customHue, it)
          },
          valueRange = 0.12f..0.95f,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            stringResource(R.string.home_appearance_current_color),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          TextButton(
            onClick = {
              val hue = Random.nextInt(0, 360).toFloat()
              val sat = Random.nextInt(45, 85) / 100f
              customHue = hue
              customSat = sat
              ThemeSettings.setCustomColor(context, hue, sat)
            }
          ) { Text(stringResource(R.string.home_appearance_random_color), fontWeight = FontWeight.Medium) }
        }
      }

      // Muestra rápida de los roles principales de la paleta activa.
      NexoSectionLabel(stringResource(R.string.home_appearance_palette_preview))
      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(
          previewScheme.primary,
          previewScheme.primaryContainer,
          previewScheme.secondary,
          previewScheme.secondaryContainer,
          previewScheme.tertiary,
          previewScheme.surface,
          previewScheme.surfaceContainerHigh,
        ).forEach { color ->
          Box(
            Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(10.dp)).background(color)
              .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
          )
        }
      }
    }
  }
}
