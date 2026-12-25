package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.TtsSettingsStore
import com.google.ai.edge.gallery.data.characters.WavReader
import java.io.File
import java.util.UUID

/**
 * Biblioteca de voces propias: cada voz es un archivo en su formato de motor y la lista, con
 * nombre y etiquetas, va en `tts/voices.json`.
 *
 * - Pocket Sherpa: `tts/voices/<id>.wav` (se clona la muestra).
 * - Supertonic 3: `tts/voices/supertonic/<id>.bin` (estilo `voice.bin` de una voz, ref
 *   `supertonic_file:…`).
 * - Pocket MediaPipe: `<modelo>/voices/<voiceId>.bin` (PKTV lateral, ref `mediapipe:<voiceId>`).
 *
 * Los WAV de versiones anteriores (`default.wav`, `char_*.wav`) se incorporan solos como voces con
 * nombre la primera vez que se lee la lista.
 */
class VoiceStore(private val context: Context) {
    private val dir = TtsFiles.voicesDir(context)
    private val supertonicDir = File(dir, "supertonic").apply { mkdirs() }
    private val kokoroDir = File(dir, "kokoro").apply { mkdirs() }
    private val file = File(dir.parentFile, "voices.json")

    /** Avisos de la última limpieza/importación (ruido, saturación, duración…). */
    @Volatile var lastNotes: List<String> = emptyList()
        private set

    fun pathOf(id: String): String = File(dir, "$id.wav").absolutePath

    fun supertonicPathOf(id: String): String = File(supertonicDir, "$id.bin").absolutePath
    fun kokoroPathOf(id: String): String = File(kokoroDir, "$id.bin").absolutePath

    /** Archivo real de la voz (WAV, estilo Supertonic, lateral MediaPipe o mezcla Kokoro), o null. */
    fun fileFor(v: Voice): File? =
        when (v.engine) {
            Voice.ENGINE_SUPERTONIC ->
                TtsVoiceRef.supertonicFilePath(v.ref)?.let(::File)?.takeIf { it.isFile }
            Voice.ENGINE_MEDIAPIPE -> {
                val id = TtsVoiceRef.mediapipeId(v.ref) ?: return null
                TtsModels.list(context)
                    .filter { it.type == TtsModelType.MEDIAPIPE }
                    .map { File(MediaPipePocketModelFiles.voicesDir(it.dir), "$id.bin") }
                    .firstOrNull { it.isFile }
            }
            Voice.ENGINE_KOKORO ->
                TtsVoiceRef.kokoroFilePath(v.ref)?.let(::File)?.takeIf { it.isFile }
            else -> File(pathOf(v.id)).takeIf { it.isFile }
        }

    @Synchronized
    fun all(): List<Voice> {
        var list = if (file.exists()) VoiceLibrary.decode(context, file.readText()) else emptyList()
        val alive = list.filter { fileFor(it) != null }
        var changed = alive.size != list.size
        list = alive
        // Migración: voces laterales importadas antes de names.txt mostraban el id ASCII en vez del
        // nombre real (p. ej. «ta_ita» en lugar de «Tañita»). Se conserva el nombre de la biblioteca.
        list.filter { it.engine == Voice.ENGINE_MEDIAPIPE }.forEach { v ->
          val vId = TtsVoiceRef.mediapipeId(v.ref) ?: return@forEach
          TtsModels.list(context).filter { it.type == TtsModelType.MEDIAPIPE }.forEach { m ->
            val bin = File(MediaPipePocketModelFiles.voicesDir(m.dir), "$vId.bin")
            if (bin.isFile) MediaPipePocketModelFiles.rememberDisplayName(m.dir, vId, v.name)
          }
        }
        // Solo se incorporan WAV huérfanos de Pocket Sherpa (los archivos de otros motores no son WAV).
        val stems = dir.listFiles { f -> f.extension.equals("wav", true) }?.map { it.nameWithoutExtension }.orEmpty()
        VoiceLibrary.legacyVoices(context, list.map { it.id }.toSet(), stems).forEach { (id, name) ->
            val ms = runCatching { WavReader.parse(File(pathOf(id)).readBytes())?.seconds?.times(1000)?.toLong() }.getOrNull() ?: 0L
            list = list + Voice(id, VoiceLibrary.uniqueName(context, list, name), emptyList(), File(pathOf(id)).lastModified(), ms)
            changed = true
        }
        if (changed) file.writeText(VoiceLibrary.encode(list))
        return list
    }

    /** Guarda un WAV como voz nueva; null si los bytes no son un WAV legible. */
    @Synchronized
    fun add(bytes: ByteArray, name: String, tags: Collection<String>, clean: Boolean = true, language: String = ""): Voice? {
        var pcm = WavReader.parse(bytes) ?: return null
        val current = all()
        val id = UUID.randomUUID().toString()
        lastNotes = emptyList()
        if (clean) {
            // Se guarda la limpia como voz y la original aparte (.src) por si se quiere rehacer.
            val r = VoiceCleaner.clean(pcm.samples, pcm.sampleRate, context = context)
            lastNotes = r.report.notes
            File(dir, "$id.src").writeBytes(bytes)
            val wav = WavWriter.pcm16Mono(r.samples, r.sampleRate)
            File(pathOf(id)).writeBytes(wav)
            pcm = WavReader.parse(wav) ?: return null
        } else File(pathOf(id)).writeBytes(bytes)
        val voice =
            Voice(
                id,
                VoiceLibrary.uniqueName(context, current, name),
                VoiceLibrary.cleanTags(tags),
                System.currentTimeMillis(),
                (pcm.seconds * 1000).toLong(),
                language = VoiceLibrary.cleanLanguage(language),
            )
        file.writeText(VoiceLibrary.encode(current + voice))
        return voice
    }

    /** Guarda una muestra ya procesada por Voice Studio, sin volver a limpiarla. */
    @Synchronized
    fun addReady(bytes: ByteArray, name: String, tags: Collection<String>, score: Int = 0, notes: String = "", language: String = ""): Voice? {
        val pcm = WavReader.parse(bytes) ?: return null
        val current = all()
        val id = UUID.randomUUID().toString()
        File(pathOf(id)).writeBytes(bytes)
        val voice =
            Voice(
                id,
                VoiceLibrary.uniqueName(context, current, name),
                VoiceLibrary.cleanTags(tags),
                System.currentTimeMillis(),
                (pcm.seconds * 1000).toLong(),
                score,
                notes.trim(),
                language = VoiceLibrary.cleanLanguage(language),
            )
        file.writeText(VoiceLibrary.encode(current + voice))
        return voice
    }

    /**
     * Guarda un estilo Supertonic 3 (`voice.bin` de una sola voz, 51.760 B) en la biblioteca.
     * Acepta el `voice.bin` ya preparado; la conversión JSON → `voice.bin` la hace la UI con
     * [SupertonicVoiceStyle.desdeJson]. Devuelve null si el binario no es válido.
     */
    @Synchronized
    fun addSupertonicStyle(
        bytes: ByteArray,
        name: String,
        tags: Collection<String>,
        notes: String = "",
        language: String = "",
    ): Voice? {
        if (!SupertonicVoiceStyle.esVoiceBinUnicoValido(bytes)) return null
        val current = all()
        val id = UUID.randomUUID().toString()
        val dest = File(supertonicDir, "$id.bin")
        dest.writeBytes(bytes)
        val voice =
            Voice(
                id = id,
                name = VoiceLibrary.uniqueName(context, current, name),
                tags = VoiceLibrary.cleanTags(tags),
                createdAt = System.currentTimeMillis(),
                durationMs = 0L,
                score = 0,
                notes = notes.trim(),
                engine = Voice.ENGINE_SUPERTONIC,
                ref = TtsVoiceRef.supertonicFile(dest.absolutePath),
                language = VoiceLibrary.cleanLanguage(language),
            )
        file.writeText(VoiceLibrary.encode(current + voice))
        return voice
    }

    /**
     * Importa una voz lateral PKTV en el modelo Pocket MediaPipe activo y la registra en la
     * biblioteca. Devuelve null si no hay modelo MediaPipe activo o el archivo no es PKTV válido
     * (el motivo queda en [lastNotes]).
     */
    @Synchronized
    fun addMediaPipeVoice(
        bytes: ByteArray,
        name: String,
        tags: Collection<String>,
        notes: String = "",
        language: String = "",
    ): Voice? {
        lastNotes = emptyList()
        val model =
            TtsModels.active(context)?.takeIf { it.type == TtsModelType.MEDIAPIPE && it.complete }
                ?: run {
                    lastNotes = listOf(context.getString(R.string.ttsx_store_mediapipe_no_model))
                    return null
                }
        PocketPktv.validate(context, bytes)?.let {
            lastNotes = listOf(it)
            return null
        }
        val current = all()
        val id = UUID.randomUUID().toString()
        val voiceId = runCatching {
          MediaPipePocketModelFiles.importLateral(model.dir, bytes, name, displayName = name, context = context)
        }.getOrElse {
            lastNotes = listOf(it.message ?: context.getString(R.string.ttsx_store_mediapipe_copy_failed))
            return null
        }
        val voice =
            Voice(
                id = id,
                name = VoiceLibrary.uniqueName(context, current, name),
                tags = VoiceLibrary.cleanTags(tags),
                createdAt = System.currentTimeMillis(),
                durationMs = 0L,
                score = 0,
                notes = notes.trim(),
                engine = Voice.ENGINE_MEDIAPIPE,
                ref = TtsVoiceRef.mediapipe(voiceId),
                language = VoiceLibrary.cleanLanguage(language),
            )
        file.writeText(VoiceLibrary.encode(current + voice))
        return voice
    }

    /**
     * Guarda una mezcla de voces Kokoro ya calculada (vector de 522.240 B, 510×256 float32) en la
     * biblioteca. No clona: el vector sale de combinar voces oficiales del modelo activo.
     */
    @Synchronized
    fun addKokoroMix(
        bytes: ByteArray,
        langCode: String,
        name: String,
        tags: Collection<String>,
        notes: String = "",
    ): Voice? {
        lastNotes = emptyList()
        if (bytes.size != KokoroVoiceMix.VOICE_BYTES) {
            lastNotes = listOf(context.getString(R.string.ttsx_store_kokoro_bad_size, KokoroVoiceMix.VOICE_BYTES))
            return null
        }
        val current = all()
        val id = UUID.randomUUID().toString()
        val dest = File(kokoroDir, "$id.bin")
        dest.writeBytes(bytes)
        val voice =
            Voice(
                id = id,
                name = VoiceLibrary.uniqueName(context, current, name),
                tags = VoiceLibrary.cleanTags(tags),
                createdAt = System.currentTimeMillis(),
                durationMs = 0L,
                score = 0,
                notes = notes.trim(),
                engine = Voice.ENGINE_KOKORO,
                ref = TtsVoiceRef.kokoroFile(dest.absolutePath, langCode),
                language = VoiceLibrary.cleanLanguage(langCode),
            )
        file.writeText(VoiceLibrary.encode(current + voice))
        return voice
    }

    /** Cambia nombre, etiquetas, notas o idioma de una voz ya guardada. */
    @Synchronized
    fun update(id: String, name: String, tags: Collection<String>, notes: String, language: String? = null) {
        val current = all()
        val voice = current.firstOrNull { it.id == id } ?: return
        val renamed =
            voice.copy(
                name = VoiceLibrary.uniqueName(context, current.filterNot { it.id == id }, name),
                tags = VoiceLibrary.cleanTags(tags),
                notes = notes.trim(),
                language = if (language != null) VoiceLibrary.cleanLanguage(language) else voice.language,
            )
        file.writeText(VoiceLibrary.encode(VoiceLibrary.withVoice(current, renamed)))
    }

    @Synchronized
    fun delete(id: String) {
        val current = all()
        val voice = current.firstOrNull { it.id == id }
        if (voice != null) {
            when (voice.engine) {
                Voice.ENGINE_SUPERTONIC ->
                    TtsVoiceRef.supertonicFilePath(voice.ref)?.let(::File)?.delete()
                Voice.ENGINE_MEDIAPIPE ->
                    TtsVoiceRef.mediapipeId(voice.ref)?.let { vId ->
                        TtsModels.list(context)
                            .filter { it.type == TtsModelType.MEDIAPIPE }
                            .forEach { m ->
                                File(MediaPipePocketModelFiles.voicesDir(m.dir), "$vId.bin").delete()
                                MediaPipePocketModelFiles.forgetDisplayName(m.dir, vId)
                            }
                    }
                Voice.ENGINE_KOKORO ->
                    TtsVoiceRef.kokoroFilePath(voice.ref)?.let(::File)?.delete()
                else -> {
                    File(pathOf(id)).delete()
                    File(dir, "$id.src").delete()
                }
            }
        } else {
            File(pathOf(id)).delete()
            File(dir, "$id.src").delete()
        }
        file.writeText(VoiceLibrary.encode(VoiceLibrary.without(current, id)))
        // Si era la predeterminada, se limpia; las de personajes caen solas a la predeterminada.
        val settings = TtsSettingsStore(context)
        val wasRef = voice?.ref?.takeIf { it.isNotBlank() } ?: pathOf(id)
        if (settings.defaultVoicePath() == wasRef || settings.defaultVoicePath() == pathOf(id)) {
            settings.setDefaultVoicePath(null)
        }
    }
}
