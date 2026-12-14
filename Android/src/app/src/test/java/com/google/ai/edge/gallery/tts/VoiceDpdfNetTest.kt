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
