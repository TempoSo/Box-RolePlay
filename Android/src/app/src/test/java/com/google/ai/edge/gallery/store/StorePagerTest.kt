package com.google.ai.edge.gallery.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorePagerTest {
  @Test fun ventanaCentradaEnLaActual() {
    // La página actual ocupa siempre el hueco central (índice 3) aunque esté en los extremos.
    assertEquals(listOf(null, null, null, 1, 2, 3, 4), StorePager.items(1, 141, true))
    assertEquals(listOf(4, 5, 6, 7, 8, 9, 10), StorePager.items(7, 141, true))
    assertEquals(listOf(137, 138, 139, 140, 141, null, null), StorePager.items(140, 141, true))
    assertEquals(listOf(null, 1, 2, 3, 4, 5, null), StorePager.items(3, 5, true))
    assertEquals(listOf(2, 3, 4, 5, null, null, null), StorePager.items(5, 5, true))
    for (p in 1..500) {
      val items = StorePager.items(p, 500, true)
      assertEquals(7, items.size)
      assertEquals(p, items[3])
      assertEquals(items.filterNotNull().sorted(), items.filterNotNull())
    }
    assertEquals(listOf(1), StorePager.items(1, 1, false))
  }

  @Test fun sinTotalMantieneLaPaginaActualEnElCentro() {
    assertEquals(listOf(null, null, null, 1, 2, 3, 4), StorePager.items(1, null, true))
    assertEquals(listOf(6, 7, 8, 9, null, null, null), StorePager.items(9, null, false))
    assertEquals(9, StorePager.items(9, null, false)[3])
  }

  @Test fun totalDePaginas() {
    assertEquals(101, StorePager.totalPages(2001, 20))
    assertEquals(null, StorePager.totalPages(null, 20))
    assertEquals(StorePager.MAX_PAGES, StorePager.totalPages(999_999, 20))
  }

  @Test fun aleatorioNoRepiteLaActual() {
    repeat(50) { assertNotEquals(3, StorePager.randomPage(3, 10)) }
  }

  @Test fun aleatorioDePersonajeEvitaLosYaAnadidos() {
    fun card(id: String) = StoreCard("chub", id, id, "", "u", emptyList(), "", 0, 0, false)
    val cards = listOf(card("a"), card("b"), card("c"))
    repeat(20) { assertEquals("c", StorePager.randomCard(cards, setOf("a", "b"), kotlin.random.Random(it))?.id) }
    assertNull(StorePager.randomCard(cards, setOf("a", "b", "c")))
    assertNull(StorePager.randomCard(emptyList(), emptySet()))
  }
}
