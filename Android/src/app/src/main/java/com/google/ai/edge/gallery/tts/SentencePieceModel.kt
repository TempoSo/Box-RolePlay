package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.i18n.nexoText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * Lector mínimo de un `tokenizer.model` de SentencePiece (protobuf). Solo saca la lista de piezas con su
 * puntuación para generar el `vocab.json` ({pieza: id}) y el `token_scores.json` ({pieza: puntuación}) que
 * usa sherpa-onnx. Lógica pura.
 */
object SentencePieceModel {
  data class Piece(val text: String, val score: Float)

  private fun msg(context: Context?, res: Int, fallback: String, vararg args: Any): String =
    nexoText(context, res, fallback, *args)

  private class Reader(
    val b: ByteArray,
    var pos: Int = 0,
    val end: Int = b.size,
    val context: Context? = null,
  ) {
    fun more() = pos < end
    fun varint(): Long {
      var r = 0L; var shift = 0
      while (true) {
        require(pos < end) {
          SentencePieceModel.msg(context, R.string.ttsx_err_sp_eof, "fin inesperado")
        }
        val x = b[pos++].toInt() and 0xFF
        r = r or ((x and 0x7F).toLong() shl shift)
        if (x and 0x80 == 0) return r
        shift += 7
        require(shift < 64) {
          SentencePieceModel.msg(context, R.string.ttsx_err_sp_varint, "varint demasiado largo")
        }
      }
    }
    fun skip(wire: Int) {
      when (wire) {
        0 -> varint()
        1 -> pos += 8
        2 -> { val n = varint().toInt(); pos += n }
        5 -> pos += 4
        else -> throw IllegalArgumentException(
          SentencePieceModel.msg(context, R.string.ttsx_err_sp_wire, "tipo de campo $wire", wire)
        )
      }
      require(pos <= end) {
        SentencePieceModel.msg(context, R.string.ttsx_err_sp_eof, "fin inesperado")
      }
    }
  }

  fun parse(bytes: ByteArray, context: Context? = null): List<Piece> {
    val out = ArrayList<Piece>()
    val r = Reader(bytes, context = context)
    while (r.more()) {
      val tag = r.varint().toInt()
      val field = tag ushr 3
      val wire = tag and 7
      if (field == 1 && wire == 2) {
        val len = r.varint().toInt()
        require(r.pos + len <= r.end) {
          msg(context, R.string.ttsx_err_sp_piece_truncated, "pieza truncada")
        }
        out.add(readPiece(Reader(bytes, r.pos, r.pos + len, context)))
        r.pos += len
      } else r.skip(wire)
    }
    require(out.isNotEmpty()) {
      msg(
        context,
        R.string.ttsx_err_sp_not_tokenizer,
        "El archivo no parece un tokenizer.model de SentencePiece",
      )
    }
    return out
  }

  private fun readPiece(r: Reader): Piece {
    var text = ""; var score = 0f
    while (r.more()) {
      val tag = r.varint().toInt()
      val field = tag ushr 3
      val wire = tag and 7
      when {
        field == 1 && wire == 2 -> {
          val len = r.varint().toInt()
          text = String(r.b, r.pos, len, Charsets.UTF_8); r.pos += len
        }
        field == 2 && wire == 5 -> {
          val bits = (r.b[r.pos].toInt() and 0xFF) or ((r.b[r.pos + 1].toInt() and 0xFF) shl 8) or
            ((r.b[r.pos + 2].toInt() and 0xFF) shl 16) or ((r.b[r.pos + 3].toInt() and 0xFF) shl 24)
          score = Float.fromBits(bits); r.pos += 4
        }
        else -> r.skip(wire)
      }
    }
    return Piece(text, score)
  }

  /** Lee un `tokenizer.json` de Hugging Face (modelo Unigram: model.vocab = [[pieza, puntuación], …]). */
  fun parseHfJson(text: String, context: Context? = null): List<Piece> {
    val vocab =
      runCatching { (Json.parseToJsonElement(text) as JsonObject)["model"]!!.jsonObject["vocab"]!!.jsonArray }
        .getOrElse {
          throw IllegalArgumentException(
            msg(
              context,
              R.string.ttsx_err_sp_hf_not_unigram,
              "El tokenizer.json no es un modelo Unigram con vocabulario",
            )
          )
        }
    val out = vocab.map { e ->
      val a: JsonArray = e.jsonArray
      Piece(a[0].jsonPrimitive.content, a[1].jsonPrimitive.float)
    }
    require(out.isNotEmpty()) {
      msg(context, R.string.ttsx_err_sp_empty, "Vocabulario vacío")
    }
    return out
  }

  fun vocabJson(pieces: List<Piece>): String =
    buildJsonObject { pieces.forEachIndexed { i, p -> put(p.text, JsonPrimitive(i)) } }.toString()

  fun scoresJson(pieces: List<Piece>): String =
    buildJsonObject { pieces.forEach { put(it.text, JsonPrimitive(it.score)) } }.toString()
}
