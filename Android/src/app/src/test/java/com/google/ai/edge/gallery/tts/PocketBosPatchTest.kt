package com.google.ai.edge.gallery.tts

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests de la cirugía ONNX que inserta el BOS en los bundles v2 de Pocket TTS. */
class PocketBosPatchTest {
  private data class F(val number: Int, val wire: Int, val data: ByteArray)

  @Test
  fun `inyerta BOS y renombre la salida del codificador`() {
    val floats = FloatArray(1024) { it / 1024f }
    val model = encoder(floats.size)
    val patched = PocketBosPatch.patch(model, npy(floats))

    val graph = first(readFields(patched), 7).data
    val nodes = readFields(graph).filter { it.number == 1 }
    val last = readFields(nodes.last().data)
    val inputs = last.filter { it.number == 1 }.map { String(it.data) }
    val outputs = last.filter { it.number == 2 }.map { String(it.data) }
    assertEquals(listOf("bos_before_voice", "latents_without_bos"), inputs)
    assertEquals(listOf("latents"), outputs)
    assertEquals("Concat", String(last.first { it.number == 4 }.data))

    val initializer = readFields(graph).last { it.number == 5 }
    val tensor = readFields(initializer.data)
    assertEquals("bos_before_voice", String(tensor.first { it.number == 8 }.data))
    val data = tensor.first { it.number == 4 }.data
    assertEquals(floats[0], ByteBuffer.wrap(data, 0, 4).order(ByteOrder.LITTLE_ENDIAN).float)
    assertEquals(floats[1023], ByteBuffer.wrap(data, 4092, 4).order(ByteOrder.LITTLE_ENDIAN).float)

    val firstNode = readFields(nodes.first().data)
    assertTrue(firstNode.filter { it.number == 2 }.any { String(it.data) == "latents_without_bos" })

    val output = readFields(graph).first { it.number == 12 }
    val value = readFields(output.data)
    val type = readFields(value.first { it.number == 2 }.data)
    val tensorType = readFields(type.first { it.number == 1 }.data)
    val shape = readFields(tensorType.first { it.number == 2 }.data)
    val frames = readFields(shape.filter { it.number == 1 }[1].data)
    assertEquals("frames_with_bos", String(frames.first { it.number == 2 }.data))
  }

  @Test
  fun `no parchea dos veces el mismo codificador`() {
    val model = encoder(1024)
    val once = PocketBosPatch.patch(model, npy(FloatArray(1024)))
    assertTrue(PocketBosPatch.patch(once, npy(FloatArray(1024))).contentEquals(once))
  }

  @Test
  fun `rechaza un npy que no sea float32`() {
    val bad = npy(FloatArray(16)).clone()
    val header = String(bad, 10, 116, Charsets.US_ASCII).replace("<f4", "<f8")
    System.arraycopy(header.toByteArray(), 0, bad, 10, header.toByteArray().size)
    assertTrue(runCatching { PocketBosPatch.readNpyFloat32(bad) }.isFailure)
  }

  private fun npy(floats: FloatArray): ByteArray {
    val header = "{'descr': '<f4', 'fortran_order': False, 'shape': (1, 1, ${floats.size}), }"
    val padded = header.padEnd(126) + '\n'
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x93.toByte(), 'N'.code.toByte(), 'U'.code.toByte(), 'M'.code.toByte(), 'P'.code.toByte(), 'Y'.code.toByte(), 1, 0))
    out.write(padded.length)
    out.write(padded.length shr 8)
    out.write(padded.toByteArray())
    val bb = ByteBuffer.allocate(floats.size * 4).order(ByteOrder.LITTLE_ENDIAN)
    floats.forEach { bb.putFloat(it) }
    out.write(bb.array())
    return out.toByteArray()
  }

  /** Modelo ONNX mínimo con un nodo que produce `latents` y una salida con forma (1, 13, 1024). */
  private fun encoder(width: Int): ByteArray {
    fun varint(v: Long): ByteArray {
      val out = ByteArrayOutputStream()
      var x = v
      while (x and -0x80L != 0L) {
        out.write(((x and 0x7fL) or 0x80L).toInt())
        x = x ushr 7
      }
      out.write(x.toInt())
      return out.toByteArray()
    }
    fun f(number: Int, wire: Int, data: ByteArray) = F(number, wire, data)
    fun fields(list: List<F>): ByteArray {
      val out = ByteArrayOutputStream()
      list.forEach {
        out.write(varint(((it.number shl 3) or it.wire).toLong()))
        if (it.wire == 2) out.write(varint(it.data.size.toLong()))
        out.write(it.data)
      }
      return out.toByteArray()
    }
    fun dim(value: Long) = fields(listOf(f(1, 0, varint(value))))
    val shape = fields(listOf(f(1, 2, dim(1)), f(1, 2, dim(13)), f(1, 2, dim(width.toLong()))))
    val tensorShape = fields(listOf(f(2, 2, shape))) // TypeProto.tensor_type.shape; elem_type se omite a propósito.
    val type = fields(listOf(f(1, 2, tensorShape)))
    val output = fields(listOf(f(1, 2, "latents".toByteArray()), f(2, 2, type)))
    val node = fields(
      listOf(
        f(1, 2, "audio".toByteArray()),
        f(2, 2, "latents".toByteArray()),
        f(3, 2, "Conv".toByteArray()),
        f(4, 2, "Conv".toByteArray()),
      )
    )
    val graph = fields(listOf(f(1, 2, node), f(12, 2, output)))
    return fields(listOf(f(7, 2, graph)))
  }

  private fun readFields(bytes: ByteArray): List<F> {
    val out = ArrayList<F>()
    var pos = 0
    while (pos < bytes.size) {
      val (tag, p1) = varint(bytes, pos)
      pos = p1
      val number = (tag ushr 3).toInt()
      when (val wire = (tag and 7).toInt()) {
        0 -> {
          val (_, p2) = varint(bytes, pos)
          out.add(F(number, wire, bytes.copyOfRange(pos, p2)))
          pos = p2
        }
        2 -> {
          val (len, p2) = varint(bytes, pos)
          out.add(F(number, wire, bytes.copyOfRange(p2, p2 + len.toInt())))
          pos = p2 + len.toInt()
        }
        else -> error("wire $wire")
      }
    }
    return out
  }

  private fun varint(bytes: ByteArray, start: Int): Pair<Long, Int> {
    var result = 0L
    var shift = 0
    var i = start
    while (i < bytes.size) {
      val b = bytes[i++].toInt()
      result = result or (((b and 0x7f).toLong()) shl shift)
      if (b and 0x80 == 0) return result to i
      shift += 7
    }
    error("varint")
  }

  private fun first(fields: List<F>, number: Int): F = fields.first { it.number == number }
}
