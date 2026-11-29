package com.google.ai.edge.gallery.tts

import android.content.Context

/** Preferencias del laboratorio de voz. Se guardan solas al tocar cada control. */
data class VoiceLabConfig(
  val rnnoise: Boolean = true,
  val normalize: Boolean = true,
  val targetPeak: Float = 0.92f,
  val maxSeconds: Float = 12f,
  val autoAnalyze: Boolean = true,
  val keepOriginal: Boolean = true,
)

object VoiceLabSettings {
  private const val PREFS = "voice_lab"
  private const val K_RNNOISE = "rnnoise"
  private const val K_NORMALIZE = "normalize"
  private const val K_PEAK = "target_peak"
  private const val K_MAX = "max_seconds"
  private const val K_AUTO = "auto_analyze"
  private const val K_KEEP = "keep_original"

  fun load(context: Context): VoiceLabConfig {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return VoiceLabConfig(
      rnnoise = p.getBoolean(K_RNNOISE, true),
      normalize = p.getBoolean(K_NORMALIZE, true),
      targetPeak = p.getFloat(K_PEAK, 0.92f),
      maxSeconds = p.getFloat(K_MAX, 12f),
      autoAnalyze = p.getBoolean(K_AUTO, true),
      keepOriginal = p.getBoolean(K_KEEP, true),
    )
  }

  fun save(context: Context, config: VoiceLabConfig) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
      putBoolean(K_RNNOISE, config.rnnoise)
      putBoolean(K_NORMALIZE, config.normalize)
      putFloat(K_PEAK, config.targetPeak)
      putFloat(K_MAX, config.maxSeconds)
      putBoolean(K_AUTO, config.autoAnalyze)
      putBoolean(K_KEEP, config.keepOriginal)
      apply()
    }
  }
}
