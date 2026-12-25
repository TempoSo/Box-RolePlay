package com.google.ai.edge.gallery.data.characters

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.i18n.nexoText
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cliente mínimo de Hugging Face (solo repositorios públicos, sin token). Usa java.net para no
 * añadir dependencias. Las descargas se reanudan: el archivo parcial se guarda como "<nombre>.part".
 */
object HfClient {
    private const val UA = "Nexo/1.0 (Android)"
    private const val MAX_REDIRECTS = 5

    /** GET que sigue redirecciones a mano (el CDN de descargas está en otro dominio). */
    private fun open(url: String, rangeStart: Long = 0, timeoutMs: Int = 20_000, context: Context? = null): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            val u = URL(current)
            if (u.protocol != "https") throw IOException(nexoText(context, R.string.hf_err_https_only, "Solo se permiten enlaces https"))
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.setRequestProperty("User-Agent", UA)
            if (rangeStart > 0) c.setRequestProperty("Range", "bytes=$rangeStart-")
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw IOException(nexoText(context, R.string.hf_err_redirect_no_target, "Redirección sin destino"))
                c.disconnect()
                current = URL(u, loc).toString()
            } else return c
        }
        throw IOException(nexoText(context, R.string.hf_err_too_many_redirects, "Demasiadas redirecciones"))
    }

    private fun getText(url: String, context: Context? = null): String {
        val c = open(url, context = context)
        try {
            if (c.responseCode == 404) throw IOException(
                nexoText(context, R.string.hf_err_not_found, "No encontrado (¿repositorio privado o nombre incorrecto?)")
            )
            if (c.responseCode !in 200..299) throw IOException(
                nexoText(context, R.string.hf_err_hf_responded, "Hugging Face respondió ${c.responseCode}", c.responseCode)
            )
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun search(query: String, context: Context? = null): List<HfRepo> = HfApi.parseRepos(getText(HfApi.searchUrl(query), context))

    fun files(repoId: String, context: Context? = null): List<HfFile> = HfApi.parseFiles(getText(HfApi.treeUrl(repoId), context))

    /** BUG-013: listado completo (sin filtro de extensión) para los repositorios de Pocket TTS. */
    fun treeFiles(repoId: String, context: Context? = null): List<HfFile> = HfApi.parseTreeFiles(getText(HfApi.treeUrl(repoId), context))

    /**
     * Descarga [url] en [dest] (reanudando si ya hay un .part). [onProgress] recibe (bytes, total).
     * Lanza IOException si falla, si se cancela o si el tamaño final no coincide con [expectedSize].
     */
    fun download(
        url: String,
        dest: File,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean,
        context: Context? = null,
    ) {
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        var have = if (part.exists()) part.length() else 0L
        if (expectedSize > 0 && have > expectedSize) { part.delete(); have = 0 }
        if (expectedSize > 0 && dest.parentFile!!.usableSpace < expectedSize - have + 200L * 1024 * 1024) {
            throw IOException(
                nexoText(
                    context, R.string.hf_err_no_space,
                    "No hay espacio suficiente (se necesitan ${(expectedSize - have) / (1024 * 1024)} MB libres)",
                    ((expectedSize - have) / (1024 * 1024)).toInt(),
                )
            )
        }
        val c = open(url, rangeStart = have, timeoutMs = 30_000, context = context)
        try {
            val code = c.responseCode
            if (code != 200 && code != 206) throw IOException(
                nexoText(context, R.string.hf_err_hf_responded, "Hugging Face respondió $code", code)
            )
            // 200 = el servidor ignoró el rango: se empieza de cero.
            if (code == 200 && have > 0) { part.delete(); have = 0 }
            val total = if (expectedSize > 0) expectedSize else (have + c.contentLengthLong).coerceAtLeast(0)
            RandomAccessFile(part, "rw").use { raf ->
                raf.seek(have)
                val buf = ByteArray(256 * 1024)
                var done = have
                var lastReport = 0L
                c.inputStream.use { input ->
                    while (true) {
                        if (isCancelled()) throw IOException(nexoText(context, R.string.hf_err_cancelled, "Descarga cancelada"))
                        val n = input.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 250) { lastReport = now; onProgress(done, total) }
                    }
                }
                onProgress(done, total)
            }
        } finally {
            c.disconnect()
        }
        if (expectedSize > 0 && part.length() != expectedSize) {
            throw IOException(
                nexoText(
                    context, R.string.hf_err_incomplete,
                    "Descarga incompleta (${part.length()} de $expectedSize bytes). Vuelve a intentarlo para reanudar.",
                    part.length(), expectedSize,
                )
            )
        }
        if (dest.exists()) dest.delete()
        if (!part.renameTo(dest)) throw IOException(nexoText(context, R.string.hf_err_save_failed, "No se pudo guardar el archivo"))
    }
}
