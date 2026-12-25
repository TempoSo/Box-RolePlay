package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.i18n.nexoText

import android.content.res.AssetManager
import android.util.Log

/**
 * Motor de voz Pocket TTS sobre sherpa-onnx. Se usa por reflexión a propósito: así la app
 * compila aunque la librería (AAR) todavía no esté añadida, y avisa con un mensaje claro en vez
 * de romper la compilación. Nombres de clases y campos tomados de la API Kotlin de sherpa-onnx
 * (Tts.kt): OfflineTts, OfflineTtsConfig, OfflineTtsModelConfig, OfflineTtsPocketModelConfig,
 * GenerationConfig.
 */
class SherpaPocketEngine(
  private val files: PocketModelFiles,
  private val threads: Int,
  private val context: Context? = null,
) {
  private val pkg = "com.k2fsa.sherpa.onnx."
  private var tts: Any? = null

  var sampleRate: Int = 0
    private set

  companion object {
    /** true si la librería sherpa-onnx (con soporte Pocket) está dentro de la app. */
    fun isLibraryAvailable(): Boolean =
      runCatching {
          Class.forName("com.k2fsa.sherpa.onnx.OfflineTts")
          Class.forName("com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig")
          true
        }
        .getOrDefault(false)
  }

  private fun cls(name: String): Class<*> = Class.forName(pkg + name)

  private fun Any.set(property: String, value: Any?) {
    val setter = "set" + property.replaceFirstChar { it.uppercase() }
    val m = javaClass.methods.firstOrNull { it.name == setter && it.parameterCount == 1 }
      ?: error(
        nexoText(
          context,
          R.string.ttsx_err_engine_outdated,
          "sherpa-onnx: falta $setter en ${javaClass.simpleName} (¿versión de la librería antigua?)",
          "$setter en ${javaClass.simpleName}",
        )
      )
    m.invoke(this, value)
  }

  private fun Any.get(property: String): Any {
    val getter = "get" + property.replaceFirstChar { it.uppercase() }
    return javaClass.getMethod(getter).invoke(this)!!
  }

  @Synchronized
  fun load() {
    if (tts != null) return
    if (!isLibraryAvailable()) {
      error(
        nexoText(
          context,
          R.string.ttsx_err_pocket_library,
          "Falta la librería sherpa-onnx con soporte de Pocket TTS. Añade el .aar en app/libs/sherpa-onnx.aar " +
            "(ver las instrucciones de la pantalla de voz).",
        )
      )
    }
    val config = cls("OfflineTtsConfig").getDeclaredConstructor().newInstance()
    val model = config.get("model")
    val pocket = model.get("pocket")
    pocket.set("lmFlow", files.lmFlow.absolutePath)
    pocket.set("lmMain", files.lmMain.absolutePath)
    pocket.set("encoder", files.encoder.absolutePath)
    pocket.set("decoder", files.decoder.absolutePath)
    pocket.set("textConditioner", files.textConditioner.absolutePath)
    pocket.set("vocabJson", files.vocabJson.absolutePath)
    pocket.set("tokenScoresJson", files.tokenScoresJson.absolutePath)
    model.set("numThreads", threads.coerceAtLeast(1))
    model.set("provider", "cpu")
    config.set("maxNumSentences", 1)

    val ctor = cls("OfflineTts").getConstructor(AssetManager::class.java, cls("OfflineTtsConfig"))
    val engine = ctor.newInstance(null, config)
    tts = engine
    sampleRate = engine.javaClass.getMethod("sampleRate").invoke(engine) as Int
    // La caché evita recalcular el embedding de la voz en cada generación con la misma muestra.
    Log.i(
      "AGLTts",
      "Pocket configurado: hilos=${threads.coerceAtLeast(1)}, " +
        "caché de voz=${pocket.get("voiceEmbeddingCacheCapacity")}, sr=$sampleRate",
    )
  }

  /**
   * Genera la voz de [text] clonando [referenceAudio]. [onSamples] recibe trozos de audio según
   * se van generando; devuelve false para parar. Bloquea hasta terminar.
   */
  fun generate(
    text: String,
    referenceAudio: FloatArray,
    referenceSampleRate: Int,
    speed: Float,
    numSteps: Int,
    onSamples: (FloatArray) -> Boolean,
  ) {
    val engine =
      tts
        ?: error(
          nexoText(context, R.string.ttsx_err_not_loaded, "El motor de voz no está cargado")
        )
    val gen = cls("GenerationConfig").getDeclaredConstructor().newInstance()
    gen.set("speed", speed)
    gen.set("referenceAudio", referenceAudio)
    gen.set("referenceSampleRate", referenceSampleRate)
    gen.set("numSteps", numSteps)
    // Ajustes alineados con el autor del modelo (kyutai-labs/pocket-tts):
    // - temperature 0.3 (su DEFAULT_TEMPERATURE; sherpa usa 0.7 si no se pasa), menos varianza
    //   de duración y menos desvaríos.
    // - min_char_in_sentence alto: sherpa parte el texto en frases y genera cada una por separado
    //   desde el prompt de voz; con 30 por defecto, un trozo nuestro de 70 car con dos frases se
    //   convertía en dos generaciones. Así el trozo que ya troceamos va en una sola pasada.
    // - frames_after_eos: sherpa usa 3 fijos (240 ms), pero el EOS puede adelantarse 2-3 letras;
    //   Kyutai usa 5 para textos cortos (<=4 palabras) y 3 para largos. Subimos a 5/6 para que la
    //   última consonante no se corte.
    val clean = pocketFinalStop(text)
    gen.set(
      "extra",
      mapOf(
        "max_reference_audio_len" to "12",
        "temperature" to "0.3",
        "min_char_in_sentence" to "400",
        "max_char_in_sentence" to "220",
        "frames_after_eos" to pocketFramesAfterEos(clean).toString(),
      ),
    )

    val callback = ChunkCallback(onSamples)
    val method =
      engine.javaClass.methods.firstOrNull { it.name == "generateWithConfigAndCallback" && it.parameterCount == 3 }
        ?: error(
          nexoText(
            context,
            R.string.ttsx_err_engine_outdated,
            "sherpa-onnx: falta generateWithConfigAndCallback (¿versión de la librería antigua?)",
            "generateWithConfigAndCallback",
          )
        )
    method.invoke(engine, clean, gen, callback)
  }

  /**
   * BUG-026: el callback de muestras NO puede ser una lambda Kotlin. D8 la desazaúca en una
   * clase sintética (`$$ExternalSyntheticLambda0`) cuyo `invoke` es ESTÁTICO cuando no captura
   * nada, y el JNI de sherpa-onnx busca con GetMethodID un `invoke` de INSTANCIA con firma
   * `([F)Ljava/lang/Integer;` (retorn boxed): NoSuchMethodError pendiente → SIGABRT en el
   * siguiente NewFloatArray (crash 13:36/13:37 del 17/11). Una clase normal implementa
   * Function1 con un invoke de instancia y firma exacta (`Int?` = Integer).
   */
  private class ChunkCallback(
    private val onSamples: (FloatArray) -> Boolean,
  ) : Function1<FloatArray, Int?> {
    override fun invoke(samples: FloatArray): Int? = if (onSamples(samples)) 1 else 0
  }

  @Synchronized
  fun release() {
    val engine = tts ?: return
    tts = null
    runCatching { engine.javaClass.getMethod("release").invoke(engine) }
  }
}

/**
 * Pocket TTS espera una frase cerrada: mayúscula inicial y punto final. sherpa añade el punto si el
 * texto acaba en letra o número y pasa a mayúscula el primer punto de código, pero:
 *  - si el trozo acaba en coma, punto y coma, dos puntos o guion lo deja tal cual, y su propio
 *    código avisa: sin punto final el modelo «se salta la primera palabra o repite»;
 *  - si empieza por «¿», «¡» u otro signo, ese primer signo no es una letra y la frase se queda
 *    con la inicial minúscula (también provoca saltos).
 * Se cierran ambas cosas antes de entregar el texto al motor.
 */
internal fun pocketFinalStop(text: String): String {
  // El tokenizador/config de español de Kyutai (pocket_tts/config/spanish.yaml) quita «¡» y «¿»
  // con replace_characters; el modelo no los espera y pueden afectar al arranque de la frase.
  var t =
    text
      .replace("¡", "")
      .replace("¿", "")
      .replace(Regex("\\s*[–—]\\s*"), ", ")
      .replace(Regex("\\s+"), " ")
      .trim()
  if (t.isEmpty()) return t
  val last = t.last()
  if (last == ',' || last == ';' || last == ':' || last == '–' || last == '—' || last == '-') {
    t = t.dropLast(1).trimEnd() + "."
  }
  // sherpa solo pasa a mayúscula el primer punto de código; si quedara algún signo delante o
  // llegara una frase en minúscula, se pone la primera letra en mayúscula.
  val i = t.indexOfFirst { it.isLetter() }
  if (i >= 0 && t[i].isLowerCase()) {
    t = t.substring(0, i) + t[i].uppercaseChar() + t.substring(i + 1)
  }
  return t
}

/**
 * Frames (80 ms cada uno) que se siguen generando tras detectar EOS. Sherpa deja 3 fijos; Kyutai
 * usa 5 para frases de hasta 4 palabras y 3 para el resto. El EOS del modelo puede cruzar el
 * umbral unas décimas antes del final real, así que 5/6 evita que se corte la última consonante.
 */
internal fun pocketFramesAfterEos(cleanText: String): Int {
  val words = Regex("\\S+").findAll(cleanText).count()
  return if (words <= 4) 6 else 5
}
