package com.google.ai.edge.gallery.data.characters

import android.content.Context

/**
 * Ajustes por modelo que el usuario cambia desde «Modelos → Editar»: qué capacidades tiene (imagen,
 * audio, pensamiento, Mobile Actions), con qué motor se ejecuta (CPU/GPU/NPU) y con qué motor corre
 * el codificador de imagen cuando el modelo lee fotos ([visionAccelerator]).
 *
 * La allowlist y los modelos importados se vuelven a leer en cada arranque, así que estos ajustes se
 * guardan aparte y se reaplican a las instancias nuevas ([ModelManagerViewModel.processTasks]).
 */
class ModelOverridesStore(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  /** Solo los campos que el usuario ha tocado; `null` significa «lo que diga el modelo». */
  data class Overrides(
    val supportImage: Boolean? = null,
    val supportAudio: Boolean? = null,
    val supportThinking: Boolean? = null,
    val supportMobileActions: Boolean? = null,
    val accelerator: String? = null,
    /** Motor del codificador de imagen (CPU/GPU); solo cuenta si el modelo lee fotos. */
    val visionAccelerator: String? = null,
    /** Contexto máximo elegido en «Modelos → Editar»; `null` = recomendado por RAM/modelo. */
    val contextTokens: Int? = null,
  ) {
    val isEmpty: Boolean
      get() =
        supportImage == null &&
          supportAudio == null &&
          supportThinking == null &&
          supportMobileActions == null &&
          accelerator.isNullOrBlank() &&
          visionAccelerator.isNullOrBlank() &&
          contextTokens == null
  }

  fun load(modelName: String): Overrides? {
    val key = key(modelName)
    val overrides =
      Overrides(
        supportImage = readBool(key + KEY_IMAGE),
        supportAudio = readBool(key + KEY_AUDIO),
        supportThinking = readBool(key + KEY_THINKING),
        supportMobileActions = readBool(key + KEY_MOBILE),
        accelerator = prefs.getString(key + KEY_ACCELERATOR, null)?.takeIf { it.isNotBlank() },
        visionAccelerator =
          prefs.getString(key + KEY_VISION_ACCELERATOR, null)?.takeIf { it.isNotBlank() },
        contextTokens =
          if (prefs.contains(key + KEY_CONTEXT)) prefs.getInt(key + KEY_CONTEXT, 0) else null,
      )
    return overrides.takeUnless { it.isEmpty }
  }

  fun save(modelName: String, overrides: Overrides) {
    val key = key(modelName)
    val editor = prefs.edit()
    editor.writeBool(key + KEY_IMAGE, overrides.supportImage)
    editor.writeBool(key + KEY_AUDIO, overrides.supportAudio)
    editor.writeBool(key + KEY_THINKING, overrides.supportThinking)
    editor.writeBool(key + KEY_MOBILE, overrides.supportMobileActions)
    if (overrides.accelerator.isNullOrBlank()) editor.remove(key + KEY_ACCELERATOR)
    else editor.putString(key + KEY_ACCELERATOR, overrides.accelerator)
    if (overrides.visionAccelerator.isNullOrBlank()) editor.remove(key + KEY_VISION_ACCELERATOR)
    else editor.putString(key + KEY_VISION_ACCELERATOR, overrides.visionAccelerator)
    if (overrides.contextTokens == null) editor.remove(key + KEY_CONTEXT)
    else editor.putInt(key + KEY_CONTEXT, overrides.contextTokens)
    editor.apply()
  }

  /** Al borrar un modelo se descartan sus ajustes para que una reinstalación empiece limpia. */
  fun clear(modelName: String) {
    val key = key(modelName)
    val editor = prefs.edit()
    listOf(
      KEY_IMAGE,
      KEY_AUDIO,
      KEY_THINKING,
      KEY_MOBILE,
      KEY_ACCELERATOR,
      KEY_VISION_ACCELERATOR,
      KEY_CONTEXT,
    ).forEach { editor.remove(key + it) }
    editor.apply()
  }

  private fun readBool(key: String): Boolean? =
    if (prefs.contains(key)) prefs.getBoolean(key, false) else null

  private fun android.content.SharedPreferences.Editor.writeBool(key: String, value: Boolean?) {
    if (value == null) remove(key) else putBoolean(key, value)
  }

  private fun key(modelName: String) = "m_${modelName}_"

  private companion object {
    const val PREFS = "model_overrides"
    const val KEY_IMAGE = "image"
    const val KEY_AUDIO = "audio"
    const val KEY_THINKING = "thinking"
    const val KEY_MOBILE = "mobile_actions"
    const val KEY_ACCELERATOR = "accelerator"
    const val KEY_VISION_ACCELERATOR = "vision_accelerator"
    const val KEY_CONTEXT = "context_tokens"
  }
}
