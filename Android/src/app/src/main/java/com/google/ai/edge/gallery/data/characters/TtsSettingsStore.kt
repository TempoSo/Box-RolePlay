package com.google.ai.edge.gallery.data.characters

import android.content.Context

/** Ajustes de voz (TTS). La voz de cada personaje se guarda aparte, sin tocar la base de datos. */
class TtsSettingsStore(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("roleplay_tts", Context.MODE_PRIVATE)

  /** Leer en voz alta cada respuesta nueva al terminar de generarse. */
  fun autoRead(): Boolean = prefs.getBoolean("auto_read", false)

  fun setAutoRead(v: Boolean) = prefs.edit().putBoolean("auto_read", v).apply()

  /** Empezar a hablar con la primera frase completa, sin esperar a que termine la respuesta. */
  fun streamWhileGenerating(): Boolean = prefs.getBoolean("stream_live", false)

  fun setStreamWhileGenerating(v: Boolean) = prefs.edit().putBoolean("stream_live", v).apply()

  fun scope(): SpeechScope =
    runCatching { SpeechScope.valueOf(prefs.getString("scope", null) ?: "") }.getOrDefault(SpeechScope.ALL)

  fun setScope(s: SpeechScope) = prefs.edit().putString("scope", s.name).apply()

  fun speed(): Float = prefs.getFloat("speed", 1.0f).coerceIn(0.5f, 2.0f)

  fun setSpeed(v: Float) = prefs.edit().putFloat("speed", v.coerceIn(0.5f, 2.0f)).apply()

  /**
   * Pasos de Pocket. Por defecto 5: el estándar de la app para conversación. Con 1 paso el modelo
   * rápido repite más y la guardia anti-bucle tiene que reintentar; 5 estabiliza sin salir del
   * tiempo real en el modelo pequeño. El máximo del slider es 10.
   */
  fun numSteps(): Int = prefs.getInt("num_steps", 5).coerceIn(1, 10)

  fun setNumSteps(v: Int) = prefs.edit().putInt("num_steps", v.coerceIn(1, 10)).apply()

  /**
   * Pasos de Supertonic. Supertone recomienda 5 (bajo) a 12 (alto). La app usa **5** por defecto
   * como estándar común con Pocket; el valor validado en el Xiaomi con 6 pasos daba RTF ~0,83 y a
   * 5 ronda 0,63-0,75, todavía por delante del audio. Separado de Pocket porque las escalas de cada
   * motor son distintas.
   */
  fun supertonicSteps(): Int = prefs.getInt("supertonic_steps", 5).coerceIn(5, 12)

  fun setSupertonicSteps(v: Int) = prefs.edit().putInt("supertonic_steps", v.coerceIn(5, 12)).apply()

  /**
   * Hilos de los motores de voz. 0 = automático (por defecto), que aplica [autoTtsThreads] sobre
   * los núcleos de rendimiento del chip; 1-8 lo fija a mano.
   */
  fun ttsThreads(): Int = prefs.getInt("tts_threads", 0).coerceIn(0, 8)

  fun setTtsThreads(v: Int) = prefs.edit().putInt("tts_threads", v.coerceIn(0, 8)).apply()

  /** Ruta del WAV de la voz predeterminada (copiado a la app), o null. */
  fun defaultVoicePath(): String? = prefs.getString("default_voice", null)?.takeIf { it.isNotBlank() }

  fun setDefaultVoicePath(p: String?) = prefs.edit().putString("default_voice", p ?: "").apply()

  fun characterVoicePath(characterId: String): String? =
    prefs.getString("voice_$characterId", null)?.takeIf { it.isNotBlank() }

  fun setCharacterVoicePath(characterId: String, p: String?) =
    prefs.edit().putString("voice_$characterId", p ?: "").apply()

  /** Modelo TTS propio del personaje (carpeta de la biblioteca de modelos); vacío = modelo global. */
  fun characterVoiceModelId(characterId: String): String? =
    prefs.getString("voice_model_$characterId", null)?.takeIf { it.isNotBlank() }

  fun setCharacterVoiceModelId(characterId: String, modelId: String?) =
    prefs.edit().putString("voice_model_$characterId", modelId ?: "").apply()

  /** Voz de Kokoro por defecto (número de voz); -1 = automática (Dora si el modelo es multilingüe). */
  fun kokoroDefaultSid(): Int = prefs.getInt("kokoro_sid", -1)

  fun setKokoroDefaultSid(sid: Int) = prefs.edit().putInt("kokoro_sid", sid).apply()

  /** Voz de Supertonic por defecto (sid dentro de voice.bin). */
  fun supertonicDefaultSid(): Int = prefs.getInt("supertonic_sid", 0).coerceAtLeast(0)

  fun setSupertonicDefaultSid(sid: Int) = prefs.edit().putInt("supertonic_sid", sid.coerceAtLeast(0)).apply()

  /** Voz de Pocket MediaPipe por defecto (id integrado o lateral `voices/<id>.bin`). */
  fun mediaPipeVoice(): String =
    prefs.getString("mediapipe_voice", null)?.takeIf { it.isNotBlank() } ?: "lola"

  fun setMediaPipeVoice(voiceId: String) =
    prefs.edit().putString("mediapipe_voice", voiceId.trim().ifEmpty { "lola" }).apply()

  /** Idioma de Supertonic. Se toma del dispositivo si es uno de los que trae el modelo. */
  fun supertonicLang(): String {
    val saved = prefs.getString("supertonic_lang", null)?.lowercase().orEmpty()
    if (saved.isNotBlank()) return saved
    val device = java.util.Locale.getDefault().language.lowercase()
    return if (device in SUPERTONIC_LANGS) device else "en"
  }

  fun setSupertonicLang(lang: String) = prefs.edit().putString("supertonic_lang", lang.lowercase()).apply()

  /** Visualizador elegido para la pantalla de llamada (por defecto el orbe clásico). */
  fun callVisualizer(): VoiceVisualizerStyle =
    VoiceVisualizerStyle.fromId(prefs.getString("call_visualizer", null))

  fun setCallVisualizer(style: VoiceVisualizerStyle) =
    prefs.edit().putString("call_visualizer", style.id).apply()

  companion object {
    /** Idiomas confirmados en el modelo Supertonic de 5 idiomas; otros modelos pueden aceptar más. */
    val SUPERTONIC_LANGS = setOf("es", "en", "fr", "pt", "ko")
  }
}

/**
 * Hilos para la voz cuando el ajuste está en automático: la mitad de los núcleos de rendimiento,
 * con tope de 3. El TTS compite con el modelo de chat, así que nunca debe quedarse con todos los
 * núcleos grandes. En el Xiaomi 2311DRK48G (4 de rendimiento) da 2, que fue el más rápido medido.
 */
fun autoTtsThreads(performanceCores: Int): Int = (performanceCores / 2).coerceIn(1, 3)
