package com.google.ai.edge.gallery.tts

import java.io.File

/**
 * Referencia a una voz guardada en los ajustes (por defecto o de un personaje). Una muestra de Pocket TTS
 * es la ruta de su .wav; una voz de Kokoro es «kokoro:N»; una de Supertonic es «supertonic:N» (con
 * idioma opcional «supertonic:N@es»). Lógica pura.
 */
object TtsVoiceRef {
  private const val KOKORO = "kokoro:"
  private const val KOKORO_FILE = "kokoro_file:"
  private const val SUPERTONIC = "supertonic:"
  private const val SUPERTONIC_FILE = "supertonic_file:"
  private const val MEDIAPIPE = "mediapipe:"

  fun kokoro(sid: Int): String = "$KOKORO$sid"

  fun kokoroSid(ref: String?): Int? =
    ref?.takeIf { it.startsWith(KOKORO) }?.removePrefix(KOKORO)?.toIntOrNull()?.takeIf { it >= 0 }

  fun isKokoro(ref: String?): Boolean = kokoroSid(ref) != null

  /** Voz Kokoro personalizada (mezcla de voces existentes): `kokoro_file:<lang>|<ruta>`. */
  fun kokoroFile(path: String, langCode: String): String =
    "$KOKORO_FILE${langCode.trim().lowercase()}|${path.trim()}"

  fun kokoroFilePath(ref: String?): String? =
    ref
      ?.takeIf { it.startsWith(KOKORO_FILE) }
      ?.removePrefix(KOKORO_FILE)
      ?.substringAfter('|', "")
      ?.trim()
      ?.takeIf { it.isNotEmpty() }

  fun kokoroFileLang(ref: String?): String? =
    ref
      ?.takeIf { it.startsWith(KOKORO_FILE) }
      ?.removePrefix(KOKORO_FILE)
      ?.substringBefore('|')
      ?.trim()
      ?.lowercase()
      ?.takeIf { it.isNotEmpty() }

  fun isKokoroFile(ref: String?): Boolean = kokoroFilePath(ref) != null

  fun supertonic(sid: Int, lang: String = ""): String =
    "$SUPERTONIC$sid" + if (lang.isBlank()) "" else "@${lang.lowercase()}"

  fun supertonicSid(ref: String?): Int? =
    ref?.takeIf { it.startsWith(SUPERTONIC) }
      ?.removePrefix(SUPERTONIC)
      ?.substringBefore('@')
      ?.toIntOrNull()
      ?.takeIf { it >= 0 }

  /** Idioma incrustado en la referencia (opcional); null si no se especificó. */
  fun supertonicLang(ref: String?): String? =
    ref?.takeIf { it.startsWith(SUPERTONIC) && it.contains('@') }
      ?.substringAfter('@')
      ?.trim()
      ?.takeIf { it.isNotBlank() }
      ?.lowercase()

  fun isSupertonic(ref: String?): Boolean = supertonicSid(ref) != null

  /** Voz Supertonic importada de un archivo local (estilo propio, `voice.bin` de una voz). */
  fun supertonicFile(path: String): String = "$SUPERTONIC_FILE$path"

  fun supertonicFilePath(ref: String?): String? =
    ref?.takeIf { it.startsWith(SUPERTONIC_FILE) }?.removePrefix(SUPERTONIC_FILE)?.takeIf { it.isNotBlank() }

  fun isSupertonicFile(ref: String?): Boolean = supertonicFilePath(ref) != null

  /** Voz de Pocket MediaPipe: id integrado del bundle (`lola`, `alba`, `estelle`…) o lateral `voices/<id>.bin`. */
  fun mediapipe(voiceId: String): String = "$MEDIAPIPE${voiceId.trim()}"

  fun mediapipeId(ref: String?): String? =
    ref?.takeIf { it.startsWith(MEDIAPIPE) }?.removePrefix(MEDIAPIPE)?.trim()?.takeIf { it.isNotEmpty() }

  fun isMediaPipe(ref: String?): Boolean = mediapipeId(ref) != null

  /** Motor al que pertenece la referencia; null si no es utilizable. */
  fun typeOf(ref: String?): TtsModelType? =
    when {
      isKokoro(ref) -> TtsModelType.KOKORO
      isKokoroFile(ref) ->
        kokoroFilePath(ref)?.let(::File)?.takeIf { it.exists() }?.let { TtsModelType.KOKORO }
      isSupertonic(ref) -> TtsModelType.SUPERTONIC
      isSupertonicFile(ref) ->
        supertonicFilePath(ref)?.let(::File)?.takeIf { it.exists() }?.let { TtsModelType.SUPERTONIC }
      isMediaPipe(ref) -> TtsModelType.MEDIAPIPE
      ref != null && File(ref).exists() -> TtsModelType.POCKET
      else -> null
    }

  /** La voz sigue siendo utilizable: una referencia de voz válida, o una muestra que exista. */
  fun usable(ref: String?): Boolean = typeOf(ref) != null
}
