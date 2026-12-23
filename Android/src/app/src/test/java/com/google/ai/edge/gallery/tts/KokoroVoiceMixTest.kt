package com.google.ai.edge.gallery.tts

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KokoroVoiceMixTest {
  private val es = KokoroVoices.available(KokoroVoices.MULTILANG_COUNT).filter { it.langCode == "es" }

  @Test fun parseaMezclaValidaDelMismoIdiomaYNormalizaPesos() {
    val r = KokoroVoiceMix.parseJson("""{"name":"Dora suave","voices":{"ef_dora":2,"em_alex":1}}""", KokoroVoices.all)
    assertEquals("Dora suave", r.name)
    assertEquals("es", r.langCode)
    assertEquals(2, r.weights.size)
    assertEquals("ef_dora", r.weights[0].first.id)
    assertEquals(2f / 3f, r.weights[0].second, 1e-5f)
    assertEquals(1f / 3f, r.weights[1].second, 1e-5f)
    assertTrue(r.summary().contains("Dora"))
    assertTrue(r.summary().contains("%"))
  }

  @Test fun aceptaSidNumericoYRechazaVocesDesconocidasODeOtroIdioma() {
    val porSid = KokoroVoiceMix.parseJson("""{"voices":{"28":0.5,"29":0.5}}""", KokoroVoices.all)
    assertEquals(listOf("ef_dora", "em_alex"), porSid.weights.map { it.first.id })
    assertNotNull(
      runCatching { KokoroVoiceMix.parseJson("""{"voices":{"voz_inventada":1}}""", KokoroVoices.all) }.exceptionOrNull()
    )
    val error = runCatching {
      KokoroVoiceMix.parseJson("""{"voices":{"ef_dora":0.5,"af_heart":0.5}}""", KokoroVoices.all)
    }.exceptionOrNull()
    assertNotNull(error)
    assertTrue(error!!.message!!.contains("mismo idioma"))
  }

  @Test fun rechazaJsonInvalidoPesosNoPositivosYVacio() {
    for (json in listOf("no es json", """{"voices":{}}""", """{"voices":{"ef_dora":0}}""", """{"voices":{"ef_dora":-1}}""", """{"voices":{"ef_dora":1,"em_alex":0}}""")) {
      assertNotNull("debía rechazar: $json", runCatching { KokoroVoiceMix.parseJson(json, KokoroVoices.all) }.exceptionOrNull())
    }
  }

  @Test fun mezclaLinealDeVectoresProduceElVectorEsperado() {
    val a = es.first { it.id == "ef_dora" }
    val b = es.first { it.id == "em_alex" }
    fun voz(valor: Float): ByteArray {
      val bb = ByteBuffer.allocate(KokoroVoiceMix.VOICE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
      repeat(KokoroVoiceMix.VOICE_FLOATS) { bb.putFloat(valor) }
      return bb.array()
    }
    val r = KokoroVoiceMix.parseJson("""{"voices":{"ef_dora":0.25,"em_alex":0.75}}""", es)
    val out = KokoroVoiceMix.mezclar(mapOf(a to voz(1f), b to voz(3f)), r)
    assertEquals(KokoroVoiceMix.VOICE_BYTES, out.size)
    val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
    assertEquals(2.5f, buf.getFloat(), 1e-5f)
    buf.position(KokoroVoiceMix.VOICE_BYTES - 4)
    assertEquals(2.5f, buf.getFloat(), 1e-5f)
  }

  @Test fun mezclarDesdeArchivoLeeElSectorCorrectoDelSid() {
    val dir = File.createTempFile("kokoro-mix-test", "").let { f -> f.delete(); File(f.parentFile, "mx_${System.nanoTime()}").apply { mkdirs() } }
    try {
      val base = File(dir, "voices.bin")
      val bb = ByteBuffer.allocate(KokoroVoiceMix.VOICE_BYTES * 3).order(ByteOrder.LITTLE_ENDIAN)
      repeat(KokoroVoiceMix.VOICE_FLOATS) { bb.putFloat(10f) }
      repeat(KokoroVoiceMix.VOICE_FLOATS) { bb.putFloat(20f) }
      repeat(KokoroVoiceMix.VOICE_FLOATS) { bb.putFloat(30f) }
      base.writeBytes(bb.array())
      val fake = listOf(
        KokoroVoice(0, "ef_dora", "es", "Español", true),
        KokoroVoice(1, "em_alex", "es", "Español", false),
        KokoroVoice(2, "em_santa", "es", "Español", false),
      )
      val r = KokoroVoiceMix.parseJson("""{"voices":{"0":0.5,"2":0.5}}""", fake) // sid 0 y 2
      val out = KokoroVoiceMix.mezclarDesdeArchivo(base, r)
      val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
      assertEquals(20f, buf.getFloat(), 1e-5f) // (10 + 30) / 2
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test fun referenciaKokoroFileRoundTripYSoloEsUsableSiExisteElArchivo() {
    val dir = File.createTempFile("kokoro-ref", "").let { f -> f.delete(); File(f.parentFile, "kr_${System.nanoTime()}").apply { mkdirs() } }
    try {
      val file = File(dir, "mezcla.bin").apply { writeBytes(ByteArray(KokoroVoiceMix.VOICE_BYTES)) }
      val ref = TtsVoiceRef.kokoroFile(file.absolutePath, "ES")
      assertTrue(TtsVoiceRef.isKokoroFile(ref))
      assertFalse(TtsVoiceRef.isKokoro(ref))
      assertEquals(file.absolutePath, TtsVoiceRef.kokoroFilePath(ref))
      assertEquals("es", TtsVoiceRef.kokoroFileLang(ref))
      assertEquals(TtsModelType.KOKORO, TtsVoiceRef.typeOf(ref))
      assertTrue(TtsVoiceRef.usable(ref))
      val missing = TtsVoiceRef.kokoroFile(File(dir, "no-existe.bin").absolutePath, "es")
      assertNull(TtsVoiceRef.typeOf(missing))
      assertFalse(TtsVoiceRef.usable(missing))
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test fun componerConcatenaBaseYMezclas() {
    val dir = File.createTempFile("kokoro-componer", "").let { f -> f.delete(); File(f.parentFile, "kc_${System.nanoTime()}").apply { mkdirs() } }
    try {
      val base = File(dir, "voices.bin").apply { writeBytes(ByteArray(KokoroVoiceMix.VOICE_BYTES * 2) { 1 }) }
      val mix = File(dir, "mix.bin").apply { writeBytes(ByteArray(KokoroVoiceMix.VOICE_BYTES) { 7 }) }
      val out = File(dir, "out.bin")
      KokoroCustomVoices.componer(base, listOf(mix), out)
      assertEquals(KokoroVoiceMix.VOICE_BYTES * 3L, out.length())
      val bytes = out.readBytes()
      assertEquals(1.toByte(), bytes[0])
      assertEquals(7.toByte(), bytes[KokoroVoiceMix.VOICE_BYTES * 2])
    } finally {
      dir.deleteRecursively()
    }
  }
}
