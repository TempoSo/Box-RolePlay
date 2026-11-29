package com.google.ai.edge.gallery.ui.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Forma de onda de la muestra con el tramo elegido resaltado. Arrastrando cerca de uno de los dos
 * tiradores se ajusta el recorte; el estado real sigue siendo [from]/[to] en segundos normalizados.
 */
@Composable
fun VoiceWaveform(
  peaks: FloatArray,
  from: Float,
  to: Float,
  onRange: (Float, Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestFrom = rememberUpdatedState(from)
  val latestTo = rememberUpdatedState(to)
  val latestRange = rememberUpdatedState(onRange)
  val selected = MaterialTheme.colorScheme.primary
  val rest = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
  val line = MaterialTheme.colorScheme.tertiary

  Canvas(
    modifier
      .fillMaxWidth()
      .height(88.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
      .pointerInput(Unit) {
        detectDragGestures { change, _ ->
          val a = latestFrom.value
          val b = latestTo.value
          val x = (change.position.x / size.width).coerceIn(0f, 1f)
          if (abs(x - a) <= abs(x - b)) {
            latestRange.value(x.coerceAtMost(b - 0.05f).coerceAtLeast(0f), b)
          } else {
            latestRange.value(a, x.coerceAtLeast(a + 0.05f).coerceAtMost(1f))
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
  }
}
