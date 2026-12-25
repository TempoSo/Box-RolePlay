package com.google.ai.edge.gallery.i18n

import android.content.Context
import androidx.annotation.StringRes

/**
 * Texto visible con el idioma actual de Nexo cuando hay contexto, o el texto heredado en español
 * en código puro sin Android (pruebas y respaldos). Así las excepciones y funciones de datos
 * pueden localizarse sin perder su firma pura.
 */
fun nexoText(context: Context?, @StringRes res: Int, fallback: String, vararg args: Any): String =
  when {
    context == null -> fallback
    args.isEmpty() -> context.getString(res)
    else -> context.getString(res, *args)
  }
