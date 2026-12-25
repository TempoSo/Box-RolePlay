package com.google.ai.edge.gallery.data

import android.content.Context
import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.asr.WhisperCatalog

/**
 * Textos visibles de los modelos del catálogo. [Model.name], [Model.info] y [Model.displayName]
 * son datos estables (identificadores, URLs y descripciones originales en español); la interfaz
 * debe usar estos helpers para mostrar el nombre y la descripción en el idioma actual de Nexo.
 *
 * - Whisper: nombre y descripción en los recursos `stt2_whisper_*` de [WhisperCatalog].
 * - LiteRT-LM del allowlist: descripción traducida por archivo en `model_allowlist` de abajo.
 *
 * Para añadir un modelo traducible, añade sus claves en `values/strings.xml` y
 * `values-en/strings.xml` y su archivo en el mapa correspondiente.
 */
object ModelText {
  private val allowlistInfoRes: Map<String, Int> =
    mapOf(
      "gemma-4-E2B-it.litertlm" to R.string.model_info_gemma4_e2b_litert,
      "gemma-4-E4B-it.litertlm" to R.string.model_info_gemma4_e4b_litert,
      "gemma3-1b-it-int4.litertlm" to R.string.model_info_gemma3_1b_litert,
      "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm" to
        R.string.model_info_qwen2_5_1_5b_litert,
      "DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm" to
        R.string.model_info_deepseek_r1_1_5b_litert,
      "tiny_garden_q8_ekv1024.litertlm" to R.string.model_info_tiny_garden_270m,
      "mobile_actions_q8_ekv1024.litertlm" to R.string.model_info_mobile_actions_270m,
    )

  @StringRes
  private fun infoRes(model: Model): Int? =
    WhisperCatalog.infoRes(model) ?: allowlistInfoRes[model.downloadFileName]

  @StringRes
  private fun nameRes(model: Model): Int? = WhisperCatalog.nameRes(model)

  fun displayName(context: Context, model: Model): String =
    nameRes(model)?.let { context.getString(it) } ?: model.displayName.ifEmpty { model.name }

  fun displayInfo(context: Context, model: Model): String =
    infoRes(model)?.let { context.getString(it) } ?: model.info
}
