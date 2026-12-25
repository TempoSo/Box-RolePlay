package com.google.ai.edge.gallery.data.downloads

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.HfApi
import com.google.ai.edge.gallery.data.characters.HfFit

/**
 * Catálogo pre-enlazado. Por un lado los LiteRT-LM oficiales de chat que usa la app (Gemma 4 E4B y
 * E2B, Gemma 3 1B, Qwen2.5 1.5B y DeepSeek R1 1.5B); por otro, familias GGUF verificadas en la API
 * de HF (Unsloth, DarkIdol y abliterix) con el número de bytes exacto. Los modelos con visión llevan
 * su mmproj F16 enlazado aparte.
 *
 * Cada entrada trae su [LinkCategory] y una [DownloadLink.note] breve: la pantalla solo pinta
 * nombres legibles, nunca la URL ni la ruta del archivo.
 *
 * [VERSION] se sube cuando cambia cualquier enlace del catálogo: así los teléfonos que ya tenían
 * guardada la lista reciben la definición nueva sin perder el progreso de los archivos idénticos
 * (ver [DownloadLinkStore]).
 */
object DownloadLinkCatalog {
  const val VERSION = 5

  @Volatile private var appContext: Context? = null

  /** Guarda el contexto de la app para resolver los textos visibles del catálogo. */
  fun attach(context: Context) {
    appContext = context.applicationContext
  }

  internal fun resolveString(resId: Int, vararg args: Any): String? =
    appContext?.getString(resId, *args)

  private const val GEMMA3_COMMIT = "42d538a932e8d5b12e6b3b455f5572560bd60b2c"
  private const val QWEN_COMMIT = "19edb84c69a0212f29a6ef17ba0d6f278b6a1614"
  private const val DEEPSEEK_COMMIT = "e34bb88632342d1f9640bad579a45134eb1cf988"
  private const val E4B_LITERT_COMMIT = "f254b5ba6e36f7d89cc7892e268e9877bc20f0a0"
  private const val E2B_LITERT_COMMIT = "2e12bfd869b2962984f97a1f2a26807316d534cc"
  private const val UNSLOTH_E4B = "unsloth/gemma-4-E4B-it-GGUF"
  private const val UNSLOTH_E2B = "unsloth/gemma-4-E2B-it-GGUF"
  private const val UNSLOTH_QWEN3_VL = "unsloth/Qwen3-VL-4B-Instruct-GGUF"
  private const val UNSLOTH_LLAMA = "unsloth/Llama-3.2-3B-Instruct-GGUF"
  private const val DARKIDOL_E2B = "mradermacher/Darkidol-Gemma-4-E2B-it-i1-GGUF"
  private const val DARKIDOL_E4B = "mradermacher/Darkidol-Gemma-4-E4B-it-i1-GGUF"
  private const val ABLITERIX_E4B = "mradermacher/gemma-4-E4B-it-abliterix-i1-GGUF"
  private const val ABLITERADO_E4B = "olekk/gemma-4-E4B-it-abliterated-litert-lm"
  private const val ABLITERADO_E4B_COMMIT = "a4eecccd3b0ba1777660180cda60a396eedcb8aa"
  private const val ABLITERADO_E2B = "csabag76/gemma-4-E2B-it-abliterated-litert-lm"
  private const val ABLITERADO_E2B_COMMIT = "6e6d6e68ab2ff9873e01d69d6c3421658fb4c840"

  /** Construye las variantes de una familia con nombres de archivo predecibles. */
  private fun variants(
    repo: String,
    stem: String,
    sizes: List<Pair<String, Long>>,
  ): List<DownloadVariant> =
    sizes.map { (quant, size) ->
      val fileName = "$stem-$quant.gguf"
      DownloadVariant(
        quant = quant,
        fileName = fileName,
        url = "https://huggingface.co/$repo/resolve/main/$fileName?download=true",
        sizeBytes = size,
      )
    }

  private val E4B =
    variants(
      UNSLOTH_E4B,
      "gemma-4-E4B-it",
      listOf(
        "UD-IQ2_M" to 3_545_083_008L,
        "Q3_K_M" to 4_058_137_728L,
        "Q4_K_S" to 4_844_850_304L,
        "Q4_K_M" to 4_977_171_584L,
        "Q5_K_M" to 5_481_798_784L,
      ),
    )
  private val E2B =
    variants(
      UNSLOTH_E2B,
      "gemma-4-E2B-it",
      listOf(
        "UD-IQ2_M" to 2_290_860_128L,
        "Q3_K_M" to 2_536_786_016L,
        "Q4_K_S" to 3_043_934_304L,
        "Q4_K_M" to 3_106_738_272L,
        "Q5_K_M" to 3_356_037_216L,
      ),
    )
  private val QWEN3_VL =
    variants(
      UNSLOTH_QWEN3_VL,
      "Qwen3-VL-4B-Instruct",
      listOf(
        "Q2_K" to 1_669_501_216L,
        "Q3_K_M" to 2_075_619_616L,
        "Q4_K_S" to 2_383_311_136L,
        "Q4_K_M" to 2_497_282_336L,
        "Q5_K_M" to 2_889_515_296L,
      ),
    )
  private val LLAMA =
    variants(
      UNSLOTH_LLAMA,
      "Llama-3.2-3B-Instruct",
      listOf(
        "Q2_K" to 1_363_935_680L,
        "Q3_K_M" to 1_687_159_232L,
        "Q4_K_S" to 1_928_200_640L,
        "Q4_K_M" to 2_019_377_600L,
        "Q5_K_M" to 2_322_153_920L,
      ),
    )
  private val DARKIDOL_2B =
    variants(
      DARKIDOL_E2B,
      "Darkidol-Gemma-4-E2B-it.i1",
      listOf(
        "IQ3_M" to 3_134_965_504L,
        "Q4_K_M" to 3_427_874_560L,
        "Q5_K_M" to 3_630_282_496L,
        "Q6_K" to 3_845_340_928L,
      ),
    )
  private val DARKIDOL_4B =
    variants(
      DARKIDOL_E4B,
      "Darkidol-Gemma-4-E4B-it.i1",
      listOf(
        "IQ3_M" to 4_714_691_328L,
        "IQ4_XS" to 5_070_951_168L,
        "Q4_K_M" to 5_335_286_528L,
        "Q5_K_M" to 5_762_908_928L,
      ),
    )
  private val ABLITERIX =
    variants(
      ABLITERIX_E4B,
      "gemma-4-E4B-it-abliterix.i1",
      listOf(
        "IQ2_M" to 3_787_297_664L,
        "IQ3_M" to 4_687_360_896L,
        "IQ4_XS" to 5_037_384_576L,
        "Q4_K_M" to 5_302_272_896L,
      ),
    )

  private fun DownloadVariant.asLink(
    id: String,
    label: String,
    groupId: String,
    vision: Boolean,
    allVariants: List<DownloadVariant>,
    category: LinkCategory,
    note: String,
    projectorGroupId: String = "",
  ) =
    DownloadLink(
      id = id,
      label = label,
      url = url,
      fileName = fileName,
      sizeBytes = sizeBytes,
      vision = vision,
      pinned = true,
      groupId = groupId,
      projectorGroupId = projectorGroupId,
      variants = allVariants,
      category = category,
      note = note,
    )

  private fun litert(
    id: String,
    label: String,
    repo: String,
    commit: String,
    fileName: String,
    sizeBytes: Long,
    vision: Boolean,
    category: LinkCategory,
    note: String,
  ) =
    DownloadLink(
      id = id,
      label = label,
      url = "https://huggingface.co/$repo/resolve/$commit/$fileName?download=true",
      fileName = fileName,
      sizeBytes = sizeBytes,
      vision = vision,
      pinned = true,
      category = category,
      note = note,
    )

  private fun mmproj(
    repo: String,
    fileName: String,
    size: Long,
    groupId: String,
    category: LinkCategory,
    strings: (Int) -> String,
  ) =
    DownloadLink(
      id = "catalog-$groupId-mmproj",
      label = strings(R.string.ct_catalog_mmproj_label),
      url = "https://huggingface.co/$repo/resolve/main/mmproj-F16.gguf?download=true",
      fileName = fileName,
      sizeBytes = size,
      kind = LinkKind.MMPROJ,
      target = LinkTarget.MMPROJ,
      pinned = true,
      groupId = groupId,
      category = category,
      note = strings(R.string.ct_catalog_mmproj_note),
    )

  private fun buildBase(strings: (Int) -> String): List<DownloadLink> =
    listOf(
      // --- Recomendados -------------------------------------------------------
      litert(
        id = "catalog-gemma4-e4b-litert",
        label = strings(R.string.ct_catalog_gemma4_e4b_litert_label),
        repo = "litert-community/gemma-4-E4B-it-litert-lm",
        commit = E4B_LITERT_COMMIT,
        fileName = "gemma-4-E4B-it.litertlm",
        sizeBytes = 3_659_530_240L,
        vision = true,
        category = LinkCategory.RECOMMENDED,
        note = strings(R.string.ct_catalog_gemma4_e4b_litert_note),
      ),
      litert(
        id = "catalog-gemma4-e2b-litert",
        label = strings(R.string.ct_catalog_gemma4_e2b_litert_label),
        repo = "litert-community/gemma-4-E2B-it-litert-lm",
        commit = E2B_LITERT_COMMIT,
        fileName = "gemma-4-E2B-it.litertlm",
        sizeBytes = 2_588_147_712L,
        vision = true,
        category = LinkCategory.RECOMMENDED,
        note = strings(R.string.ct_catalog_gemma4_e2b_litert_note),
      ),
      E4B.first { it.quant == "Q4_K_M" }.asLink(
        id = "catalog-gemma4-e4b",
        label = strings(R.string.ct_catalog_gemma4_e4b_gguf_label),
        groupId = "gemma4-e4b",
        vision = true,
        allVariants = E4B,
        category = LinkCategory.RECOMMENDED,
        note = strings(R.string.ct_catalog_gemma4_e4b_gguf_note),
      ),
      mmproj(UNSLOTH_E4B, "mmproj-gemma-4-E4B-it-F16.gguf", 990_372_672L, "gemma4-e4b", LinkCategory.RECOMMENDED, strings),
      E2B.first { it.quant == "Q4_K_M" }.asLink(
        id = "catalog-gemma4-e2b",
        label = strings(R.string.ct_catalog_gemma4_e2b_gguf_label),
        groupId = "gemma4-e2b",
        vision = true,
        allVariants = E2B,
        category = LinkCategory.RECOMMENDED,
        note = strings(R.string.ct_catalog_gemma4_e2b_gguf_note),
      ),
      mmproj(UNSLOTH_E2B, "mmproj-gemma-4-E2B-it-F16.gguf", 985_654_080L, "gemma4-e2b", LinkCategory.RECOMMENDED, strings),

      // --- Asistentes ---------------------------------------------------------
      QWEN3_VL.first { it.quant == "Q4_K_M" }.asLink(
        id = "catalog-qwen3-vl-4b",
        label = strings(R.string.ct_catalog_qwen3_vl_label),
        groupId = "qwen3-vl-4b",
        vision = true,
        allVariants = QWEN3_VL,
        category = LinkCategory.ASSISTANT,
        note = strings(R.string.ct_catalog_qwen3_vl_note),
      ),
      mmproj(
        UNSLOTH_QWEN3_VL,
        "mmproj-Qwen3-VL-4B-Instruct-F16.gguf",
        836_180_640L,
        "qwen3-vl-4b",
        LinkCategory.ASSISTANT,
        strings,
      ),
      litert(
        id = "catalog-gemma3-1b",
        label = strings(R.string.ct_catalog_gemma3_1b_label),
        repo = "litert-community/Gemma3-1B-IT",
        commit = GEMMA3_COMMIT,
        fileName = "gemma3-1b-it-int4.litertlm",
        sizeBytes = 584_417_280L,
        vision = false,
        category = LinkCategory.ASSISTANT,
        note = strings(R.string.ct_catalog_gemma3_1b_note),
      ),
      litert(
        id = "catalog-qwen-1p5b",
        label = strings(R.string.ct_catalog_qwen_1p5b_label),
        repo = "litert-community/Qwen2.5-1.5B-Instruct",
        commit = QWEN_COMMIT,
        fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        sizeBytes = 1_597_931_520L,
        vision = false,
        category = LinkCategory.ASSISTANT,
        note = strings(R.string.ct_catalog_qwen_1p5b_note),
      ),
      litert(
        id = "catalog-deepseek-r1-1p5b",
        label = strings(R.string.ct_catalog_deepseek_r1_label),
        repo = "litert-community/DeepSeek-R1-Distill-Qwen-1.5B",
        commit = DEEPSEEK_COMMIT,
        fileName = "DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm",
        sizeBytes = 1_833_451_520L,
        vision = false,
        category = LinkCategory.ASSISTANT,
        note = strings(R.string.ct_catalog_deepseek_r1_note),
      ),
      LLAMA.first { it.quant == "Q4_K_M" }.asLink(
        id = "catalog-llama3p2-3b",
        label = strings(R.string.ct_catalog_llama_label),
        groupId = "llama3p2-3b",
        vision = false,
        allVariants = LLAMA,
        category = LinkCategory.ASSISTANT,
        note = strings(R.string.ct_catalog_llama_note),
      ),

      // --- Roleplay -----------------------------------------------------------
      litert(
        id = "catalog-abliterado-e4b-litert",
        label = strings(R.string.ct_catalog_abliterado_e4b_litert_label),
        repo = ABLITERADO_E4B,
        commit = ABLITERADO_E4B_COMMIT,
        fileName = "gemma-4-E4B-it-abliterated.litertlm",
        sizeBytes = 3_659_530_240L,
        vision = true,
        category = LinkCategory.ROLEPLAY,
        note = strings(R.string.ct_catalog_abliterado_e4b_litert_note),
      ),
      litert(
        id = "catalog-abliterado-e2b-litert",
        label = strings(R.string.ct_catalog_abliterado_e2b_litert_label),
        repo = ABLITERADO_E2B,
        commit = ABLITERADO_E2B_COMMIT,
        fileName = "gemma-4-E2B-it-abliterated.litertlm",
        sizeBytes = 2_588_147_712L,
        vision = true,
        category = LinkCategory.ROLEPLAY,
        note = strings(R.string.ct_catalog_abliterado_e2b_litert_note),
      ),
      DARKIDOL_2B.first { it.quant == "Q4_K_M" }.asLink(
        id = "catalog-darkidol-e2b",
        label = strings(R.string.ct_catalog_darkidol_e2b_label),
        groupId = "darkidol-e2b",
        vision = true,
        allVariants = DARKIDOL_2B,
        category = LinkCategory.ROLEPLAY,
        note = strings(R.string.ct_catalog_darkidol_e2b_note),
        projectorGroupId = "gemma4-e2b",
      ),
      DARKIDOL_4B.first { it.quant == "IQ3_M" }.asLink(
        id = "catalog-darkidol-e4b",
        label = strings(R.string.ct_catalog_darkidol_e4b_label),
        groupId = "darkidol-e4b",
        vision = true,
        allVariants = DARKIDOL_4B,
        category = LinkCategory.ROLEPLAY,
        note = strings(R.string.ct_catalog_darkidol_e4b_note),
        projectorGroupId = "gemma4-e4b",
      ),
      ABLITERIX.first { it.quant == "IQ3_M" }.asLink(
        id = "catalog-abliterix-e4b",
        label = strings(R.string.ct_catalog_abliterix_label),
        groupId = "abliterix-e4b",
        vision = true,
        allVariants = ABLITERIX,
        category = LinkCategory.ROLEPLAY,
        note = strings(R.string.ct_catalog_abliterix_note),
        projectorGroupId = "gemma4-e4b",
      ),
    )

  val base: List<DownloadLink>
    get() {
      val context = appContext
      return if (context != null) {
        buildBase { context.getString(it) }
      } else {
        buildBase { "ct-string-$it" }
      }
    }

  /**
   * Enlace con la etiqueta y la nota en el idioma de [context]. Las entradas fijas se guardan en
   * disco con el texto del idioma en que se registraron; la UI las refresca al pintarlas para que
   * un cambio de idioma en vivo no deje descripciones en el idioma anterior.
   */
  fun localized(context: Context, link: DownloadLink): DownloadLink {
    if (!link.pinned) {
      if (!link.id.startsWith("hf:")) return link
      val rest = link.id.removePrefix("hf:")
      val colon = rest.indexOf(':')
      if (colon <= 0) return link
      val repoId = rest.substring(0, colon)
      val path = rest.substring(colon + 1)
      return link.copy(label = HfApi.prettyTitle(repoId, path, context))
    }
    val fresh = buildBase { context.getString(it) }.firstOrNull { it.id == link.id } ?: return link
    return link.copy(label = fresh.label, note = fresh.note)
  }

  /** Convierte un archivo del navegador HF en enlace de la lista unificada. */
  fun fromHfFile(
    repoId: String,
    path: String,
    sizeBytes: Long,
    kind: LinkKind,
    vision: Boolean = false,
    context: Context? = null,
  ): DownloadLink {
    val fileName = HfApi.safeFileName(path)
    val mmproj = kind == LinkKind.MMPROJ
    return DownloadLink(
      id = "hf:$repoId:$path",
      label = HfApi.prettyTitle(repoId, path, context),
      url = HfApi.downloadUrl(repoId, path),
      fileName = fileName,
      sizeBytes = sizeBytes,
      kind = kind,
      target = if (mmproj) LinkTarget.MMPROJ else LinkTarget.IMPORTS,
      vision = vision && !mmproj,
      category = LinkCategory.OTHER,
      addedAtMs = System.currentTimeMillis(),
    )
  }
}

/** Perfil del dispositivo: RAM y pista de SoC para recomendar modelos y avisar de los pesados. */
data class DeviceProfile(val ramBytes: Long, val soc: String) {
  companion object {
    private const val GB = 1024L * 1024L * 1024L

    /** Mismo umbral que la etiqueta verde («cabe bien») del navegador de Hugging Face. */
    private const val GOOD_FRACTION = 0.45
  }

  /** Tamaño máximo que cabe con holgura (verde) en este dispositivo. */
  val recommendedMaxBytes: Long
    get() = if (ramBytes <= 0) 0L else (ramBytes * GOOD_FRACTION).toLong()

  /** Ajuste a la RAM con los mismos umbrales que Hugging Face. */
  fun fit(bytes: Long): HfFit = HfApi.fit(bytes, ramBytes)

  /**
   * Aviso de la tarjeta. [totalBytes] debe incluir el proyector cuando el modelo tiene Visión: así
   * el enlazado deja claro el coste real y no solo el peso del `.gguf`. El texto coincide con la
   * etiqueta de color (amarillo = justo, rojo = demasiado grande), sin contradicciones.
   */
  fun warningFor(link: DownloadLink, totalBytes: Long = link.sizeBytes): String? =
    warningFor(null, link, totalBytes)

  /** Aviso de la tarjeta con el idioma de [context] (los textos salen siempre del recurso). */
  fun warningFor(context: Context?, link: DownloadLink, totalBytes: Long = link.sizeBytes): String? {
    // El proyector no se usa solo: avisar de que "supera lo recomendado" por su propio tamaño sería
    // falso en un teléfono grande. El aviso se calcula sobre el grupo modelo + proyector.
    if (link.kind == LinkKind.MMPROJ) return null
    return when (fit(totalBytes)) {
      HfFit.TIGHT ->
        if (context != null) context.getString(R.string.ct_catalog_warning_tight, soc, ramBytes / GB)
        else
          DownloadLinkCatalog.resolveString(
            R.string.ct_catalog_warning_tight,
            soc,
            ramBytes / GB,
          ) ?: "Justo para $soc con ${ramBytes / GB} GB de RAM: puede ir lento."
      HfFit.TOO_BIG ->
        if (context != null)
          context.getString(
            R.string.ct_catalog_warning_too_big,
            DownloadLinkFormat.size(totalBytes),
            soc,
            ramBytes / GB,
          )
        else
          DownloadLinkCatalog.resolveString(
            R.string.ct_catalog_warning_too_big,
            DownloadLinkFormat.size(totalBytes),
            soc,
            ramBytes / GB,
          )
            ?: (DownloadLinkFormat.size(totalBytes) +
              " no caben con holgura en $soc (${ramBytes / GB} GB): elige una cuantización menor.")
      else -> null
    }
  }

  /**
   * Cuantización mayor que sigue en verde contando el proyector. Devuelve null si ninguna cabe con
   * holgura (la tarjeta lo dice en vez de fingir una recomendación).
   */
  fun recommendedVariant(link: DownloadLink, extraBytes: Long = 0L): DownloadVariant? =
    link.variants.sortedBy { it.sizeBytes }.lastOrNull { fit(it.sizeBytes + extraBytes) == HfFit.GOOD }

  /** Etiqueta corta para cada cuantización del selector. */
  fun fitLabel(bytes: Long): String = fit(bytes).label

  /** Grupo del que sale el proyector: el propio o el F16 original de Gemma 4 base. */
  fun projectorGroup(link: DownloadLink): String = link.projectorGroupId.ifBlank { link.groupId }

  /**
   * Peso real para el cálculo de RAM: modelos del grupo + proyector F16 que use. Los fine-tunes sin
   * mmproj propio (DarkIdol, abliterix) cuentan el proyector original de Gemma 4 base.
   */
  fun totalBytes(link: DownloadLink, links: List<DownloadLink>): Long {
    if (link.kind == LinkKind.MMPROJ) return link.sizeBytes
    val models =
      if (link.groupId.isBlank()) {
        link.sizeBytes
      } else {
        links.filter { it.groupId == link.groupId && it.kind == LinkKind.MODEL }.sumOf { it.sizeBytes }
      }
    val group = projectorGroup(link)
    val projector =
      if (group.isBlank()) 0L
      else links.firstOrNull { it.groupId == group && it.kind == LinkKind.MMPROJ }?.sizeBytes ?: 0L
    return models + projector
  }

  /** Suma del modelo y su proyector cuando comparten [DownloadLink.groupId]. */
  fun groupBytes(link: DownloadLink, links: List<DownloadLink>): Long =
    if (link.groupId.isBlank()) {
      link.sizeBytes
    } else {
      links.filter { it.groupId == link.groupId }.sumOf { it.sizeBytes }
    }

  fun sizeExceedsRecommendation(link: DownloadLink): Boolean =
    recommendedMaxBytes > 0 && link.sizeBytes > recommendedMaxBytes
}
