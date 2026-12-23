package com.google.ai.edge.gallery.tts

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceImportTest {
    @Test fun pktvValidoYErroresDeFormato() {
        val bytes = PocketPktv.build(frames = 3)
        assertNull(PocketPktv.validate(bytes))
        assertEquals(3, PocketPktv.frames(bytes))
        assertNotNull(PocketPktv.validate(ByteArray(10)))
        assertNotNull(PocketPktv.validate(ByteArray(8 + PocketPktv.FRAME_BYTES))) // sin cabecera
        val corrupt = bytes.copyOf().also { it[0] = 'X'.code.toByte() }
        assertTrue(PocketPktv.validate(corrupt)!!.contains("PKTV"))
        val trunc = bytes.copyOf(bytes.size - 1)
        assertTrue(PocketPktv.validate(trunc)!!.contains("Tamaño"))
    }

    @Test fun mediaPipeDetectaModeloYVocesLaterales() {
        val dir = File.createTempFile("nexo_mp_test", "").let { f -> f.delete(); File(f.parentFile, "mp_${System.nanoTime()}").apply { mkdirs() } }
        try {
            assertFalse(MediaPipePocketModelFiles.looksLike(dir))
            assertEquals(listOf(MediaPipePocketModelFiles.MODEL_FILE), MediaPipePocketModelFiles.missing(dir))
            File(dir, MediaPipePocketModelFiles.MODEL_FILE).writeBytes(ByteArray(4))
            assertTrue(MediaPipePocketModelFiles.looksLike(dir))
            assertTrue(MediaPipePocketModelFiles.missing(dir).isEmpty())
            val builtIns = MediaPipePocketModelFiles.voices(dir).map { it.id }
            assertEquals(listOf("lola"), builtIns)
            val id = MediaPipePocketModelFiles.importLateral(dir, PocketPktv.build(2), "Mi Voz Nueva")
            assertEquals("mi_voz_nueva", id)
            val lateral = MediaPipePocketModelFiles.voices(dir).firstOrNull { it.id == id }
            assertTrue(lateral != null && lateral.lateral && lateral.label.startsWith("Mi Voz Nueva"))
            assertTrue(File(MediaPipePocketModelFiles.voicesDir(dir), "$id.bin").isFile)
            // Un segundo archivo con el mismo nombre no pisa el anterior.
            val id2 = MediaPipePocketModelFiles.importLateral(dir, PocketPktv.build(2), "Mi Voz Nueva")
            assertEquals("mi_voz_nueva_2", id2)
            // El archivo usa un id ASCII seguro, pero el nombre visible conserva tildes y ñ.
            val tanita = MediaPipePocketModelFiles.importLateral(dir, PocketPktv.build(2), "Tañita", "Tañita")
            assertEquals("tanita", tanita)
            assertEquals("Tañita · lateral", MediaPipePocketModelFiles.find(dir, tanita)?.label)
            assertEquals("hector", MediaPipePocketModelFiles.voiceIdFromName("Héctor"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun cadaIdiomaMuestraSusVocesRealesYNoSoloLasDeEspanol() {
        val dir = File.createTempFile("nexo_mp_lang", "").let { f -> f.delete(); File(f.parentFile, "mp_${System.nanoTime()}").apply { mkdirs() } }
        try {
            // Solo el inglés trae varias voces; los bundles de un idioma traen su voz por defecto.
            val singles =
                mapOf(
                    "es" to ("lola" to "es-ES"),
                    "fr" to ("estelle" to "fr-FR"),
                    "de" to ("juergen" to "de-DE"),
                    "pt" to ("rafael" to "pt-BR"),
                    "it" to ("giovanni" to "it-IT"),
                    "nl" to ("daan" to "nl-NL"),
                )
            for ((lang, voice) in singles) {
                dir.listFiles()!!.forEach { it.delete() }
                File(dir, "pocket_tts_${lang}_int8.litertlm").writeBytes(ByteArray(4))
                val list = MediaPipePocketModelFiles.voices(dir)
                assertEquals("$lang solo trae su voz por defecto", listOf(voice.first), list.map { it.id })
                assertEquals(voice.first, MediaPipePocketModelFiles.defaultVoice(dir).id)
                assertEquals(voice.second, list.single().locale)
                assertFalse("alba es inglesa y no debe ofrecerse en $lang", list.any { it.id == "alba" })
            }

            dir.listFiles()!!.forEach { it.delete() }
            File(dir, "pocket_tts_en_int8.litertlm").writeBytes(ByteArray(4))
            val en = MediaPipePocketModelFiles.voices(dir)
            assertEquals("alba", MediaPipePocketModelFiles.defaultVoice(dir).id)
            assertTrue(en.any { it.id == "marius" && it.locale == "en-US" })
            assertTrue(en.any { it.id == "alba" && it.locale == "en-US" })
            assertFalse(en.any { it.id == "lola" })
            assertEquals(8, en.count { it.builtIn })

            dir.listFiles()!!.forEach { it.delete() }
            File(dir, "pocket_tts_int8.litertlm").writeBytes(ByteArray(4))
            val multi = MediaPipePocketModelFiles.voices(dir)
            assertEquals(14, multi.count { it.builtIn })
            assertTrue(multi.any { it.id == "lola" && it.locale == "es-ES" })
            assertTrue(multi.any { it.id == "estelle" && it.locale == "fr-FR" })
            assertTrue(multi.any { it.id == "marius" })
            assertTrue(multi.any { it.id == "alba" && it.locale == "en-US" })

            dir.listFiles()!!.forEach { it.delete() }
            File(dir, "pocket_tts_fr_int8.litertlm").writeBytes(ByteArray(4))
            // Una voz lateral hereda el idioma del modelo (no siempre es-ES).
            val id = MediaPipePocketModelFiles.importLateral(dir, PocketPktv.build(2), "ma_voz")
            assertEquals("fr-FR", MediaPipePocketModelFiles.find(dir, id)?.locale)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun resolveCaeALaVozPorDefectoSiElIdEsDeOtroIdioma() {
        val dir = File.createTempFile("nexo_mp_resolve", "").let { f -> f.delete(); File(f.parentFile, "mp_${System.nanoTime()}").apply { mkdirs() } }
        try {
            File(dir, "pocket_tts_es_int8.litertlm").writeBytes(ByteArray(4))
            // alba es inglesa: en el bundle español se usa lola en vez de fallar al sintetizar.
            assertEquals("lola", MediaPipePocketModelFiles.resolve(dir, "alba").id)
            assertEquals("lola", MediaPipePocketModelFiles.resolve(dir, "lola").id)
            assertEquals("lola", MediaPipePocketModelFiles.resolve(dir, "desconocida").id)

            dir.listFiles()!!.forEach { it.delete() }
            File(dir, "pocket_tts_en_int8.litertlm").writeBytes(ByteArray(4))
            assertEquals("alba", MediaPipePocketModelFiles.resolve(dir, "lola").id)
            assertEquals("marius", MediaPipePocketModelFiles.resolve(dir, "marius").id)

            dir.listFiles()!!.forEach { it.delete() }
            File(dir, "pocket_tts_fr_int8.litertlm").writeBytes(ByteArray(4))
            assertEquals("estelle", MediaPipePocketModelFiles.resolve(dir, "alba").id)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun referenciaMediaPipeRoundTrip() {
        val ref = TtsVoiceRef.mediapipe("mi_voz")
        assertEquals("mi_voz", TtsVoiceRef.mediapipeId(ref))
        assertTrue(TtsVoiceRef.isMediaPipe(ref))
        assertEquals(TtsModelType.MEDIAPIPE, TtsVoiceRef.typeOf(ref))
        assertNull(TtsVoiceRef.mediapipeId("kokoro:3"))
    }

    @Test fun vocesDeOtroMotorQuedanBloqueadas() {
        val kokoro = Voice("k", "Mezcla", engine = Voice.ENGINE_KOKORO)
        val supertonic = Voice("s", "Estilo", engine = Voice.ENGINE_SUPERTONIC)
        val mediapipe = Voice("m", "Tañita", engine = Voice.ENGINE_MEDIAPIPE)
        val pocket = Voice("p", "Muestra")
        assertEquals(TtsModelType.KOKORO, VoiceLibrary.modelType(kokoro))
        assertEquals(TtsModelType.SUPERTONIC, VoiceLibrary.modelType(supertonic))
        assertEquals(TtsModelType.MEDIAPIPE, VoiceLibrary.modelType(mediapipe))
        assertEquals(TtsModelType.POCKET, VoiceLibrary.modelType(pocket))
        assertTrue(VoiceLibrary.compatibleWith(supertonic, TtsModelType.SUPERTONIC, true))
        assertFalse(VoiceLibrary.compatibleWith(kokoro, TtsModelType.SUPERTONIC, true))
        assertFalse(VoiceLibrary.compatibleWith(mediapipe, TtsModelType.SUPERTONIC, true))
        assertFalse(VoiceLibrary.compatibleWith(supertonic, TtsModelType.SUPERTONIC, false))
        assertFalse(VoiceLibrary.compatibleWith(supertonic, null, false))
    }
}
