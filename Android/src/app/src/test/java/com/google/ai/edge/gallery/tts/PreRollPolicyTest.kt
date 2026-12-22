package com.google.ai.edge.gallery.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreRollPolicyTest {
  private fun snap(
    chunks: Int,
    queued: Long,
    min: Long = 1500,
    done: Boolean = false,
    inProgress: Boolean = false,
    startedAt: Long = 0,
    estimated: Long = 0,
    last: Long = 0,
    now: Long = 0,
  ) = PreRollPolicy.Snapshot(
    chunksReady = chunks,
    queuedAudioMs = queued,
    minAudioMs = min,
    producerDone = done,
    synthInProgress = inProgress,
    synthStartedAtMs = startedAt,
    estimatedSynthMs = estimated,
    lastSynthMs = last,
    nowMs = now,
  )

  @Test fun motorRapidoArrancaConUnaFraseCuandoLaSiguienteSeEstaSintetizando() {
    // Supertonic: primera frase 4 s de audio, siguiente ~2,4 s de síntesis.
    // Con la segunda ya en síntesis, 4 s cubren de sobra lo que falta.
    val s = snap(chunks = 1, queued = 4000, min = 2400, inProgress = true, startedAt = 1000, estimated = 2400, now = 1000)
    assertTrue(PreRollPolicy.shouldStart(s))
    // Si aún se está esperando texto del LLM (sin síntesis en curso) no se arranca con una sola.
    assertFalse(PreRollPolicy.shouldStart(s.copy(synthInProgress = false, lastSynthMs = 2400)))
  }

  @Test fun motorLentoEsperaLaSegundaFraseSalvoQueLaPrimeraCubraLoQueFalta() {
    // MediaPipe: primera frase 8,4 s de audio; segunda ~16 s de síntesis.
    val inicio = snap(chunks = 1, queued = 8400, min = 1500, inProgress = true, startedAt = 0, estimated = 16000, now = 0)
    assertFalse("no debe arrancar si la segunda tarda más que el audio de la primera", PreRollPolicy.shouldStart(inicio))
    // Cuando ya han pasado 11 s de síntesis, quedan ~5 s: el audio de la primera ya lo cubre.
    val avanzado = inicio.copy(nowMs = 11_000)
    assertTrue(PreRollPolicy.shouldStart(avanzado))
    // Con dos frases completas arranca siempre (tope).
    assertTrue(PreRollPolicy.shouldStart(snap(chunks = 2, queued = 1000, inProgress = true)))
    // Si el productor terminó (respuesta de una sola frase), también arranca.
    assertTrue(PreRollPolicy.shouldStart(snap(chunks = 1, queued = 500, done = true)))
  }

  @Test fun elMargenDeSeguridadAumentaElObjetivo() {
    val base = snap(chunks = 1, queued = 1000, min = 1500, inProgress = true, startedAt = 0, estimated = 4000, now = 2000)
    // Quedan 2000 ms; con 20 % + 250 ms el objetivo es 2650 ms (mayor que el mínimo).
    assertEquals(2650L, PreRollPolicy.targetCushionMs(base))
    assertFalse(PreRollPolicy.shouldStart(base.copy(queuedAudioMs = 2600)))
    assertTrue(PreRollPolicy.shouldStart(base.copy(queuedAudioMs = 2650)))
  }

  @Test fun reanudarUsaElMismoCriterioYNoReanudaSinColaSuficiente() {
    val pausa = snap(chunks = 2, queued = 1000, min = 1500, inProgress = true, startedAt = 0, estimated = 4000, now = 3000)
    assertFalse(PreRollPolicy.shouldResume(pausa))
    // Queda 1 s; el mínimo de reanudación (1,5 s) manda.
    assertEquals(1500L, PreRollPolicy.targetCushionMs(pausa))
    assertFalse(PreRollPolicy.shouldResume(pausa.copy(queuedAudioMs = 1499)))
    assertTrue(PreRollPolicy.shouldResume(pausa.copy(queuedAudioMs = 1500)))
    // Si el productor sigue esperando texto, no se reanuda con un solo bloque antiguo.
    assertFalse(PreRollPolicy.shouldResume(pausa.copy(synthInProgress = false, queuedAudioMs = 9000)))
    assertTrue(PreRollPolicy.shouldResume(pausa.copy(producerDone = true, queuedAudioMs = 100)))
  }

  @Test fun synthTimingEstimaPorCaracteresYDescuentaElTiempoTranscurrido() {
    val t = SynthTiming()
    t.onStart(100, 0)
    t.onDone(100, 4000) // 40 ms/car
    t.onStart(50, 10_000)
    val s = t.snapshot(nowMs = 12_000, queuedAudioMs = 3000, minAudioMs = 1500, chunksReady = 1, producerDone = false)
    assertTrue(s.synthInProgress)
    assertEquals(2000L, s.estimatedSynthMs)
    assertEquals(0L, PreRollPolicy.remainingSynthMs(s))
  }
}
