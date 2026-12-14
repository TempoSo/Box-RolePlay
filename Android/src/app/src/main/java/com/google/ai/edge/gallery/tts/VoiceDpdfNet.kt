package com.google.ai.edge.gallery.tts

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File

/** Con qué se limpia la «Referencia» que se guarda y se pasa a Pocket TTS. */
enum class ReferenceDenoiser { NONE, RNNOISE, DPDFNET }

/** Por encima de este SNR (°) la toma ya es muy limpia y denoisar solo quitaría detalle de la voz. */
const val CLEAN_SNR_DB = 40f

/**
 * Decide la limpieza de la referencia. Si la toma original ya es muy limpia ([sourceSnrDb] alto),
 * no se denoisa: los denoisers (también DPDFNet) recortan algo de agudos y en una fuente sin ruido
 * solo resta fidelidad. Si no, DPDFNet manda si se pidió y funcionó; si no, RNNoise; si ninguno se
 * aplicó, la señal sale tal cual. Es lógica pura para poder probarla en JVM.
 */
fun chooseReferenceDenoiser(
  rnnoise: Boolean,
  dpdfnet: Boolean,
  preferDpdfnet: Boolean,
  sourceSnrDb: Float? = null,
): ReferenceDenoiser =
  when {
    sourceSnrDb != null && sourceSnrDb >= CLEAN_SNR_DB -> ReferenceDenoiser.NONE
    preferDpdfnet && dpdfnet -> ReferenceDenoiser.DPDFNET
    rnnoise -> ReferenceDenoiser.RNNOISE
    else -> ReferenceDenoiser.NONE
  }

/**
 * Supresión de ruido con DPDFNet (sherpa-onnx, CPU) para la muestra de voz de Voice Studio.
 *
 * Se usa reflexión, igual que [com.google.ai.edge.gallery.asr.SherpaOffline], para que la app
 * compile aunque el AAR no traiga el denoiser. El modelo `dpdfnet2_48khz_hr.onnx` va empaquetado
 * en `assets/tts/dpdfnet` (Apache-2.0, ver el LEEME de esa carpeta) y se copia a `filesDir` la
 * primera vez: no requiere red ni descarga en el teléfono.
 *
 * DPDFNet no es RNNoise: conserva mucho mejor los agudos, así que no se le aplica
 * [VoiceCleaner.restoreHighs]. Si algo falla, devuelve la señal original y la limpieza básica
 * sigue funcionando.
 */
object VoiceDpdfNet {
  private const val TAG = "AGNexoVoice"
  private const val PKG = "com.k2fsa.sherpa.onnx."
  private const val ASSET = "tts/dpdfnet/dpdfnet2_48khz_hr.onnx"
  private const val FILE_NAME = "dpdfnet2_48khz_hr.onnx"
  private const val MIN_BYTES = 1_000_000L
  private const val MODEL_RATE = 48_000

  data class Result(val samples: FloatArray, val sampleRate: Int, val applied: Boolean)

  private val libraryAvailable: Boolean by lazy {
    runCatching {
        Class.forName(PKG + "OfflineSpeechDenoiser")
        Class.forName(PKG + "OfflineSpeechDenoiserConfig")
        Class.forName(PKG + "OfflineSpeechDenoiserModelConfig")
        Class.forName(PKG + "OfflineSpeechDenoiserDpdfNetModelConfig")
        true
      }
      .getOrDefault(false)
  }

  /** true si el AAR incluye el denoiser (todas las versiones recientes de sherpa-onnx lo traen). */
  fun isLibraryAvailable(): Boolean = libraryAvailable

  fun modelFile(context: Context): File = File(File(context.filesDir, "tts/dpdfnet"), FILE_NAME)

  /** Copia el ONNX empaquetado a filesDir la primera vez. Devuelve null si no se pudo. */
  fun ensureModel(context: Context): File? {
    val dest = modelFile(context)
    if (dest.isFile && dest.length() >= MIN_BYTES) return dest
    return runCatching {
        dest.parentFile?.mkdirs()
        context.assets.open(ASSET).use { input ->
          dest.outputStream().use { output -> input.copyTo(output) }
        }
        dest.takeIf { it.isFile && it.length() >= MIN_BYTES }
      }
      .getOrNull()
  }

  fun isReady(context: Context): Boolean = libraryAvailable && ensureModel(context) != null

  /**
   * Limpia [input] con DPDFNet. El motor trabaja a 48 kHz y devuelve esa tasa; se vuelve a la de
   * entrada para que el resto del laboratorio siga a 24 kHz.
   */
  fun denoise(context: Context, input: FloatArray, sampleRate: Int, threads: Int = 2): Result {
    if (input.isEmpty()) return Result(input, sampleRate, false)
    val model = ensureModel(context) ?: return Result(input, sampleRate, false)
    val t0 = SystemClock.elapsedRealtime()
    return runCatching {
        val denoiser = create(model, threads)
        try {
          val audio = call(denoiser, "run", input, sampleRate) ?: error("sin salida")
          val samples = audio.javaClass.getMethod("getSamples").invoke(audio) as FloatArray
          val rate =
            (audio.javaClass.getMethod("getSampleRate").invoke(audio) as? Int)
              ?.takeIf { it > 0 } ?: MODEL_RATE
          val back =
            if (rate == sampleRate) samples
            else
              VoiceCleaner.resample(
                // El remuestreador es lineal: se limita antes de bajar para no introducir aliasing.
                VoiceCleaner.bandlimit(samples, rate, sampleRate * 0.45f),
                rate,
                sampleRate,
              )
          Log.i(TAG, "DPDFNet: ${input.size} → ${back.size} muestras en ${SystemClock.elapsedRealtime() - t0} ms")
          Result(back, sampleRate, true)
        } finally {
          runCatching { call(denoiser, "release") }
        }
      }
      .getOrElse { e ->
        Log.w(TAG, "DPDFNet no pudo limpiar (${e.javaClass.simpleName}: ${e.message}); se usa la señal original")
        Result(input, sampleRate, false)
      }
  }

  private fun cls(name: String): Class<*> = Class.forName(PKG + name)

  private fun newDefault(name: String): Any = cls(name).getConstructor().newInstance()

  private fun set(destino: Any, nombre: String, valor: Any?) {
    val metodo =
      destino.javaClass.methods.firstOrNull { it.name == nombre && it.parameterCount == 1 }
        ?: error("sherpa-onnx: no existe $nombre en ${destino.javaClass.simpleName}")
    metodo.invoke(destino, valor)
  }

  private fun call(destino: Any, nombre: String, vararg args: Any?): Any? {
    val metodo =
      destino.javaClass.methods.firstOrNull { it.name == nombre && it.parameterCount == args.size }
        ?: error("sherpa-onnx: no existe $nombre/${args.size} en ${destino.javaClass.simpleName}")
    return metodo.invoke(destino, *args)
  }

  private fun create(model: File, threads: Int): Any {
    val dpdfnet = newDefault("OfflineSpeechDenoiserDpdfNetModelConfig")
    set(dpdfnet, "setModel", model.path)
    // 0 = supresión completa. Un valor mayor mezcla parte del ruido para no sobre-suprimir.
    runCatching { set(dpdfnet, "setAttenuationLimitDb", 0f) }

    val modelConfig = newDefault("OfflineSpeechDenoiserModelConfig")
    set(modelConfig, "setDpdfnet", dpdfnet)
    set(modelConfig, "setNumThreads", threads)
    set(modelConfig, "setDebug", false)
    set(modelConfig, "setProvider", "cpu")

    val config = newDefault("OfflineSpeechDenoiserConfig")
    set(config, "setModel", modelConfig)

    // El constructor público es `OfflineSpeechDenoiser(assetManager: AssetManager?, config)`.
    // `newFromFile` es nativo y privado, así que se entra por el constructor con assetManager=null.
    val denoiserClass = cls("OfflineSpeechDenoiser")
    val constructor =
      denoiserClass.constructors.firstOrNull { it.parameterCount == 2 }
        ?: error("sherpa-onnx: no existe el constructor de OfflineSpeechDenoiser")
    return constructor.newInstance(null, config)
  }
}
