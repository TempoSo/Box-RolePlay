package com.google.ai.edge.gallery.i18n

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/**
 * Idioma de la interfaz de Nexo. «Seguir sistema» no fuerza nada y deja que Android elija los
 * recursos según el idioma del sistema (o el idioma por app de Android 13+). Si se elige un
 * idioma concreto, se envuelve el contexto base de la aplicación y de la actividad para que
 * todos los recursos (incluidos los avisos y notificaciones) salgan en ese idioma, también en
 * teléfonos antiguos (Android 11/12) donde no existe el selector de idioma por app del sistema.
 */
object NexoLocale {
  private const val PREFS = "nexo_language"
  private const val KEY_LANGUAGE = "language"

  /** Códigos soportados por el catálogo de recursos (values y values-en). */
  val SUPPORTED: List<String> = listOf("es", "en")

  private fun prefs(base: Context) = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  /** Código guardado: "" = seguir sistema, "es" o "en". */
  fun saved(context: Context): String =
    prefs(context).getString(KEY_LANGUAGE, "")?.takeIf { it in SUPPORTED } ?: ""

  fun set(context: Context, code: String) {
    val clean = if (code in SUPPORTED) code else ""
    prefs(context).edit().putString(KEY_LANGUAGE, clean).apply()
  }

  /** Idioma que se está mostrando (sin guardar): resuelve «Seguir sistema» al del dispositivo. */
  fun effectiveCode(context: Context): String = saved(context).ifEmpty { systemLanguage(context) }

  /**
   * Código del idioma del sistema (o del idioma por app de Android 13+ si se configuró en los
   * ajustes del sistema). No lo confunde con el idioma forzado por nuestra preferencia.
   */
  fun systemTag(context: Context? = null): String {
    if (context != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
      runCatching {
        val lm = context.applicationContext.getSystemService(android.app.LocaleManager::class.java)
        val tag = lm?.applicationLocales?.get(0)?.language?.lowercase()
        if (!tag.isNullOrBlank()) return tag
      }
    }
    // Recursos del sistema: no se contaminan con el idioma forzado por nuestra preferencia
    // (Locale.getDefault puede cambiar al recrear la actividad con otro idioma).
    val fromSystem =
      android.content.res.Resources.getSystem().configuration.locales.get(0)?.language?.lowercase()
    if (!fromSystem.isNullOrBlank() && fromSystem != "und") return fromSystem
    return Locale.getDefault().language.lowercase()
  }

  /** Idioma del sistema, limitado a los que tienen traducción (si no, español). */
  fun systemLanguage(context: Context? = null): String {
    val lang = systemTag(context)
    return if (lang in SUPPORTED) lang else "es"
  }

  /** false si el sistema está en un idioma sin traducción propia y se cae a español. */
  fun systemIsSupported(context: Context? = null): Boolean = systemTag(context) in SUPPORTED

  /** Contexto con el idioma forzado según la preferencia; si toca «Seguir sistema», no toca nada. */
  fun wrap(base: Context): Context {
    val code = saved(base)
    if (code.isEmpty()) return base
    val config = Configuration(base.resources.configuration)
    config.setLocales(LocaleList.forLanguageTags(code))
    return base.createConfigurationContext(config)
  }

  /** Recrea la actividad para aplicar el idioma nuevo desde el primer texto. */
  fun recreate(context: Context) {
    var c: Context = context
    while (c is ContextWrapper) {
      if (c is Activity) {
        c.recreate()
        return
      }
      c = c.baseContext
    }
  }
}
