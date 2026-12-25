package com.google.ai.edge.gallery.asr

import android.content.Context
import com.google.ai.edge.gallery.R

import android.content.res.AssetManager
import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * Carga y uso de `OfflineRecognizer` de sherpa-onnx (modelos por turnos) mediante reflexión.
 *
 * Se usa reflexión por el mismo motivo que [SherpaStreamingDictation]: la app compila aunque el AAR
 * de sherpa-onnx no esté y, si falta, se avisa con un mensaje claro. Aquí viven la configuración
 * (transducer NeMo, `nemo_transducer`, CPU) y la decodificación de un bloque de audio; el micrófono
 * ([SherpaOfflineDictation]) y los archivos ([SherpaOfflineTranscriber]) van aparte.
 *
 * Solo se configuran con setters para no depender del orden de 25 parámetros del constructor de
 * `OfflineModelConfig`, que cambia entre versiones del AAR.
 */
internal object SherpaOffline {
  private const val TAG = "AGNexoAsr"
  private const val PKG = "com.k2fsa.sherpa.onnx."

  const val SAMPLE_RATE = 16_000

  private val libraryAvailable: Boolean by lazy {
    runCatching {
        Class.forName(PKG + "OfflineRecognizer")
        Class.forName(PKG + "OfflineTransducerModelConfig")
        Class.forName(PKG + "OfflineModelConfig")
        Class.forName(PKG + "FeatureConfig")
        true
      }
      .getOrDefault(false)
  }

  /** true si el AAR incluye el reconocedor por turnos. */
  fun isLibraryAvailable(): Boolean = libraryAvailable

  /** Hilos razonables para un encoder de 650 MB en un móvil (ni 1, que va lento, ni 8, que estorba). */
  fun defaultThreads(): Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

  private fun cls(name: String): Class<*> = Class.forName(PKG + name)

  private fun newDefault(name: String): Any = cls(name).getConstructor().newInstance()

  private fun newInstance(name: String, types: List<Class<*>>, args: List<Any?>): Any =
    cls(name).getConstructor(*types.toTypedArray()).newInstance(*args.toTypedArray())

  private fun set(destino: Any, nombre: String, valor: Any?) {
    val metodo =
      destino.javaClass.methods.firstOrNull { it.name == nombre && it.parameterCount == 1 }
        ?: error("sherpa-onnx: no existe $nombre en ${destino.javaClass.simpleName}")
    metodo.invoke(destino, valor)
  }

  private fun invocar(nombre: String, destino: Any, vararg args: Any?): Any? {
    val metodo =
      destino.javaClass.methods.firstOrNull { it.name == nombre && it.parameterCount == args.size }
        ?: error("sherpa-onnx: no existe $nombre/${args.size} en ${destino.javaClass.simpleName}")
    return metodo.invoke(destino, *args)
  }

  private fun msg(e: Throwable): String =
    e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

  /**
   * Carga el transducer desde [dir] (encoder.onnx, decoder.onnx, joiner.onnx y tokens.txt). El
   * llamante conserva el objeto devuelto y lo libera con [release] al terminar.
   */
  fun load(dir: File, threads: Int, context: Context? = null): Any {
    val encoder = File(dir, "encoder.onnx")
    val decoder = File(dir, "decoder.onnx")
    val joiner = File(dir, "joiner.onnx")
    val tokens = File(dir, "tokens.txt")
    for (f in listOf(encoder, decoder, joiner, tokens)) {
      if (!f.isFile) throw IllegalStateException(context?.getString(R.string.asr_err_missing_file, f.name) ?: "falta ${f.name}")
    }

    val t0 = SystemClock.elapsedRealtime()
    val int = Int::class.javaPrimitiveType!!
    val float = Float::class.javaPrimitiveType!!
    val text = String::class.java
    val bool = Boolean::class.javaPrimitiveType!!

    val transducer = newDefault("OfflineTransducerModelConfig")
    set(transducer, "setEncoder", encoder.path)
    set(transducer, "setDecoder", decoder.path)
    set(transducer, "setJoiner", joiner.path)

    val model = newDefault("OfflineModelConfig")
    set(model, "setTransducer", transducer)
    set(model, "setTokens", tokens.path)
    set(model, "setNumThreads", threads)
    set(model, "setDebug", false)
    set(model, "setProvider", "cpu")
    // NeMo transducer explícito: el export de Parakeet v3 marca el joiner como TDT y así sherpa no
    // tiene que adivinar la familia del modelo a partir de los metadatos.
    set(model, "setModelType", "nemo_transducer")

    val feature = newInstance("FeatureConfig", listOf(int, int, float), listOf(SAMPLE_RATE, 80, 0f))

    val config = newDefault("OfflineRecognizerConfig")
    set(config, "setFeatConfig", feature)
    set(config, "setModelConfig", model)
    set(config, "setDecodingMethod", "greedy_search")
    runCatching {
      set(config, "setHr", newDefault("HomophoneReplacerConfig"))
      set(config, "setCtcFstDecoderConfig", newDefault("OfflineCtcFstDecoderConfig"))
    }

    val reconocedor =
      newInstance(
        "OfflineRecognizer",
        listOf(AssetManager::class.java, cls("OfflineRecognizerConfig")),
        listOf(null, config),
      )
    Log.i(TAG, "Parakeet cargado en ${SystemClock.elapsedRealtime() - t0} ms (hilos=$threads)")
    return reconocedor
  }

  /** Transcribe un bloque completo de audio mono a 16 kHz. Devuelve el texto ya recortado. */
  fun transcribe(recognizer: Any, samples: FloatArray, sampleRate: Int = SAMPLE_RATE, context: Context? = null): String {
    if (samples.isEmpty()) return ""
    val stream = invocar("createStream", recognizer)!!
    try {
      invocar("acceptWaveform", stream, samples, sampleRate)
      invocar("decode", recognizer, stream)
      val resultado = invocar("getResult", recognizer, stream)!!
      val texto = resultado.javaClass.getMethod("getText").invoke(resultado) as String
      return texto.trim()
    } catch (e: Throwable) {
      throw IllegalStateException(context?.getString(R.string.asr_err_parakeet_transcribe, msg(e)) ?: "Parakeet no pudo transcribir: ${msg(e)}", e)
    } finally {
      runCatching { invocar("release", stream) }
    }
  }

  fun release(recognizer: Any) {
    runCatching { invocar("release", recognizer) }
  }
}
