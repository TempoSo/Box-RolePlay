package com.google.ai.edge.gallery.store

/** Resultado de una página de la tienda: tarjetas y, si la API lo dice, el total de resultados. */
data class StorePage(val cards: List<StoreCard>, val total: Int?)

/** Qué números mostrar en la barra de páginas. Lógica pura. */
object StorePager {
  /** Páginas máximas que se ofrecen aunque haya más resultados (la API no garantiza más allá). */
  const val MAX_PAGES = 500

  fun totalPages(total: Int?, pageSize: Int): Int? =
    total?.takeIf { it > 0 }?.let { ((it + pageSize - 1) / pageSize).coerceIn(1, MAX_PAGES) }

  /**
   * Elementos de la barra: números de página y `null` por cada hueco vacío. La ventana es siempre
   * de 7 elementos centrada en [current] (la página actual queda en el índice 3), de modo que el
   * botón verde no se mueve del centro y la barra no cambia de ancho al avanzar. Con una sola
   * página devuelve solo esa página.
   */
  fun items(current: Int, totalPages: Int?, hasMore: Boolean): List<Int?> {
    val cur = current.coerceAtLeast(1)
    if (totalPages == null) {
      val max = if (hasMore) cur + 3 else cur
      return (cur - 3..cur + 3).map { p -> p.takeIf { it in 1..max } }
    }
    val last = totalPages.coerceAtLeast(1)
    if (last == 1) return listOf(1)
    return (cur - 3..cur + 3).map { p -> p.takeIf { it in 1..last } }
  }

  /** Página al azar distinta de [current]; con total desconocido, entre 1 y 50. */
  fun randomPage(current: Int, totalPages: Int?, rnd: java.util.Random = java.util.Random()): Int {
    val max = (totalPages ?: 50).coerceAtLeast(1)
    if (max == 1) return 1
    var p: Int
    do { p = rnd.nextInt(max) + 1 } while (p == current)
    return p
  }

  /** Tarjeta al azar entre las que aún no están añadidas; null si todas las de la página ya lo están. */
  fun randomCard(
    cards: List<StoreCard>,
    addedIds: Set<String>,
    rnd: kotlin.random.Random = kotlin.random.Random.Default,
  ): StoreCard? = cards.filter { it.id !in addedIds }.randomOrNull(rnd)
}
