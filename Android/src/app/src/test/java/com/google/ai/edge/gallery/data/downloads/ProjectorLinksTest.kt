package com.google.ai.edge.gallery.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectorLinksTest {
  private fun model(fileName: String, group: String = "gemma4", projectorGroup: String = "") =
    DownloadLink(
      id = "catalog-$group-$fileName",
      label = fileName,
      url = "https://example.com/$fileName",
      fileName = fileName,
      sizeBytes = 4_000,
      kind = LinkKind.MODEL,
      groupId = group,
      projectorGroupId = projectorGroup,
    )

  private fun projector(fileName: String, group: String = "gemma4", bytes: Long = 900) =
    DownloadLink(
      id = "catalog-$group-mmproj",
      label = "Visión",
      url = "https://example.com/$fileName",
      fileName = fileName,
      sizeBytes = bytes,
      kind = LinkKind.MMPROJ,
      target = LinkTarget.MMPROJ,
      groupId = group,
    )

  @Test
  fun `un proyector sin su modelo instalado ya no cuenta como en uso`() {
    val links = listOf(model("gemma-4-E4B.gguf"), projector("mmproj-gemma-4-F16.gguf"))

    // Antes este caso devolvía el proyector: el enlace del catálogo bastaba. Por eso nunca se
    // ofrecía como residuo al desinstalar el modelo.
    val inUse =
      ProjectorLinks.inUse(
        links = links,
        installedModelFiles = emptySet(),
        activeMmproj = "",
        presetMmprojs = emptyList(),
      )

    assertTrue(inUse.isEmpty())
  }

  @Test
  fun `con el modelo instalado el proyector sigue en uso`() {
    val links = listOf(model("gemma-4-E4B.gguf"), projector("mmproj-gemma-4-F16.gguf"))

    val inUse =
      ProjectorLinks.inUse(
        links = links,
        installedModelFiles = setOf("gemma-4-E4B.gguf"),
        activeMmproj = "",
        presetMmprojs = emptyList(),
      )

    assertEquals(setOf("mmproj-gemma-4-F16.gguf"), inUse)
  }

  @Test
  fun `el proyector activo y los de motores guardados se respetan aunque el modelo no este`() {
    val links = listOf(projector("mmproj-gemma-4-F16.gguf"))

    val inUse =
      ProjectorLinks.inUse(
        links = links,
        installedModelFiles = emptySet(),
        activeMmproj = "mmproj-gemma-4-F16.gguf",
        presetMmprojs = listOf("", "otro-mmproj.gguf"),
      )

    assertEquals(setOf("mmproj-gemma-4-F16.gguf", "otro-mmproj.gguf"), inUse)
  }

  @Test
  fun `un modelo sin proyector no inventa uno`() {
    val links = listOf(model("llama-3.gguf", group = "llama3"))

    val info =
      ProjectorLinks.forModel(
        links = links,
        installedModelFiles = setOf("llama-3.gguf"),
        modelFile = "llama-3.gguf",
        activeMmproj = "",
        presetMmprojs = emptyList(),
      )

    assertNull(info)
  }

  @Test
  fun `el proyector de un modelo solo se puede borrar`() {
    val links = listOf(model("gemma-4-E4B.gguf"), projector("mmproj-gemma-4-F16.gguf"))

    val info =
      ProjectorLinks.forModel(
        links = links,
        installedModelFiles = setOf("gemma-4-E4B.gguf"),
        modelFile = "gemma-4-E4B.gguf",
        activeMmproj = "",
        presetMmprojs = emptyList(),
      )!!

    assertEquals("mmproj-gemma-4-F16.gguf", info.fileName)
    assertEquals(900L, info.sizeBytes)
    assertEquals(0, info.sharedWith)
    assertTrue(info.canDelete)
  }

  @Test
  fun `un fine-tune que reutiliza el proyector del grupo lo mantiene`() {
    // El modelo que se desinstala tiene su propio grupo, pero toma el proyector de «gemma4».
    val links =
      listOf(
        model("liege-uncensored.gguf", group = "liege", projectorGroup = "gemma4"),
        projector("mmproj-gemma-4-F16.gguf", group = "gemma4"),
        model("gemma-4-E4B.gguf", group = "gemma4"),
      )

    val info =
      ProjectorLinks.forModel(
        links = links,
        installedModelFiles = setOf("liege-uncensored.gguf", "gemma-4-E4B.gguf"),
        modelFile = "liege-uncensored.gguf",
        activeMmproj = "",
        presetMmprojs = emptyList(),
      )!!

    assertEquals(1, info.sharedWith)
    assertFalse(info.canDelete)
  }

  @Test
  fun `el proyector activo o de un motor guardado se conserva`() {
    val links = listOf(model("gemma-4-E4B.gguf"), projector("mmproj-gemma-4-F16.gguf"))

    val activo =
      ProjectorLinks.forModel(
        links = links,
        installedModelFiles = setOf("gemma-4-E4B.gguf"),
        modelFile = "gemma-4-E4B.gguf",
        activeMmproj = "mmproj-gemma-4-F16.gguf",
        presetMmprojs = emptyList(),
      )!!
    assertTrue(activo.activeForEngine)
    assertFalse(activo.canDelete)

    val guardado =
      ProjectorLinks.forModel(
        links = links,
        installedModelFiles = setOf("gemma-4-E4B.gguf"),
        modelFile = "gemma-4-E4B.gguf",
        activeMmproj = "",
        presetMmprojs = listOf("mmproj-gemma-4-F16.gguf"),
      )!!
    assertTrue(guardado.usedByPreset)
    assertFalse(guardado.canDelete)
  }
}
