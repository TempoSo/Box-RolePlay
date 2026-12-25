package com.google.ai.edge.gallery.data.downloads

import android.content.Context
import androidx.core.content.edit
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Fuente de verdad de la lista unificada. Vive a nivel de proceso (no de pantalla): el worker
 * escribe el progreso aquí y la UI solo observa. Todo se guarda en SharedPreferences para que los
 * estados sobrevivan a rotaciones, cambio de pestaña y reinicios.
 */
object DownloadLinkStore {
  private const val PREFS_NAME = "model_links"
  private const val KEY_LINKS = "links"
  private const val KEY_CATALOG_VERSION = "catalog_version"
  private const val IMPORTS_DIR = "__imports"

  private val json = Json { ignoreUnknownKeys = true }
  private val _links = MutableStateFlow<List<DownloadLink>>(emptyList())
  val links: StateFlow<List<DownloadLink>> = _links

  @Volatile
  private var ready = false
  @Volatile
  private var appliedLocale: String? = null
  private var prefs: android.content.SharedPreferences? = null

  /** Se llama desde la app, el ViewModel y el worker; refresca el idioma del catálogo si cambió. */
  fun attach(context: Context) {
    val localeTag = context.resources.configuration.locales[0]?.toLanguageTag() ?: ""
    if (ready && appliedLocale == localeTag) return
    synchronized(this) {
      if (ready && appliedLocale == localeTag) return
      DownloadLinkCatalog.attach(context)
      prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val stored = if (ready) _links.value else load().map(::sanitize)
      val catalogChanged =
        prefs?.getInt(KEY_CATALOG_VERSION, 0) != DownloadLinkCatalog.VERSION
      val storedById = stored.associateBy { it.id }
      val refreshed =
        DownloadLinkCatalog.base.map { fresh ->
          val old = storedById[fresh.id]
          when {
            old == null -> fresh
            catalogChanged ->
              // El catálogo cambió (proyectores F16, nuevos modelos…): las entradas fijas se
              // sustituyen, pero se conserva el progreso si el archivo enlazado sigue siendo el
              // mismo, y los enlaces que el usuario añadió desde HF se mantienen intactos.
              if (old.url == fresh.url && old.fileName == fresh.fileName) {
                fresh.copy(
                  state = old.state,
                  receivedBytes = old.receivedBytes,
                  bytesPerSecond = old.bytesPerSecond,
                  remainingMs = old.remainingMs,
                  error = old.error,
                )
              } else {
                fresh
              }
            // Mismo catálogo y otro idioma: solo se refrescan los textos visibles; la variante
            // elegida y el progreso guardado se conservan tal cual.
            else -> old.copy(label = fresh.label, note = fresh.note)
          }
        }
      _links.value = refreshed + stored.filter { !it.pinned }
      if (catalogChanged) {
        prefs?.edit { putInt(KEY_CATALOG_VERSION, DownloadLinkCatalog.VERSION) }
      }
      save()
      appliedLocale = localeTag
      ready = true
    }
  }

  /**
   * Algunas versiones antiguas guardaron el volcado de un `DownloadLink` como etiqueta
   * (`DownloadLink(id=…, label=…, url=…)`) y se veía tal cual en las tarjetas. Se reconstruye una
   * etiqueta legible a partir del nombre de archivo.
   */
  private fun sanitize(link: DownloadLink): DownloadLink {
    val looksBroken =
      link.label.startsWith("DownloadLink(") || link.label.contains("label=", ignoreCase = true)
    if (!looksBroken) return link
    val base =
      link.fileName
        .substringAfterLast('/')
        .substringBeforeLast('.')
        .replace('-', ' ')
        .replace('_', ' ')
        .trim()
    return link.copy(label = base.ifBlank { link.fileName })
  }

  private fun load(): List<DownloadLink> {
    val raw = prefs?.getString(KEY_LINKS, "") ?: return emptyList()
    if (raw.isBlank()) return emptyList()
    return runCatching { json.decodeFromString<List<DownloadLink>>(raw) }.getOrDefault(emptyList())
  }

  private fun save() {
    prefs?.edit { putString(KEY_LINKS, json.encodeToString(_links.value)) }
  }

  fun snapshot(): List<DownloadLink> = _links.value

  fun upsert(link: DownloadLink) {
    attachIfNeeded()
    synchronized(this) {
      val current = _links.value.toMutableList()
      val index = current.indexOfFirst { it.id == link.id }
      if (index >= 0) current[index] = link else current.add(link)
      _links.value = current
      save()
    }
  }

  fun update(id: String, transform: (DownloadLink) -> DownloadLink) {
    attachIfNeeded()
    synchronized(this) {
      var changed = false
      val current =
        _links.value.map { link ->
          if (link.id == id) {
            changed = true
            transform(link)
          } else link
        }
      if (changed) {
        _links.value = current
        save()
      }
    }
  }

  fun remove(id: String) {
    attachIfNeeded()
    synchronized(this) {
      _links.value = _links.value.filterNot { it.id == id }
      save()
    }
  }

  /**
   * Sincroniza el estado con el disco en los dos sentidos: un COMPLETED cuyo archivo ya no está pasa
   * a IDLE, y un enlace sin descargar cuyo archivo sí está pasa a COMPLETED. Lo segundo es lo que
   * hace que al volver a una cuantización ya descargada la tarjeta diga «Instalado» al momento.
   */
  fun reconcileFiles(context: Context) {
    attach(context)
    snapshot().forEach { link ->
      val exists = pathFor(context, link).isFile
      when {
        !exists && link.state == LinkState.COMPLETED ->
          update(link.id) { it.copy(state = LinkState.IDLE, receivedBytes = 0L, error = "") }
        // Con una descarga en marcha manda el worker: no se adelanta el estado.
        exists && link.state != LinkState.COMPLETED && link.state != LinkState.DOWNLOADING ->
          update(link.id) {
            it.copy(
              state = LinkState.COMPLETED,
              receivedBytes = if (it.sizeBytes > 0L) it.sizeBytes else it.receivedBytes,
              bytesPerSecond = 0L,
              remainingMs = 0L,
              error = "",
            )
          }
      }
    }
  }

  fun pathFor(context: Context, link: DownloadLink): File {
    val dir =
      if (link.target == LinkTarget.MMPROJ) {
        File(context.filesDir, "mmproj")
      } else {
        File(context.getExternalFilesDir(null), IMPORTS_DIR)
      }
    return File(dir, link.fileName)
  }

  private fun attachIfNeeded() {
    check(ready) { "DownloadLinkStore necesita attach(context) antes de usarse" }
  }
}
