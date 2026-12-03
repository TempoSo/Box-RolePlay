package com.google.ai.edge.gallery.asr

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperAudioTest {

  @Test
  fun `audio vacio no genera ventanas`() {
    assertTrue(WhisperAudio.windows(FloatArray(0)).isEmpty())
  }

  @Test
  fun `ventanas de 30 s con resto corto`() {
    val tam = 10
    val muestras = FloatArray(tam * 2 + 3) { it.toFloat() }
    val bloques = WhisperAudio.windows(muestras, windowSamples = tam)
    assertEquals(3, bloques.size)
    assertEquals(tam, bloques[0].size)
    assertEquals(tam, bloques[1].size)
    assertEquals(3, bloques[2].size)
    assertEquals(muestras[2 * tam + 1], bloques[2][1], 0f)
  }

  @Test
  fun `ventana mayor que el audio devuelve todo`() {
    val muestras = FloatArray(5) { it.toFloat() }
    val bloques = WhisperAudio.windows(muestras, windowSamples = 100)
    assertEquals(1, bloques.size)
    assertEquals(5, bloques[0].size)
  }

  @Test
  fun `lee wav 16 bits mono y conserva la frecuencia`() {
    val muestras = shortArrayOf(0, 16_384, -16_384)
    val wav = wav(shortArrayToBytes(muestras), canales = 1, frecuencia = 16_000, bits = 16)
    val audio = WhisperAudio.readWav(wav)
    assertNotNull(audio)
    assertEquals(16_000, audio!!.sampleRate)
    assertEquals(3, audio.samples.size)
    assertEquals(0.5f, audio.samples[1], 0.001f)
  }

  @Test
  fun `mezcla a mono un wav estereo`() {
    val datos = shortArrayToBytes(shortArrayOf(16_384, 0, 0, 16_384))
    val wav = wav(datos, canales = 2, frecuencia = 8_000, bits = 16)
    val audio = WhisperAudio.readWav(wav)
    assertNotNull(audio)
    assertEquals(2, audio!!.samples.size)
    assertEquals(0.25f, audio.samples[0], 0.001f)
    assertEquals(0.25f, audio.samples[1], 0.001f)
  }

  @Test
  fun `rechaza bytes que no son wav`() {
    assertNull(WhisperAudio.readWav(ByteArray(10)))
    assertNull(WhisperAudio.readWav(ByteArray(64)))
  }

  private fun shortArrayToBytes(valores: ShortArray): ByteArray {
    val bytes = ByteArray(valores.size * 2)
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    valores.forEach { buffer.putShort(it) }
    return bytes
  }

  /** Cabecera WAV mínima (RIFF/WAVE + fmt + data) con los datos ya en PCM. */
  private fun wav(datos: ByteArray, canales: Int, frecuencia: Int, bits: Int): ByteArray {
    val bloque = canales * bits / 8
    val bytes = ByteArray(44 + datos.size)
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
    buffer.putInt(36 + datos.size)
    buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
    buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
    buffer.putInt(16)
    buffer.putShort(1) // PCM
    buffer.putShort(canales.toShort())
    buffer.putInt(frecuencia)
    buffer.putInt(frecuencia * bloque)
    buffer.putShort(bloque.toShort())
    buffer.putShort(bits.toShort())
    buffer.put("data".toByteArray(Charsets.US_ASCII))
    buffer.putInt(datos.size)
    buffer.put(datos)
    return bytes
  }
}
