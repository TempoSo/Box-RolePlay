package com.google.ai.edge.gallery.tts

import android.content.Context
import com.google.ai.edge.gallery.data.characters.TtsSettingsStore
import com.google.ai.edge.gallery.data.characters.WavReader
import java.io.File
import java.util.UUID

/**
 * Biblioteca de voces propias (BUG-041): cada voz es `tts/voices/<id>.wav` y la lista, con nombre y
 * etiquetas, va en `tts/voices.json`. Los WAV de versiones anteriores (`default.wav`, `char_*.wav`)
 * se incorporan solos como voces con nombre la primera vez que se lee la lista.
 */
class VoiceStore(private val context: Context) {
    private val dir = TtsFiles.voicesDir(context)
    private val file = File(dir.parentFile, "voices.json")

    /** Avisos de la última limpieza (ruido, saturación, duración…). */
    @Volatile var lastNotes: List<String> = emptyList()
        private set

    fun pathOf(id: String): String = File(dir, "$id.wav").absolutePath

    @Synchronized
    fun all(): List<Voice> {
        var list = if (file.exists()) VoiceLibrary.decode(file.readText()) else emptyList()
        // Se descartan voces cuyo archivo ya no existe y se incorporan los WAV antiguos.
        val alive = list.filter { File(pathOf(it.id)).exists() }
        var changed = alive.size != list.size
        list = alive
        val stems = dir.listFiles { f -> f.extension.equals("wav", true) }?.map { it.nameWithoutExtension }.orEmpty()
        VoiceLibrary.legacyVoices(list.map { it.id }.toSet(), stems).forEach { (id, name) ->
            val ms = runCatching { WavReader.parse(File(pathOf(id)).readBytes())?.seconds?.times(1000)?.toLong() }.getOrNull() ?: 0L
            list = list + Voice(id, VoiceLibrary.uniqueName(list, name), emptyList(), File(pathOf(id)).lastModified(), ms)
            changed = true
        }
        if (changed) file.writeText(VoiceLibrary.encode(list))
        return list
    }

    /** Guarda un WAV como voz nueva; null si los bytes no son un WAV legible. */
    @Synchronized
    fun add(bytes: ByteArray, name: String, tags: Collection<String>, clean: Boolean = true): Voice? {
        var pcm = WavReader.parse(bytes) ?: return null
        val current = all()
        val id = UUID.randomUUID().toString()
        lastNotes = emptyList()
        if (clean) {
            // Se guarda la limpia como voz y la original aparte (.src) por si se quiere rehacer.
            val r = VoiceCleaner.clean(pcm.samples, pcm.sampleRate)
            lastNotes = r.report.notes
            File(dir, "$id.src").writeBytes(bytes)
            val wav = WavWriter.pcm16Mono(r.samples, r.sampleRate)
            File(pathOf(id)).writeBytes(wav)
            pcm = WavReader.parse(wav) ?: return null
        } else File(pathOf(id)).writeBytes(bytes)
        val voice =
            Voice(id, VoiceLibrary.uniqueName(current, name), VoiceLibrary.cleanTags(tags), System.currentTimeMillis(), (pcm.seconds * 1000).toLong())
        file.writeText(VoiceLibrary.encode(current + voice))
        return voice
    }

    /** Guarda una muestra ya procesada por Voice Studio, sin volver a limpiarla. */
    @Synchronized
    fun addReady(bytes: ByteArray, name: String, tags: Collection<String>, score: Int = 0, notes: String = ""): Voice? {
        val pcm = WavReader.parse(bytes) ?: return null
        val current = all()
        val id = UUID.randomUUID().toString()
        File(pathOf(id)).writeBytes(bytes)
        val voice =
            Voice(
                id,
                VoiceLibrary.uniqueName(current, name),
                VoiceLibrary.cleanTags(tags),
                System.currentTimeMillis(),
                (pcm.seconds * 1000).toLong(),
                score,
                notes.trim(),
            )
        file.writeText(VoiceLibrary.encode(current + voice))
        return voice
    }

    /** Cambia nombre, etiquetas o notas de una voz ya guardada. */
    @Synchronized
    fun update(id: String, name: String, tags: Collection<String>, notes: String) {
        val current = all()
        val voice = current.firstOrNull { it.id == id } ?: return
        val renamed =
            voice.copy(
                name = VoiceLibrary.uniqueName(current.filterNot { it.id == id }, name),
                tags = VoiceLibrary.cleanTags(tags),
                notes = notes.trim(),
            )
        file.writeText(VoiceLibrary.encode(VoiceLibrary.withVoice(current, renamed)))
    }

    @Synchronized
    fun delete(id: String) {
        val path = pathOf(id)
        File(path).delete()
        File(dir, "$id.src").delete()
        file.writeText(VoiceLibrary.encode(VoiceLibrary.without(all(), id)))
        // Si era la predeterminada, se limpia; las de personajes caen solas a la predeterminada (el archivo ya no existe).
        val settings = TtsSettingsStore(context)
        if (settings.defaultVoicePath() == path) settings.setDefaultVoicePath(null)
    }
}
