package com.google.ai.edge.gallery.data.downloads

/**
 * Un proyector de visión (`mmproj`) del catálogo, visto desde el modelo que se va a desinstalar.
 *
 * @param fileName archivo dentro de la carpeta `mmproj`.
 * @param sizeBytes tamaño descargado, para decir cuánto se libera.
 * @param sharedWith otros modelos **instalados** que usan el mismo proyector (fine-tunes de la misma
 *   familia, p. ej. Gemma 4 base y sus variantes).
 * @param activeForEngine el motor lo tiene elegido ahora mismo en «Rendimiento».
 * @param usedByPreset algún motor guardado lo referencia.
 */
data class ProjectorInfo(
  val fileName: String,
  val sizeBytes: Long,
  val sharedWith: Int,
  val activeForEngine: Boolean,
  val usedByPreset: Boolean,
) {
  /** Solo se ofrece borrarlo cuando nadie más lo va a echar de menos. */
  val canDelete: Boolean
    get() = sharedWith == 0 && !activeForEngine && !usedByPreset
}

/**
 * Decide qué proyectores siguen en uso y cuáles pueden irse con su modelo.
 *
 * El error que se corrige aquí: antes se consideraba «en uso» **cualquier** proyector del catálogo,
 * aunque su modelo no estuviera instalado. Por eso el archivo nunca aparecía como residuo y se
 * quedaba ocupando espacio para siempre.
 *
 * Son funciones puras (listas en memoria) para poder probarlas sin Android.
 */
object ProjectorLinks {
  /** Grupo cuyo proyector usa este enlace. Un proyector pertenece a su propio grupo. */
  fun groupOf(link: DownloadLink): String =
    if (link.kind == LinkKind.MMPROJ) link.groupId else link.projectorGroupId.ifBlank { link.groupId }

  /** Grupos con al menos un modelo realmente instalado en el teléfono. */
  fun installedGroups(links: List<DownloadLink>, installedModelFiles: Set<String>): Set<String> =
    links
      .filter { link -> link.kind == LinkKind.MODEL && link.fileName in installedModelFiles }
      .map { groupOf(it) }
      .filter { it.isNotBlank() }
      .toSet()

  /**
   * Proyectores que ningún residuo debe tocar: los de un grupo con modelo instalado, el que usa el
   * motor ahora mismo y los que referencian motores guardados.
   */
  fun inUse(
    links: List<DownloadLink>,
    installedModelFiles: Set<String>,
    activeMmproj: String,
    presetMmprojs: Collection<String>,
  ): Set<String> {
    val groups = installedGroups(links, installedModelFiles)
    val fromCatalog = links.filter { it.kind == LinkKind.MMPROJ && it.groupId in groups }.map { it.fileName }
    return (fromCatalog + activeMmproj + presetMmprojs).filter { it.isNotBlank() }.toSet()
  }

  /**
   * Proyector que acompaña a [modelFile] según el catálogo. `null` si el modelo no vino del
   * catálogo (importado a mano) o si su familia no tiene proyector.
   *
   * No comprueba el disco: quien llama decide si el archivo existe todavía.
   */
  fun forModel(
    links: List<DownloadLink>,
    installedModelFiles: Set<String>,
    modelFile: String,
    activeMmproj: String,
    presetMmprojs: Collection<String>,
  ): ProjectorInfo? {
    val model = links.firstOrNull { it.kind == LinkKind.MODEL && it.fileName == modelFile } ?: return null
    val group = groupOf(model)
    if (group.isBlank()) return null
    val projector =
      links.firstOrNull { it.kind == LinkKind.MMPROJ && it.groupId == group } ?: return null
    val shared =
      links
        .asSequence()
        .filter { it.kind == LinkKind.MODEL && it.fileName != modelFile }
        .filter { it.fileName in installedModelFiles && groupOf(it) == group }
        .map { it.fileName }
        .distinct()
        .count()
    return ProjectorInfo(
      fileName = projector.fileName,
      sizeBytes = projector.sizeBytes,
      sharedWith = shared,
      activeForEngine = activeMmproj == projector.fileName,
      usedByPreset = projector.fileName in presetMmprojs,
    )
  }
}
