package com.google.ai.edge.gallery.tts

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Importación local de estilos de voz de Supertonic 3 (`style_ttl` + `style_dp`).
 *
 * Acepta el JSON de estilo (el mismo formato de los presets y de los clonadores
 * comunitarios de Supertonic 3) o un `voice.bin` de una sola voz ya preparado.
 * El resultado es el `voice.bin` que consume sherpa-onnx:
 *
 *   6 × int64 little-endian (dims de style_ttl + dims de style_dp)
 *   float32 little-endian style_ttl (1 × 50 × 256)
 *   float32 little-endian style_dp  (1 × 8 × 16)
 *
 * Total: 48 + (12.800 + 128) × 4 = 51.760 bytes.
 *
 * Todo es lógica pura para poder probarla en JVM sin Android.
 */
object SupertonicVoiceStyle {
  val TTL_DIMS = intArrayOf(1, 50, 256)
  val DP_DIMS = intArrayOf(1, 8, 16)
  const val CABECERA_BYTES = 48
  const val VOICE_BIN_BYTES = 51_760
  private const val MAX_JSON_CHARS = 4 * 1024 * 1024

  /** Convierte el JSON de estilo de Supertonic 3 en el `voice.bin` de una voz. */
  fun desdeJson(json: String): ByteArray {
    require(json.length in 1..MAX_JSON_CHARS) { "El JSON de estilo está vacío o es demasiado grande." }
    val raiz: JsonElement =
      runCatching { JsonParser.parseString(json) }.getOrElse { error("El archivo no es un JSON válido.") }
    require(raiz.isJsonObject) { "El JSON de estilo debe ser un objeto." }
    val obj = raiz.asJsonObject

    val ttl = leerBloque(obj, "style_ttl", TTL_DIMS)
    val dp = leerBloque(obj, "style_dp", DP_DIMS)

    val buffer = ByteBuffer.allocate(CABECERA_BYTES + (ttl.size + dp.size) * 4).order(ByteOrder.LITTLE_ENDIAN)
    (TTL_DIMS + DP_DIMS).forEach { buffer.putLong(it.toLong()) }
    ttl.forEach { buffer.putFloat(it) }
    dp.forEach { buffer.putFloat(it) }
    return buffer.array()
  }

  /** Comprueba que [datos] sea un `voice.bin` de una sola voz compatible con Supertonic 3. */
  fun esVoiceBinUnicoValido(datos: ByteArray): Boolean {
    if (datos.size != VOICE_BIN_BYTES) return false
    val b = ByteBuffer.wrap(datos, 0, CABECERA_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    val dims = LongArray(6) { b.getLong() }
    return dims.contentEquals(longArrayOf(1, 50, 256, 1, 8, 16))
  }

  /** Devuelve las dimensiones de un `voice.bin` (6 enteros) o null si es demasiado corto. */
  fun dimensiones(datos: ByteArray): LongArray? {
    if (datos.size < CABECERA_BYTES) return null
    val b = ByteBuffer.wrap(datos, 0, CABECERA_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    return LongArray(6) { b.getLong() }
  }

  private fun leerBloque(obj: JsonObject, nombre: String, dimsEsperadas: IntArray): FloatArray {
    val bloque = obj.get(nombre)?.takeIf { it.isJsonObject }?.asJsonObject
      ?: error("Falta el bloque «$nombre» en el estilo.")
    val dims = bloque.get("dims")?.takeIf { it.isJsonArray }?.asJsonArray
      ?: error("Faltan las dimensiones de «$nombre».")
    require(dims.size() == 3) { "Dimensiones inválidas en «$nombre»." }
    val dimsInt =
      IntArray(3) { i ->
        val p = dims[i]
        require(p.isJsonPrimitive && p.asJsonPrimitive.isNumber) { "Dimensiones inválidas en «$nombre»." }
        p.asInt
      }
    require(dimsInt.contentEquals(dimsEsperadas)) {
      "«$nombre» no tiene el formato de Supertonic 3 (se esperaba ${dimsEsperadas.contentToString()})."
    }
    val tipo = bloque.get("type")?.takeIf { it.isJsonPrimitive }?.asString
    if (tipo != null) require(tipo == "float32") { "Tipo no soportado en «$nombre»: $tipo." }

    val datos = bloque.get("data") ?: error("Falta «data» en «$nombre».")
    val salida = ArrayList<Float>(dimsEsperadas[1] * dimsEsperadas[2])
    aplanar(datos as JsonElement, salida, nombre)
    val esperado = dimsEsperadas[1] * dimsEsperadas[2] * dimsEsperadas[0]
    require(salida.size == esperado) {
      "«$nombre» tiene ${salida.size} valores y se esperaban $esperado."
    }
    return salida.toFloatArray()
  }

  private fun aplanar(elemento: JsonElement, salida: MutableList<Float>, nombre: String) {
    when {
      elemento.isJsonArray -> {
        val arr: JsonArray = elemento.asJsonArray
        for (hijo in arr) aplanar(hijo, salida, nombre)
      }
      elemento.isJsonPrimitive && elemento.asJsonPrimitive.isNumber -> {
        val v = elemento.asFloat
        require(v.isFinite()) { "«$nombre» contiene valores no finitos." }
        salida.add(v)
      }
      else -> error("«$nombre» contiene un valor que no es numérico.")
    }
  }
}
