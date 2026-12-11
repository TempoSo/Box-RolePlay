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
        name = "Whisper Tiny",
        file = "ggml-tiny.bin",
        description = "Rápido y multilingüe (~74 MB).",
        size = 77_691_713L,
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
        name = "Whisper Base",
        file = "ggml-base.bin",
        description = "Mejor precisión, multilingüe (~141 MB).",
        size = 147_951_465L,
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
        name = "Whisper Small",
        file = "ggml-small.bin",
        description = "Alta precisión, multilingüe (~465 MB).",
        size = 487_601_967L,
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
        name = "Whisper Large v3 Turbo (q5_0)",
        file = "ggml-large-v3-turbo-q5_0.bin",
        description = "Turbo comprimido (~547 MB): más ligero, algo menos preciso.",
        size = 574_041_195L,
      ),
      whisper(
        name = "Whisper Large v3",
        file = "ggml-large-v3.bin",
        description = "Máxima precisión multilingüe (~2,88 GB). Solo para mucha RAM; muy lento en CPU.",
        size = 3_095_033_483L,
      ),
    )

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
