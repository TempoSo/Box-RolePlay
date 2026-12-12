package com.google.ai.edge.gallery.asr

import com.google.ai.edge.gallery.data.Model

/**
 * Catálogo único de modelos Whisper (whisper.cpp, archivos `ggml-*.bin` de
 * `ggerganov/whisper.cpp`). Lo usan la tarea «Whisper» del gestor de modelos y el dictado
 * ([SttModels]), para que la app sepa qué hay instalado aunque la tarea no esté a mano.
 *
 * Los tamaños son los reales del repositorio de Hugging Face. Los modelos `q5_*` son versiones
 * comprimidas: ocupan mucho menos y pierden algo de precisión.
 */
object WhisperCatalog {
  private const val REPO = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"

  val models: List<Model> =
    listOf(
      whisper(
        name = "Whisper Tiny (English)",
        file = "ggml-tiny.en.bin",
        description = "El más rápido, solo inglés (~74 MB).",
        size = 77_704_715L,
      ),
      whisper(
        name = "Whisper Tiny (English · q8_0)",
        file = "ggml-tiny.en-q8_0.bin",
        description = "Tiny en inglés casi sin pérdida (~42 MB): rapidísimo.",
        size = 43_550_795L,
      ),
      whisper(
        name = "Whisper Tiny (English · q5_1)",
        file = "ggml-tiny.en-q5_1.bin",
        description = "Tiny en inglés comprimido (~31 MB): el más ligero del catálogo.",
        size = 32_166_155L,
      ),
      whisper(
        name = "Whisper Tiny",
        file = "ggml-tiny.bin",
        description = "Rápido y multilingüe (~74 MB).",
        size = 77_691_713L,
      ),
      whisper(
        name = "Whisper Tiny (q8_0)",
        file = "ggml-tiny-q8_0.bin",
        description = "Tiny casi sin pérdida (~42 MB): muy rápido y fiel.",
        size = 43_537_433L,
      ),
      whisper(
        name = "Whisper Tiny (q5_1)",
        file = "ggml-tiny-q5_1.bin",
        description = "Tiny comprimido (~31 MB): carga casi instantánea, algo menos preciso.",
        size = 32_152_673L,
      ),
      whisper(
        name = "Whisper Base (English)",
        file = "ggml-base.en.bin",
        description = "Mejor precisión, solo inglés (~141 MB).",
        size = 147_964_211L,
      ),
      whisper(
        name = "Whisper Base (English · q8_0)",
        file = "ggml-base.en-q8_0.bin",
        description = "Base en inglés casi sin pérdida (~78 MB).",
        size = 81_781_811L,
      ),
      whisper(
        name = "Whisper Base (English · q5_1)",
        file = "ggml-base.en-q5_1.bin",
        description = "Base en inglés comprimido (~57 MB).",
        size = 59_721_011L,
      ),
      whisper(
        name = "Whisper Base",
        file = "ggml-base.bin",
        description = "Mejor precisión, multilingüe (~141 MB).",
        size = 147_951_465L,
      ),
      whisper(
        name = "Whisper Base (q8_0)",
        file = "ggml-base-q8_0.bin",
        description = "Base casi sin pérdida (~78 MB): buen equilibrio.",
        size = 81_768_585L,
      ),
      whisper(
        name = "Whisper Base (q5_1)",
        file = "ggml-base-q5_1.bin",
        description = "Base comprimido (~57 MB): carga rápida y poco espacio.",
        size = 59_707_625L,
      ),
      whisper(
        name = "Whisper Small (English)",
        file = "ggml-small.en.bin",
        description = "Alta precisión, solo inglés (~465 MB).",
        size = 487_614_201L,
      ),
      whisper(
        name = "Whisper Small (English · q8_0)",
        file = "ggml-small.en-q8_0.bin",
        description = "Small en inglés casi sin pérdida (~252 MB): mucha precisión en inglés.",
        size = 264_477_561L,
      ),
      whisper(
        name = "Whisper Small (English · q5_1)",
        file = "ggml-small.en-q5_1.bin",
        description = "Small en inglés comprimido (~181 MB).",
        size = 190_098_681L,
      ),
      whisper(
        name = "Whisper Small",
        file = "ggml-small.bin",
        description = "Alta precisión, multilingüe (~465 MB).",
        size = 487_601_967L,
      ),
      whisper(
        name = "Whisper Small (q8_0)",
        file = "ggml-small-q8_0.bin",
        description = "Small casi sin pérdida (~252 MB): calidad alta y menos peso que f16.",
        size = 264_464_607L,
      ),
      whisper(
        name = "Whisper Small (q5_1)",
        file = "ggml-small-q5_1.bin",
        description = "Small comprimido (~181 MB): algo menos preciso, cabe en cualquier móvil.",
        size = 190_085_487L,
      ),
      whisper(
        name = "Whisper Medium",
        file = "ggml-medium.bin",
        description = "Muy buena precisión, multilingüe (~1,43 GB). En CPU tarda.",
        size = 1_533_763_059L,
      ),
      whisper(
        name = "Whisper Medium (English)",
        file = "ggml-medium.en.bin",
        description = "Muy buena precisión, solo inglés (~1,43 GB). En CPU tarda.",
        size = 1_533_774_781L,
      ),
      whisper(
        name = "Whisper Medium (English · q8_0)",
        file = "ggml-medium.en-q8_0.bin",
        description = "Medium en inglés casi sin pérdida (~785 MB).",
        size = 823_382_461L,
      ),
      whisper(
        name = "Whisper Medium (English · q5_0)",
        file = "ggml-medium.en-q5_0.bin",
        description = "Medium en inglés comprimido (~514 MB).",
        size = 539_225_533L,
      ),
      whisper(
        name = "Whisper Medium (q8_0)",
        file = "ggml-medium-q8_0.bin",
        description = "Medium casi sin pérdida (~785 MB): calidad alta para móviles con RAM.",
        size = 823_369_779L,
      ),
      whisper(
        name = "Whisper Medium (q5_0)",
        file = "ggml-medium-q5_0.bin",
        description = "Medium comprimido (~514 MB): buen equilibrio en móviles de 6-8 GB.",
        size = 539_212_467L,
      ),
      whisper(
        name = "Whisper Large v3 Turbo",
        file = "ggml-large-v3-turbo.bin",
        description = "La mejor relación precisión/velocidad de la familia large (~1,51 GB).",
        size = 1_624_555_275L,
      ),
      whisper(
        name = "Whisper Large v3 Turbo (q8_0)",
        file = "ggml-large-v3-turbo-q8_0.bin",
        description = "Turbo casi sin pérdida (~833 MB): la mejor calidad práctica en grande.",
        size = 874_188_075L,
      ),
      whisper(
        name = "Whisper Large v3 Turbo (q5_0)",
        file = "ggml-large-v3-turbo-q5_0.bin",
        description = "Turbo comprimido (~547 MB): más ligero, algo menos preciso.",
        size = 574_041_195L,
      ),
      whisper(
        name = "Whisper Large v3",
        file = "ggml-large-v3.bin",
        description = "Máxima precisión multilingüe (~2,88 GB). Solo f16: no hay versión comprimida; para eso usa Turbo.",
        size = 3_095_033_483L,
      ),
    )

  /** Familia de una variante: Tiny, Base, Small, Medium, Large v3 Turbo o Large v3. */
  fun familyOf(model: Model): String {
    val f = model.downloadFileName.lowercase()
    return when {
      "large-v3-turbo" in f -> "Large v3 Turbo"
      "large-v3" in f -> "Large v3"
      "tiny" in f -> "Tiny"
      "base" in f -> "Base"
      "small" in f -> "Small"
      "medium" in f -> "Medium"
      else -> model.name
    }
  }

  /** Variante de una familia según su cuantización: f16, q8_0, q5_1 o q5_0. */
  fun variantOf(model: Model): String {
    val f = model.downloadFileName.lowercase()
    return when {
      "q8_0" in f -> "q8_0"
      "q5_1" in f -> "q5_1"
      "q5_0" in f -> "q5_0"
      else -> "f16"
    }
  }

  /** Modelos entrenados solo en inglés (`*.en*`): no transcriben otros idiomas. */
  fun isEnglish(model: Model): Boolean =
    ".en." in model.downloadFileName.lowercase() ||
      ".en-" in model.downloadFileName.lowercase() ||
      "english" in model.name.lowercase()

  /** Etiqueta corta de calidad para la interfaz. */
  fun qualityLabel(model: Model): String =
    when (variantOf(model)) {
      "q5_1", "q5_0" -> "Rápido"
      "q8_0" -> "Calidad"
      else -> "Máxima"
    }

  fun familyOrder(model: Model): Int =
    when (familyOf(model)) {
      "Tiny" -> 0
      "Base" -> 1
      "Small" -> 2
      "Medium" -> 3
      "Large v3 Turbo" -> 4
      "Large v3" -> 5
      else -> 6
    }

  /**
   * Modelo recomendado según RAM dentro del grupo pedido: multilingüe o solo inglés. Si no hay
   * coincidencia exacta, cae a la variante disponible más cercana de la misma familia.
   */
  fun recommendedFor(ramGb: Int, models: List<Model>, english: Boolean = false): Model? {
    val candidates = models.filter { isEnglish(it) == english }
    if (candidates.isEmpty()) return null
    fun pick(family: String, variant: String): Model? =
      candidates.firstOrNull { familyOf(it) == family && variantOf(it) == variant }
    val preference =
      when {
        ramGb <= 4 -> listOf("Base" to "q5_1", "Tiny" to "q8_0", "Base" to "q8_0")
        ramGb <= 6 -> listOf("Base" to "q8_0", "Base" to "q5_1", "Small" to "q5_1")
        ramGb <= 8 -> listOf("Small" to "q5_1", "Base" to "q8_0", "Small" to "q8_0")
        ramGb <= 12 -> listOf("Small" to "q8_0", "Small" to "q5_1", "Medium" to "q5_0")
        else ->
          listOf(
            "Medium" to "q8_0",
            "Small" to "f16",
            "Large v3 Turbo" to "q8_0",
            "Medium" to "q5_0",
          )
      }
    preference.forEach { (family, variant) -> pick(family, variant)?.let { return it } }
    return candidates.minByOrNull { familyOrder(it) }
  }

  private fun whisper(name: String, file: String, description: String, size: Long): Model =
    Model(
      name = name,
      info = description,
      url = REPO + file + "?download=true",
      sizeInBytes = size,
      downloadFileName = file,
      version = "main",
      showBenchmarkButton = false,
      showRunAgainButton = false,
    )
}
