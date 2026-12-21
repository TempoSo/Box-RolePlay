package com.google.ai.edge.gallery.ui.common.chat

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.characters.VoiceVisualizerStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Visualizador de la pantalla de llamada. Dibuja en un Canvas con el nivel real de voz (micrófono
 * o TTS) y no hace recomposición por frame ni usa blur (API 31+) para que vaya fluido también en
 * móviles modestos.
 *
 * El nivel llega ya suavizado con ataque rápido y caída más lenta, pero aquí se vuelve a filtrar
 * para evitar saltos bruscos entre frames. **Toda** modulación (pulso, onda, barras, rotación) va
 * multiplicada por la energía real: en silencio el visualizador queda quieto y solo se mueve
 * cuando el micrófono o la voz del personaje suenan de verdad.
 */
@Composable
fun VoiceVisualizer(
  style: VoiceVisualizerStyle,
  color: Color,
  speaking: Boolean,
  listening: Boolean,
  loading: Boolean,
  level: Float,
  /**
   * El modelo está pensando/generando pero no hay voz todavía: el visualizador respira solo con una
   * amplitud baja (como antes del cambio de «seguir solo la voz») para no quedarse congelado.
   */
  thinking: Boolean = false,
  modifier: Modifier = Modifier,
) {
    val active = speaking || listening || loading
    val latestLevel by rememberUpdatedState(level.coerceIn(0f, 1f))
    val latestActive by rememberUpdatedState(active)
    val latestThinking by rememberUpdatedState(thinking && !speaking)
    var smooth by remember { mutableFloatStateOf(0f) }
    var breathMix by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                last = now
                val target = if (latestActive) latestLevel else 0f
                // Ataque algo más lento que antes para que un pico no dispare el dibujo y caída
                // suave; por debajo del umbral se considera silencio real y se apaga del todo.
                val tau = if (target > smooth) 0.06f else 0.22f
                smooth += (target - smooth) * (1f - exp(-dt / tau))
                if (smooth < 0.004f) smooth = 0f
                // Mezcla del «respirar» del estado pensando: entra y sale suave al empezar/parar.
                val breathTarget = if (latestThinking) 1f else 0f
                breathMix += (breathTarget - breathMix) * (1f - exp(-dt / 0.28f))
                if (breathMix < 0.001f) breathMix = 0f
                phase += dt
            }
        }
    }

    Canvas(modifier) {
        // Mientras piensa sin voz: latido lento y suave (0,08–0,24). Si llega voz (micrófono o
        // TTS), manda la energía real y el respirar casi desaparece.
        val breath = breathMix * (0.16f + 0.08f * sin(phase * 1.8f))
        val energy = (smooth + (1f - smooth) * breath).coerceIn(0f, 1f)
        val dim = if (loading) 0.62f else 1f
        when (style) {
            VoiceVisualizerStyle.ORBE -> drawOrbStyle(color, energy, phase, dim)
            VoiceVisualizerStyle.BARRAS -> drawBarsStyle(color, energy, phase, dim)
            VoiceVisualizerStyle.ONDA -> drawWaveStyle(color, energy, phase, dim)
            VoiceVisualizerStyle.ANILLO -> drawRingStyle(color, energy, phase, dim)
        }
    }
}

private fun DrawScope.drawOrbStyle(color: Color, energy: Float, phase: Float, dim: Float) {
    val e = energy.coerceIn(0f, 1f)
    val center = Offset(size.width / 2f, size.height / 2f)
    val minSide = minOf(size.width, size.height)
    // El «latido» solo existe cuando hay voz: en silencio el orbe queda completamente quieto.
    val breath = 1f + 0.022f * sin(phase * 2.2f) * e
    val haloRadius = minSide * (0.36f + 0.10f * e) * breath
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        color.copy(alpha = (0.38f + 0.34f * e) * dim),
                        color.copy(alpha = (0.16f + 0.16f * e) * dim),
                        Color.Transparent,
                    ),
                center = center,
                radius = haloRadius,
            ),
        radius = haloRadius,
        center = center,
    )
    // Aro exterior fino que crece con la voz.
    drawCircle(
        color = color.copy(alpha = (0.16f + 0.34f * e) * dim),
        radius = minSide * (0.30f + 0.07f * e) * breath,
        center = center,
        style = Stroke(width = (1.4f + 1.0f * e).dp.toPx()),
    )
    val coreRadius = minSide * (0.17f + 0.05f * e) * breath
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        Color.White.copy(alpha = 0.92f * dim),
                        color.copy(alpha = 0.98f * dim),
                        color.copy(alpha = 0.72f * dim),
                    ),
                center = Offset(center.x - coreRadius * 0.18f, center.y - coreRadius * 0.22f),
                radius = coreRadius * 1.5f,
            ),
        radius = coreRadius,
        center = center,
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.35f * dim),
        radius = coreRadius * 0.26f,
        center = Offset(center.x - coreRadius * 0.30f, center.y - coreRadius * 0.34f),
    )
}

private fun DrawScope.drawBarsStyle(color: Color, energy: Float, phase: Float, dim: Float) {
    val e = energy.coerceIn(0f, 1f)
    val count = 27
    val usableWidth = size.width * 0.82f
    val gap = usableWidth / (count - 1)
    val barWidth = (gap * 0.46f).coerceAtLeast(2.2.dp.toPx())
    val maxHalf = size.height * 0.34f
    val minHalf = 1.6.dp.toPx()
    val centerY = size.height / 2f
    val left = size.width / 2f - usableWidth / 2f
    for (i in 0 until count) {
        val t = (i - (count - 1) / 2f) / ((count - 1) / 2f) // -1..1
        val envelope = sqrt((1f - t * t).coerceAtLeast(0f))
        // Patrón fijo por barra: da forma de ecualizador sin que las barras «bailen» solas.
        val shape = 0.62f + 0.38f * abs(sin(i * 1.37f + 0.6f))
        val wave = 0.10f * e * sin(phase * 3.2f + i * 0.63f)
        val amplitude = (e * envelope * shape + wave).coerceIn(0f, 1f)
        val half = minHalf + maxHalf * amplitude
        val x = left + i * gap - barWidth / 2f
        drawRoundRect(
            brush =
                Brush.verticalGradient(
                    colors =
                        listOf(
                            color.copy(alpha = (0.94f * dim) * (0.35f + 0.65f * e)),
                            color.copy(alpha = (0.44f * dim) * (0.35f + 0.65f * e)),
                        ),
                    startY = centerY - half,
                    endY = centerY + half,
                ),
            topLeft = Offset(x, centerY - half),
            size = Size(barWidth, half * 2f),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
        )
    }
}

private fun DrawScope.drawWaveStyle(color: Color, energy: Float, phase: Float, dim: Float) {
    val e = energy.coerceIn(0f, 1f)
    val pi = PI.toFloat()
    val centerY = size.height / 2f
    val samples = 64
    // Sin voz la onda es una línea plana; toda la altura sale de la energía real.
    val baseAmp = size.height * 0.29f * e
    for (layer in 0..2) {
        val path = Path()
        val layerAmp = baseAmp * (1f - layer * 0.20f)
        val layerAlpha = (0.34f + layer * 0.20f) * dim * (0.45f + 0.55f * e)
        for (i in 0..samples) {
            val t = i / samples.toFloat()
            val x = t * size.width
            val env = sqrt(sin(pi * t).coerceAtLeast(0f))
            val a = t * pi * 2.4f + phase * (1.8f + layer * 0.35f) + layer * 1.2f
            val b = t * pi * 5.2f - phase * (1.2f + layer * 0.22f) + layer
            val y =
                centerY +
                    env * layerAmp *
                        (sin(a) * 0.78f + sin(b) * 0.26f + 0.12f * e * sin(phase * 2.1f + t * 4f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color.copy(alpha = layerAlpha),
            style =
                Stroke(
                    width = (1.8f + (2 - layer) * 0.8f).dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
        )
    }
}

private fun DrawScope.drawRingStyle(color: Color, energy: Float, phase: Float, dim: Float) {
    val e = energy.coerceIn(0f, 1f)
    val center = Offset(size.width / 2f, size.height / 2f)
    val minSide = minOf(size.width, size.height)
    val breath = 1f + 0.022f * sin(phase * 2.1f) * e
    val haloRadius = minSide * (0.31f + 0.08f * e) * breath
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        color.copy(alpha = (0.34f + 0.30f * e) * dim),
                        color.copy(alpha = (0.12f + 0.10f * e) * dim),
                        Color.Transparent,
                    ),
                center = center,
                radius = haloRadius,
            ),
        radius = haloRadius,
        center = center,
    )
    val bars = 40
    val inner = minSide * (0.20f + 0.015f * e) * breath
    val maxLen = minSide * 0.19f * e
    val rotation = phase * 0.10f * e
    for (i in 0 until bars) {
        val angle = (i / bars.toFloat()) * (2f * PI.toFloat()) + rotation
        // Patrón fijo + leve movimiento proporcional a la voz: nunca palpita en silencio.
        val shape = 0.55f + 0.45f * abs(sin(i * 1.9f + 0.4f))
        val moving = 0.12f * e * sin(phase * 3.6f + i * 0.72f)
        val harmonic = (e * shape + moving).coerceIn(0f, 1f)
        val len = maxLen * harmonic + 1.2.dp.toPx()
        val c = cos(angle)
        val s = sin(angle)
        val start = Offset(center.x + c * inner, center.y + s * inner)
        val end = Offset(center.x + c * (inner + len), center.y + s * (inner + len))
        drawLine(
            color = color.copy(alpha = (0.40f + 0.50f * harmonic) * dim),
            start = start,
            end = end,
            strokeWidth = (2.2f + 0.5f * e).dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
    val coreRadius = minSide * (0.135f + 0.03f * e) * breath
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        Color.White.copy(alpha = 0.92f * dim),
                        color.copy(alpha = 0.98f * dim),
                        color.copy(alpha = 0.66f * dim),
                    ),
                center = Offset(center.x - coreRadius * 0.18f, center.y - coreRadius * 0.22f),
                radius = coreRadius * 1.6f,
            ),
        radius = coreRadius,
        center = center,
    )
    drawCircle(
        color = color.copy(alpha = (0.18f + 0.28f * e) * dim),
        radius = minSide * 0.285f,
        center = center,
        style = Stroke(width = 1.4f.dp.toPx()),
    )
}

/** Convierte dp en px dentro del DrawScope sin depender de Density global. */
private fun Float.dpToPx(scope: DrawScope): Float = scope.density * this
