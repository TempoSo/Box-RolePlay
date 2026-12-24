package com.google.ai.edge.gallery.asr

import android.content.Context
import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R

/** Un archivo remoto que hay que bajar para instalar un modelo de dictado. */
data class AsrRemoteFile(
  val repo: String,
  val path: String,
  val localName: String,
  val bytes: Long,
)

/**
 * Modelo de dictado descargable, con su procedencia y tamaño para mostrar progreso. [kind] decide
 * qué motor lo carga: streaming (OnlineRecognizer) o por turnos (OfflineRecognizer).
 */
data class AsrPreset(
  /** Etiqueta estable guardada en `label.txt` y usada para emparejar modelos instalados. */
  val label: String,
  /** Nota y licencia heredadas; la interfaz muestra [noteRes] y [licenseRes]. */
  val note: String,
  val licenseNote: String,
  val files: List<AsrRemoteFile>,
  val kind: AsrModelKind = AsrModelKind.STREAMING,
  @StringRes val labelRes: Int,
  @StringRes val noteRes: Int,
  @StringRes val licenseRes: Int,
) {
  val totalBytes: Long = files.sumOf { it.bytes }
}

/**
 * Catálogo de modelos de dictado local. La descarga va a Hugging Face con [HfClient] y no necesita
 * token porque los repositorios son públicos.
 *
 * - Kroko español es un Zipformer en streaming: ~149 MB, CPU y devuelve palabras mientras se habla.
 *   Se acompaña del detector de voz Silero (~2 MB) para cerrar el turno con el silencio real.
 * - Parakeet TDT 0.6B v3 es un transducer de NVIDIA en int8: ~670 MB, 25 idiomas europeos
 *   (español incluido) y sin streaming, así que transcribe el turno al callar. Es el modelo más
 *   preciso del catálogo y el que mejor cubre varios idiomas con una sola descarga.
 */
object AsrPresets {
  private const val KROKO_ES_REPO = "csukuangfj/sherpa-onnx-streaming-zipformer-es-kroko-2025-08-06"
  private const val SILERO_REPO = "deepghs/silero-vad-onnx"
  private const val PARAKEET_V3_REPO = "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8"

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
      labelRes = R.string.stt2_asr_kroko_label,
      noteRes = R.string.stt2_asr_kroko_note,
      licenseRes = R.string.stt2_asr_kroko_license,
    )

  val PARAKEET_V3 =
    AsrPreset(
      label = "Parakeet TDT 0.6B v3 (25 idiomas)",
      note = "~670 MB · transcribe el turno al callar; español entre 25 idiomas. CPU.",
      licenseNote =
        "Licencia CC-BY-4.0: pesos de NVIDIA parakeet-tdt-0.6b-v3, exportados a ONNX por el " +
          "proyecto sherpa-onnx. Atribución obligatoria si distribuyes la app.",
      files =
        listOf(
          AsrRemoteFile(PARAKEET_V3_REPO, "encoder.int8.onnx", "encoder.onnx", 652_282_294),
          AsrRemoteFile(PARAKEET_V3_REPO, "decoder.int8.onnx", "decoder.onnx", 11_845_274),
          AsrRemoteFile(PARAKEET_V3_REPO, "joiner.int8.onnx", "joiner.onnx", 6_355_277),
          AsrRemoteFile(PARAKEET_V3_REPO, "tokens.txt", "tokens.txt", 93_939),
        ),
      kind = AsrModelKind.OFFLINE,
      labelRes = R.string.stt2_asr_parakeet_label,
      noteRes = R.string.stt2_asr_parakeet_note,
      licenseRes = R.string.stt2_asr_parakeet_license,
    )

  val all: List<AsrPreset> = listOf(KROKO_ES, PARAKEET_V3)

  @StringRes
  fun labelResOf(storedLabel: String): Int? =
    all.firstOrNull { it.label == storedLabel }?.labelRes

  /** Nombre visible de un modelo instalado a partir de su etiqueta estable guardada. */
  fun displayLabel(context: Context, storedLabel: String): String =
    labelResOf(storedLabel)?.let { context.getString(it) } ?: storedLabel
}
