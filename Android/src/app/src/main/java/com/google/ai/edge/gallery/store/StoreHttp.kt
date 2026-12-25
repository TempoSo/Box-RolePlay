package com.google.ai.edge.gallery.store

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.i18n.nexoText

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** HTTP mínimo para las tiendas de personajes (HttpURLConnection, sin dependencias nuevas). */
object StoreHttp {
  const val MAX_BYTES = 25 * 1024 * 1024
  private const val UA = "Nexo/1.0 (Android)"

  class HttpError(val code: Int, message: String) : Exception(message)

  fun get(url: String, accept: String = "*/*", context: Context? = null): ByteArray = request(url, "GET", null, accept, context)

  fun postJson(url: String, body: String, context: Context? = null): ByteArray = request(url, "POST", body, "application/json", context)

  private fun request(url: String, method: String, body: String?, accept: String, context: Context?): ByteArray {
    var current = url
    // Redirecciones a mano (hasta 5) para poder pasar de http a https y entre dominios (avatars.charhub.io…).
    repeat(6) {
      val conn = (URL(current).openConnection() as HttpURLConnection)
      try {
        conn.requestMethod = method
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("User-Agent", UA)
        conn.setRequestProperty("Accept", accept)
        if (body != null) {
          conn.doOutput = true
          conn.setRequestProperty("Content-Type", "application/json")
          conn.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = conn.responseCode
        if (code in 300..399) {
          val loc = conn.getHeaderField("Location") ?: throw HttpError(code, nexoText(context, R.string.store_http_redirect_no_target, "Redirección sin destino"))
          current = URL(URL(current), loc).toString()
          return@repeat
        }
        if (code !in 200..299) throw HttpError(code, nexoText(context, R.string.store_http_server_code, "El servidor respondió $code", code))
        val out = ByteArrayOutputStream()
        conn.inputStream.use { input ->
          val buf = ByteArray(16 * 1024)
          while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_BYTES) throw HttpError(-1, nexoText(context, R.string.card_err_too_large, "El archivo es demasiado grande"))
          }
        }
        return out.toByteArray()
      } finally {
        conn.disconnect()
      }
    }
    throw HttpError(-1, nexoText(context, R.string.store_http_too_many_redirects, "Demasiadas redirecciones"))
  }
}
