package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.i18n.NexoLocale

/**
 * Frase de muestra para probar una voz. Se pronuncia en el idioma de la propia voz aunque la
 * interfaz esté en otro; si la voz no tiene idioma, se usa el del filtro o el de la interfaz.
 */
object TtsSamples {
  fun forLanguage(code: String?): String {
    val lang = code?.trim()?.lowercase()?.replace('_', '-')?.substringBefore('-').orEmpty()
    return when (lang) {
      "es" -> "Hola, esta es mi voz. ¿Qué te parece cómo suena?"
      "fr" -> "Bonjour, voici ma voix. Qu'en penses-tu ?"
      "pt" -> "Olá, esta é a minha voz. O que você achou?"
      "de" -> "Hallo, das ist meine Stimme. Wie klingt sie?"
      "it" -> "Ciao, questa è la mia voce. Come suona?"
      "nl" -> "Hallo, dit is mijn stem. Hoe klinkt het?"
      "ja" -> "こんにちは、これは私の声です。"
      "zh" -> "你好,这是我的声音。你觉得怎么样?"
      "ko" -> "안녕하세요, 이것은 제 목소리입니다."
      "hi" -> "नमस्ते, यह मेरी आवाज़ है।"
      "ru" -> "Привет, это мой голос. Как он звучит?"
      else -> "Hello, this is my voice. How does it sound?"
    }
  }

  /** Idioma para una voz sin etiqueta: el filtro activo o, si no hay, el de la interfaz. */
  fun fallbackLanguage(context: Context, filter: String = ""): String =
    filter.ifBlank { NexoLocale.effectiveCode(context) }

  /** Frase para una voz con idioma propio [voiceLanguage] y, si falta, [filter]/interfaz. */
  fun forVoice(context: Context, voiceLanguage: String?, filter: String = ""): String =
    forLanguage(voiceLanguage?.takeIf { it.isNotBlank() } ?: fallbackLanguage(context, filter))
}
