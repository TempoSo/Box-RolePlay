package com.google.ai.edge.gallery.tts

import android.content.Context

/** Preferencias del laboratorio de voz. Se guardan solas al tocar cada control. */
data class VoiceLabConfig(
  /** RNNoise se aplica a la referencia guardada, no solo a la variante de comparación. */
  val rnnoise: Boolean = true,
  /**
   * Limpia la «Referencia» que se guarda con DPDFNet en lugar de RNNoise. Por defecto sí: DPDFNet
   * conserva bastante mejor los agudos que RNNoise (medido sobre la Lola: 2-4 kHz y 4-8 kHz más
   * fieles al original). La comparación muestra siempre las dos, para poder escuchar.
   */
  val dpdfnetReference: Boolean = true,
  /** El limpiador ya fija el nivel de la voz; este refuerzo queda desactivado por defecto. */
  val normalize: Boolean = false,
  /** Pico del refuerzo opcional: 0,55 deja margen para no clonar una voz casi saturada. */
  val targetPeak: Float = 0.55f,
  val maxSeconds: Float = 12f,
  /** Tope de pausa en la variante «Referencia»; las más largas se recortan a este valor. */
  val maxPauseSec: Float = 0.8f,
  val autoAnalyze: Boolean = true,
  val keepOriginal: Boolean = true,
  /** Cadena de efectos del estudio; los presets la rellenan y los sliders la afinan. */
  val fx: VoiceFx.Chain = VoiceFx.Chain(),
  val preset: String = "Natural",
  /** Guion de la pestaña Tomas: solo referencia para leer, nunca se genera voz desde aquí. */
  val script: String = VoiceScript.DEFAULT,
)

object VoiceLabSettings {
  private const val PREFS = "voice_lab"
  private const val K_RNNOISE = "rnnoise"
  private const val K_DPDFNET = "dpdfnet_reference"
  private const val K_NORMALIZE = "normalize"
  private const val K_PEAK = "target_peak"
  private const val K_MAX = "max_seconds"
  private const val K_PAUSE = "max_pause_sec"
  private const val K_AUTO = "auto_analyze"
  private const val K_KEEP = "keep_original"
  private const val K_PRESET = "fx_preset"
  private const val K_SCRIPT = "take_script"
  private const val K_GATE = "fx_gate"
  private const val K_COMP = "fx_comp"
  private const val K_RATIO = "fx_ratio"
  private const val K_DEESS = "fx_deess"
  private const val K_BRIGHT = "fx_bright"
  private const val K_FADE = "fx_fade"
  private const val K_TRIM = "fx_trim"
  /** Migración única: las instalaciones anteriores guardaban doble normalización a pico 0,92. */
  private const val K_LEVEL_FIX = "level_fix_v2"
  /** Migración única: las instalaciones viejas pasaban a RNNoise en la referencia; ahora DPDFNet. */
  private const val K_REF_FIX = "ref_dpdfnet_v1"

  fun load(context: Context): VoiceLabConfig {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val default = VoiceFx.Chain()
    val migrated = p.getBoolean(K_LEVEL_FIX, false)
    val refFixed = p.getBoolean(K_REF_FIX, false)
    val defaultScript = VoiceScript.defaultFor(context)
    val savedScript = p.getString(K_SCRIPT, null)
    // Migración: instalaciones en inglés que solo tenían guardado el guion por defecto español
    // (lo escribía cualquier guardado de ajustes) pasan al guion inglés equivalente.
    val script =
      when {
        savedScript == null -> defaultScript
        savedScript == VoiceScript.DEFAULT && defaultScript == VoiceScript.DEFAULT_EN -> defaultScript
        else -> savedScript
      }
    return VoiceLabConfig(
      rnnoise = p.getBoolean(K_RNNOISE, true),
      dpdfnetReference = if (refFixed) p.getBoolean(K_DPDFNET, true) else true,
      normalize = if (migrated) p.getBoolean(K_NORMALIZE, false) else false,
      targetPeak = if (migrated) p.getFloat(K_PEAK, 0.55f) else 0.55f,
      maxSeconds = p.getFloat(K_MAX, 12f),
      maxPauseSec = p.getFloat(K_PAUSE, 0.8f),
      autoAnalyze = p.getBoolean(K_AUTO, true),
      keepOriginal = p.getBoolean(K_KEEP, true),
      preset = p.getString(K_PRESET, "Natural") ?: "Natural",
      script = script,
      fx =
        VoiceFx.Chain(
          gateDb = p.getFloat(K_GATE, default.gateDb),
          compThresholdDb = p.getFloat(K_COMP, default.compThresholdDb),
          compRatio = p.getFloat(K_RATIO, default.compRatio),
          deEsser = p.getFloat(K_DEESS, default.deEsser),
          brightness = p.getFloat(K_BRIGHT, default.brightness),
          fadeMs = p.getInt(K_FADE, default.fadeMs),
          trimSilence = p.getBoolean(K_TRIM, default.trimSilence),
        ),
    )
  }

  fun save(context: Context, config: VoiceLabConfig) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
      putBoolean(K_RNNOISE, config.rnnoise)
      putBoolean(K_DPDFNET, config.dpdfnetReference)
      putBoolean(K_REF_FIX, true)
      putBoolean(K_NORMALIZE, config.normalize)
      putFloat(K_PEAK, config.targetPeak)
      putFloat(K_MAX, config.maxSeconds)
      putFloat(K_PAUSE, config.maxPauseSec)
      putBoolean(K_AUTO, config.autoAnalyze)
      putBoolean(K_KEEP, config.keepOriginal)
      putString(K_PRESET, config.preset)
      putString(K_SCRIPT, config.script)
      putFloat(K_GATE, config.fx.gateDb)
      putFloat(K_COMP, config.fx.compThresholdDb)
      putFloat(K_RATIO, config.fx.compRatio)
      putFloat(K_DEESS, config.fx.deEsser)
      putFloat(K_BRIGHT, config.fx.brightness)
      putInt(K_FADE, config.fx.fadeMs)
      putBoolean(K_TRIM, config.fx.trimSilence)
      putBoolean(K_LEVEL_FIX, true)
      apply()
    }
  }
}
