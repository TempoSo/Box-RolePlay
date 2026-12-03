package com.google.ai.edge.gallery.data.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterBudgetTest {

  private fun card(
    description: String = "",
    personality: String = "",
    scenario: String = "",
    first: String = "",
    alternates: List<String> = emptyList(),
    examples: String = "",
    system: String = "",
    post: String = "",
    notes: String = "",
    lorebookJson: String = "",
  ) = CharacterCard(
    name = "Liege",
    description = description,
    personality = personality,
    scenario = scenario,
    firstMessage = first,
    alternateGreetings = alternates,
    exampleMessages = examples,
    systemPrompt = system,
    postHistoryInstructions = post,
    creatorNotes = notes,
    characterBookJson = lorebookJson,
  )

  @Test
  fun `una tarjeta pequena no genera avisos`() {
    val report =
      CharacterBudget.analyze(
        card = card(description = "x".repeat(300), first = "Hola, viajero."),
        maxTokens = 4096,
      )
    assertEquals(CharacterBudget.Severity.OK, report.level)
    assertTrue(report.percent < 10)
    assertTrue(report.promptTokens > 0)
    assertFalse(report.warnings.any { it.severity == CharacterBudget.Severity.CRITICAL })
  }

  @Test
  fun `el dialogo de ejemplo es el campo que mas pesa`() {
    val report =
      CharacterBudget.analyze(
        card = card(description = "x".repeat(200), examples = "y".repeat(9000)),
        maxTokens = 4096,
      )
    assertTrue(report.percent >= 70)
    val heavy = report.parts.maxByOrNull { it.tokens }!!
    assertEquals("Diálogo de ejemplo", heavy.label)
    assertTrue(report.warnings.any { it.text.contains("Diálogo de ejemplo") })
  }

  @Test
  fun `el saludo elegido cambia el tamano del prompt`() {
    val small = "a".repeat(200)
    val huge = "b".repeat(3000)
    val base = card(first = small, alternates = listOf(huge))
    // Sin saludo concreto se mide el peor caso (el más largo); al elegir el corto baja el prompt.
    val worst = CharacterBudget.analyze(base, maxTokens = 4096)
    val picked = CharacterBudget.analyze(base, maxTokens = 4096, greeting = small)

    assertFalse(worst.greetingPicked)
    assertTrue(picked.greetingPicked)
    assertTrue(picked.greetingTokens < worst.greetingTokens)
    assertTrue(picked.promptTokens < worst.promptTokens)
    // El peor caso usa el saludo más largo (3000 caracteres).
    assertEquals(ContextWindowPlanner.estimateTokens(huge), worst.greetingTokens)
  }

  @Test
  fun `los saludos alternativos no entran en el prompt`() {
    val sinAlternativos = CharacterBudget.analyze(card(first = "Hola."), maxTokens = 4096)
    // Cada alternativo es distinto (no se deduplican) y mide 1500 caracteres.
    val alternates = List(18) { i -> i.toString().padStart(10, '0') + "z".repeat(1490) }
    val conAlternativos =
      CharacterBudget.analyze(
        card(first = "Hola.", alternates = alternates),
        maxTokens = 4096,
        greeting = "Hola.",
      )
    assertEquals(sinAlternativos.promptTokens, conAlternativos.promptTokens)
    assertEquals(19, conAlternativos.greetingCount)
    assertEquals("Hola.".length + 18 * 1500, conAlternativos.greetingChars)
    assertTrue(conAlternativos.warnings.any { it.text.contains("saludos alternativos") })
  }

  @Test
  fun `lee el lorebook y avisa de sus entradas`() {
    val json =
      LorebookMatcher.encode(
        List(29) { i ->
          LoreEntry(
            keys = listOf("clave$i"),
            content = "entrada $i " + "lore ".repeat(40),
            insertionOrder = i,
          )
        }
      )
    val report =
      CharacterBudget.analyze(
        card(first = "Hola.", lorebookJson = json),
        maxTokens = 4096,
        loreMaxEntries = 3,
      )

    assertEquals(29, report.loreEntries)
    assertTrue(report.loreTokens > 0)
    assertTrue(report.warnings.any { it.text.contains("lorebook") })
    // El lore no se suma al prompt fijo: solo entra lo que case en cada turno.
    val sinLore = CharacterBudget.analyze(card(first = "Hola."), maxTokens = 4096, loreMaxEntries = 3)
    assertEquals(sinLore.promptTokens, report.promptTokens)
  }

  @Test
  fun `sin modelo explica que no se puede medir`() {
    val report = CharacterBudget.analyze(card(first = "Hola."), maxTokens = 0)
    assertEquals(0, report.percent)
    assertEquals(0f, report.fraction)
    assertTrue(report.warnings.any { it.text.contains("modelo") })
  }

  @Test
  fun `el prompt que no cabe se marca critico`() {
    val report = CharacterBudget.analyze(card(first = "Hola.", examples = "y".repeat(12000)), maxTokens = 2048)
    assertEquals(CharacterBudget.Severity.CRITICAL, report.level)
    assertEquals(100f, report.fraction * 100f, 0.01f)
    assertEquals(0, report.freeTokens)
  }

  @Test
  fun `group separa los miles`() {
    assertEquals("0", CharacterBudget.group(0))
    assertEquals("999", CharacterBudget.group(999))
    assertEquals("1.000", CharacterBudget.group(1000))
    assertEquals("27.275", CharacterBudget.group(27275))
    assertEquals("-1.500", CharacterBudget.group(-1500))
  }
}
