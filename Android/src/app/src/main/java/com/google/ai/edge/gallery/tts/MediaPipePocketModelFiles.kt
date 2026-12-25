package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.R
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Voz de Pocket MediaPipe: las integradas del `.litertlm` o una lateral en `voices/<id>.bin`. */
data class MediaPipeVoice(
  val id: String,
  val label: String,
  val locale: String,
  val lateral: Boolean = false,
  val builtIn: Boolean = true,
)

/**
 * Modelo PocketTTS vía MediaPipe + LiteRT (`pocket_tts_<lang>_int8.litertlm`, o el multilingüe
 * `pocket_tts_int8.litertlm`). Las voces laterales se guardan como `<dir>/voices/<id>.bin` (PKTV);
 * el `.litertlm` no se modifica.
 *
 * Las voces integradas son las que devuelve `TextToSpeech.listVoices()` con MediaPipe 1.5.0:
 * - Un `.litertlm` por idioma trae **solo su voz por defecto**, salvo inglés que trae las 8 voces
 *   inglesas (`alba`, `marius`, `javert`, `jean`, `fantine`, `cosette`, `eponine`, `azelma`).
 * - `alba` pertenece al idioma inglés: pedirla en los bundles de español, francés, alemán, etc.
 *   falla con «belongs to language 'en', which does not match requested language 'es'» (comprobado
 *   con MediaPipe 1.5.0 en todos los bundles).
 * - El multilingüe `pocket_tts_int8.litertlm` trae las 14 voces (las 8 inglesas + estelle, juergen,
 *   lola, rafael, giovanni y daan).
 *
 * Si el nombre no se reconoce se muestran todas las voces conocidas; el motor además valida la voz
 * contra `listVoices()` y cae a la voz por defecto del bundle si no existe.
 */
object MediaPipePocketModelFiles {
  const val MODEL_FILE = "pocket_tts_es_int8.litertlm"
  const val VOICES_DIR = "voices"
  const val DEFAULT_VOICE = "lola"

  /** Nombres visibles de las voces laterales: `<id>\t<nombre legible>` por línea. No lo lee el motor. */
  private const val NAMES_FILE = "names.txt"

  private data class BuiltIn(val id: String, val language: String, val locale: String, val label: String = "")

  // Tabla oficial de voces por idioma (primera = voz por defecto del bundle).
  private val BY_LANG: Map<String, List<BuiltIn>> =
    mapOf(
      "en" to
        listOf(
          BuiltIn("alba", "Inglés", "en-US"),
          BuiltIn("marius", "Inglés", "en-US"),
          BuiltIn("javert", "Inglés", "en-US"),
          BuiltIn("jean", "Inglés", "en-US"),
          BuiltIn("fantine", "Inglés", "en-US"),
          BuiltIn("cosette", "Inglés", "en-US"),
          BuiltIn("eponine", "Inglés", "en-US"),
          BuiltIn("azelma", "Inglés", "en-US"),
        ),
      "es" to listOf(BuiltIn("lola", "Español", "es-ES")),
      "fr" to listOf(BuiltIn("estelle", "Francés", "fr-FR")),
      "de" to listOf(BuiltIn("juergen", "Alemán", "de-DE")),
      "pt" to listOf(BuiltIn("rafael", "Portugués", "pt-BR")),
      "it" to listOf(BuiltIn("giovanni", "Italiano", "it-IT")),
      "nl" to listOf(BuiltIn("daan", "Neerlandés", "nl-NL")),
    )

  // Voces del paquete multilingüe (pocket_tts_int8.litertlm): todas las de la tabla, sin repetir alba.
  private val MULTILINGUAL: List<BuiltIn> =
    listOf(
      BuiltIn("alba", "Inglés", "en-US"),
      BuiltIn("marius", "Inglés", "en-US"),
      BuiltIn("javert", "Inglés", "en-US"),
      BuiltIn("jean", "Inglés", "en-US"),
      BuiltIn("fantine", "Inglés", "en-US"),
      BuiltIn("cosette", "Inglés", "en-US"),
      BuiltIn("eponine", "Inglés", "en-US"),
      BuiltIn("azelma", "Inglés", "en-US"),
      BuiltIn("estelle", "Francés", "fr-FR"),
      BuiltIn("juergen", "Alemán", "de-DE"),
      BuiltIn("lola", "Español", "es-ES"),
      BuiltIn("rafael", "Portugués", "pt-BR"),
      BuiltIn("giovanni", "Italiano", "it-IT"),
      BuiltIn("daan", "Neerlandés", "nl-NL"),
    )

  fun isModelFile(name: String): Boolean = name.endsWith(".litertlm", ignoreCase = true)

  fun isPart(name: String): Boolean = isModelFile(name)

  fun modelFile(dir: File): File? {
    val exact = File(dir, MODEL_FILE)
    if (exact.isFile) return exact
    return dir.listFiles { f -> f.isFile && isModelFile(f.name) }?.sortedBy { it.name }?.firstOrNull()
  }

  fun looksLike(dir: File): Boolean = modelFile(dir) != null

  fun missing(dir: File): List<String> = if (modelFile(dir) == null) listOf(MODEL_FILE) else emptyList()

  fun voicesDir(modelDir: File): File = File(modelDir, VOICES_DIR).apply { mkdirs() }

  /**
   * Idioma del bundle según el nombre: `pocket_tts_en_int8.litertlm` -> "en";
   * `pocket_tts_int8.litertlm` (multilingüe) o desconocido -> null.
   */
  fun languageOf(fileName: String): String? {
    val m = Regex("""pocket_tts_([a-z]{2})_int8\.litertlm""", RegexOption.IGNORE_CASE).find(fileName) ?: return null
    return m.groupValues[1].lowercase().takeIf { it in BY_LANG }
  }

  private fun builtInFor(modelFile: File?): List<BuiltIn> {
    val lang = modelFile?.name?.let(::languageOf)
    return if (lang != null) BY_LANG[lang] ?: MULTILINGUAL else MULTILINGUAL
  }

  private fun label(v: BuiltIn): String =
    "${v.id.replaceFirstChar { c -> c.uppercase() }} · ${v.language} · ${v.locale}"

  private fun label(context: Context?, v: BuiltIn): String =
    if (context == null) label(v)
    else
      context.getString(
        R.string.ttsx_voice_label_locale,
        v.id.replaceFirstChar { c -> c.uppercase() },
        ttsLanguageName(context, v.locale, v.language),
        v.locale,
      )

  private fun lateralLabel(context: Context?, shown: String): String =
    if (context == null) "$shown · lateral"
    else context.getString(R.string.ttsx_mediapipe_lateral, shown)

  /** Voz por defecto de un `.litertlm` concreto (lola en español, alba en inglés, etc.). */
  fun defaultVoiceFor(model: File?): MediaPipeVoice {
    val lang = model?.name?.let(::languageOf)
    val v = (if (lang != null) BY_LANG[lang]?.firstOrNull() else null) ?: MULTILINGUAL.first()
    return MediaPipeVoice(v.id, label(v), v.locale)
  }

  /** Como [defaultVoiceFor], con la etiqueta visible en el idioma de la interfaz. */
  fun defaultVoiceFor(context: Context, model: File?): MediaPipeVoice {
    val lang = model?.name?.let(::languageOf)
    val v = (if (lang != null) BY_LANG[lang]?.firstOrNull() else null) ?: MULTILINGUAL.first()
    return MediaPipeVoice(v.id, label(context, v), v.locale)
  }

  /** Voz por defecto del modelo instalado en [modelDir]. */
  fun defaultVoice(modelDir: File): MediaPipeVoice = defaultVoiceFor(modelFile(modelDir))

  /** Voz por defecto del modelo instalado en [modelDir], con la etiqueta localizada. */
  fun defaultVoice(context: Context, modelDir: File): MediaPipeVoice = defaultVoiceFor(context, modelFile(modelDir))

  private fun builtIn(modelDir: File, context: Context?): List<MediaPipeVoice> =
    builtInFor(modelFile(modelDir)).map { MediaPipeVoice(it.id, label(context, it), it.locale) }

  /** Voces integradas del modelo (según el idioma del `.litertlm`). */
  fun builtIn(modelDir: File): List<MediaPipeVoice> = builtIn(modelDir, null)

  /** Voces integradas del modelo con los nombres visibles en el idioma de la interfaz. */
  fun builtIn(context: Context, modelDir: File): List<MediaPipeVoice> = builtIn(modelDir, context)

  private fun namesFile(modelDir: File): File = File(voicesDir(modelDir), NAMES_FILE)

  private fun readNames(modelDir: File): MutableMap<String, String> {
    val out = linkedMapOf<String, String>()
    val file = namesFile(modelDir)
    if (!file.isFile) return out
    runCatching {
      file.readLines().forEach { line ->
        val i = line.indexOf('\t')
        if (i > 0) out[line.substring(0, i)] = line.substring(i + 1)
      }
    }
    return out
  }

  private fun writeName(modelDir: File, id: String, name: String) {
    val clean = name.replace(Regex("[\\t\\r\\n]+"), " ").trim().ifEmpty { id }
    val map = readNames(modelDir)
    if (map[id] == clean) return
    map[id] = clean
    runCatching {
      namesFile(modelDir).writeText(
        map.entries.joinToString("\n") { (k, v) -> "$k\t$v" }
      )
    }
  }

  /** Guarda el nombre legible si aún no había uno para este id (migración de voces ya importadas). */
  fun rememberDisplayName(modelDir: File, id: String, name: String) {
    if (id.isBlank() || name.isBlank()) return
    if (readNames(modelDir)[id].isNullOrBlank()) writeName(modelDir, id, name)
  }

  /** Borra el nombre visible asociado a una voz lateral eliminada. */
  fun forgetDisplayName(modelDir: File, id: String) {
    val map = readNames(modelDir)
    if (map.remove(id) != null) {
      runCatching {
        if (map.isEmpty()) namesFile(modelDir).delete()
        else namesFile(modelDir).writeText(map.entries.joinToString("\n") { (k, v) -> "$k\t$v" })
      }
    }
  }

  private fun voices(modelDir: File, context: Context?): List<MediaPipeVoice> {
    val model = modelFile(modelDir)
    val lang = model?.name?.let(::languageOf)
    val baseLocale = builtInFor(model).firstOrNull()?.locale ?: "en-US"
    val names = readNames(modelDir)
    val laterals =
      voicesDir(modelDir)
        .listFiles { f -> f.isFile && f.name.endsWith(".bin", ignoreCase = true) }
        ?.sortedBy { it.name }
        ?.map { f ->
          val id = f.nameWithoutExtension
          val shown = names[id]?.takeIf { it.isNotBlank() } ?: id
          MediaPipeVoice(id, lateralLabel(context, shown), baseLocale, lateral = true, builtIn = false)
        }
        .orEmpty()
    return builtIn(modelDir, context) + laterals
  }

  fun voices(modelDir: File): List<MediaPipeVoice> = voices(modelDir, null)

  /** Voces del modelo (integradas y laterales) con las etiquetas visibles localizadas. */
  fun voices(context: Context, modelDir: File): List<MediaPipeVoice> = voices(modelDir, context)

  /** Busca una voz por id en el modelo; null si no existe en este `.litertlm` ni en `voices/`. */
  fun find(modelDir: File, id: String?): MediaPipeVoice? {
    val wanted = id?.trim().orEmpty()
    if (wanted.isEmpty()) return null
    return voices(modelDir).firstOrNull { it.id.equals(wanted, ignoreCase = true) }
  }

  /** Como [find], con la etiqueta visible localizada. */
  fun find(context: Context, modelDir: File, id: String?): MediaPipeVoice? {
    val wanted = id?.trim().orEmpty()
    if (wanted.isEmpty()) return null
    return voices(context, modelDir).firstOrNull { it.id.equals(wanted, ignoreCase = true) }
  }

  /**
   * Voz efectiva para [id]: la del modelo/laterales si existe, o la voz por defecto del bundle si el
   * id guardado es de otro idioma o de un modelo anterior (p. ej. `alba` en el bundle español).
   */
  fun resolve(modelDir: File, id: String?): MediaPipeVoice =
    find(modelDir, id) ?: defaultVoice(modelDir)

  /** Como [resolve], con la etiqueta visible localizada. */
  fun resolve(context: Context, modelDir: File, id: String?): MediaPipeVoice =
    find(context, modelDir, id) ?: defaultVoice(context, modelDir)

  /** Compatibilidad con llamadas antiguas: todas las voces conocidas sin un modelo concreto. */
  fun builtIn(): List<MediaPipeVoice> = MULTILINGUAL.map { MediaPipeVoice(it.id, label(it), it.locale) }

  /** Todas las voces conocidas con las etiquetas visibles localizadas. */
  fun builtIn(context: Context): List<MediaPipeVoice> =
    MULTILINGUAL.map { MediaPipeVoice(it.id, label(context, it), it.locale) }

  /** Id de voz seguro para nombre de archivo, sin tildes ni ñ (p. ej. «Tañita» → «tanita»). */
  fun voiceIdFromName(name: String): String {
    val ascii =
      Normalizer.normalize(name, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.ROOT)
    val base = ascii.replace(Regex("[^a-z0-9]+"), "_").trim('_')
    return if (base.isEmpty()) "voz" else base.take(40)
  }

  /**
   * Copia una voz lateral PKTV al modelo (devuelve su id seguro) o lanza si no es válida. El nombre
   * visible ([displayName]) se guarda aparte en `voices/names.txt` para no perder tildes ni ñ en el
   * selector aunque el archivo use un id ASCII.
   */
  fun importLateral(
    modelDir: File,
    bytes: ByteArray,
    wantedId: String,
    displayName: String = wantedId,
    context: Context? = null,
  ): String {
    (if (context != null) PocketPktv.validate(context, bytes) else PocketPktv.validate(bytes))?.let { error(it) }
    val dir = voicesDir(modelDir)
    val base = voiceIdFromName(wantedId)
    var id = base
    var n = 2
    while (File(dir, "$id.bin").exists()) {
      id = "${base}_$n"
      n++
    }
    File(dir, "$id.bin").writeBytes(bytes)
    writeName(modelDir, id, displayName.ifBlank { wantedId })
    return id
  }
}
