package com.google.ai.edge.gallery.data.downloads

import com.google.ai.edge.gallery.data.characters.HfFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadLinkTest {
  private val link =
    DownloadLink(
      id = "x",
      label = "modelo",
      url = "https://huggingface.co/a/b/resolve/main/x.gguf",
      fileName = "x.gguf",
      sizeBytes = 1_000L,
    )

  @Test
  fun `el progreso se limita entre cero y uno`() {
    assertEquals(0f, link.fraction, 0f)
    assertEquals(0.5f, link.copy(receivedBytes = 500L).fraction, 0f)
    assertEquals(1f, link.copy(receivedBytes = 5_000L).fraction, 0f)
  }

  @Test
  fun `el estado conserva el motivo del fallo y limpia velocidad`() {
    val failed = link.withProgress(400L, 900L, 5_000L).withState(LinkState.FAILED, "sin conexión")
    assertEquals(LinkState.FAILED, failed.state)
    assertEquals("sin conexión", failed.error)
    assertEquals(0L, failed.bytesPerSecond)
    assertEquals(400L, failed.receivedBytes)
  }

  @Test
  fun `el texto de progreso incluye porcentaje MB velocidad y ETA`() {
    val running = link.withProgress(750L, 4 * 1024 * 1024L, 65_000L).copy(state = LinkState.DOWNLOADING)
    val text = DownloadLinkFormat.progress(running)
    assertTrue(text.startsWith("75%"))
    assertTrue(text.contains("4.0 MB/s"))
    assertTrue(text.contains("ETA 1 min 5 s"))
  }

  @Test
  fun `el catalogo es limpio coherente y agrupado por secciones`() {
    val base = DownloadLinkCatalog.base
    assertEquals(17, base.size)
    assertEquals(7, base.count { it.fileName.endsWith(".litertlm") })
    assertEquals(3, base.count { it.kind == LinkKind.MMPROJ && it.target == LinkTarget.MMPROJ })
    assertEquals(7, base.count { it.kind == LinkKind.MODEL && it.variants.isNotEmpty() })
    assertEquals(base.size, base.map { it.id }.toSet().size)
    assertTrue(base.all { it.url.startsWith("https://huggingface.co/") })
    assertTrue(base.all { it.note.isNotBlank() })
    // La tarjeta solo pinta el nombre legible: ni URLs ni nombres de archivo crudos.
    assertTrue(
      base.none {
        it.label.contains("https://") ||
          it.label.contains(".gguf", ignoreCase = true) ||
          it.label.contains(".litertlm", ignoreCase = true)
      }
    )
    // Los proyectores son siempre F16 (nunca BF16) y solo aparecen en modelos con visión.
    assertTrue(base.filter { it.kind == LinkKind.MMPROJ }.all { it.fileName.contains("-F16.gguf") })
    assertTrue(base.none { it.kind == LinkKind.MMPROJ && it.fileName.contains("BF16", true) })
    // Recomendados en el orden pedido: E4B LiteRT-LM, E2B LiteRT-LM, E4B GGUF, E2B GGUF.
    assertEquals(
      listOf(
        "catalog-gemma4-e4b-litert",
        "catalog-gemma4-e2b-litert",
        "catalog-gemma4-e4b",
        "catalog-gemma4-e2b",
      ),
      base.filter { it.category == LinkCategory.RECOMMENDED && it.kind != LinkKind.MMPROJ }.map { it.id },
    )
    // Cada familia GGUF arranca en una de sus cuantizaciones.
    assertTrue(
      base
        .filter { it.kind == LinkKind.MODEL && it.variants.isNotEmpty() }
        .all { link -> link.variants.any { it.fileName == link.fileName } }
    )
  }

  @Test
  fun `los litertlm del catalogo son los cinco oficiales de chat y los dos abliterados`() {
    val litert =
      DownloadLinkCatalog.base.filter { it.fileName.endsWith(".litertlm") }.map { it.id }.toSet()
    assertEquals(
      setOf(
        "catalog-gemma4-e4b-litert",
        "catalog-gemma4-e2b-litert",
        "catalog-gemma3-1b",
        "catalog-qwen-1p5b",
        "catalog-deepseek-r1-1p5b",
        "catalog-abliterado-e4b-litert",
        "catalog-abliterado-e2b-litert",
      ),
      litert,
    )
  }

  @Test
  fun `el aviso del modelo multimodal suma el proyector y el proyector solo no avisa`() {
    val gb = 1024L * 1024L * 1024L
    val phone = DeviceProfile(ramBytes = 5 * gb, soc = "sm7750")
    val base = DownloadLinkCatalog.base
    val model = base.first { it.id == "catalog-gemma4-e2b" }
    val mmproj = base.first { it.id == "catalog-gemma4-e2b-mmproj" }

    assertNull(phone.warningFor(mmproj))
    val total = phone.totalBytes(model, base)
    assertEquals(model.sizeBytes + mmproj.sizeBytes, total)
    assertTrue(phone.warningFor(model, total)!!.contains("no caben"))
  }

  @Test
  fun `un fine tune sin proyector propio usa el F16 de Gemma 4 base`() {
    val gb = 1024L * 1024L * 1024L
    val phone = DeviceProfile(ramBytes = 12 * gb, soc = "sm8750")
    val base = DownloadLinkCatalog.base
    val abliterix = base.first { it.id == "catalog-abliterix-e4b" }
    val e4bProyector = base.first { it.id == "catalog-gemma4-e4b-mmproj" }

    assertEquals("gemma4-e4b", phone.projectorGroup(abliterix))
    assertEquals(abliterix.sizeBytes + e4bProyector.sizeBytes, phone.totalBytes(abliterix, base))
  }

  @Test
  fun `un archivo del navegador se convierte en enlace con destino correcto`() {
    val model = DownloadLinkCatalog.fromHfFile("unsloth/qwen", "gguf/q4.gguf", 100L, LinkKind.MODEL, true)
    assertEquals("hf:unsloth/qwen:gguf/q4.gguf", model.id)
    assertEquals("q4.gguf", model.fileName)
    assertEquals(LinkTarget.IMPORTS, model.target)
    assertTrue(model.vision)

    val mmproj =
      DownloadLinkCatalog.fromHfFile("unsloth/qwen", "mmproj-F16.gguf", 10L, LinkKind.MMPROJ, true)
    assertEquals(LinkTarget.MMPROJ, mmproj.target)
    assertFalse(mmproj.vision)
  }

  @Test
  fun `la recomendacion elige la cuantizacion que cabe contando el proyector`() {
    val gb = 1024L * 1024L * 1024L
    val base = DownloadLinkCatalog.base
    val e2b = base.first { it.id == "catalog-gemma4-e2b" }
    val mmproj = base.first { it.id == "catalog-gemma4-e2b-mmproj" }

    // Con 12 GB la cuantización elegida es la mayor que sigue en verde; ninguna mayor cabe holgada.
    val phone12 = DeviceProfile(ramBytes = 12 * gb, soc = "sm8750")
    val chosen = phone12.recommendedVariant(e2b, mmproj.sizeBytes)!!
    assertEquals(HfFit.GOOD, phone12.fit(chosen.sizeBytes + mmproj.sizeBytes))
    assertTrue(
      e2b.variants.filter { it.sizeBytes > chosen.sizeBytes }.all {
        phone12.fit(it.sizeBytes + mmproj.sizeBytes) != HfFit.GOOD
      }
    )

    // En un móvil de 4 GB ni la cuantización más pequeña del E4B con visión cabe con holgura.
    val phone4 = DeviceProfile(ramBytes = 4 * gb, soc = "sm6375")
    val e4b = base.first { it.id == "catalog-gemma4-e4b" }
    val e4bProyector = base.first { it.id == "catalog-gemma4-e4b-mmproj" }
    assertNull(phone4.recommendedVariant(e4b, e4bProyector.sizeBytes))
  }

  @Test
  fun `el titulo de la tarjeta usa la etiqueta y nunca el volcado del enlace`() {
    val variant =
      DownloadVariant(
        "Q4_K_M",
        "gemma-4-E4B-it-Q4_K_M.gguf",
        "https://huggingface.co/a/b/gemma-4-E4B-it-Q4_K_M.gguf",
        900L,
      )
    val chosen =
      link.copy(
        label = "Gemma 4 E4B · GGUF",
        fileName = variant.fileName,
        variants = listOf(variant),
      )

    // "… · Q4_K_M" y no "DownloadLink(id=…, label=…, url=…).label": la plantilla de Kotlin
    // interpretaba "$link.label" como el toString() del enlace seguido del texto ".label".
    assertEquals("Gemma 4 E4B · GGUF · Q4_K_M", DownloadLinkFormat.title(chosen))
    assertFalse(DownloadLinkFormat.title(chosen).contains("DownloadLink("))
    assertFalse(DownloadLinkFormat.title(chosen).contains("url="))
    // Un archivo que no es variante de la familia se titula solo con su etiqueta.
    assertEquals("modelo", DownloadLinkFormat.title(link))
  }

  @Test
  fun `cambiar de cuantizacion reinicia el progreso y apunta al archivo nuevo`() {
    val variant =
      DownloadVariant("Q4_K_S", "x-q4ks.gguf", "https://huggingface.co/a/b/x-q4ks.gguf", 800L)
    val running =
      link.copy(variants = listOf(variant))
        .withProgress(600L, 100L, 1_000L)
        .copy(state = LinkState.DOWNLOADING)

    val changed = running.withVariant(variant)
    assertEquals("x-q4ks.gguf", changed.fileName)
    assertEquals(800L, changed.sizeBytes)
    assertEquals(LinkState.IDLE, changed.state)
    assertEquals(0L, changed.receivedBytes)
  }

  @Test
  fun `el aviso de RAM senala modelos pesados y calla con los ligeros`() {
    val gb = 1024L * 1024L * 1024L
    val smallPhone = DeviceProfile(ramBytes = 4 * gb, soc = "sm7750")
    val heavy = DownloadLinkCatalog.base.first { it.id == "catalog-gemma4-e4b" }
    val light = DownloadLinkCatalog.base.first { it.id == "catalog-gemma3-1b" }
    assertTrue(smallPhone.warningFor(heavy)!!.contains("no caben"))
    assertNull(smallPhone.warningFor(light))

    val bigPhone = DeviceProfile(ramBytes = 12 * gb, soc = "sm8750")
    assertTrue(bigPhone.sizeExceedsRecommendation(heavy.copy(sizeBytes = 6 * gb)))
    assertFalse(bigPhone.sizeExceedsRecommendation(light))
  }
}
