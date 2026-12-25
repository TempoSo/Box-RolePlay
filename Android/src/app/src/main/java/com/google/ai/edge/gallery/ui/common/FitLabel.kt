package com.google.ai.edge.gallery.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.characters.HfFit

/**
 * Color de la etiqueta de ajuste a la RAM. Los tres tonos imitan Hugging Face: verde si sobra
 * memoria, ámbar si va justo y rojo si no cabe. Se usa igual en Descargas y en el navegador HF.
 */
@Composable
@ReadOnlyComposable
fun fitColor(fit: HfFit): Color =
  when (fit) {
    HfFit.GOOD -> MaterialTheme.colorScheme.tertiary
    HfFit.TIGHT -> Color(0xFFFFB300)
    HfFit.TOO_BIG -> MaterialTheme.colorScheme.error
    HfFit.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
  }

/**
 * Etiqueta compacta y coloreada: «cabe bien», «justo» o «demasiado grande». Se pinta como una
 * pastilla suave para que destaque en la tarjeta sin parecer un botón.
 */
@Composable
fun FitBadge(fit: HfFit, modifier: Modifier = Modifier, text: String = stringResource(fit.labelRes)) {
  val color = fitColor(fit)
  Box(
    modifier =
      modifier
        .background(color.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
        .padding(horizontal = 6.dp, vertical = 2.dp)
  ) {
    Text(
      text,
      style = MaterialTheme.typography.labelSmall,
      color = color,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
