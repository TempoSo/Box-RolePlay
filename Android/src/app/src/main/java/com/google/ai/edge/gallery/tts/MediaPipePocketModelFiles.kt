package com.google.ai.edge.gallery.tts

import java.io.File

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
 * Las voces integradas dependen del idioma del archivo (tabla oficial de litert-community/pocket-tts):
 * un `.litertlm` de inglés trae las 8 voces inglesas, uno de español trae lola/alba, etc. Si el
 * nombre no se reconoce se muestran todas las voces conocidas.
 */
object MediaPipePocketModelFiles {
  const val MODEL_FILE = "pocket_tts_es_int8.litertlm"
  const val VOICES_DIR = "voices"
  const val DEFAULT_VOICE = "lola"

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
      "es" to listOf(BuiltIn("lola", "Español", "es-ES"), BuiltIn("alba", "Español", "es-ES")),
      "fr" to listOf(BuiltIn("estelle", "Francés", "fr-FR"), BuiltIn("alba", "Francés", "fr-FR")),
      "de" to listOf(BuiltIn("juergen", "Alemán", "de-DE"), BuiltIn("alba", "Alemán", "de-DE")),
      "pt" to listOf(BuiltIn("rafael", "Portugués", "pt-BR"), BuiltIn("alba", "Portugués", "pt-BR")),
      "it" to listOf(BuiltIn("giovanni", "Italiano", "it-IT"), BuiltIn("alba", "Italiano", "it-IT")),
      "nl" to listOf(BuiltIn("daan", "Neerlandés", "nl-NL"), BuiltIn("alba", "Neerlandés", "nl-NL")),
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

  /** Voz por defecto del modelo (primera de su idioma, p. ej. lola en español o alba en inglés). */
  fun defaultVoice(modelDir: File): MediaPipeVoice {
    val lang = modelFile(modelDir)?.name?.let(::languageOf)
    val first = if (lang != null) BY_LANG[lang]?.firstOrNull() else MULTILINGUAL.first()
    val v = first ?: MULTILINGUAL.first()
    return MediaPipeVoice(v.id, "${v.id.replaceFirstChar { c -> c.uppercase() }} · ${v.language} · ${v.locale}", v.locale)
  }

  /** Voces integradas del modelo (según el idioma del `.litertlm`). */
  fun builtIn(modelDir: File): List<MediaPipeVoice> =
    builtInFor(modelFile(modelDir)).map { MediaPipeVoice(it.id, "${it.id.replaceFirstChar { c -> c.uppercase() }} · ${it.language} · ${it.locale}", it.locale) }

  fun voices(modelDir: File): List<MediaPipeVoice> {
    val model = modelFile(modelDir)
    val lang = model?.name?.let(::languageOf)
    val baseLocale = builtInFor(model).firstOrNull()?.locale ?: "en-US"
    val laterals =
      voicesDir(modelDir)
        .listFiles { f -> f.isFile && f.name.endsWith(".bin", ignoreCase = true) }
        ?.sortedBy { it.name }
        ?.map { f ->
          val id = f.nameWithoutExtension
          MediaPipeVoice(id, "$id · lateral", baseLocale, lateral = true, builtIn = false)
        }
        .orEmpty()
    return builtIn(modelDir) + laterals
  }

  /** Busca una voz por id en el modelo; null si no existe en este `.litertlm` ni en `voices/`. */
  fun find(modelDir: File, id: String?): MediaPipeVoice? {
    val wanted = id?.trim().orEmpty()
    if (wanted.isEmpty()) return null
    return voices(modelDir).firstOrNull { it.id.equals(wanted, ignoreCase = true) }
  }

  /** Compatibilidad con llamadas antiguas: todas las voces conocidas sin un modelo concreto. */
  fun builtIn(): List<MediaPipeVoice> =
    MULTILINGUAL.map { MediaPipeVoice(it.id, "${it.id.replaceFirstChar { c -> c.uppercase() }} · ${it.language} · ${it.locale}", it.locale) }

  /** Id de voz seguro para nombre de archivo. */
  fun voiceIdFromName(name: String): String {
    val base = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    return if (base.isEmpty()) "voz" else base.take(40)
  }

  /** Copia una voz lateral PKTV al modelo (devuelve su id) o lanza si no es válida. */
  fun importLateral(modelDir: File, bytes: ByteArray, wantedId: String): String {
    PocketPktv.validate(bytes)?.let { error(it) }
    val dir = voicesDir(modelDir)
    val base = voiceIdFromName(wantedId)
    var id = base
    var n = 2
    while (File(dir, "$id.bin").exists()) {
      id = "${base}_$n"
      n++
    }
    File(dir, "$id.bin").writeBytes(bytes)
    return id
  }
}
