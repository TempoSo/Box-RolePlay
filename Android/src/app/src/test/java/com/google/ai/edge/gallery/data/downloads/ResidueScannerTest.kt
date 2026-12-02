package com.google.ai.edge.gallery.data.downloads

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResidueScannerTest {
  @get:Rule val tmp = TemporaryFolder()

  private fun file(dir: File, name: String, bytes: Int): File =
    File(dir, name).apply { writeBytes(ByteArray(bytes)) }

  @Test
  fun `encuentra parciales modelo huerfano y proyector sin modelo`() {
    val imports = tmp.newFolder("__imports")
    val mmproj = tmp.newFolder("mmproj")
    file(imports, "gemma-4-E4B-it-Q4_K_M.gguf", 10)
    file(imports, "gemma-4-E4B-it-Q4_K_M.gguf.part", 3)
    file(imports, "modelo-viejo-Q4.gguf", 7)
    file(imports, "notas.txt", 5)
    file(mmproj, "mmproj-gemma-4-E4B-it-F16.gguf", 11)
    file(mmproj, "mmproj-viejo-F16.gguf", 13)
    file(mmproj, "mmproj-viejo-F16.gguf.part", 2)

    val report =
      ResidueScanner.scan(
        importsDir = imports,
        mmprojDir = mmproj,
        knownModelNames = setOf("gemma-4-E4B-it-Q4_K_M.gguf"),
        mmprojInUse = setOf("mmproj-gemma-4-E4B-it-F16.gguf"),
      )

    assertEquals(4, report.count)
    assertEquals(5L, report.bytesOf(ResidueKind.PARTIAL))
    assertEquals(7L, report.bytesOf(ResidueKind.ORPHAN_MODEL))
    assertEquals(13L, report.bytesOf(ResidueKind.ORPHAN_MMPROJ))
    assertEquals(25L, report.totalBytes)
    // Los archivos en uso y los que no son de modelo (notas.txt) no se proponen.
    val names = report.files.map { it.file.name }.toSet()
    assertFalse("gemma-4-E4B-it-Q4_K_M.gguf" in names)
    assertFalse("mmproj-gemma-4-E4B-it-F16.gguf" in names)
    assertFalse("notas.txt" in names)
  }

  @Test
  fun `un archivo auxiliar del mismo modelo no es un huerfano`() {
    val imports = tmp.newFolder("__imports")
    file(imports, "modelo.gguf", 4)
    file(imports, "modelo-extra.gguf", 6)

    val report =
      ResidueScanner.scan(
        importsDir = imports,
        mmprojDir = null,
        knownModelNames = setOf("modelo.gguf"),
        mmprojInUse = emptySet(),
      )

    assertTrue(report.isEmpty)
  }

  @Test
  fun `no propone el parcial de una descarga que se puede reanudar`() {
    val imports = tmp.newFolder("__imports")
    val mmproj = tmp.newFolder("mmproj")
    file(imports, "en-marcha.gguf.part", 100)
    file(imports, "cancelada.gguf.part", 40)
    file(mmproj, "mmproj-en-marcha.gguf.part", 20)

    val report =
      ResidueScanner.scan(
        importsDir = imports,
        mmprojDir = mmproj,
        knownModelNames = emptySet(),
        mmprojInUse = emptySet(),
        activePartialNames = setOf("en-marcha.gguf.part", "mmproj-en-marcha.gguf.part"),
      )

    assertEquals(1, report.count)
    assertEquals("cancelada.gguf.part", report.files.single().file.name)
  }

  @Test
  fun `sin carpetas no hay residuos y el borrado libera lo encontrado`() {
    assertTrue(ResidueScanner.scan(null, null, emptySet(), emptySet()).isEmpty)

    val imports = tmp.newFolder("__imports")
    val partial = file(imports, "x.gguf.part", 9)
    val report = ResidueScanner.scan(imports, null, emptySet(), emptySet())
    assertEquals(9L, report.deleteAll())
    assertFalse(partial.exists())
    // La segunda limpieza no suma nada: el archivo ya no está.
    assertEquals(0L, report.deleteAll())
  }
}
