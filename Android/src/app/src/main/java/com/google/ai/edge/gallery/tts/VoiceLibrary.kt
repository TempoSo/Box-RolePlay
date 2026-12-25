package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.R
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Una voz guardada de la biblioteca: su muestra vive en `tts/voices/<id>.wav` o en su formato de motor. */
data class Voice(
    val id: String,
    val name: String,
    val tags: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val durationMs: Long = 0L,
    /** Nota de calidad del laboratorio de voz (0 si no se analizó). */
    val score: Int = 0,
    /** Observaciones del usuario sobre esta voz. */
    val notes: String = "",
    /** Motor de la voz: "pocket" (WAV clonable), "supertonic" (estilo), "mediapipe" (PKTV) o "kokoro" (mezcla). */
    val engine: String = ENGINE_POCKET,
    /** Referencia de voz para motores sin WAV (`supertonic_file:…`, `mediapipe:<id>` o `kokoro_file:…`). */
    val ref: String = "",
    /** Código de idioma de la voz (`es`, `en`, `fr`…); vacío si no se ha etiquetado. */
    val language: String = "",
) {
    companion object {
        const val ENGINE_POCKET = "pocket"
        const val ENGINE_SUPERTONIC = "supertonic"
        const val ENGINE_MEDIAPIPE = "mediapipe"
        const val ENGINE_KOKORO = "kokoro"
    }

    /** Etiqueta legible del idioma de la voz (en su propio idioma), o cadena vacía si no tiene. */
    fun languageLabel(): String = VoiceLibrary.languageName(language)

    fun engineLabel(): String =
        when (engine) {
            ENGINE_SUPERTONIC -> "Supertonic"
            ENGINE_MEDIAPIPE -> "Pocket MediaPipe"
            ENGINE_KOKORO -> "Kokoro (mezcla de voces existentes)"
            else -> "Pocket Sherpa"
        }

    /** Motor visible en el idioma de la interfaz. */
    fun engineLabel(context: Context): String =
        if (engine == ENGINE_KOKORO) context.getString(R.string.ttsx_engine_kokoro_mix)
        else engineLabel()

    fun isWav(): Boolean = engine == ENGINE_POCKET
}

/** Lógica pura de la biblioteca de voces (BUG-041): nombres, búsqueda, JSON y migración. */
object VoiceLibrary {
    val FIXED_TAGS = listOf("hombre", "mujer", "narrador", "personaje", "calmado", "enérgico", "grave", "suave", "robótico", "cálido")

    /** Nombre visible de un idioma en el idioma de la interfaz (fallback al nombre nativo). */
    fun languageName(context: Context, code: String?): String {
        val c = cleanLanguage(code)
        if (c.isEmpty()) return ""
        return ttsLanguageName(context, c, languageName(c))
    }

    /** Nombre visible de una etiqueta fija; la clave guardada en [Voice.tags] no cambia. */
    fun tagLabel(context: Context, tag: String): String =
        when (tag) {
            "hombre" -> context.getString(R.string.ttsx_voice_tag_hombre)
            "mujer" -> context.getString(R.string.ttsx_voice_tag_mujer)
            "narrador" -> context.getString(R.string.ttsx_voice_tag_narrador)
            "personaje" -> context.getString(R.string.ttsx_voice_tag_personaje)
            "calmado" -> context.getString(R.string.ttsx_voice_tag_calmado)
            "enérgico" -> context.getString(R.string.ttsx_voice_tag_energico)
            "grave" -> context.getString(R.string.ttsx_voice_tag_grave)
            "suave" -> context.getString(R.string.ttsx_voice_tag_suave)
            "robótico" -> context.getString(R.string.ttsx_voice_tag_robotico)
            "cálido" -> context.getString(R.string.ttsx_voice_tag_calido)
            else -> tag
        }

    /** Idiomas habituales para etiquetar voces (código ISO y nombre en su propio idioma). */
    val LANGUAGE_NAMES: List<Pair<String, String>> =
        listOf(
            "es" to "Español",
            "en" to "English",
            "fr" to "Français",
            "pt" to "Português",
            "de" to "Deutsch",
            "it" to "Italiano",
            "nl" to "Nederlands",
            "ja" to "日本語",
            "zh" to "中文",
            "ko" to "한국어",
            "hi" to "हिन्दी",
            "ru" to "Русский",
        )

    /** Normaliza un código de idioma (`es-ES` → `es`); acepta solo códigos cortos razonables. */
    fun cleanLanguage(code: String?): String {
        val c = code?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_').orEmpty()
        return if (c.length in 2..3 && c.all { it in 'a'..'z' }) c else ""
    }

    fun languageName(code: String?): String {
        val c = cleanLanguage(code)
        if (c.isEmpty()) return ""
        return LANGUAGE_NAMES.firstOrNull { it.first == c }?.second
            ?: java.util.Locale.forLanguageTag(c).let { l -> l.getDisplayLanguage(l).replaceFirstChar { it.uppercase() } }
    }

    /** Motor TTS al que pertenece una voz de la biblioteca; null si el valor no es conocido. */
    fun modelType(voice: Voice): TtsModelType? =
        when (voice.engine) {
            Voice.ENGINE_POCKET -> TtsModelType.POCKET
            Voice.ENGINE_SUPERTONIC -> TtsModelType.SUPERTONIC
            Voice.ENGINE_MEDIAPIPE -> TtsModelType.MEDIAPIPE
            Voice.ENGINE_KOKORO -> TtsModelType.KOKORO
            else -> null
        }

    /** Solo se puede probar/predeterminar una voz si corresponde al motor TTS activo y está completo. */
    fun compatibleWith(voice: Voice, active: TtsModelType?, activeComplete: Boolean): Boolean =
        active != null && activeComplete && modelType(voice) == active

    /** «Mi voz.wav» -> «Mi voz» (el nombre propuesto al subir un archivo). */
    fun nameFromFileName(fileName: String?): String = nameFromFileName(fileName, "Voz")

    /** Igual que [nameFromFileName] pero con el nombre por defecto en el idioma de [context]. */
    fun nameFromFileName(context: Context, fileName: String?): String =
        nameFromFileName(fileName, context.getString(R.string.ttsx_voice_default_name))

    private fun nameFromFileName(fileName: String?, fallback: String): String {
        val base = fileName.orEmpty().trim().substringAfterLast('/').substringBeforeLast('.', fileName.orEmpty().trim().substringAfterLast('/'))
        return base.trim().ifBlank { fallback }
    }

    /** Evita dos voces con el mismo nombre: «Ana», «Ana (2)», «Ana (3)»… */
    fun uniqueName(existing: List<Voice>, wanted: String): String = uniqueName(existing, wanted, "Voz")

    /** Igual que [uniqueName] pero con el nombre por defecto en el idioma de [context]. */
    fun uniqueName(context: Context, existing: List<Voice>, wanted: String): String =
        uniqueName(existing, wanted, context.getString(R.string.ttsx_voice_default_name))

    private fun uniqueName(existing: List<Voice>, wanted: String, fallback: String): String {
        val base = wanted.trim().ifBlank { fallback }
        val taken = existing.map { it.name.lowercase(Locale.ROOT) }.toSet()
        if (base.lowercase(Locale.ROOT) !in taken) return base
        var n = 2
        while ("$base ($n)".lowercase(Locale.ROOT) in taken) n++
        return "$base ($n)"
    }

    fun cleanTags(tags: Collection<String>): List<String> =
        tags.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.distinct()

    /** Busca por nombre o etiqueta (sin distinguir mayúsculas); varias palabras = todas deben aparecer. */
    fun search(list: List<Voice>, query: String): List<Voice> {
        val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return list
        return list.filter { v ->
            val hay = (listOf(v.name) + v.tags).joinToString(" ").lowercase(Locale.ROOT)
            words.all { it in hay }
        }
    }

    fun withVoice(list: List<Voice>, v: Voice): List<Voice> = list.filterNot { it.id == v.id } + v

    fun without(list: List<Voice>, id: String): List<Voice> = list.filterNot { it.id == id }

    /** «0:10», «1:05». */
    fun formatDuration(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 500) / 1000
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    /**
     * Migración: los WAV sueltos de versiones anteriores (`default.wav`, `char_<id>.wav`) que aún no
     * están en la biblioteca pasan a ser voces con nombre. Devuelve (id, nombre) de cada uno.
     */
    fun legacyVoices(knownIds: Set<String>, fileStems: List<String>): List<Pair<String, String>> =
        legacyVoices(knownIds, fileStems, "Predeterminada") { "Voz de personaje $it" }

    /** Igual que [legacyVoices] con los nombres en el idioma de [context]. */
    fun legacyVoices(context: Context, knownIds: Set<String>, fileStems: List<String>): List<Pair<String, String>> =
        legacyVoices(knownIds, fileStems, context.getString(R.string.ttsx_voice_legacy_default)) {
            context.getString(R.string.ttsx_voice_legacy_character, it)
        }

    private fun legacyVoices(
        knownIds: Set<String>,
        fileStems: List<String>,
        defaultName: String,
        characterName: (String) -> String,
    ): List<Pair<String, String>> =
        fileStems
            .filter { it !in knownIds && (it == "default" || it.startsWith("char_")) }
            .sorted()
            .map { stem ->
                stem to
                    if (stem == "default") defaultName
                    else characterName(stem.removePrefix("char_").take(4))
            }

    fun encode(list: List<Voice>): String =
        buildJsonArray {
            list.forEach { v ->
                add(
                    buildJsonObject {
                        put("id", v.id)
                        put("name", v.name)
                        put("createdAt", v.createdAt)
                        put("durationMs", v.durationMs)
                        put("tags", buildJsonArray { v.tags.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                        put("score", v.score)
                        put("notes", v.notes)
                        if (v.engine != Voice.ENGINE_POCKET) put("engine", v.engine)
                        if (v.ref.isNotBlank()) put("ref", v.ref)
                        if (v.language.isNotBlank()) put("language", v.language)
                    }
                )
            }
        }.toString()

    fun decode(text: String): List<Voice> = decode(text, "Voz")

    /** Decodifica con el nombre por defecto en el idioma de [context]. */
    fun decode(context: Context, text: String): List<Voice> =
        decode(text, context.getString(R.string.ttsx_voice_default_name))

    private fun decode(text: String, fallbackName: String): List<Voice> =
        runCatching {
            Json.parseToJsonElement(text).jsonArray.mapNotNull { e ->
                val o = e.jsonObject
                val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                Voice(
                    id = id,
                    name = o["name"]?.jsonPrimitive?.contentOrNull ?: fallbackName,
                    tags = o["tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                    createdAt = o["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L,
                    durationMs = o["durationMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                    score = o["score"]?.jsonPrimitive?.intOrNull ?: 0,
                    notes = o["notes"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    engine = o["engine"]?.jsonPrimitive?.contentOrNull ?: Voice.ENGINE_POCKET,
                    ref = o["ref"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    language = cleanLanguage(o["language"]?.jsonPrimitive?.contentOrNull),
                )
            }
        }.getOrDefault(emptyList())
}
