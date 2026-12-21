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
            assertEquals(listOf("lola", "alba"), builtIns)
            val id = MediaPipePocketModelFiles.importLateral(dir, PocketPktv.build(2), "Mi Voz Nueva")
            assertEquals("mi_voz_nueva", id)
            assertTrue(File(MediaPipePocketModelFiles.voicesDir(dir), "$id.bin").isFile)
            assertTrue(MediaPipePocketModelFiles.voices(dir).any { it.id == id && it.lateral })
            // Un segundo archivo con el mismo nombre no pisa el anterior.
            val id2 = MediaPipePocketModelFiles.importLateral(dir, PocketPktv.build(2), "Mi Voz Nueva")
            assertEquals("mi_voz_nueva_2", id2)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun cadaIdiomaMuestraSusVocesYNoSoloLasDeEspanol() {
        val dir = File.createTempFile("nexo_mp_lang", "").let { f -> f.delete(); File(f.parentFile, "mp_${System.nanoTime()}").apply { mkdirs() } }
        try {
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
            assertTrue(multi.any { it.id == "lola" && it.locale == "es-ES" })
            assertTrue(multi.any { it.id == "estelle" && it.locale == "fr-FR" })
            assertTrue(multi.any { it.id == "marius" })

            dir.listFiles()!!.forEach { it.delete() }
            File(dir, "pocket_tts_fr_int8.litertlm").writeBytes(ByteArray(4))
            val fr = MediaPipePocketModelFiles.voices(dir)
            assertEquals("estelle", MediaPipePocketModelFiles.defaultVoice(dir).id)
            assertTrue(fr.any { it.id == "alba" && it.locale == "fr-FR" })
            // Una voz lateral hereda el idioma del modelo (no siempre es-ES).
            val id = MediaPipePocketModelFiles.importLateral(dir, PocketPktv.build(2), "ma_voz")
            assertEquals("fr-FR", MediaPipePocketModelFiles.find(dir, id)?.locale)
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
}
