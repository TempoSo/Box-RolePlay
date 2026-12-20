package com.google.ai.edge.gallery.tts

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Arrays
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupertonicVoiceStyleTest {
  private fun bloque(dims: IntArray, valores: FloatArray, type: String? = "float32"): JsonObject {
    var idx = 0
    fun anidar(d: Int): JsonArray {
      val arr = JsonArray()
      if (d == dims.size - 1) {
        repeat(dims[d]) { arr.add(valores[idx++]) }
      } else {
        repeat(dims[d]) { arr.add(anidar(d + 1)) }
      }
      return arr
    }
    val obj = JsonObject()
    obj.add("dims", JsonArray().also { a -> dims.forEach { a.add(it) } })
    if (type != null) obj.addProperty("type", type)
    obj.add("data", anidar(0))
    return obj
  }

  private fun estilo(
    ttlDims: IntArray = intArrayOf(1, 50, 256),
    dpDims: IntArray = intArrayOf(1, 8, 16),
    ttlValores: FloatArray = FloatArray(1 * 50 * 256) { i -> (i % 97) / 10f - 4f },
    dpValores: FloatArray = FloatArray(1 * 8 * 16) { i -> i / 8f },
  ): String {
    val raiz = JsonObject()
    raiz.add("style_ttl", bloque(ttlDims, ttlValores))
    raiz.add("style_dp", bloque(dpDims, dpValores))
    return raiz.toString()
  }

  @Test fun jsonV3GeneraVoiceBinDe51760Bytes() {
    val ttl = FloatArray(1 * 50 * 256) { i -> (i % 97) / 10f - 4f }
    val dp = FloatArray(1 * 8 * 16) { i -> i / 8f }
    val datos = SupertonicVoiceStyle.desdeJson(estilo(ttlValores = ttl, dpValores = dp))
    assertEquals(51_760, datos.size)
    assertTrue(SupertonicVoiceStyle.esVoiceBinUnicoValido(datos))
    val b = ByteBuffer.wrap(datos).order(ByteOrder.LITTLE_ENDIAN)
    val dims = LongArray(6) { b.getLong() }
    assertArrayEquals(longArrayOf(1, 50, 256, 1, 8, 16), dims)
    val leidosTtl = FloatArray(12_800) { b.getFloat() }
    val leidosDp = FloatArray(128) { b.getFloat() }
    assertTrue(Arrays.equals(ttl, leidosTtl))
    assertTrue(Arrays.equals(dp, leidosDp))
  }

  @Test fun rechazaDimensionesQueNoSonDeSupertonic3() {
    val json = estilo(ttlDims = intArrayOf(1, 50, 255), ttlValores = FloatArray(1 * 50 * 255))
    val err = runCatching { SupertonicVoiceStyle.desdeJson(json) }.exceptionOrNull()
    assertNotNull(err)
    assertTrue(err!!.message!!.contains("Supertonic 3"))
  }

  @Test fun rechazaBloqueFaltanteYValoresIncorrectos() {
    val sinDp = JsonObject().apply { add("style_ttl", bloque(intArrayOf(1, 50, 256), FloatArray(1 * 50 * 256))) }
    assertNotNull(runCatching { SupertonicVoiceStyle.desdeJson(sinDp.toString()) }.exceptionOrNull())

    val pocos = JsonObject().apply {
      add("dims", JsonArray().also { a -> listOf(1, 50, 256).forEach { a.add(it) } })
      addProperty("type", "float32")
      add("data", JsonArray().also { a -> repeat(10) { a.add(it.toFloat()) } })
    }
    val raiz = JsonObject().apply {
      add("style_ttl", pocos)
      add("style_dp", bloque(intArrayOf(1, 8, 16), FloatArray(128)))
    }
    assertNotNull(runCatching { SupertonicVoiceStyle.desdeJson(raiz.toString()) }.exceptionOrNull())
  }

  @Test fun rechazaTipoNoFloatYJsonInvalido() {
    val malTipo = JsonObject().apply {
      add("style_ttl", bloque(intArrayOf(1, 50, 256), FloatArray(1 * 50 * 256), type = "float16"))
      add("style_dp", bloque(intArrayOf(1, 8, 16), FloatArray(128)))
    }
    assertNotNull(runCatching { SupertonicVoiceStyle.desdeJson(malTipo.toString()) }.exceptionOrNull())
    assertNotNull(runCatching { SupertonicVoiceStyle.desdeJson("no es json") }.exceptionOrNull())
  }

  @Test fun validaVoiceBinExistente() {
    val valido = SupertonicVoiceStyle.desdeJson(estilo())
    assertTrue(SupertonicVoiceStyle.esVoiceBinUnicoValido(valido))
    assertFalse(SupertonicVoiceStyle.esVoiceBinUnicoValido(ByteArray(100)))
    // voice.bin de 10 voces (presets): no es de una sola voz
    val diez = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
      .putLong(10).putLong(50).putLong(256).putLong(10).putLong(8).putLong(16).array()
    assertFalse(SupertonicVoiceStyle.esVoiceBinUnicoValido(diez))

    val dims = SupertonicVoiceStyle.dimensiones(valido)
    assertArrayEquals(longArrayOf(1, 50, 256, 1, 8, 16), dims)
    assertNull(SupertonicVoiceStyle.dimensiones(ByteArray(8)))
  }

  @Test fun referenciasDeVozSupertonicImportada() {
    val dir = java.nio.file.Files.createTempDirectory("supertonic-voz").toFile().also { it.deleteOnExit() }
    val archivo = File(dir, "voz.bin").apply { writeBytes(ByteArray(10)) }
    val ref = TtsVoiceRef.supertonicFile(archivo.absolutePath)
    assertTrue(TtsVoiceRef.isSupertonicFile(ref))
    assertFalse(TtsVoiceRef.isSupertonic(ref))
    assertEquals(TtsModelType.SUPERTONIC, TtsVoiceRef.typeOf(ref))
    assertTrue(TtsVoiceRef.usable(ref))
    val perdida = TtsVoiceRef.supertonicFile(File(dir, "no-existe.bin").absolutePath)
    assertNull(TtsVoiceRef.typeOf(perdida))
    assertFalse(TtsVoiceRef.usable(perdida))
  }
}
