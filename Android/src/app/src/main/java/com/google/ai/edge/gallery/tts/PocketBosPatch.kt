package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.i18n.nexoText
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * BUG-013: los bundles v2 de Pocket TTS (KevinAHM y sus espejos) guardan
 * `bos_before_voice.npy` fuera del grafo. sherpa-onnx 2.0.1 no sabe insertarlo y el audio sale
 * como ruido o se corta a los 0,2 s. Este objeto hace en el teléfono la misma cirugía que el
 * script `tools/add_bos_before_voice.py` de haex-space: añade el BOS como initializer y un nodo
 * `Concat` delante de la salida del codificador, sin librerías nativas nuevas.
 *
 * Trabaja sobre el protobuf de ONNX como bytes opacos: solo reconstruye los campos que toca y
 * conserva el resto tal cual, así que no necesita `onnxruntime` ni un generador de protobuf.
 */
object PocketBosPatch {
  const val BOS_FILE = "bos_before_voice.npy"
  const val BOS_NAME = "bos_before_voice"

  private const val MODEL_GRAPH = 7
  private const val GRAPH_NODE = 1
  private const val GRAPH_INITIALIZER = 5
  private const val GRAPH_OUTPUT = 12
  private const val NODE_INPUT = 1
  private const val NODE_OUTPUT = 2
  private const val NODE_NAME = 3
  private const val NODE_OP_TYPE = 4
  private const val NODE_ATTRIBUTE = 5
  private const val ATTR_NAME = 1
  private const val ATTR_I = 3
  private const val ATTR_TYPE = 20
  private const val VALUE_INFO_NAME = 1
  private const val VALUE_INFO_TYPE = 2
  private const val TYPE_TENSOR = 1
  private const val TENSOR_SHAPE = 2
  private const val SHAPE_DIM = 1
  private const val DIM_VALUE = 1
  private const val DIM_PARAM = 2
  private const val TENSOR_DIMS = 1
  private const val TENSOR_DATA_TYPE = 2
  private const val TENSOR_FLOAT_DATA = 4
  private const val TENSOR_NAME = 8
  private const val FLOAT = 1
  private const val ATTR_INT = 2

  /** Campo ya codificado (sin la etiqueta); [wire] 2 guarda el contenido de un mensaje/string. */
  private data class Field(val number: Int, val wire: Int, val data: ByteArray)

  private fun msg(context: Context?, res: Int, fallback: String, vararg args: Any): String =
    nexoText(context, res, fallback, *args)

  /** Añade el BOS a [encoder] si aún no está; si ya fue parcheado, devuelve los bytes sin cambios. */
  fun patch(encoder: ByteArray, bos: ByteArray, context: Context? = null): ByteArray {
    val model = readFields(encoder, context)
    val graphIndex = model.indexOfFirst { it.number == MODEL_GRAPH && it.wire == 2 }
    require(graphIndex >= 0) {
      msg(context, R.string.ttsx_err_onnx_no_graph, "El archivo no es un modelo ONNX (falta graph)")
    }
    val graph = readFields(model[graphIndex].data, context)
    val outputIndex = graph.indexOfFirst { it.number == GRAPH_NODE && it.wire == 2 && nodeHasBos(it.data, context) }
    if (outputIndex >= 0) return encoder

    val output = graph.firstOrNull { it.number == GRAPH_OUTPUT && it.wire == 2 }
      ?: error(msg(context, R.string.ttsx_err_onnx_no_output, "El codificador no declara salida"))
    val oldName = stringField(readFields(output.data, context), VALUE_INFO_NAME)
    require(oldName.isNotEmpty()) {
      msg(context, R.string.ttsx_err_onnx_output_no_name, "La salida del codificador no tiene nombre")
    }
    val withoutBos = "${oldName}_without_bos"
    val floats = readNpyFloat32(bos, context)
    require(floats.size in setOf(256, 512, 1024, 2048)) {
      msg(
        context,
        R.string.ttsx_err_npy_bos_width,
        "bos_before_voice.npy no tiene el ancho esperado (${floats.size})",
        floats.size,
      )
    }

    val patchedGraph = ArrayList<Field>(graph.size + 2)
    var outputSeen = false
    for (f in graph) {
      patchedGraph.add(
        when {
          f.number == GRAPH_NODE && f.wire == 2 -> field(GRAPH_NODE, 2, renameNode(f.data, oldName, withoutBos, context))
          f.number == GRAPH_OUTPUT && f.wire == 2 && !outputSeen -> {
            outputSeen = true
            field(GRAPH_OUTPUT, 2, rewriteOutputShape(f.data, context))
          }
          else -> f
        }
      )
    }
    patchedGraph.add(field(GRAPH_INITIALIZER, 2, initializer(floats)))
    patchedGraph.add(field(GRAPH_NODE, 2, concatNode(oldName, withoutBos)))

    val patchedModel =
      model.mapIndexed { i, f -> if (i == graphIndex) field(MODEL_GRAPH, 2, writeFields(patchedGraph)) else f }
    return writeFields(patchedModel)
  }

  /** Lee `bos_before_voice.npy` (float32, forma (1, 1, ancho)) sin dependencias. */
  fun readNpyFloat32(bytes: ByteArray, context: Context? = null): FloatArray {
    val magic = byteArrayOf(0x93.toByte(), 'N'.code.toByte(), 'U'.code.toByte(), 'M'.code.toByte(), 'P'.code.toByte(), 'Y'.code.toByte())
    require(bytes.size > 10 && magic.indices.all { bytes[it] == magic[it] }) {
      msg(context, R.string.ttsx_err_npy_invalid, "No es un archivo .npy")
    }
    val version = bytes[6].toInt() and 0xff
    val headerStart: Int
    val headerLength: Int
    if (version == 1) {
      headerStart = 10
      headerLength = u16(bytes, 8)
    } else if (version == 2 || version == 3) {
      headerStart = 12
      headerLength = u32(bytes, 8)
    } else {
      error(msg(context, R.string.ttsx_err_npy_version, "Versión de .npy no soportada: $version", version))
    }
    require(headerStart + headerLength <= bytes.size) {
      msg(context, R.string.ttsx_err_npy_header_truncated, "Cabecera .npy truncada")
    }
    val header = String(bytes, headerStart, headerLength, Charsets.US_ASCII)
    val shape =
      Regex("""'shape'\s*:\s*\(([^)]*)\)""").find(header)?.groupValues?.get(1)
        ?: error(msg(context, R.string.ttsx_err_npy_no_shape, "El .npy no declara shape"))
    val dims = shape.split(',').mapNotNull { it.trim().takeIf { s -> s.isNotEmpty() }?.toIntOrNull() }
    require(dims.size == 3 && dims[0] == 1 && dims[1] == 1 && dims[2] > 0) {
      msg(context, R.string.ttsx_err_npy_shape, "El BOS debe tener forma (1, 1, ancho): $shape", shape)
    }
    val descr = Regex("""'descr'\s*:\s*'([^']+)'""").find(header)?.groupValues?.get(1)
    require(descr == "<f4" || descr == "=f4" || descr == "f4") {
      msg(context, R.string.ttsx_err_npy_not_float, "El BOS debe ser float32: $descr", descr ?: "")
    }
    val dataStart = headerStart + headerLength
    require(bytes.size - dataStart == dims[2] * 4) {
      msg(context, R.string.ttsx_err_npy_incomplete, "Datos del BOS incompletos")
    }
    val littleEndian = descr != ">f4"
    return FloatArray(dims[2]) { i ->
      ByteBuffer.wrap(bytes, dataStart + i * 4, 4)
        .order(if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN).float
    }
  }

  private fun initializer(floats: FloatArray): ByteArray {
    val packed = ByteArray(floats.size * 4)
    val bb = ByteBuffer.wrap(packed).order(ByteOrder.LITTLE_ENDIAN)
    floats.forEach { bb.putFloat(it) }
    return writeFields(
      listOf(
        field(TENSOR_DIMS, 0, varint(1)),
        field(TENSOR_DIMS, 0, varint(1)),
        field(TENSOR_DIMS, 0, varint(floats.size.toLong())),
        field(TENSOR_DATA_TYPE, 0, varint(FLOAT.toLong())),
        field(TENSOR_FLOAT_DATA, 2, packed),
        field(TENSOR_NAME, 2, BOS_NAME.toByteArray()),
      )
    )
  }

  private fun concatNode(oldName: String, withoutBos: String): ByteArray {
    val attr =
      writeFields(
        listOf(
          field(ATTR_NAME, 2, "axis".toByteArray()),
          field(ATTR_TYPE, 0, varint(ATTR_INT.toLong())),
          field(ATTR_I, 0, varint(1)),
        )
      )
    return writeFields(
      listOf(
        field(NODE_INPUT, 2, BOS_NAME.toByteArray()),
        field(NODE_INPUT, 2, withoutBos.toByteArray()),
        field(NODE_OUTPUT, 2, oldName.toByteArray()),
        field(NODE_NAME, 2, "AddBosBeforeVoice".toByteArray()),
        field(NODE_OP_TYPE, 2, "Concat".toByteArray()),
        field(NODE_ATTRIBUTE, 2, attr),
      )
    )
  }

  private fun nodeHasBos(node: ByteArray, context: Context?): Boolean =
    readFields(node, context).any { it.number == NODE_INPUT && it.wire == 2 && string(it.data) == BOS_NAME }

  private fun renameNode(node: ByteArray, old: String, new: String, context: Context?): ByteArray {
    val newBytes = new.toByteArray()
    val oldBytes = old.toByteArray()
    return writeFields(
      readFields(node, context).map { f ->
        if (f.wire == 2 && (f.number == NODE_INPUT || f.number == NODE_OUTPUT) && f.data.contentEquals(oldBytes)) {
          field(f.number, 2, newBytes)
        } else {
          f
        }
      }
    )
  }

  /** La salida pasa de tener un número de frames fijo a `"frames_with_bos"` (una más). */
  private fun rewriteOutputShape(valueInfo: ByteArray, context: Context?): ByteArray {
    val value = readFields(valueInfo, context)
    val typeIndex = value.indexOfFirst { it.number == VALUE_INFO_TYPE && it.wire == 2 }
    require(typeIndex >= 0) {
      msg(context, R.string.ttsx_err_onnx_output_no_type, "La salida no declara tipo")
    }
    val type = readFields(value[typeIndex].data, context)
    val tensorIndex = type.indexOfFirst { it.number == TYPE_TENSOR && it.wire == 2 }
    require(tensorIndex >= 0) {
      msg(context, R.string.ttsx_err_onnx_output_not_tensor, "La salida no es un tensor")
    }
    val tensor = readFields(type[tensorIndex].data, context)
    val shapeIndex = tensor.indexOfFirst { it.number == TENSOR_SHAPE && it.wire == 2 }
    require(shapeIndex >= 0) {
      msg(context, R.string.ttsx_err_onnx_output_no_shape, "La salida no declara forma")
    }
    val shape = readFields(tensor[shapeIndex].data, context)
    val dimIndexes = shape.withIndex().filter { it.value.number == SHAPE_DIM && it.value.wire == 2 }.map { it.index }
    require(dimIndexes.size > 1) {
      msg(context, R.string.ttsx_err_onnx_output_dims, "La salida del codificador no tiene 3 dimensiones")
    }
    val oldDim = dimIndexes[1]
    val dim = readFields(shape[oldDim].data, context)
    val newDim =
      if (dim.any { it.number == DIM_PARAM && it.wire == 2 }) dim
      else dim.filterNot { it.number == DIM_VALUE } + field(DIM_PARAM, 2, "frames_with_bos".toByteArray())
    val newShape = shape.mapIndexed { i, f -> if (i == oldDim) field(SHAPE_DIM, 2, writeFields(newDim)) else f }
    val newTensor = tensor.mapIndexed { i, f -> if (i == shapeIndex) field(TENSOR_SHAPE, 2, writeFields(newShape)) else f }
    val newType = type.mapIndexed { i, f -> if (i == tensorIndex) field(TYPE_TENSOR, 2, writeFields(newTensor)) else f }
    return writeFields(value.mapIndexed { i, f -> if (i == typeIndex) field(VALUE_INFO_TYPE, 2, writeFields(newType)) else f })
  }

  private fun stringField(fields: List<Field>, number: Int): String =
    fields.firstOrNull { it.number == number && it.wire == 2 }?.let { string(it.data) } ?: ""

  private fun string(bytes: ByteArray): String = String(bytes, Charsets.UTF_8)

  private fun field(number: Int, wire: Int, data: ByteArray) = Field(number, wire, data)

  private fun varint(value: Long): ByteArray {
    val out = ByteArrayOutputStream()
    var v = value
    while (v and -0x80L != 0L) {
      out.write(((v and 0x7fL) or 0x80L).toInt())
      v = v ushr 7
    }
    out.write(v.toInt())
    return out.toByteArray()
  }

  private fun readFields(bytes: ByteArray, context: Context? = null): List<Field> {
    val out = ArrayList<Field>()
    var pos = 0
    while (pos < bytes.size) {
      val (tag, afterTag) = readVarint(bytes, pos, context)
      pos = afterTag
      val number = (tag ushr 3).toInt()
      val wire = (tag and 7).toInt()
      require(number > 0) {
        msg(context, R.string.ttsx_err_proto_tag, "Tag protobuf inválido")
      }
      when (wire) {
        0 -> {
          val start = pos
          val (_, afterValue) = readVarint(bytes, pos, context)
          pos = afterValue
          out.add(field(number, wire, bytes.copyOfRange(start, pos)))
        }
        1 -> {
          require(pos + 8 <= bytes.size) {
            msg(context, R.string.ttsx_err_proto_f64, "Campo f64 truncado")
          }
          out.add(field(number, wire, bytes.copyOfRange(pos, pos + 8)))
          pos += 8
        }
        2 -> {
          val (lengthLong, afterLength) = readVarint(bytes, pos, context)
          pos = afterLength
          val length = lengthLong.toInt()
          require(length >= 0 && pos + length <= bytes.size) {
            msg(context, R.string.ttsx_err_proto_len, "Campo length-delimited truncado")
          }
          out.add(field(number, wire, bytes.copyOfRange(pos, pos + length)))
          pos += length
        }
        5 -> {
          require(pos + 4 <= bytes.size) {
            msg(context, R.string.ttsx_err_proto_f32, "Campo f32 truncado")
          }
          out.add(field(number, wire, bytes.copyOfRange(pos, pos + 4)))
          pos += 4
        }
        else -> error(
          msg(context, R.string.ttsx_err_onnx_wire, "Wire type $wire no soportado en ONNX", wire)
        )
      }
    }
    return out
  }

  private fun writeFields(fields: List<Field>): ByteArray {
    val out = ByteArrayOutputStream()
    for (f in fields) {
      out.write(varint(((f.number shl 3) or f.wire).toLong()))
      if (f.wire == 2) out.write(varint(f.data.size.toLong()))
      out.write(f.data)
    }
    return out.toByteArray()
  }

  /** Lee un varint desde [start] y devuelve el valor y la posición siguiente. */
  private fun readVarint(
    bytes: ByteArray,
    start: Int,
    context: Context? = null,
  ): Pair<Long, Int> {
    var result = 0L
    var shift = 0
    var i = start
    while (i < bytes.size && shift < 70) {
      val b = bytes[i++].toInt()
      result = result or (((b and 0x7f).toLong()) shl shift)
      if (b and 0x80 == 0) return result to i
      shift += 7
    }
    error(msg(context, R.string.ttsx_err_proto_varint, "Varint truncado"))
  }

  private fun u16(bytes: ByteArray, at: Int): Int = (bytes[at].toInt() and 0xff) or ((bytes[at + 1].toInt() and 0xff) shl 8)

  private fun u32(bytes: ByteArray, at: Int): Int =
    (bytes[at].toInt() and 0xff) or
      ((bytes[at + 1].toInt() and 0xff) shl 8) or
      ((bytes[at + 2].toInt() and 0xff) shl 16) or
      ((bytes[at + 3].toInt() and 0xff) shl 24)
}
