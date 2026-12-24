package com.google.ai.edge.gallery.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.store.StorePager

/**
 * Barra de páginas compartida por la tienda y la biblioteca de personajes. La página actual ocupa
 * siempre el hueco central: la ventana de números se desliza a su alrededor y los huecos fuera de
 * rango quedan vacíos para que el botón verde no se desplace de un lado a otro.
 */
@Composable
fun PaginationBar(
  page: Int,
  totalPages: Int?,
  hasMore: Boolean,
  onGo: (Int) -> Unit,
  modifier: Modifier = Modifier,
  onEdit: (() -> Unit)? = null,
) {
  val items = StorePager.items(page, totalPages, hasMore)
  val canNext = if (totalPages != null) page < totalPages else hasMore
  Row(
    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier.fillMaxWidth(),
  ) {
    IconButton(
      onClick = { onGo(page - 1) },
      enabled = page > 1,
      modifier = Modifier.size(36.dp),
    ) { Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.common_previous_page)) }
    items.forEach { p ->
      if (p == null) {
        // Hueco vacío para mantener fija la posición central de la página actual.
        Spacer(Modifier.size(34.dp))
      } else {
        val sel = p == page
        Box(
          Modifier.size(34.dp).clip(RoundedCornerShape(12.dp))
            .background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            // Tocar la página actual abre el editor (si lo hay); las demás van directas.
            .clickable(enabled = !sel || onEdit != null) { if (sel) onEdit?.invoke() else onGo(p) },
          contentAlignment = Alignment.Center,
        ) {
          Text(
            "$p",
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
    IconButton(
      onClick = { onGo(page + 1) },
      enabled = canNext,
      modifier = Modifier.size(36.dp),
    ) { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.common_next_page)) }
  }
}
