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
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Visualizador de la pantalla de llamada. Dibuja en un Canvas con el nivel real de voz (micrófono
 * o TTS) y una fase animada; no hace recomposición por frame ni usa blur (API 31+) para que vaya
 * fluido también en móviles modestos. El nivel llega ya suavizado con ataque rápido y caída lenta.
 */
@Composable
fun VoiceVisualizer(
  style: VoiceVisualizerStyle,
  color: Color,
  speaking: Boolean,
  listening: Boolean,
  loading: Boolean,
  level: Float,
  modifier: Modifier = Modifier,
) {
    val active = speaking || listening || loading
    val latestLevel by rememberUpdatedState(level.coerceIn(0f, 1f))
    val latestActive by rememberUpdatedState(active)
    var smooth by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                last = now
                val target = if (latestActive) latestLevel else 0f
                val tau = if (target > smooth) 0.05f else 0.24f
                smooth += (target - smooth) * (1f - exp(-dt / tau))
                if (smooth < 0.001f) smooth = 0f
                phase += dt
            }
        }
    }

    Canvas(modifier) {
        val energy = smooth
        val dim = if (loading) 0.62f else 1f
        when (style) {
            VoiceVisualizerStyle.ORBE -> drawOrbStyle(color, energy, phase, active, dim)
            VoiceVisualizerStyle.BARRAS -> drawBarsStyle(color, energy, phase, dim)
            VoiceVisualizerStyle.ONDA -> drawWaveStyle(color, energy, phase, dim)
            VoiceVisualizerStyle.ANILLO -> drawRingStyle(color, energy, phase, dim)
        }
    }
}

private fun DrawScope.drawOrbStyle(color: Color, energy: Float, phase: Float, active: Boolean, dim: Float) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val minSide = minOf(size.width, size.height)
    val pulse = if (active) 1f + 0.035f * sin(phase * 2.4f) else 0.96f + 0.02f * sin(phase * 1.2f)
    val haloRadius = minSide * (0.44f + 0.09f * energy) * pulse
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        color.copy(alpha = 0.72f * dim),
                        color.copy(alpha = 0.30f * dim),
                        Color.Transparent,
                    ),
                center = center,
                radius = haloRadius,
            ),
        radius = haloRadius,
        center = center,
    )
    // Aro exterior fino que respira con la voz.
    drawCircle(
        color = color.copy(alpha = (0.18f + 0.25f * energy) * dim),
        radius = minSide * (0.34f + 0.05f * energy) * pulse,
        center = center,
        style = Stroke(width = (1.6f).dpToPx(this)),
    )
    val coreRadius = minSide * (0.20f + 0.035f * energy) * pulse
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
        radius = coreRadius * 0.28f,
        center = Offset(center.x - coreRadius * 0.30f, center.y - coreRadius * 0.34f),
    )
}

private fun DrawScope.drawBarsStyle(color: Color, energy: Float, phase: Float, dim: Float) {
    val count = 27
    val usableWidth = size.width * 0.82f
    val gap = usableWidth / (count - 1)
    val barWidth = (gap * 0.46f).coerceAtLeast(2.2.dp.toPx())
    val maxHalf = size.height * 0.36f
    val centerY = size.height / 2f
    val left = size.width / 2f - usableWidth / 2f
    val idle = 0.055f
    for (i in 0 until count) {
        val t = (i - (count - 1) / 2f) / ((count - 1) / 2f) // -1..1
        val envelope = (1f - t * t).coerceAtLeast(0f).let { sqrt(it) }
        val speed = 4.4f
        val modulation =
            0.62f + 0.26f * sin(phase * 1.9f + i * 0.62f) +
                0.12f * sin(phase * 3.7f - i * 0.45f)
        val amplitude = (idle + energy * 0.94f) * envelope * modulation.coerceAtLeast(0.18f)
        val half = maxHalf * amplitude
        val x = left + i * gap - barWidth / 2f
        drawRoundRect(
            brush =
                Brush.verticalGradient(
                    colors =
                        listOf(
                            color.copy(alpha = 0.95f * dim),
                            color.copy(alpha = 0.42f * dim),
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
    val pi = PI.toFloat()
    val centerY = size.height / 2f
    val samples = 64
    val baseAmp = size.height * (0.055f + energy * 0.27f)
    for (layer in 0..2) {
        val path = Path()
        val layerAmp = baseAmp * (1f - layer * 0.20f)
        val layerAlpha = (0.34f + layer * 0.20f) * dim
        for (i in 0..samples) {
            val t = i / samples.toFloat()
            val x = t * size.width
            val env = sin(pi * t).coerceAtLeast(0f).let { sqrt(it) }
            val a = t * pi * 2.4f + phase * (1.8f + layer * 0.35f) + layer * 1.2f
            val b = t * pi * 5.2f - phase * (1.2f + layer * 0.22f) + layer
            val y =
                centerY +
                    env * layerAmp *
                        (sin(a) * 0.78f + sin(b) * 0.26f + 0.18f * sin(phase * 2.1f + t * 4f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color.copy(alpha = layerAlpha),
            style =
                Stroke(
                    width = (2.2f + (2 - layer) * 0.9f).dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
        )
    }
}

private fun DrawScope.drawRingStyle(color: Color, energy: Float, phase: Float, dim: Float) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val minSide = minOf(size.width, size.height)
    val pulse = 1f + 0.035f * sin(phase * 2.2f)
    val haloRadius = minSide * (0.35f + 0.07f * energy) * pulse
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        color.copy(alpha = 0.62f * dim),
                        color.copy(alpha = 0.20f * dim),
                        Color.Transparent,
                    ),
                center = center,
                radius = haloRadius,
            ),
        radius = haloRadius,
        center = center,
    )
    val bars = 40
    val inner = minSide * (0.20f + 0.012f * energy) * pulse
    val maxLen = minSide * (0.055f + 0.18f * energy)
    val rotation = phase * 0.12f
    for (i in 0 until bars) {
        val angle = (i / bars.toFloat()) * (2f * PI.toFloat()) + rotation
        val harmonic =
            0.58f + 0.27f * sin(phase * 4.0f + i * 0.72f) +
                0.15f * sin(phase * 2.3f - i * 0.38f)
        val len = maxLen * harmonic.coerceAtLeast(0.16f) + 1.8.dp.toPx()
        val c = cos(angle)
        val s = sin(angle)
        val start = Offset(center.x + c * inner, center.y + s * inner)
        val end = Offset(center.x + c * (inner + len), center.y + s * (inner + len))
        drawLine(
            color = color.copy(alpha = (0.48f + 0.42f * harmonic.coerceIn(0f, 1f)) * dim),
            start = start,
            end = end,
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
    val coreRadius = minSide * (0.135f + 0.025f * energy) * pulse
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
        color = color.copy(alpha = (0.22f + 0.22f * energy) * dim),
        radius = minSide * 0.285f,
        center = center,
        style = Stroke(width = 1.4.dp.toPx()),
    )
}

/** Convierte dp en px dentro del DrawScope sin depender de Density global. */
private fun Float.dpToPx(scope: DrawScope): Float = scope.density * this
