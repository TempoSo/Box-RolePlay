package com.google.ai.edge.gallery.tts

import org.junit.Assert.assertEquals
import org.junit.Test

/** La referencia que se guarda debe limpiarse con el denoiser elegido, sin sorpresas. */
class VoiceDpdfNetTest {
  @Test
  fun dpdfnetMandaSiSePidioYFunciono() {
    assertEquals(
      ReferenceDenoiser.DPDFNET,
      chooseReferenceDenoiser(rnnoise = true, dpdfnet = true, preferDpdfnet = true),
    )
  }

  @Test
  fun siDpdfnetFallaCaeARnnoise() {
    assertEquals(
      ReferenceDenoiser.RNNOISE,
      chooseReferenceDenoiser(rnnoise = true, dpdfnet = false, preferDpdfnet = true),
    )
  }

  @Test
  fun sinPedirDpdfnetSeMantieneRnnoise() {
    assertEquals(
      ReferenceDenoiser.RNNOISE,
      chooseReferenceDenoiser(rnnoise = true, dpdfnet = true, preferDpdfnet = false),
    )
  }

  @Test
  fun sinNingunDenoiserSeGuardaLaSenalTalCual() {
    assertEquals(
      ReferenceDenoiser.NONE,
      chooseReferenceDenoiser(rnnoise = false, dpdfnet = false, preferDpdfnet = true),
    )
    assertEquals(
      ReferenceDenoiser.NONE,
      chooseReferenceDenoiser(rnnoise = false, dpdfnet = true, preferDpdfnet = false),
    )
  }

  @Test
  fun unaTomaYaMuyLimpiaSeGuardaSinDenoiser() {
    // SNR alto (Lola: ~66 dB): ni DPDFNet ni RNNoise, para no restar agudos a una fuente sin ruido.
    assertEquals(
      ReferenceDenoiser.NONE,
      chooseReferenceDenoiser(rnnoise = true, dpdfnet = true, preferDpdfnet = true, sourceSnrDb = 66f),
    )
    assertEquals(
      ReferenceDenoiser.NONE,
      chooseReferenceDenoiser(rnnoise = true, dpdfnet = false, preferDpdfnet = false, sourceSnrDb = CLEAN_SNR_DB),
    )
  }

  @Test
  fun unaTomaConRuidoNormalSiSeDenoisaConDpdfnet() {
    assertEquals(
      ReferenceDenoiser.DPDFNET,
      chooseReferenceDenoiser(rnnoise = true, dpdfnet = true, preferDpdfnet = true, sourceSnrDb = CLEAN_SNR_DB - 0.1f),
    )
    assertEquals(
      ReferenceDenoiser.DPDFNET,
      chooseReferenceDenoiser(rnnoise = true, dpdfnet = true, preferDpdfnet = true, sourceSnrDb = null),
    )
  }
}

class PocketFinalStopTest {
  @Test fun cierraConPuntoLosCortesPorComa() {
    assertEquals("Hola, un gusto, y gracias.", pocketFinalStop("Hola, un gusto, y gracias,"))
    assertEquals("Sigue la frase.", pocketFinalStop("Sigue la frase;"))
    assertEquals("Hay dos grupos.", pocketFinalStop("Hay dos grupos:"))
    assertEquals("Con guion.", pocketFinalStop("Con guion -"))
  }

  @Test fun dejaIgualLoQueYaTerminaBien() {
    assertEquals("Qué tal?", pocketFinalStop("¿Qué tal?"))
    assertEquals("Ya tiene punto.", pocketFinalStop("Ya tiene punto."))
    assertEquals("Sin puntuación", pocketFinalStop("Sin puntuación"))
    assertEquals("", pocketFinalStop("  "))
  }

  @Test fun quitaSignosDeAperturaYNormalizaGuiones() {
    // Config de español de Kyutai (replace_characters): quita «¡» y «¿», y «–» pasa a coma.
    assertEquals("Hola!", pocketFinalStop("¡Hola!"))
    assertEquals("Y tú, cómo estás?", pocketFinalStop("¿Y tú, cómo estás?"))
    assertEquals("Hola, mundo.", pocketFinalStop("hola, mundo,"))
    assertEquals("Pausa, y sigue.", pocketFinalStop("Pausa – y sigue."))
    assertEquals("Con guion.", pocketFinalStop("Con guion –"))
  }

  @Test fun framesDespuesDeEosMasLargosEnFrasesCortas() {
    assertEquals(6, pocketFramesAfterEos("Hola!"))
    assertEquals(6, pocketFramesAfterEos("Estoy muy bien."))
    assertEquals(5, pocketFramesAfterEos("Estoy muy bien, gracias por preguntar."))
    assertEquals(5, pocketFramesAfterEos("Como modelo de lenguaje, no tengo sentimientos."))
  }

  @Test fun reintentoDePocketSubePasosConTope() {
    assertEquals(3, pocketRetrySteps(1))
    assertEquals(3, pocketRetrySteps(2))
    assertEquals(5, pocketRetrySteps(3))
    assertEquals(7, pocketRetrySteps(5))
    assertEquals(10, pocketRetrySteps(9))
    assertEquals(10, pocketRetrySteps(10))
  }
}
