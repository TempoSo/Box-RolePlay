package com.google.ai.edge.gallery.data.downloads

import java.io.File

/** Qué tipo de residuo es cada archivo encontrado en el almacenamiento de modelos. */
enum class ResidueKind {
  /** Descarga a medias (`.part`): se puede borrar sin perder nada útil. */
  PARTIAL,
  /** Archivo de modelo que ya no está registrado en ninguna lista (huérfano). */
  ORPHAN_MODEL,
  /** Proyector de visión (`mmproj`) que ningún modelo, enlace ni motor guardado usa. */
  ORPHAN_MMPROJ,
}

/** Un archivo residual con el tamaño que tenía en el momento del análisis. */
data class ResidueFile(val file: File, val kind: ResidueKind, val bytes: Long)

/**
 * Archivos que no le sirven a ningún modelo: descargas a medias (`.part`), modelos que ya no están
 * registrados y proyectores de visión sin modelo. La limpieza es aparte del borrado de un modelo:
 * aquí nunca se toca un archivo que esté en uso.
 */
data class ResidueReport(val files: List<ResidueFile>) {
  val totalBytes: Long
    get() = files.sumOf { it.bytes }

  val count: Int
    get() = files.size

  val isEmpty: Boolean
    get() = files.isEmpty()

  fun bytesOf(kind: ResidueKind): Long = files.filter { it.kind == kind }.sumOf { it.bytes }

  fun countOf(kind: ResidueKind): Int = files.count { it.kind == kind }

  /**
   * Borra los archivos encontrados y devuelve los bytes liberados de verdad. Si un archivo
   * desapareció entre el análisis y la limpieza, simplemente no suma.
   */
  fun deleteAll(): Long {
    var freed = 0L
    files.forEach { residue ->
      val size = if (residue.bytes > 0L) residue.bytes else residue.file.length()
      if (residue.file.delete()) freed += size
    }
    return freed
  }
}

/**
 * Busca residuos sin tocar nada. Es una función pura sobre directorios para poder probarla: recibe
 * los nombres de archivo que el resto de la app considera «en uso» y solo marca lo que no aparece.
 */
object ResidueScanner {
  const val PART_SUFFIX = ".part"

  private val MODEL_EXTENSIONS = listOf(".gguf", ".litertlm", ".task")

  /**
   * @param importsDir carpeta `__imports` (modelos del catálogo e importados a mano).
   * @param mmprojDir carpeta de proyectores de visión.
   * @param knownModelNames nombres de archivo registrados como modelo (importados o descargados).
   * @param mmprojInUse proyectores referenciados por enlaces, ajustes o motores guardados.
   * @param activePartialNames `.part` de descargas vivas (en marcha, en pausa o fallidas): no son
   *   residuo, el usuario puede reanudarlas desde el catálogo.
   */
  fun scan(
    importsDir: File?,
    mmprojDir: File?,
    knownModelNames: Set<String>,
    mmprojInUse: Set<String>,
    activePartialNames: Set<String> = emptySet(),
  ): ResidueReport {
    val found = mutableListOf<ResidueFile>()
    val knownBases = knownModelNames.mapTo(mutableSetOf()) { it.baseName() }

    importsDir?.listFiles()?.forEach { file ->
      if (!file.isFile) return@forEach
      when {
        file.name.endsWith(PART_SUFFIX, ignoreCase = true) -> {
          if (file.name !in activePartialNames) {
            found += ResidueFile(file, ResidueKind.PARTIAL, file.length())
          }
        }
        MODEL_EXTENSIONS.any { file.name.endsWith(it, ignoreCase = true) } &&
          !isKnownModel(file.name, knownModelNames, knownBases) ->
          found += ResidueFile(file, ResidueKind.ORPHAN_MODEL, file.length())
      }
    }

    mmprojDir?.listFiles()?.forEach { file ->
      if (!file.isFile) return@forEach
      when {
        file.name.endsWith(PART_SUFFIX, ignoreCase = true) -> {
          if (file.name !in activePartialNames) {
            found += ResidueFile(file, ResidueKind.PARTIAL, file.length())
          }
        }
        file.name.endsWith(".gguf", ignoreCase = true) && file.name !in mmprojInUse ->
          found += ResidueFile(file, ResidueKind.ORPHAN_MMPROJ, file.length())
      }
    }

    return ResidueReport(found)
  }

  /**
   * Un modelo cuenta como conocido si su nombre exacto está registrado o si es un archivo auxiliar
   * del mismo modelo (`nombre.gguf` + `nombre-algo.gguf`): al desinstalar se borran por prefijo y no
   * queremos ofrecer como «residuo» algo que sigue en uso.
   */
  private fun isKnownModel(name: String, names: Set<String>, bases: Set<String>): Boolean {
    if (name in names) return true
    val base = name.baseName()
    return base in bases || bases.any { base.startsWith("$it-") || base.startsWith("$it.") }
  }

  private fun String.baseName(): String = substringBeforeLast('.', this)
}
