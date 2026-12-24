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

package com.google.ai.edge.gallery.ui.theme

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.google.ai.edge.gallery.proto.Theme

object ThemeSettings {
  val themeOverride = mutableStateOf<Theme>(Theme.THEME_AUTO)
  val paletteMode = mutableStateOf(NexoPaletteMode.AUTO)
  val customHue = mutableStateOf(220f)
  val customSat = mutableStateOf(0.68f)

  private const val PREFS = "nexo_theme_palette"
  private const val KEY_PALETTE = "palette_mode"
  private const val KEY_CUSTOM_HUE = "custom_hue"
  private const val KEY_CUSTOM_SAT = "custom_sat"

  private fun prefs(context: Context) =
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  /** Carga la paleta elegida al arrancar. */
  fun loadPalette(context: Context) {
    val p = prefs(context)
    paletteMode.value = NexoPaletteMode.fromId(p.getString(KEY_PALETTE, null))
    customHue.value = p.getFloat(KEY_CUSTOM_HUE, 220f).coerceIn(0f, 360f)
    customSat.value = p.getFloat(KEY_CUSTOM_SAT, 0.68f).coerceIn(0.12f, 0.95f)
  }

  fun setPaletteMode(context: Context, mode: NexoPaletteMode) {
    paletteMode.value = mode
    prefs(context).edit().putString(KEY_PALETTE, mode.id).apply()
  }

  fun setCustomColor(context: Context, hue: Float, saturation: Float) {
    val h = hue.coerceIn(0f, 360f)
    val s = saturation.coerceIn(0.12f, 0.95f)
    customHue.value = h
    customSat.value = s
    paletteMode.value = NexoPaletteMode.CUSTOM
    prefs(context).edit()
      .putString(KEY_PALETTE, NexoPaletteMode.CUSTOM.id)
      .putFloat(KEY_CUSTOM_HUE, h)
      .putFloat(KEY_CUSTOM_SAT, s)
      .apply()
  }
}
