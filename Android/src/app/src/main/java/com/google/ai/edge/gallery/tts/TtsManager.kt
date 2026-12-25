package com.google.ai.edge.gallery.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.asr.VoiceLatency
import com.google.ai.edge.gallery.data.characters.SpeechStreamer
import com.google.ai.edge.gallery.data.characters.SpeechText
import com.google.ai.edge.gallery.data.characters.TtsSettingsStore
import com.google.ai.edge.gallery.data.characters.autoTtsThreads
import com.google.ai.edge.gallery.data.characters.WavReader
import com.jegly.offlineLLM.smollm.SmolLM
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Lee en voz alta los mensajes de roleplay con el modelo de voz activo (Pocket, Kokoro o Supertonic).
 * Dos hilos: uno sintetiza frases y las deja en una cola, y otro las escribe en el AudioTrack. Así el
 * motor va por delante mientras suena lo anterior (lookahead) y los huecos entre frases dejan de
 * depender de si cada trozo tarda más o menos que su propio audio. Un nuevo mensaje corta el anterior.
 */
object TtsManager {
  private const val TAG = "AGLTts"
  private val executor = Executors.newSingleThreadExecutor()

  /** Hilo del reproductor: escribe en el AudioTrack lo que el sintetizador ya dejó en la cola. */
  private val player = Executors.newSingleThreadExecutor()

  /** Bloque vacío que marca el fin de la síntesis para el reproductor. */
  private val END_BLOCK = FloatArray(0)

  private val generation = AtomicInteger(0)
  private val main = Handler(Looper.getMainLooper())

  private val _speaking = MutableStateFlow(false)
  val speaking: StateFlow<Boolean> = _speaking

  /**
   * Nivel (0..1) del audio TTS que se está reproduciendo en este momento. Alimenta el visualizador
   * de llamada para que reaccione a la voz real del personaje. Se calcula por ventanas de 40 ms
   * sobre las  muestras PCM que se escriben en AudioTrack (sin FFT ni coste apreciable).
   */
  private val _level = MutableStateFlow(0f)
  val level: StateFlow<Float> = _level

  /** Último audio generado íntegramente como WAV PCM16, para poder exportarlo desde «Texto a voz». */
  private val _lastWav = MutableStateFlow<ByteArray?>(null)
  val lastWav: StateFlow<ByteArray?> = _lastWav

  /** Contexto de la app, para la lectura automática desde el ViewModel (que no tiene Context). */
  @Volatile var appContext: Context? = null

  /** Modo conversación (pro): lee siempre, aunque la lectura automática esté apagada. */
  @Volatile var voiceMode: Boolean = false
    private set

  /**
   * Modo llamada (pro): la pantalla de conversación está abierta, aunque el usuario silencie la
   * voz. Mantiene el prompt de llamada y los guardarraíles activos aunque [voiceMode] esté en false.
   */
  @Volatile var callMode: Boolean = false
    private set

  fun setCallMode(on: Boolean) {
    callMode = on
  }

  /**
   * Activa o desactiva el modo conversación. Mientras está activo el motor no se descarga por
   * inactividad (la llamada sigue «caliente»); al salir se libera a los 2 min como siempre.
   */
  fun setVoiceMode(on: Boolean) {
    voiceMode = on
    main.removeCallbacks(releaseTask)
    if (!on) main.postDelayed(releaseTask, IDLE_RELEASE_MS)
  }

  /** Lee la respuesta si la lectura automática está activada (llamado al terminar de generar). */
  fun autoSpeak(message: String) {
    val ctx = appContext ?: return
    if (voiceMode || TtsSettingsStore(ctx).autoRead()) speak(ctx, message)
  }

  /** Personaje del chat abierto (para elegir su voz). */
  @Volatile var currentCharacterId: String = ""

  @Volatile private var engine: SherpaPocketEngine? = null
  @Volatile private var kokoroEngine: SherpaKokoroEngine? = null
  @Volatile private var supertonicEngine: SherpaSupertonicEngine? = null
  @Volatile private var mediaPipeEngine: MediaPipePocketEngine? = null
  @Volatile private var engineKey: String = ""
  @Volatile private var track: AudioTrack? = null

  private const val IDLE_RELEASE_MS = 2L * 60 * 1000
  private val releaseTask = Runnable { release() }
  @Volatile private var focusRequest: AudioFocusRequest? = null

  private fun requestFocus(app: Context) {
    runCatching {
      val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
      val req =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          // Si entra una llamada u otra app con prioridad, la voz se calla.
          .setOnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop()
          }
          .build()
      am.requestAudioFocus(req)
      focusRequest = req
    }
  }

  private fun abandonFocus() {
    val app = appContext ?: return
    runCatching {
      focusRequest?.let { (app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(it) }
      focusRequest = null
    }
  }

  private fun stopPlayback() {
    generation.incrementAndGet()
    // Si MediaPipe está sintetizando una frase (synthesize() bloquea hasta el final), cancelarla
    // ya: si no, el siguiente turno se queda esperando en el executor hasta 20 s o más.
    runCatching { mediaPipeEngine?.cancel() }
    runCatching { track?.pause(); track?.flush() }
    _speaking.value = false
    _level.value = 0f
    abandonFocus()
  }

  fun stop() {
    stopPlayback()
    // El motor ocupa RAM: se libera solo tras 2 min sin hablar (nunca en mitad de una llamada).
    main.removeCallbacks(releaseTask)
    if (!voiceMode) main.postDelayed(releaseTask, IDLE_RELEASE_MS)
  }

  /** Libera el motor (RAM) cuando no se necesita. */
  fun release() {
    main.removeCallbacks(releaseTask)
    stopPlayback()
    executor.execute {
      engine?.release()
      engine = null
      kokoroEngine?.release()
      kokoroEngine = null
      supertonicEngine?.release()
      supertonicEngine = null
      mediaPipeEngine?.release()
      mediaPipeEngine = null
      engineKey = ""
    }
  }

  fun isModelReady(context: Context): Boolean {
    if (TtsModels.active(context)?.complete == true) return true
    // El personaje abierto puede tener su propio modelo TTS aunque el global no esté listo.
    val characterModel = TtsSettingsStore(context).characterVoiceModelId(currentCharacterId)
    if (!characterModel.isNullOrBlank()) {
      return TtsModels.list(context).any { it.id == characterModel && it.complete }
    }
    return false
  }

  private fun toast(context: Context, msg: String) {
    main.post { Toast.makeText(context.applicationContext, msg, Toast.LENGTH_LONG).show() }
  }

  private fun toast(context: Context, @StringRes resId: Int, vararg args: Any) {
    toast(context, context.getString(resId, *args))
  }

  private class Inputs(
    val type: TtsModelType,
    /** Muestra .wav (Pocket), «kokoro:N», «supertonic:N» o «mediapipe:<id>»; null = automática. */
    val voiceRef: String?,
    val pocketFiles: PocketModelFiles?,
    val kokoroFiles: KokoroModelFiles?,
    val supertonicFiles: SupertonicModelFiles? = null,
    val lang: String = "en",
    val mediaPipeModel: File? = null,
    val mediaPipeVoice: String = "lola",
    val mediaPipeLocale: String = "es-ES",
  )

  /** Voz concreta para una prueba (biblioteca de voces); solo vale durante la llamada a [speakAs]. */
  @Volatile private var voiceOverride: String? = null

  /** Modelo de voz concreto para una prueba o vista previa; null = el del personaje o el global. */
  @Volatile private var modelOverrideId: String? = null

  /**
   * Lee [message] con la voz [voiceRef] en vez de la del personaje o la predeterminada.
   * Si [modelId] no es null, usa ese modelo TTS solo para esta lectura sin cambiar el global.
   */
  fun speakAs(context: Context, message: String, voiceRef: String, modelId: String? = null) {
    voiceOverride = voiceRef
    modelOverrideId = modelId
    try {
      speak(context, message)
    } finally {
      voiceOverride = null
      modelOverrideId = null
    }
  }

  /** Comprueba voz y modelo; si falta algo avisa con un mensaje y devuelve null. */
  private fun resolveInputs(app: Context, settings: TtsSettingsStore): Inputs? {
    val active = TtsModels.active(app)
    val overrideModel =
      modelOverrideId?.let { wanted ->
        TtsModels.list(app).firstOrNull { it.id == wanted && it.complete }
          ?: run {
            toast(app, R.string.ttsx_toast_model_unavailable)
            return null
          }
      }
    val characterModel =
      if (voiceOverride == null) {
        settings.characterVoiceModelId(currentCharacterId)?.let { wanted ->
          TtsModels.list(app).firstOrNull { it.id == wanted && it.complete }
            ?: run {
              Log.w(TAG, "El modelo de voz del personaje '$wanted' no está instalado; se usa el global")
              null
            }
        }
      } else null
    val model = overrideModel ?: characterModel ?: active
    if (model == null || !model.complete) {
      toast(app, R.string.ttsx_toast_no_model)
      return null
    }
    // Una prueba explícita no puede usar una voz de otro motor: antes se reproducía en silencio
    // la voz por defecto del motor y parecía que la elegida fallaba.
    voiceOverride?.let { override ->
      val overrideType = TtsVoiceRef.typeOf(override)
      if (overrideType != model.type) {
        val engine = overrideType?.label ?: app.getString(R.string.ttsx_engine_other)
        val compatible = overrideType?.label ?: app.getString(R.string.ttsx_engine_compatible)
        toast(
          app,
          R.string.ttsx_toast_voice_engine_mismatch,
          engine,
          model.type.label,
          compatible,
        )
        return null
      }
    }
    val characterVoice = if (voiceOverride == null) settings.characterVoicePath(currentCharacterId) else null
    val candidates = listOf(voiceOverride, characterVoice, settings.defaultVoicePath())
    when (model.type) {
      TtsModelType.SUPERTONIC -> {
        val files = SupertonicModelFiles.resolve(model.dir)
        if (files == null) {
          toast(app, R.string.ttsx_toast_supertonic_incomplete)
          return null
        }
        val ref = candidates.firstOrNull { TtsVoiceRef.isSupertonic(it) || TtsVoiceRef.isSupertonicFile(it) }
        val estiloPropio =
          TtsVoiceRef.supertonicFilePath(ref)?.let { File(it) }?.takeIf { it.isFile }
        val sid = if (estiloPropio != null) 0 else TtsVoiceRef.supertonicSid(ref) ?: settings.supertonicDefaultSid()
        // Si es un estilo importado con etiqueta de idioma, se respeta; si no, el idioma global.
        val styleLang =
          estiloPropio?.let { f ->
            val styleRef = TtsVoiceRef.supertonicFile(f.absolutePath)
            VoiceStore(app).all().firstOrNull { it.ref == styleRef }?.language?.takeIf { it.isNotBlank() }
          }
        val lang = TtsVoiceRef.supertonicLang(ref) ?: styleLang ?: settings.supertonicLang()
        val styleFiles = if (estiloPropio != null) files.copy(voiceStyle = estiloPropio) else files
        val outRef =
          if (estiloPropio != null) TtsVoiceRef.supertonicFile(estiloPropio.absolutePath)
          else TtsVoiceRef.supertonic(sid, lang)
        return Inputs(TtsModelType.SUPERTONIC, outRef, null, null, styleFiles, lang)
      }
      TtsModelType.KOKORO -> {
        val files = KokoroModelFiles.resolve(model.dir)
        if (files == null) {
          toast(app, R.string.ttsx_toast_kokoro_incomplete)
          return null
        }
        // Voz Kokoro propia (mezcla de voces existentes): kokoro_file:<lang>|<ruta>.
        val custom =
          candidates.firstOrNull {
            TtsVoiceRef.isKokoroFile(it) &&
              TtsVoiceRef.kokoroFilePath(it)?.let(::File)?.isFile == true
          }
        if (custom != null) {
          return Inputs(
            TtsModelType.KOKORO,
            custom,
            null,
            files,
            lang = TtsVoiceRef.kokoroFileLang(custom).orEmpty(),
          )
        }
        val ref =
          candidates.firstOrNull { TtsVoiceRef.isKokoro(it) }
            ?: settings.kokoroDefaultSid().takeIf { it >= 0 }?.let { TtsVoiceRef.kokoro(it) }
        return Inputs(TtsModelType.KOKORO, ref, null, files)
      }
      TtsModelType.MEDIAPIPE -> {
        val mediaPipeModel = MediaPipePocketModelFiles.modelFile(model.dir)
        if (mediaPipeModel == null) {
          toast(app, R.string.ttsx_toast_mediapipe_incomplete)
          return null
        }
        val requested =
          candidates.firstOrNull { TtsVoiceRef.isMediaPipe(it) }?.let { TtsVoiceRef.mediapipeId(it) }
            ?: settings.mediaPipeVoice()
        // Un mismo id puede no existir en todos los bundles (p. ej. lola no está en el de inglés o
        // alba no está en el español): si no está en este modelo se usa su voz por defecto.
        val voice = MediaPipePocketModelFiles.resolve(model.dir, requested)
        if (!voice.id.equals(requested, ignoreCase = true)) {
          Log.i(TAG, "Voz MediaPipe '$requested' no está en ${mediaPipeModel.name}; se usa '${voice.id}' (${voice.locale})")
        }
        val ref = TtsVoiceRef.mediapipe(voice.id)
        return Inputs(
          TtsModelType.MEDIAPIPE,
          ref,
          null,
          null,
          mediaPipeModel = mediaPipeModel,
          mediaPipeVoice = voice.id,
          mediaPipeLocale = voice.locale,
        )
      }
      else -> {
        val voicePath = candidates.firstOrNull { TtsVoiceRef.typeOf(it) == TtsModelType.POCKET }
        if (voicePath == null) {
          toast(app, R.string.ttsx_toast_pocket_no_sample)
          return null
        }
        val files = PocketModelFiles.resolve(model.dir)
        if (files == null) {
          toast(app, R.string.ttsx_toast_pocket_incomplete)
          return null
        }
        return Inputs(TtsModelType.POCKET, voicePath, files, null)
      }
    }
  }

  /** Fin de la cola de frases. */
  private const val END = "\u0000END"

  /** Tope del WAV guardado para exportar: más de 3 min no cabe en RAM (y no se exporta). */
  private const val CAPTURE_SECONDS = 180

  /** Muestras fuera de [-MAX_SAMPLE, MAX_SAMPLE] se recortan antes de AudioTrack. */
  private const val MAX_SAMPLE = 0.98f

  /** Pocket: espera mínima de audio antes de arrancar (una frase corta no suena sola y con hueco). */
  private const val POCKET_PRE_ROLL_MS = 1500

  /**
   * Supertonic no streamea dentro de un trozo (`bloques=1`): si el primer trozo dura menos que
   * este colchón (p. ej. «¡Claro que sí!», 1,2 s), se espera al siguiente para no arrancar y
   * quedarse en silencio mientras se sintetiza la frase siguiente. Subido a 2,4 s tras ver en
   * dispositivo un primer trozo de 2,0 s seguido de uno de 4,1 s de síntesis: el audio se quedaba
   * sin colchón y el reproductor pausaba a mitad. Es preferible empezar un poco más tarde y
   * encadenar las frases sin huecos.
   */
  private const val SUPERTONIC_PRE_ROLL_MS = 2400

  /** Kokoro: mismo colchón de arranque que MediaPipe para no quedarse sin audio entre frases. */
  private const val KOKORO_PRE_ROLL_MS = 1500

  /**
   * Todos los motores usan el colchón adaptativo de [PreRollPolicy]: arrancan con una frase si su
   * audio ya cubre el tiempo estimado de sintetizar la siguiente, y esperan a la segunda (tope
   * [PreRollPolicy.MAX_CHUNKS]) cuando el motor es lento. El mínimo de audio de cada motor evita
   * que una frase muy corta arranque sola y deje un hueco.
   */
  private const val MEDIAPIPE_PRE_ROLL_MS = 1500

  /** Pocket: por encima de esto se considera bucle/repetição del modelo y se reintenta partido. */
  private const val POCKET_MAX_MS_PER_CHAR = 125.0

  /** Al pausar por colchón bajo se deja margen para que la pausa llegue antes del underrun. */
  private const val PAUSE_BUFFER_MS = 400

  /**
   * Al reanudar tras una pausa por falta de datos, espera a tener colchón suficiente para no
   * volver a quedarse sin audio a los pocos milisegundos (antes 600 ms: con frases largas el
   * motor necesita más ventaja).
   */
  private const val RESUME_BUFFER_MS = 1500

  /** Lee [message] con la voz del personaje actual (o la predeterminada). */
  fun speak(context: Context, message: String) {
    speakInternal(context, message, speakMarkdownMarks = false)
  }

  /**
   * Lectura de la mini app «Texto a voz»: conserva las menciones sueltas de Markdown (`**`, `##`…)
   * como palabras, mientras que la lectura del chat y el modo llamada las siguen limpiando.
   */
  fun speakDocument(context: Context, message: String) {
    speakInternal(context, message, speakMarkdownMarks = true)
  }

  private fun speakInternal(context: Context, message: String, speakMarkdownMarks: Boolean) {
    val app = context.applicationContext
    val settings = TtsSettingsStore(app)
    val text = SpeechText.extract(message, settings.scope(), speakMarkdownMarks)
    val chunks = SpeechText.chunks(text)
    if (chunks.isEmpty()) {
      toast(app, R.string.ttsx_toast_no_text)
      return
    }
    val inputs = resolveInputs(app, settings) ?: return
    val queue = LinkedBlockingQueue<String>()
    SpeechText.mergeTiny(chunks).forEach { queue.put(it) }
    queue.put(END)
    launchJob(app, settings, inputs, queue)
  }

  // --- Voz en vivo: empieza a hablar con la primera frase completa mientras el modelo sigue escribiendo.
  private class Live(val queue: LinkedBlockingQueue<String>, val streamer: SpeechStreamer) {
    /** false cuando el productor ya terminó (timeout o error): lo que llegue después no se lee. */
    @Volatile var running = true

    /** Última vez que llegó texto del modelo, aunque no produjera un trozo (p. ej. un pensamiento). */
    @Volatile var lastFeedAt = System.currentTimeMillis()

    /** Último aviso de texto retenido, para no repetirlo en cada token. */
    var lastWarnAt = 0L
  }
  @Volatile private var live: Live? = null

  /** Si el modelo deja de enviar texto: antes 120 s, demasiado poco con respuestas que piensan. */
  private const val LIVE_IDLE_MS = 5L * 60 * 1000

  /** Interruptor "hablar mientras se genera" (la lectura automática debe estar activa). */
  fun liveEnabled(): Boolean {
    val ctx = appContext ?: return false
    val st = TtsSettingsStore(ctx)
    return (voiceMode || st.autoRead()) && (voiceMode || st.streamWhileGenerating())
  }

  /** Empieza una lectura en vivo; devuelve false si no está activada o falta voz/modelo. */
  fun liveBegin(): Boolean {
    live = null
    if (!liveEnabled()) return false
    val app = appContext ?: return false
    val settings = TtsSettingsStore(app)
    val inputs = resolveInputs(app, settings) ?: return false
    val l =
      Live(
        LinkedBlockingQueue(),
        SpeechStreamer(
          settings.scope(),
          liveWindowFor(inputs.type),
          // Todos los motores reciben frases enteras (hasta el punto) en vez de trozos cortados
          // por coma o cláusula: así cada motor mantiene la entonación de la frase completa y se
          // evita el tartamudeo entre cláusulas (Kokoro incluido, que antes cortaba cada 80 car).
          sentenceOnly = true,
          // Todos pagan relleno fijo por un «Sí.» o «¡Hola!» suelto: si el primer trozo es
          // minúsculo se espera a la frase siguiente y se leen juntos.
          holdTinyFirst = true,
        ),
      )
    live = l
    launchJob(app, settings, inputs, l.queue)
    return true
  }

  /** [fullText]: todo lo generado hasta ahora. */
  fun liveFeed(fullText: String) {
    val l = live ?: return
    l.lastFeedAt = System.currentTimeMillis()
    l.streamer.push(fullText).forEach { l.queue.put(it) }
    // Si el texto crece y no sale nada, algo lo está reteniendo (narración con «solo diálogo»,
    // formato…). Se apunta cada 30 s para poder verlo en el log en vez de sufrirlo en silencio.
    val pendientes = l.streamer.pending(fullText)
    val ahora = System.currentTimeMillis()
    if (pendientes > 300 && ahora - l.lastWarnAt > 30_000) {
      l.lastWarnAt = ahora
      Log.i(TAG, "Voz en vivo: $pendientes caracteres retenidos sin poder decirse")
    }
  }

  /**
   * Termina la lectura en vivo con el texto final. Si el productor ya se había cerrado (una pausa
   * larga del modelo lo dejó sin texto), el resto se lee en un trabajo nuevo en vez de perderse:
   * antes la respuesta se quedaba muda a mitad y el texto seguía apareciendo en el chat.
   */
  fun liveEnd(fullText: String) {
    val l = live ?: return
    live = null
    val rest = l.streamer.finish(fullText)
    if (l.running) {
      rest.forEach { l.queue.put(it) }
      l.queue.put(END)
      return
    }
    val app = appContext ?: return
    if (rest.isEmpty()) return
    Log.w(TAG, "Voz en vivo: el lector se cerró antes que el texto; se dicen ${rest.size} trozos al final")
    val inputs = resolveInputs(app, TtsSettingsStore(app)) ?: return
    val q = LinkedBlockingQueue<String>()
    rest.forEach { q.put(it) }
    q.put(END)
    launchJob(app, TtsSettingsStore(app), inputs, q)
  }

  /**
   * Cancela la lectura en vivo (p. ej. el usuario detuvo la respuesta). No basta con cerrar la
   * cola: el texto ya encolado se seguiría leyendo y el audio ya escrito seguiría sonando. Se
   * vacía la cola y se corta también el trabajo en curso.
   */
  fun liveCancel() {
    val l = live
    live = null
    l?.queue?.clear()
    stop()
  }


  /** Motor listo (cargado o reutilizado) y función que sintetiza un trozo con unos pasos dados. */
  private class Ready(
    val sampleRate: Int,
    val generate: (String, Int, (FloatArray) -> Boolean) -> Unit,
  )

  /**
   * Hilos del motor de voz: el valor fijado a mano (1-8) o, en automático (0), la mitad de los
   * núcleos de rendimiento del chip con tope de 3 (ver [autoTtsThreads]).
   */
  private fun ttsEngineThreads(settings: TtsSettingsStore): Int =
    settings.ttsThreads().let { if (it > 0) it else autoTtsThreads(SmolLM.performanceCoreCount()) }

  /**
   * Ventana de trozo en vivo según el motor. Todos usan frases completas (`sentenceOnly`, hasta
   * 220): es lo más natural y evita el tartamudeo de cortar cada cláusula en una síntesis aparte;
   * en llamada se prioriza naturalidad sobre arrancar antes (la velocidad ya está estabilizada).
   */
  private fun liveWindowFor(type: TtsModelType): Int =
    when (type) {
      TtsModelType.POCKET -> 220
      TtsModelType.KOKORO -> 220
      TtsModelType.SUPERTONIC -> 220
      TtsModelType.MEDIAPIPE -> 220
    }

  /** Pasos del motor activo: Pocket y Supertonic usan escalas distintas; Kokoro y MediaPipe no. */
  private fun stepsFor(settings: TtsSettingsStore, type: TtsModelType): Int =
    when (type) {
      TtsModelType.SUPERTONIC -> settings.supertonicSteps()
      TtsModelType.MEDIAPIPE -> 0
      else -> settings.numSteps()
    }

  /**
   * Prepara el motor del modelo activo. Reutiliza el que ya esté cargado con la misma clave y
   * libera los otros dos: solo un motor de voz en memoria.
   */
  private fun engineFor(
    app: Context,
    inputs: Inputs,
    speed: Float,
    engineThreads: Int,
  ): Ready {
    return if (inputs.type == TtsModelType.KOKORO) {
      val kf = inputs.kokoroFiles!!
      val baseVoices = kf.voices
      val baseCount = KokoroModelFiles.estimatedVoices(baseVoices.parentFile!!)
      // Si hay mezclas Kokoro propias en la biblioteca, el motor usa un voices.bin derivado:
      // voces oficiales del modelo + vectores mezclados al final. El original no se toca.
      val merged =
        runCatching {
          KokoroCustomVoices.ensureMerged(
            app,
            TtsModels.activeId(app),
            baseVoices,
          )
        }.getOrNull()
      val voicesFile = merged?.file ?: baseVoices
      val customFile = TtsVoiceRef.kokoroFilePath(inputs.voiceRef)?.let(::File)
      val customIndex =
        if (customFile != null) {
          merged?.customFiles?.indexOfFirst { it.absolutePath == customFile.absolutePath } ?: -1
        } else -1
      val customLang = TtsVoiceRef.kokoroFileLang(inputs.voiceRef)
      val useCustom = customIndex >= 0 && customLang != null
      val sid =
        if (useCustom) baseCount + customIndex
        else TtsVoiceRef.kokoroSid(inputs.voiceRef) ?: KokoroVoices.defaultSid(baseCount)
      val langCode =
        if (useCustom) customLang!!
        else KokoroVoices.byIndex(sid)?.langCode.orEmpty()
      val lang = KokoroVoices.engineLangForCode(langCode)
      val chinese = langCode == "zh"
      if (useCustom && customFile != null && !customFile.isFile) {
        Log.w(TAG, "Mezcla Kokoro no encontrada: ${customFile.absolutePath}; se usa la voz por defecto")
      }
      // El diccionario IPA va en assets; se lee una sola vez, antes de generar el primer trozo.
      if (lang == "es") KokoroPhonemizer.initialize(app)
      val key =
        "kokoro|${kf.model.absolutePath}|${voicesFile.absolutePath}|${voicesFile.length()}|" +
          "${voicesFile.lastModified()}|$lang|$chinese|t$engineThreads"
      val existing = kokoroEngine
      val eng: SherpaKokoroEngine =
        if (existing != null && engineKey == key) existing
        else {
          engine?.release(); engine = null
          mediaPipeEngine?.release(); mediaPipeEngine = null
          supertonicEngine?.release(); supertonicEngine = null
          existing?.release()
          val engineFiles = if (voicesFile == baseVoices) kf else kf.copy(voices = voicesFile)
          SherpaKokoroEngine(engineFiles, engineThreads, lang, chinese, context = app).also {
            val t0 = System.currentTimeMillis()
            it.load()
            Log.i(TAG, "Kokoro cargado en ${System.currentTimeMillis() - t0} ms")
            kokoroEngine = it
            engineKey = key
          }
        }
      if (useCustom) {
        Log.i(TAG, "Kokoro: usando mezcla personalizada (sid=$sid, lang=$langCode)")
      }
      Ready(eng.sampleRate) { chunk, _, cb -> eng.generate(chunk, sid, speed, cb) }
    } else if (inputs.type == TtsModelType.MEDIAPIPE) {
      val model = inputs.mediaPipeModel!!
      val key = "mediapipe|${model.absolutePath}|$speed|t$engineThreads"
      val existing = mediaPipeEngine
      val eng: MediaPipePocketEngine =
        if (existing != null && engineKey == key) existing
        else {
          // Solo un motor en memoria: cambiar de familia libera los otros.
          engine?.release(); engine = null
          kokoroEngine?.release(); kokoroEngine = null
          supertonicEngine?.release(); supertonicEngine = null
          existing?.release()
          // La voz/locale por defecto del motor es la del modelo (lola en español, alba en inglés,
          // estelle en francés…), no un «lola» fijo que no existe en los demás bundles.
          val default = MediaPipePocketModelFiles.defaultVoiceFor(model)
          MediaPipePocketEngine(
            app,
            model,
            defaultVoiceId = default.id,
            defaultLocale = default.locale,
            speakingRate = speed,
            threads = engineThreads,
          ).also {
            val t0 = System.currentTimeMillis()
            it.load()
            Log.i(TAG, "Pocket MediaPipe cargado en ${System.currentTimeMillis() - t0} ms")
            mediaPipeEngine = it
            engineKey = key
          }
        }
      val voiceId = inputs.mediaPipeVoice
      val locale = inputs.mediaPipeLocale
      Ready(eng.sampleRate) { chunk, _, cb -> eng.generate(chunk, voiceId, locale, speed, cb) }
    } else if (inputs.type == TtsModelType.SUPERTONIC) {
      val sf = inputs.supertonicFiles!!
      val sid = TtsVoiceRef.supertonicSid(inputs.voiceRef) ?: 0
      val lang = inputs.lang
      val key = "supertonic|${sf.ttsJson.absolutePath}|${sf.voiceStyle.absolutePath}|$lang|t$engineThreads"
      val existing = supertonicEngine
      val eng: SherpaSupertonicEngine =
        if (existing != null && engineKey == key) existing
        else {
          // Solo un motor en memoria: cambiar de familia libera los otros dos.
          engine?.release(); engine = null
          kokoroEngine?.release(); kokoroEngine = null
          mediaPipeEngine?.release(); mediaPipeEngine = null
          existing?.release()
          SherpaSupertonicEngine(sf, engineThreads, context = app).also {
            val t0 = System.currentTimeMillis()
            it.load()
            Log.i(TAG, "Supertonic cargado en ${System.currentTimeMillis() - t0} ms")
            supertonicEngine = it
            engineKey = key
          }
        }
      // Pasos de Supertonic: 6 por defecto (validado para conversación); 5-12 en Ajustes de voz.
      Ready(eng.sampleRate) { chunk, chunkSteps, cb -> eng.generate(chunk, sid, speed, chunkSteps, lang, cb) }
    } else {
      val pf = inputs.pocketFiles!!
      val wav =
        WavReader.parse(File(inputs.voiceRef!!).readBytes())
          ?: error(
            com.google.ai.edge.gallery.i18n.nexoText(
              app, R.string.ttsx_err_wav_invalid, "La muestra de voz no es un WAV válido"
            )
          )
      val key = "pocket|" + pf.lmMain.absolutePath + "|t$engineThreads"
      val existing = engine
      val eng: SherpaPocketEngine =
        if (existing != null && engineKey == key) existing
        else {
          kokoroEngine?.release(); kokoroEngine = null
          supertonicEngine?.release(); supertonicEngine = null
          mediaPipeEngine?.release(); mediaPipeEngine = null
          existing?.release()
          SherpaPocketEngine(pf, engineThreads, context = app).also {
            val t0 = System.currentTimeMillis()
            it.load()
            Log.i(TAG, "Pocket TTS cargado en ${System.currentTimeMillis() - t0} ms (sr=${it.sampleRate}, hilos=$engineThreads)")
            engine = it
            engineKey = key
          }
        }
      Ready(eng.sampleRate) { chunk, chunkSteps, cb ->
        eng.generate(chunk, wav.samples, wav.sampleRate, speed, chunkSteps, cb)
      }
    }
  }

  /**
   * Carga el motor de voz en segundo plano con la voz actual, sin generar audio: el primer mensaje
   * del modo llamada ya no paga la carga (0,5-3 s según modelo). Se llama al abrir el modo pro.
   */
  fun precalentar(context: Context) {
    val app = context.applicationContext
    appContext = app
    if (!isModelReady(app)) return
    // Con una lectura en marcha no se toca el motor: `engineFor` podría liberar el que está
    // sintetizando. La precarga solo tiene sentido antes del primer turno.
    if (_speaking.value) return
    val settings = TtsSettingsStore(app)
    executor.execute {
      // Los hilos propios de ONNX Runtime (Supertonic/Pocket) heredan el nice del hilo que crea
      // la sesión. Si la sesión se precarga aquí sin subir la prioridad, esos hilos compiten de
      // igual a igual con el LLM y Supertonic baja de ~0,8× a ~1,1× de RTF. En `launchJob` ya se
      // pone AUDIO antes de crear el motor; esto cubre la carga por `precalentar()`.
      Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
      val inputs = resolveInputs(app, settings) ?: return@execute
      runCatching {
        val threads = ttsEngineThreads(settings)
        val t0 = System.currentTimeMillis()
        engineFor(app, inputs, settings.speed(), threads)
        Log.i(TAG, "Motor de voz precargado en ${System.currentTimeMillis() - t0} ms")
        main.removeCallbacks(releaseTask)
        if (!voiceMode) main.postDelayed(releaseTask, IDLE_RELEASE_MS)
      }.onFailure { Log.w(TAG, "No se pudo precargar la voz: ${it.message}") }
    }
  }

  private fun launchJob(app: Context, settings: TtsSettingsStore, inputs: Inputs, queue: LinkedBlockingQueue<String>) {
    // Un solo consumidor de audio: antes de abrir el turno nuevo se pausa y vacía la pista anterior.
    // Así ni un cambio de turno ni una lectura lanzada desde otro botón pueden solaparse.
    stopPlayback()
    val myGen = generation.incrementAndGet()
    _lastWav.value = null // una lectura nueva invalida el WAV de la anterior
    live?.takeIf { it.queue !== queue }?.let { live = null }
    main.removeCallbacks(releaseTask)
    appContext = app
    requestFocus(app)
    _speaking.value = true
    val speed = settings.speed()
    val steps = stepsFor(settings, inputs.type)
    val engineThreads = ttsEngineThreads(settings)
    val sinPasos = inputs.type == TtsModelType.KOKORO || inputs.type == TtsModelType.MEDIAPIPE
    val stepsText = if (sinPasos) "" else "pasos=$steps "
    val isPocket = inputs.type == TtsModelType.POCKET
    val stats = JobStats()
    Log.i(
      TAG,
      "Turno de voz: ${inputs.type.label}, " +
        (if (sinPasos) "sin pasos" else "pasos=$steps") +
        ", hilos=$engineThreads, velocidad=$speed" + if (live != null) ", en vivo" else "",
    )
    executor.execute {
      var playerStarted = false
      try {
        if (generation.get() != myGen) return@execute
        // La síntesis compite con el LLM por los mismos núcleos. Con prioridad de audio gana el
        // turno de CPU cuando hace falta: es lo que evita los picos de 2-4× de un trozo suelto.
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val ready = engineFor(app, inputs, speed, engineThreads)
        val sr = ready.sampleRate
        val genChunk = ready.generate

        // Cola de audio ya sintetizado que el reproductor va escribiendo al ritmo real. Es lo que
        // permite ir por delante: mientras suena un trozo, el motor fabrica el siguiente.
        val blocks = LinkedBlockingQueue<FloatArray>()
        val queued = AtomicLong(0)
        val bufferedMs = AtomicLong(0)
        val failed = AtomicBoolean(false)
        val producerDone = AtomicBoolean(false)
        // Mínimo de audio por motor; el resto lo decide PreRollPolicy según el tiempo real de
        // síntesis (1 frase si cubre la siguiente, hasta 2 frases como tope).
        val preRollMinMs =
          when (inputs.type) {
            TtsModelType.POCKET -> POCKET_PRE_ROLL_MS.toLong()
            TtsModelType.SUPERTONIC -> SUPERTONIC_PRE_ROLL_MS.toLong()
            TtsModelType.KOKORO -> KOKORO_PRE_ROLL_MS.toLong()
            TtsModelType.MEDIAPIPE -> MEDIAPIPE_PRE_ROLL_MS.toLong()
          }
        val timing = SynthTiming()
        val chunksReady = AtomicInteger(0)
        player.execute {
          playBlocks(
            app,
            blocks,
            queued,
            bufferedMs,
            failed,
            producerDone,
            sr,
            myGen,
            preRollMinMs,
            chunksReady,
            timing,
            stats,
          )
        }
        playerStarted = true

        // Tope de audio por delante (~30 s): si el reproductor se atasca, no se acumula sin fin.
        val cap = 30L * sr
        var lastActivity = System.currentTimeMillis()
        try {
          while (generation.get() == myGen && !failed.get()) {
            val chunk = queue.poll(250, TimeUnit.MILLISECONDS)
            if (chunk == null) {
              // El modelo puede tardar en escribir la siguiente frase, o pararse a pensar. Solo se
              // cierra si deja de enviar texto del todo (5 min): antes, a los 120 s, una respuesta
              // con un pensamiento largo se quedaba muda a mitad.
              val enVivo = live?.takeIf { it.queue === queue }
              val ultimo = maxOf(lastActivity, enVivo?.lastFeedAt ?: 0L)
              if (System.currentTimeMillis() - ultimo > LIVE_IDLE_MS) {
                Log.w(TAG, "Voz en vivo: sin texto durante ${LIVE_IDLE_MS / 1000} s; se cierra la lectura")
                break
              }
              continue
            }
            if (chunk == END) break
            lastActivity = System.currentTimeMillis()
            while (generation.get() == myGen && !failed.get() && queued.get() > cap) Thread.sleep(20)
            if (generation.get() != myGen || failed.get()) break

            val t0 = System.currentTimeMillis()
            timing.onStart(chunk.length, t0)
            var synth =
              if (isPocket) {
                synthPocketChunk(chunk, steps, genChunk, blocks, queued, sr, myGen, failed, stats)
              } else {
                synthChunk(chunk, steps, genChunk, blocks, queued, sr, myGen, failed)
              }
            // Si el usuario canceló mientras el motor sintetizaba, el callback devuelve 0 muestras:
            // no es un fallo del trozo y no debe reintentarse ni contaminar el resumen.
            if (generation.get() != myGen || failed.get()) {
              Log.i(TAG, "Voz: lectura cancelada durante la síntesis; se descarta el trozo en curso")
              break
            }
            if (!isPocket && synth.frames == 0) {
              synth = retryChunk(chunk, steps, genChunk, blocks, queued, sr, myGen, failed)
              if (generation.get() != myGen || failed.get()) break
            }
            val genMs = System.currentTimeMillis() - t0
            timing.onDone(chunk.length, genMs)
            stats.chunks.incrementAndGet()
            stats.chars.addAndGet(chunk.length)
            stats.audioFrames.addAndGet(synth.frames.toLong())
            // Una frase completa ya está en la cola del reproductor.
            chunksReady.incrementAndGet()
            // El tiempo ya no incluye esperas de AudioTrack: es el coste real del motor.
            // «colchón» es audio escrito menos audio ya reproducido: lo que queda por sonar.
            val audioMs = synth.frames * 1000L / sr.coerceAtLeast(1)
            val msCar = if (chunk.isNotEmpty()) audioMs.toDouble() / chunk.length else 0.0
            val rtf = if (audioMs > 0) genMs.toDouble() / audioMs else 0.0
            Log.i(
              TAG,
              "${inputs.type.label}: ${chunk.length} car → ${synth.frames} muestras " +
                "($audioMs ms de audio, ${fmt1(msCar)} ms/car) en $genMs ms (RTF ${fmt2(rtf)}, " +
                "bloques ${synth.blocks}, primer bloque ${synth.firstMs} ms, " +
                "colchón ${bufferedMs.get()} ms, ${stepsText}hilos=$engineThreads)",
            )
          }
        } finally {
          blocks.put(END_BLOCK)
          producerDone.set(true)
          val totalAudioMs = stats.audioFrames.get() * 1000L / sr.coerceAtLeast(1)
          Log.i(
            TAG,
            "Resumen de voz (${inputs.type.label}): ${stats.chunks.get()} trozos, ${stats.chars.get()} car, " +
              "$totalAudioMs ms de audio, reintentos=${stats.retries.get()}, bucles=${stats.loops.get()}, " +
              "descartes=${stats.dropped.get()}",
          )
        }
      } catch (e: Throwable) {
        if (generation.get() != myGen) {
          // La síntesis se canceló porque llegó otro turno o el usuario interrumpió: no es un fallo.
          Log.i(TAG, "Voz: síntesis cancelada; no se avisa de error")
        } else {
          Log.e(TAG, "TTS failed", e)
          toast(app, R.string.ttsx_toast_voice_error, e.message ?: e.javaClass.simpleName)
        }
        if (!playerStarted && generation.get() == myGen) finishJob()
      } finally {
        // Marca la lectura en vivo como cerrada para que liveEnd() sepa si el resto ya no tiene lector.
        live?.let { if (it.queue === queue) it.running = false }
      }
    }
  }

  private fun fmt1(v: Double): String = java.lang.String.format(java.util.Locale.US, "%.1f", v)

  private fun fmt2(v: Double): String = java.lang.String.format(java.util.Locale.US, "%.2f", v)

  /** Resultado de sintetizar un trozo: muestras, número de entregas del motor y ms al primer bloque. */
  private class Synth(
    val frames: Int,
    val blocks: Int,
    val firstMs: Long,
    val parts: List<FloatArray> = emptyList(),
  ) {
    operator fun plus(o: Synth) = Synth(frames + o.frames, blocks + o.blocks, minOf(firstMs, o.firstMs))
  }

  /** Contadores del turno de voz para comparar motores en AGLTts con el mismo guion. */
  private class JobStats {
    val chunks = AtomicInteger(0)
    val chars = AtomicInteger(0)
    val audioFrames = AtomicLong(0)
    val retries = AtomicInteger(0)
    val loops = AtomicInteger(0)
    val dropped = AtomicInteger(0)
    val pauses = AtomicInteger(0)
  }

  /** Muestras fuera de rango o NaN se recortan antes de AudioTrack (evita clipping en float). */
  private fun clampBlock(samples: FloatArray): FloatArray {
    val out = samples.copyOf()
    for (i in out.indices) {
      val v = out[i]
      out[i] = if (v.isFinite()) v.coerceIn(-MAX_SAMPLE, MAX_SAMPLE) else 0f
    }
    return out
  }

  /**
   * Sintetiza [text] y deja los bloques en la cola del reproductor. El primer bloque del resultado
   * mide lo que tarda el motor en entregar audio: si coincide con el final, no streamea y el trozo
   * entero es tiempo muerto cuando no hay colchón.
   * Con [collect] no encola: devuelve las partes en [Synth.parts] para validar antes de reproducir.
   */
  private fun synthChunk(
    text: String,
    steps: Int,
    genChunk: (String, Int, (FloatArray) -> Boolean) -> Unit,
    blocks: LinkedBlockingQueue<FloatArray>,
    queued: AtomicLong,
    sr: Int,
    myGen: Int,
    failed: AtomicBoolean,
    collect: Boolean = false,
    /** Pocket: tope de muestras para abortar en caliente un bucle en vez de esperar a que acabe. */
    maxFrames: Long = Long.MAX_VALUE,
  ): Synth {
    var frames = 0
    var calls = 0
    var firstMs = -1L
    var abortedForLoop = false
    val t0 = System.currentTimeMillis()
    val trim = PcmHeadTrim(sr)
    val tail = PcmTailFade(sr)
    val parts = if (collect) ArrayList<FloatArray>() else null
    fun enqueue(samples: FloatArray) {
      if (samples.isEmpty()) return
      val clamped = clampBlock(samples)
      if (parts != null) {
        parts.add(clamped)
      } else {
        blocks.put(clamped)
        queued.addAndGet(clamped.size.toLong())
      }
      frames += clamped.size
    }
    genChunk(text, steps) { samples ->
      if (generation.get() != myGen || failed.get()) return@genChunk false
      calls++
      if (firstMs < 0) firstMs = System.currentTimeMillis() - t0
      trim.accept(samples) { tail.accept(it, ::enqueue) }
      if (frames > maxFrames) {
        abortedForLoop = true
        return@genChunk false
      }
      true
    }
    if (!abortedForLoop && generation.get() == myGen && !failed.get()) {
      trim.finish { tail.accept(it, ::enqueue) }
      tail.finish(::enqueue)
    }
    return Synth(frames, calls, maxOf(0L, firstMs), parts ?: emptyList())
  }

  /**
   * Pocket: como sherpa entrega el primer bloque casi al final, se espera a que el trozo esté
   * completo, se comprueba que la duración no sea un bucle (p. ej. 43 car → 9,7 s) y solo entonces
   * se encola. Si sale desbocado se parte por la mitad y se reintenta; así no se reproduce el
   * zumbido metálico que se oyó en el log del 17/12.
   */
  private fun synthPocketChunk(
    text: String,
    steps: Int,
    genChunk: (String, Int, (FloatArray) -> Boolean) -> Unit,
    blocks: LinkedBlockingQueue<FloatArray>,
    queued: AtomicLong,
    sr: Int,
    myGen: Int,
    failed: AtomicBoolean,
    stats: JobStats,
  ): Synth =
    collectPocket(text, steps, genChunk, blocks, queued, sr, myGen, failed, stats, depth = 0, final = false)

  private fun collectPocket(
    text: String,
    steps: Int,
    genChunk: (String, Int, (FloatArray) -> Boolean) -> Unit,
    blocks: LinkedBlockingQueue<FloatArray>,
    queued: AtomicLong,
    sr: Int,
    myGen: Int,
    failed: AtomicBoolean,
    stats: JobStats,
    depth: Int,
    final: Boolean,
  ): Synth {
    val maxFrames =
      if (text.isEmpty()) Long.MAX_VALUE
      else (text.length * POCKET_MAX_MS_PER_CHAR * sr / 1000.0).toLong() + 1
    val got = synthChunk(text, steps, genChunk, blocks, queued, sr, myGen, failed, collect = true, maxFrames = maxFrames)
    if (generation.get() != myGen || failed.get()) return Synth(0, got.blocks, got.firstMs)
    if (got.frames > 0 && !isPocketRunaway(text, got.frames, sr)) {
      enqueuePocket(got.parts, blocks, queued)
      return Synth(got.frames, got.blocks, got.firstMs)
    }
    val esBucle = got.frames > 0
    if (esBucle) stats.loops.incrementAndGet()
    val audioMs = got.frames * 1000L / sr.coerceAtLeast(1)
    val msCar = audioMs.toDouble() / text.length.coerceAtLeast(1)
    val retrySteps = pocketRetrySteps(steps)
    val conPasos = if (retrySteps > steps) " con pasos=$retrySteps" else ""
    val pieces = splitPocketText(text)
    if (depth < 2 && pieces.size >= 2) {
      stats.retries.incrementAndGet()
      if (esBucle) {
        Log.w(
          TAG,
          "Voz: trozo de ${text.length} car en bucle ($audioMs ms, ${fmt1(msCar)} ms/car); " +
            "se reintenta en ${pieces.size} partes$conPasos",
        )
      } else {
        Log.w(
          TAG,
          "Voz: un trozo de ${text.length} car devolvió 0 muestras; se reintenta en ${pieces.size} partes$conPasos",
        )
      }
      var out = Synth(0, 0, 0)
      for (p in pieces) {
        if (generation.get() != myGen || failed.get()) break
        out += collectPocket(p, retrySteps, genChunk, blocks, queued, sr, myGen, failed, stats, depth + 1, final = false)
      }
      return out
    }
    // Ya no se puede partir más: un último intento con 10 pasos antes de descartar la frase.
    if (!final && steps < 10) {
      stats.retries.incrementAndGet()
      if (esBucle) {
        Log.w(
          TAG,
          "Voz: trozo de ${text.length} car en bucle ($audioMs ms, ${fmt1(msCar)} ms/car); " +
            "último intento con pasos=10",
        )
      } else {
        Log.w(TAG, "Voz: un trozo de ${text.length} car devolvió 0 muestras; último intento con pasos=10")
      }
      return collectPocket(text, 10, genChunk, blocks, queued, sr, myGen, failed, stats, depth, final = true)
    }
    stats.dropped.incrementAndGet()
    if (esBucle) {
      Log.w(
        TAG,
        "Voz: trozo de ${text.length} car en bucle ($audioMs ms, ${fmt1(msCar)} ms/car); se descarta",
      )
    } else {
      Log.w(TAG, "Voz: un trozo de ${text.length} car devolvió 0 muestras y no se puede partir")
    }
    return Synth(0, got.blocks, got.firstMs)
  }

  /** ¿El audio supera lo razonable para el texto? Normal en Pocket: 40-95 ms/car; bucle: 170-227. */
  private fun isPocketRunaway(text: String, frames: Int, sr: Int): Boolean {
    if (text.isEmpty()) return false
    val msPerChar = frames * 1000.0 / sr.coerceAtLeast(1) / text.length
    return msPerChar > POCKET_MAX_MS_PER_CHAR
  }

  /** Punto razonable para partir un trozo que salió en bucle: coma cerca del centro o espacio. */
  private fun splitPocketText(text: String): List<String> {
    val mid = text.length / 2
    val minCut = text.length / 4
    var cut = text.lastIndexOfAny(charArrayOf(',', ';', ':'), mid)
    if (cut < minCut) cut = text.lastIndexOf(' ', mid)
    if (cut < minCut) cut = text.indexOf(' ', mid)
    if (cut < minCut) cut = text.indexOfAny(charArrayOf(',', ';', ':'), mid)
    if (cut <= 0 || cut >= text.length - 1) return listOf(text)
    val a = text.substring(0, cut + 1).trim()
    val b = text.substring(cut + 1).trim()
    if (a.isEmpty() || b.isEmpty()) return listOf(text)
    return listOf(a, b)
  }

  /** Encola las partes ya validadas de Pocket; el fade-out de 5 ms ya lo aplica [synthChunk]. */
  private fun enqueuePocket(parts: List<FloatArray>, blocks: LinkedBlockingQueue<FloatArray>, queued: AtomicLong) {
    for (part in parts) {
      if (part.isEmpty()) continue
      blocks.put(part)
      queued.addAndGet(part.size.toLong())
    }
  }

  /**
   * Algunos trozos vuelven con 0 muestras sin error (visto en Kokoro, Supertonic y Pocket): sin
   * esto se pierden varios segundos en silencio. Se parte por la mitad y se reintenta una vez.
   */
  private fun retryChunk(
    text: String,
    steps: Int,
    genChunk: (String, Int, (FloatArray) -> Boolean) -> Unit,
    blocks: LinkedBlockingQueue<FloatArray>,
    queued: AtomicLong,
    sr: Int,
    myGen: Int,
    failed: AtomicBoolean,
  ): Synth {
    val mid = text.length / 2
    var cut = text.lastIndexOf(' ', mid)
    if (cut < text.length / 4) cut = text.indexOf(' ', mid)
    if (cut <= 0) {
      Log.w(TAG, "Voz: un trozo de ${text.length} car devolvió 0 muestras y no se puede partir")
      return Synth(0, 0, 0)
    }
    val parts = listOf(text.substring(0, cut).trim(), text.substring(cut).trim()).filter { it.isNotEmpty() }
    Log.w(TAG, "Voz: un trozo de ${text.length} car devolvió 0 muestras; se reintenta en ${parts.size} partes")
    var out = Synth(0, 0, 0)
    for (p in parts) {
      if (generation.get() != myGen || failed.get()) break
      out += synthChunk(p, steps, genChunk, blocks, queued, sr, myGen, failed)
    }
    return out
  }

  /**
   * Reproductor: escribe en el AudioTrack los bloques que el sintetizador deja en [blocks].
   * Con [preRollMinMs] > 0 espera a que [PreRollPolicy] dé el visto bueno antes de arrancar (evita que un
   * «¡Hola!» de 0,5 s suene solo y dé paso a 3 s de silencio). Si a mitad se queda sin datos,
   * pausa el AudioTrack y lo reanuda cuando vuelva a haber colchón, en vez de sufrir underruns.
   */
  private fun playBlocks(
    app: Context,
    blocks: LinkedBlockingQueue<FloatArray>,
    queued: AtomicLong,
    bufferedMs: AtomicLong,
    failed: AtomicBoolean,
    producerDone: AtomicBoolean,
    sr: Int,
    myGen: Int,
    preRollMinMs: Long,
    chunksReady: AtomicInteger,
    timing: SynthTiming,
    stats: JobStats,
  ) {
    var out: AudioTrack? = null
    // Copia del audio para poder exportarlo como WAV. En PCM16 (2 B/muestra) y con tope: antes era
    // un ArrayList<Float> con toda la lectura y `toFloatArray()` reventaba con OOM a los ~10 min
    // (44 MB de golpe en el log del 14/12, con la app limitada a 256 MB).
    val captured = java.io.ByteArrayOutputStream()
    val captureLimit = CAPTURE_SECONDS.toLong() * sr * 2
    var totalFrames = 0L
    var firstAudio = true
    try {
      val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
      val t =
        AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
              .setSampleRate(sr)
              .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
              .build()
          )
          // 2 s de búfer (antes 1 s): con el lookahead absorbe los trozos que tardan más que su audio.
          .setBufferSizeInBytes(maxOf(minBuf, sr * 8))
          .setTransferMode(AudioTrack.MODE_STREAM)
          .build()
      out = t
      track = t
      // Prioridad de audio también en el reproductor: escribir tarde es un hueco audible.
      Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)

      if (preRollMinMs > 0) {
        while (generation.get() == myGen && !failed.get() && !producerDone.get()) {
          val now = System.currentTimeMillis()
          val snapshot =
            timing.snapshot(
              nowMs = now,
              queuedAudioMs = queued.get() * 1000L / sr.coerceAtLeast(1),
              minAudioMs = preRollMinMs,
              chunksReady = chunksReady.get(),
              producerDone = producerDone.get(),
            )
          if (PreRollPolicy.shouldStart(snapshot)) break
          Thread.sleep(20)
        }
        if (generation.get() != myGen || failed.get()) return
        val queuedMs = queued.get() * 1000L / sr.coerceAtLeast(1)
        val inicio =
          timing.snapshot(
            nowMs = System.currentTimeMillis(),
            queuedAudioMs = queuedMs,
            minAudioMs = preRollMinMs,
            chunksReady = chunksReady.get(),
            producerDone = producerDone.get(),
          )
        Log.i(
          TAG,
          "Voz: arranque con ${chunksReady.get()} frase(s), $queuedMs ms de audio " +
            "(mín. $preRollMinMs ms, próximo estimado ${PreRollPolicy.remainingSynthMs(inicio)} ms)",
        )
      }

      var playing = false
      fun startPlayback() {
        if (!playing) {
          t.play()
          playing = true
        }
      }
      val pauseFrames = (PAUSE_BUFFER_MS.toLong() * sr / 1000).coerceAtLeast(1)
      // El visualizador de llamada lee la energía real de lo que ya suena: se guardan ventanas de
      // 40 ms con su posición absoluta en la pista y se consulta la que corresponde a la cabeza de
      // reproducción. Así reacciona tanto en motores que entregan todo de golpe (Supertonic) como
      // en los que van por bloques (Pocket/Kokoro).
      val levelWindow = (sr * 40 / 1000).coerceAtLeast(1)
      val levelStarts = ArrayList<Long>()
      val levelValues = ArrayList<Float>()
      var levelCursor = 0
      fun appendLevels(block: FloatArray, baseFrame: Long) {
        var offset = 0
        while (offset < block.size) {
          val end = minOf(block.size, offset + levelWindow)
          levelStarts.add(baseFrame + offset)
          levelValues.add(VoiceLevel.rmsLevel(block, offset, end))
          offset = end
        }
      }
      fun updateLevel(posFrames: Long) {
        if (levelValues.isEmpty()) {
          if (_level.value != 0f) _level.value = 0f
          return
        }
        while (levelCursor + 1 < levelStarts.size && levelStarts[levelCursor + 1] <= posFrames) {
          levelCursor++
        }
        while (levelCursor > 0 && levelStarts[levelCursor] > posFrames) levelCursor--
        val value = if (posFrames >= levelStarts[levelCursor]) levelValues[levelCursor] else 0f
        if (_level.value != value) _level.value = value
      }
      var pausedForBuffer = false
      while (generation.get() == myGen && !failed.get()) {
        val block = blocks.poll(20, TimeUnit.MILLISECONDS)
        if (block == null) {
          if (playing && !pausedForBuffer && !producerDone.get()) {
            val bufferedFrames = totalFrames - t.playbackHeadPosition
            if (bufferedFrames <= pauseFrames) { // queda margen: pausar antes del underrun
              Log.i(TAG, "Voz: pausa por colchón bajo (quedan ${bufferedFrames * 1000L / sr} ms)")
              runCatching { t.pause() }
              pausedForBuffer = true
              stats.pauses.incrementAndGet()
              if (_level.value != 0f) _level.value = 0f
            }
          }
          if (!pausedForBuffer && playing) updateLevel(t.playbackHeadPosition.toLong())
          continue
        }
        if (block.isEmpty()) {
          // Fin de la lectura con la pista pausada por falta de datos: reanudar lo que quede.
          if (pausedForBuffer) runCatching { t.play() }
          break
        }
        if (pausedForBuffer) {
          while (generation.get() == myGen && !failed.get() && !producerDone.get()) {
            val now = System.currentTimeMillis()
            val snapshot =
              timing.snapshot(
                nowMs = now,
                queuedAudioMs = queued.get() * 1000L / sr.coerceAtLeast(1),
                minAudioMs = RESUME_BUFFER_MS.toLong(),
                chunksReady = chunksReady.get(),
                producerDone = producerDone.get(),
              )
            if (PreRollPolicy.shouldResume(snapshot)) break
            Thread.sleep(20)
          }
          if (generation.get() != myGen || failed.get()) break
          Log.i(
            TAG,
            "Voz: reanuda con ${queued.get() * 1000L / sr.coerceAtLeast(1)} ms de colchón",
          )
          t.play()
          pausedForBuffer = false
          playing = true
        }
        queued.addAndGet(-block.size.toLong())
        startPlayback()
        if (firstAudio) {
          firstAudio = false
          // Marca «voz→primer audio» del turno (log AGLlamaPerf) al empezar a escribir el primer bloque.
          VoiceLatency.primerAudio()
        }
        appendLevels(block, totalFrames)
        // Se escribe en ventanas de 40 ms: un bloque largo (Supertonic entrega el trozo entero)
        // bloquearía WRITE_BLOCKING durante segundos y congelaría el nivel del visualizador.
        var offset = 0
        while (offset < block.size && generation.get() == myGen && !failed.get()) {
          val n = minOf(levelWindow, block.size - offset)
          t.write(block, offset, n, AudioTrack.WRITE_BLOCKING)
          totalFrames += n
          offset += n
          updateLevel(t.playbackHeadPosition.toLong())
        }
        if (captured.size() < captureLimit) {
          val pcm = pcm16(block)
          captured.write(pcm, 0, minOf(pcm.size.toLong(), captureLimit - captured.size()).toInt())
        }
        // Colchón real: lo escrito menos lo ya reproducido (antes «cola» bajaba a 0 en cuanto el
        // reproductor cogía el bloque, aunque quedaran segundos sonando).
        bufferedMs.set((totalFrames - t.playbackHeadPosition) * 1000L / sr.coerceAtLeast(1))
        if (!producerDone.get() && !pausedForBuffer && blocks.isEmpty()) {
          val bufferedFrames = totalFrames - t.playbackHeadPosition
          if (bufferedFrames <= pauseFrames) {
            Log.i(TAG, "Voz: pausa por colchón bajo (quedan ${bufferedFrames * 1000L / sr} ms)")
            runCatching { t.pause() }
            pausedForBuffer = true
            stats.pauses.incrementAndGet()
            if (_level.value != 0f) _level.value = 0f
          }
        }
      }
      if (generation.get() == myGen && !failed.get() && captured.size() > 0) {
        _lastWav.value = WavWriter.pcm16Mono(captured.toByteArray(), sr)
      }
      if (generation.get() == myGen && totalFrames > 0) {
        // No parar antes de tiempo: stop() congela la cola y playbackHeadPosition deja de avanzar,
        // así que el botón «Parar» seguía activo hasta el timeout y se cortaba el final del audio.
        val deadline = System.currentTimeMillis() + (totalFrames * 1000L / sr) + 3000
        while (generation.get() == myGen && t.playbackHeadPosition < totalFrames && System.currentTimeMillis() < deadline) {
          updateLevel(t.playbackHeadPosition.toLong())
          Thread.sleep(50)
        }
      }
    } catch (e: Throwable) {
      failed.set(true)
      Log.e(TAG, "Voz: no se pudo reproducir", e)
      toast(app, R.string.ttsx_toast_voice_error, e.message ?: e.javaClass.simpleName)
      // Vaciar hasta el fin para que el sintetizador no se quede bloqueado con la cola llena.
      while (generation.get() == myGen) {
        val block = blocks.poll(250, TimeUnit.MILLISECONDS) ?: continue
        if (block.isEmpty()) break
      }
    } finally {
      if (stats.pauses.get() > 0) {
        Log.i(TAG, "Voz: ${stats.pauses.get()} pausas por colchón bajo")
      }
      _level.value = 0f
      runCatching { out?.release() }
      if (track === out) track = null
      if (generation.get() == myGen) finishJob()
    }
  }

  /** Muestras float normalizadas → PCM16 little-endian (lo que lleva un WAV). */
  private fun pcm16(samples: FloatArray): ByteArray {
    val out = ByteArray(samples.size * 2)
    for (i in samples.indices) {
      val v = (samples[i] * 32767f).toInt().coerceIn(-32768, 32767)
      out[2 * i] = (v and 0xFF).toByte()
      out[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
    }
    return out
  }

  /** Cierra el turno de voz: deja de «hablar», suelta el foco y programa la liberación del motor. */
  private fun finishJob() {
    main.post {
      _speaking.value = false
      _level.value = 0f
      abandonFocus()
      main.removeCallbacks(releaseTask)
      if (!voiceMode) main.postDelayed(releaseTask, IDLE_RELEASE_MS)
    }
  }
}

/** Reintento de Pocket: al menos 3 pasos y +2 por nivel, con tope en 10. */
internal fun pocketRetrySteps(steps: Int): Int =
  if (steps < 3) 3 else (steps + 2).coerceAtMost(10)
