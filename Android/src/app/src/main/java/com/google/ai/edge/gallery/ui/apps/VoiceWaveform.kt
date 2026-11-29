package com.google.ai.edge.gallery.ui.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Forma de onda con tres zonas: tocar coloca el cursor, arrastrar cerca de un tirador mueve ese
 * extremo y arrastrar por el centro desplaza todo el tramo sin cambiar su duración.
 */
@Composable
fun VoiceWaveform(
  peaks: FloatArray,
  from: Float,
  to: Float,
  cursor: Float = 0f,
  onRange: (Float, Float) -> Unit,
  onCursor: (Float) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val latestFrom = rememberUpdatedState(from)
  val latestTo = rememberUpdatedState(to)
  val latestRange = rememberUpdatedState(onRange)
  val latestCursor = rememberUpdatedState(onCursor)
  val selected = MaterialTheme.colorScheme.primary
  val rest = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
  val line = MaterialTheme.colorScheme.tertiary
  val cursorColor = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.7f)

  Canvas(
    modifier
      .fillMaxWidth()
      .height(88.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
      .pointerInput(Unit) {
        detectTapGestures { offset ->
          val x = (offset.x / size.width).coerceIn(0f, 1f)
          latestCursor.value(x)
          val a = latestFrom.value
          val b = latestTo.value
          if (abs(x - a) <= abs(x - b)) {
            latestRange.value(x.coerceAtMost(b - 0.05f).coerceAtLeast(0f), b)
          } else {
            latestRange.value(a, x.coerceAtLeast(a + 0.05f).coerceAtMost(1f))
          }
        }
      }
      .pointerInput(Unit) {
        detectDragGestures { change, _ ->
          val a = latestFrom.value
          val b = latestTo.value
          val x = (change.position.x / size.width).coerceIn(0f, 1f)
          latestCursor.value(x)
          when {
            abs(x - a) <= 0.05f -> latestRange.value(x.coerceAtMost(b - 0.05f).coerceAtLeast(0f), b)
            abs(x - b) <= 0.05f -> latestRange.value(a, x.coerceAtLeast(a + 0.05f).coerceAtMost(1f))
            x in (a + 0.05f)..(b - 0.05f) -> {
              val width = b - a
              val start = (x - width / 2f).coerceAtLeast(0f)
              latestRange.value(start, (start + width).coerceAtMost(1f))
            }
            else -> {
              if (abs(x - a) <= abs(x - b)) latestRange.value(x.coerceAtMost(b - 0.05f).coerceAtLeast(0f), b)
              else latestRange.value(a, x.coerceAtLeast(a + 0.05f).coerceAtMost(1f))
            }
          }
          change.consume()
        }
      }
  ) {
    val count = peaks.size.coerceAtLeast(1)
    val barW = size.width / count
    for (i in 0 until count) {
      val p = peaks.getOrElse(i) { 0f }.coerceIn(0f, 1f)
      val h = (p * size.height * 0.78f).coerceAtLeast(3f)
      val fraction = (i + 0.5f) / count
      val color = if (fraction >= latestFrom.value && fraction <= latestTo.value) selected else rest
      drawRect(color = color, topLeft = Offset(i * barW, (size.height - h) / 2f), size = Size(barW * 0.72f, h))
    }
    val x1 = size.width * latestFrom.value
    val x2 = size.width * latestTo.value
    drawLine(color = line, start = Offset(x1, 0f), end = Offset(x1, size.height), strokeWidth = 3f)
    drawLine(color = line, start = Offset(x2, 0f), end = Offset(x2, size.height), strokeWidth = 3f)
    drawLine(
      color = cursorColor,
      start = Offset(size.width * cursor, 0f),
      end = Offset(size.width * cursor, size.height),
      strokeWidth = 1f,
      pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)),
    )
  }
}

/** Medidor de entrada durante la grabación: 24 LEDs de -60 a 0 dBFS. */
@Composable
fun VoiceMeter(level: Float, modifier: Modifier = Modifier) {
  val db = if (level <= 1e-5f) -60f else (20 * kotlin.math.log10(level.toDouble())).toFloat().coerceIn(-60f, 0f)
  val lit = ((db + 60f) / 60f * 24f).coerceIn(0f, 24f)
  val shape = RoundedCornerShape(6.dp)
  val background = MaterialTheme.colorScheme.surfaceVariant
  val red = MaterialTheme.colorScheme.error
  val amber = androidx.compose.ui.graphics.Color(0xFFFFC107)
  val green = androidx.compose.ui.graphics.Color(0xFF4CAF50)
  Canvas(
    modifier
      .fillMaxWidth()
      .height(14.dp)
      .clip(shape)
      .background(background)
  ) {
    val gap = 3f
    val w = (size.width - gap * 23f) / 24f
    for (i in 0 until 24) {
      val color =
        when {
          i >= 21 -> red
          i >= 17 -> amber
          else -> green
        }
      drawRect(
        color = color.copy(alpha = if (i < lit) 1f else 0.16f),
        topLeft = Offset(i * (w + gap), 0f),
        size = Size(w, size.height),
      )
    }
  }
}
