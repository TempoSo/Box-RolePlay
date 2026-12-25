package com.google.ai.edge.gallery.tts

import android.content.Context
import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Mezcla de voces Kokoro existentes. **No clona una voz desde un WAV**: Kokoro no tiene encoder de
 * clonación en sherpa-onnx; sus voces son vectores de estilo dentro de `voices.bin` y aquí se
 * combinan linealmente varios de ellos (por ejemplo 70 % Dora + 30 % Alex) para crear un timbre
 * nuevo. Lógica pura salvo la lectura/escritura de archivos.
 *
 * Formato del JSON aceptado:
 * ```json
 * {
 *   "name": "Dora suave",
 *   "voices": { "ef_dora": 0.7, "em_alex": 0.3 }
 * }
 * ```
 * Las claves pueden ser el id de la voz (`ef_dora`) o su número (`sid`). Los pesos se normalizan
 * para sumar 1 y todas las voces deben ser del mismo idioma.
 */
object KokoroVoiceMix {
  /** Cada voz de Kokoro ocupa 510 × 256 float32 en voices.bin. */
  const val VOICE_FLOATS = 510 * 256
  const val VOICE_BYTES = VOICE_FLOATS * 4
  private const val MAX_JSON_CHARS = 1_000_000
  private const val MAX_VOICES = 8

  data class Recipe(
    val weights: List<Pair<KokoroVoice, Float>>,
    val langCode: String,
    val name: String = "",
  ) {
    /** «70 % Dora + 30 % Alex», para notas y avisos. */
    fun summary(): String =
      weights.joinToString(" + ") { (v, w) -> "${(w * 100f).roundToInt()} % ${v.displayName}" }
  }

  private fun msg(
    context: Context?,
    @StringRes res: Int,
    fallback: String,
    vararg args: Any,
  ): String =
    if (context != null) context.getString(res, *args)
    else if (args.isEmpty()) fallback else fallback.format(*args)

  fun parseJson(
    json: String,
    available: List<KokoroVoice> = KokoroVoices.all,
    context: Context? = null,
  ): Recipe {
    require(json.length in 1..MAX_JSON_CHARS) {
      msg(context, R.string.ttsx_err_mix_empty, "El JSON de mezcla está vacío o es demasiado grande.")
    }
    val raiz =
      runCatching { JsonParser.parseString(json) }.getOrElse {
        error(msg(context, R.string.ttsx_err_json_invalid, "El archivo no es un JSON válido."))
      }
    require(raiz.isJsonObject) {
      msg(context, R.string.ttsx_err_mix_not_object, "El JSON de mezcla debe ser un objeto.")
    }
    val obj = raiz.asJsonObject
    val name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
    val bloque =
      obj.get("voices")?.takeIf { it.isJsonObject }?.asJsonObject
        ?: error(
          msg(
            context,
            R.string.ttsx_err_mix_voices_block,
            "Falta el bloque «voices» con las voces y sus pesos.",
          )
        )
    require(bloque.size() in 1..MAX_VOICES) {
      msg(
        context,
        R.string.ttsx_err_mix_count,
        "Indica entre 1 y $MAX_VOICES voces de Kokoro en «voices».",
        MAX_VOICES,
      )
    }

    val porSid = LinkedHashMap<Int, Pair<KokoroVoice, Double>>()
    for ((clave, valor) in bloque.entrySet()) {
      val key = clave.trim()
      val voice =
        available.firstOrNull { it.id.equals(key, ignoreCase = true) }
          ?: key.toIntOrNull()?.let { sid -> available.firstOrNull { it.sid == sid } }
          ?: error(
            msg(
              context,
              R.string.ttsx_err_mix_unknown_voice,
              "La voz «$key» no existe en este modelo Kokoro.",
              key,
            )
          )
      require(valor.isJsonPrimitive && valor.asJsonPrimitive.isNumber) {
        msg(
          context,
          R.string.ttsx_err_mix_weight_number,
          "El peso de «$key» debe ser un número.",
          key,
        )
      }
      val w = valor.asDouble
      require(w.isFinite() && w > 0.0) {
        msg(
          context,
          R.string.ttsx_err_mix_weight_positive,
          "El peso de «$key» debe ser mayor que 0.",
          key,
        )
      }
      val prev = porSid[voice.sid]
      porSid[voice.sid] = voice to ((prev?.second ?: 0.0) + w)
    }
    require(porSid.isNotEmpty()) {
      msg(context, R.string.ttsx_err_mix_no_voices, "No hay voces válidas en la mezcla.")
    }

    val lang = porSid.values.first().first.langCode
    val otra = porSid.values.firstOrNull { it.first.langCode != lang }
    require(otra == null) {
      msg(
        context,
        R.string.ttsx_err_mix_same_lang,
        "Solo se pueden mezclar voces del mismo idioma; «${otra!!.first.id}» es de otro idioma.",
        otra!!.first.id,
      )
    }
    val total = porSid.values.sumOf { it.second }
    require(total > 0.0) {
      msg(context, R.string.ttsx_err_mix_sum_positive, "La suma de los pesos debe ser mayor que 0.")
    }
    val weights =
      porSid.values.map { (v, w) -> v to (w / total).toFloat() }
    return Recipe(weights, lang, name)
  }

  /** Mezcla los vectores ya cargados (útil para pruebas y para composición pura). */
  fun mezclar(
    voices: Map<KokoroVoice, ByteArray>,
    recipe: Recipe,
    context: Context? = null,
  ): ByteArray {
    val out = ByteBuffer.allocate(VOICE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    val acc = FloatArray(VOICE_FLOATS)
    for ((voice, weight) in recipe.weights) {
      val bytes = voices[voice] ?: error(
        msg(
          context,
          R.string.ttsx_err_mix_missing_vector,
          "Falta el vector de la voz «${voice.id}».",
          voice.id,
        )
      )
      require(bytes.size == VOICE_BYTES) {
        msg(
          context,
          R.string.ttsx_err_mix_voice_size,
          "La voz «${voice.id}» no mide ${VOICE_BYTES} bytes.",
          voice.id,
          VOICE_BYTES,
        )
      }
      val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      for (i in acc.indices) acc[i] += buf.getFloat() * weight
    }
    for (v in acc) out.putFloat(v)
    return out.array()
  }

  /** Lee las voces de [baseVoices] (`voices.bin`) y devuelve el vector mezclado de una voz. */
  fun mezclarDesdeArchivo(baseVoices: File, recipe: Recipe, context: Context? = null): ByteArray {
    require(baseVoices.isFile) {
      msg(context, R.string.ttsx_err_mix_no_base, "No se encontró voices.bin del modelo Kokoro activo.")
    }
    val total = baseVoices.length()
    require(total > 0 && total % VOICE_BYTES == 0L) {
      msg(
        context,
        R.string.ttsx_err_mix_base_format,
        "voices.bin no tiene el formato esperado de voces Kokoro.",
      )
    }
    val count = (total / VOICE_BYTES).toInt()
    val acc = FloatArray(VOICE_FLOATS)
    val slice = ByteArray(VOICE_BYTES)
    RandomAccessFile(baseVoices, "r").use { raf ->
      for ((voice, weight) in recipe.weights) {
        require(voice.sid in 0 until count) {
          msg(
            context,
            R.string.ttsx_err_mix_voice_missing_model,
            "El modelo Kokoro activo solo tiene $count voces y no incluye «${voice.id}».",
            count,
            voice.id,
          )
        }
        raf.seek(voice.sid.toLong() * VOICE_BYTES)
        raf.readFully(slice)
        val buf = ByteBuffer.wrap(slice).order(ByteOrder.LITTLE_ENDIAN)
        for (i in acc.indices) acc[i] += buf.getFloat() * weight
      }
    }
    val out = ByteBuffer.allocate(VOICE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    for (v in acc) out.putFloat(v)
    return out.array()
  }
}
