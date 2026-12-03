package com.google.ai.edge.gallery.asr

/** Un archivo remoto que hay que bajar para instalar un modelo de dictado. */
data class AsrRemoteFile(
  val repo: String,
  val path: String,
  val localName: String,
  val bytes: Long,
)

/** Modelo de dictado descargable, con su procedencia y tamaño para mostrar progreso. */
data class AsrPreset(
  val label: String,
  val note: String,
  val licenseNote: String,
  val files: List<AsrRemoteFile>,
) {
  val totalBytes: Long = files.sumOf { it.bytes }
}

/**
 * Catálogo de modelos de dictado local. La descarga va a Hugging Face con [HfClient] y no necesita
 * token porque los repositorios son públicos.
 *
 * El modelo elegido es el Zipformer en streaming de Kroko para español: pesa ~148 MB, funciona en CPU
 * y devuelve palabras (no fonemas) mientras se habla. Se acompaña del detector de voz Silero (~2 MB)
 * para cerrar el turno con el silencio real y no solo con los «blancos» del decodificador.
 */
object AsrPresets {
  private const val KROKO_ES_REPO = "csukuangfj/sherpa-onnx-streaming-zipformer-es-kroko-2025-08-06"
  private const val SILERO_REPO = "deepghs/silero-vad-onnx"

  val KROKO_ES =
    AsrPreset(
      label = "Kroko español (streaming)",
      note = "~149 MB · reconoce mientras hablas y corta el turno al callarte. CPU.",
      licenseNote =
        "Licencia: modelos comunitarios Kroko (CC-BY-SA). Revisa la ficha antes de distribuir la app.",
      files =
        listOf(
          AsrRemoteFile(KROKO_ES_REPO, "encoder.onnx", "encoder.onnx", 154_878_102),
          AsrRemoteFile(KROKO_ES_REPO, "decoder.onnx", "decoder.onnx", 617_488),
          AsrRemoteFile(KROKO_ES_REPO, "joiner.onnx", "joiner.onnx", 336_817),
          AsrRemoteFile(KROKO_ES_REPO, "tokens.txt", "tokens.txt", 6_385),
          AsrRemoteFile(SILERO_REPO, "silero_vad.onnx", AsrModels.VAD_FILE, 2_327_524),
        ),
    )

  val all: List<AsrPreset> = listOf(KROKO_ES)
}
