package com.google.ai.edge.gallery.asr

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas de las utilidades de Parakeet: troceado por silencios y normalización de ganancia. */
class OfflineAudioTest {

  private val sr = 1_000 // Frecuencia baja a propósito: los tests son rápidos y exactos.

  private fun constante(segundos: Int, amplitud: Float = 0.1f): FloatArray =
    FloatArray(sr * segundos) { if (it % 2 == 0) amplitud else -amplitud }

  @Test
  fun `audio vacio no genera trozos`() {
    assertTrue(OfflineAudio.splitAtSilence(FloatArray(0), sr).isEmpty())
  }

  @Test
  fun `audio corto devuelve un solo trozo completo`() {
    val audio = constante(5)
    val trozos = OfflineAudio.splitAtSilence(audio, sr)
    assertEquals(1, trozos.size)
    assertEquals(audio.size, trozos[0].size)
  }

  @Test
  fun `audio largo se corta sin perder ni un sample`() {
    val audio = constante(40)
    val trozos = OfflineAudio.splitAtSilence(audio, sr)
    assertEquals(3, trozos.size)
    val maximo = sr * OfflineAudio.MAX_CHUNK_MS / 1_000
    assertTrue(trozos.all { it.size <= maximo })
    assertEquals(audio.size, trozos.sumOf { it.size })
    // El orden se conserva: lo primero sigue primero.
    assertEquals(audio[0], trozos[0][0], 0f)
    assertEquals(audio[audio.lastIndex], trozos.last().last(), 0f)
  }

  @Test
  fun `prefiere cortar en una pausa real`() {
    val audio = constante(40)
    // Pausa de 200 ms (cuatro tramas) en el segundo 15.
    for (i in sr * 15 until sr * 15 + 200) audio[i] = 0f
    val trozos = OfflineAudio.splitAtSilence(audio, sr)
    val corte = trozos[0].size
    assertTrue("el corte debe caer en la pausa: $corte", corte in sr * 15..sr * 16)
    assertEquals(0f, trozos[0].last(), 0f)
  }

  @Test
  fun `sin silencio corta en el punto mas flojo`() {
    // 40 s con un tramo más bajo (0,02) en el segundo 14: el corte preferente está ahí.
    val audio = constante(40)
    for (i in sr * 14 until sr * 15) audio[i] = if (i % 2 == 0) 0.02f else -0.02f
    val trozos = OfflineAudio.splitAtSilence(audio, sr)
    assertEquals(3, trozos.size)
    assertEquals(sr * 14 + 25, trozos[0].size)
  }

  @Test
  fun `un resto muy corto se pega al trozo anterior`() {
    // 20,3 s: el trozo ideal acaba en 20,025 s y deja 275 ms, que no merece un turno propio.
    val audio = constante(21).copyOf(20_300)
    for (i in 20_000 until 20_100) audio[i] = 0f
    val trozos = OfflineAudio.splitAtSilence(audio, sr)
    assertEquals(1, trozos.size)
    assertEquals(audio.size, trozos[0].size)
  }

  @Test
  fun `normaliza el volumen de una grabacion baja`() {
    val bajo = FloatArray(100) { if (it % 2 == 0) 0.2f else -0.2f }
    val normal = OfflineAudio.normalizeGain(bajo)
    var pico = 0f
    for (v in normal) pico = maxOf(pico, abs(v))
    assertEquals(0.9f, pico, 0.001f)
  }

  @Test
  fun `no toca un audio que ya esta alto`() {
    val alto = FloatArray(100) { if (it % 2 == 0) 0.95f else -0.95f }
    assertSame(alto, OfflineAudio.normalizeGain(alto))
  }

  @Test
  fun `no amplifica el silencio absoluto`() {
    val silencio = FloatArray(100)
    assertSame(silencio, OfflineAudio.normalizeGain(silencio))
  }

  @Test
  fun `la ganancia tiene tope`() {
    val casiNada = FloatArray(100) { if (it % 2 == 0) 0.001f else -0.001f }
    val normal = OfflineAudio.normalizeGain(casiNada, maxGain = 8f)
    var pico = 0f
    for (v in normal) pico = maxOf(pico, abs(v))
    assertEquals(0.008f, pico, 0.0001f)
  }
}
