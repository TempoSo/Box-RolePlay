package com.google.ai.edge.gallery.tts

import android.content.Context
import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Cadena de procesamiento ligera del estudio: recorta silencios, corrige el nivel continuo, da
 * presencia, abre/cierra la puerta de ruido, comprime, baja las "s" y suaviza los bordes. No es un
 * plugin de escritorio ni un modelo: son filtros de una sola pasada en Kotlin puro, pensados para
 * preparar la referencia de Pocket TTS sin inflar el APK.
 */
object VoiceFx {
  data class Chain(
    /** Umbral de la puerta de ruido en dBFS; -70 o menos la desactiva. */
    val gateDb: Float = -45f,
    /** Umbral del compresor en dBFS. */
    val compThresholdDb: Float = -18f,
    /** Compresión 1:1 (sin comprimir) a 8:1. */
    val compRatio: Float = 2f,
    /** Fuerza del de-esser, de 0 (apagado) a 1. */
    val deEsser: Float = 0f,
    /** Presence: negativo cálido, positivo brillante. */
    val brightness: Float = 0f,
    /** Fundido de entrada y salida en milisegundos. */
    val fadeMs: Int = 10,
    /** Quita los silencios largos del principio y del final. */
    val trimSilence: Boolean = true,
  )

  data class Result(val samples: FloatArray, val notes: List<String>, val gateReducedPct: Float)

  /** Presets listos para usar; el usuario puede afinarlos después con los controles. */
  val PRESETS: List<Pair<String, Chain>> =
    listOf(
      "Natural" to Chain(),
      "Narración" to Chain(-50f, -20f, 2.5f, 0.35f, 0.15f, 15, true),
      "Cercana" to Chain(-55f, -16f, 3f, 0.55f, 0.3f, 12, true),
      "Susurro" to Chain(-58f, -24f, 1.5f, 0.2f, -0.2f, 25, false),
      "Teléfono" to Chain(-45f, -14f, 4f, 0.6f, 0.5f, 10, true),
    )

  private fun dbToLinear(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

  /** Nombre visible de un preset; la clave guardada en [Chain] no cambia. */
  fun presetLabel(context: Context, name: String): String =
    when (name) {
      "Natural" -> context.getString(R.string.ttsx_fx_preset_natural)
      "Narración" -> context.getString(R.string.ttsx_fx_preset_narration)
      "Cercana" -> context.getString(R.string.ttsx_fx_preset_close)
      "Susurro" -> context.getString(R.string.ttsx_fx_preset_whisper)
      "Teléfono" -> context.getString(R.string.ttsx_fx_preset_phone)
      else -> name
    }

  private fun note(context: Context?, @StringRes resId: Int, fallback: String, vararg args: Any): String =
    if (context != null) context.getString(resId, *args)
    else if (args.isEmpty()) fallback else fallback.format(*args)

  /** Aplica la cadena completa. Nunca devuelve NaN y deja la señal dentro de [-1, 1]. */
  fun apply(input: FloatArray, sr: Int, chain: Chain, context: Context? = null): Result {
    if (input.isEmpty() || sr <= 0) {
      return Result(
        input,
        listOf(note(context, R.string.ttsx_fx_note_empty, "Muestra vacía: no se aplicaron efectos.")),
        0f,
      )
    }
    val notes = mutableListOf<String>()

    var x = input
    if (chain.trimSilence) {
      val trimmed = trim(x, sr)
      if (trimmed.size < x.size) {
        val seconds = (x.size - trimmed.size).toFloat() / sr
        notes.add(
          note(
            context,
            R.string.ttsx_fx_note_trimmed,
            "Se recortaron %.1f s de silencio en los bordes.",
            seconds,
          ),
        )
        x = trimmed
      }
    }

    // Quitar el continuo evita que la puerta y el compresor reaccionen a un DC offset.
    val mean = x.average().toFloat()
    x = FloatArray(x.size) { x[it] - mean }

    if (abs(chain.brightness) > 0.01f) {
      x = tone(x, sr, chain.brightness)
      notes.add(
        if (chain.brightness > 0)
          note(context, R.string.ttsx_fx_note_presence_added, "Se añadió presencia a la voz.")
        else
          note(context, R.string.ttsx_fx_note_highs_softened, "Se suavizó el agudo (perfil cálido)."),
      )
    }

    var gatePct = 0f
    if (chain.gateDb > -70f) {
      val gated = gate(x, sr, chain.gateDb)
      x = gated.samples
      gatePct = gated.gateReducedPct
      if (gatePct > 15f) {
        notes.add(
          note(
            context,
            R.string.ttsx_fx_note_gate,
            "Puerta de ruido activa en %.0f %% del tiempo.",
            gatePct,
          ),
        )
      }
    }

    if (chain.compRatio > 1.01f) {
      x = compress(x, chain.compThresholdDb, chain.compRatio)
    }

    if (chain.deEsser > 0.01f) {
      x = deEss(x, sr, chain.deEsser)
      notes.add(
        note(
          context,
          R.string.ttsx_fx_note_deesser,
          "De-esser al %d %% para domar las sibilancias.",
          (chain.deEsser * 100).toInt(),
        ),
      )
    }

    x = limitAndFade(x, sr, chain.fadeMs)
    return Result(x, notes, gatePct)
  }

  /** Recorte de silencio en los bordes con 60 ms de margen; nunca devuelve menos de 200 ms. */
  fun trim(input: FloatArray, sr: Int): FloatArray {
    if (input.size < sr / 4) return input
    val rms = VoiceCleaner.frameRms(input, sr)
    val frame = max(1, sr / 50)
    val noise = percentile(rms, 0.1f)
    val threshold = max(noise * 2.5f, 0.002f)
    val first = rms.indexOfFirst { it > threshold }
    if (first < 0) return input
    val last = rms.indexOfLast { it > threshold }
    val margin = (0.06f * sr / frame).toInt().coerceAtLeast(1)
    var a = max(0, first - margin) * frame
    var b = min(input.size, (last + margin + 1) * frame)
    if (b - a < sr / 5) {
      val mid = (a + b) / 2
      a = max(0, mid - sr / 10)
      b = min(input.size, a + sr / 5)
    }
    return input.copyOfRange(a, b)
  }

  private fun percentile(v: FloatArray, p: Float): Float {
    if (v.isEmpty()) return 0f
    val s = v.sortedArray()
    return s[((s.size - 1) * p).toInt()]
  }

  /** Realce (o suavizado) del agudo con un filtro paso alto de un polo. */
  private fun tone(x: FloatArray, sr: Int, amount: Float): FloatArray {
    val a = exp(-2.0 * PI * 2500.0 / sr).toFloat()
    var lp = 0f
    val k = (amount * 0.6f).coerceIn(-0.8f, 0.8f)
    return FloatArray(x.size) { i ->
      lp = a * lp + (1f - a) * x[i]
      (x[i] + k * (x[i] - lp)).coerceIn(-1f, 1f)
    }
  }

  /** Puerta de ruido por tramos de 20 ms (los mismos que frameRms) con ataque/release; devuelve % de cierre. */
  private fun gate(x: FloatArray, sr: Int, thresholdDb: Float): Result {
    // Mismo tramo que VoiceCleaner.frameRms (20 ms). Con 10 ms el índice i/frame avanzaba al doble
    // y se salía de la tabla a mitad del audio: desde ahí comparaba contra el último tramo
    // (silencio) y cerraba la puerta sobre la segunda mitad de la frase.
    val frame = max(1, sr / 50)
    val levels = VoiceCleaner.frameRms(x, sr)
    var env = 1f
    var closed = 0
    val out = FloatArray(x.size)
    for (i in x.indices) {
      val f = min(levels.lastIndex, i / frame)
      val db = 20f * log10(levels[f] + 1e-7f)
      val target = if (db < thresholdDb) 0.05f else 1f
      if (db < thresholdDb) closed++
      env += (target - env) * (if (target < env) 0.06f else 0.35f)
      out[i] = x[i] * env
    }
    // «closed» cuenta muestras, no tramos: antes se multiplicaba por frame y salía siempre 100 %.
    val pct = closed * 100f / x.size
    return Result(out, emptyList(), pct.coerceIn(0f, 100f))
  }

  /** Compresor de pico con detector suave; el limitador final evita saltos bruscos. */
  private fun compress(x: FloatArray, thresholdDb: Float, ratio: Float): FloatArray {
    val threshold = dbToLinear(thresholdDb)
    val r = ratio.coerceIn(1f, 8f)
    var env = 0f
    return FloatArray(x.size) { i ->
      val a = abs(x[i])
      env += (a - env) * (if (a > env) 0.2f else 0.02f)
      val gain =
        if (env > threshold) {
          val overDb = 20f * log10(env / threshold)
          (10.0.pow((-overDb / r / 20.0).toDouble())).toFloat()
        } else 1f
      x[i] * gain
    }
  }

  /** Baja las frecuencias por encima de ~5 kHz cuando hay demasiada sibilancia. */
  private fun deEss(x: FloatArray, sr: Int, strength: Float): FloatArray {
    val a = exp(-2.0 * PI * 5000.0 / sr).toFloat()
    val threshold = dbToLinear(-26f)
    var lp = 0f
    var env = 0f
    return FloatArray(x.size) { i ->
      lp = a * lp + (1f - a) * x[i]
      val high = abs(x[i] - lp)
      env += (high - env) * (if (high > env) 0.3f else 0.03f)
      val over = env / threshold
      val cut =
        if (over > 1f) {
          1f - (0.6f * strength * ((over - 1f) / over).coerceIn(0f, 1f))
        } else 1f
      x[i] * cut
    }
  }

  /** Límite suave y fundidos lineales para que no haya clics al recortar. */
  private fun limitAndFade(x: FloatArray, sr: Int, fadeMs: Int): FloatArray {
    val out = FloatArray(x.size) { i ->
      val v = tanh((x[i] * 1.1f).toDouble()).toFloat() / 1.1f
      v.coerceIn(-0.97f, 0.97f)
    }
    val fade = min(out.size / 2, (sr * fadeMs.coerceIn(0, 100) / 1000f).toInt())
    for (i in 0 until fade) {
      val g = i / fade.toFloat()
      out[i] *= g
      out[out.size - 1 - i] *= g
    }
    return out
  }
}
