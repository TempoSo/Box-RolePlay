package com.google.ai.edge.gallery.data.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** El resumen de escena debe funcionar con los formatos reales de las tarjetas de chub. */
class SceneCardSummaryTest {

    @Test
    fun labeledCardDropsNameAndKeepsDescription() {
        val description =
            """
            Name: Rory
            Gender: Female
            Orientation: Lesbian
            Appearance: Androgynous, handsome, auburn hair, ponytail, green eyes.
            Personality: Confident, cocky, boisterous.
            Quote: I like three things. Drinking, fighting and my own face!
            Description: Rory lives life spontaneously and doesn't worry about consequences. She drinks at bars and gets into scraps.
            """
                .trimIndent()
        val summary = SceneCardSummary.of(description, "Cocky, confident, boisterous", "Rory")
        assertFalse(summary.contains("Name:", ignoreCase = true))
        assertFalse(summary.contains("Gender:", ignoreCase = true))
        assertTrue(summary.contains("Rory lives life spontaneously"))
        assertTrue(summary.length <= SceneCardSummary.MAX_CHARS)
        // La personalidad ya está en una sección: no se repite al final.
        assertEquals(1, Regex("cocky", RegexOption.IGNORE_CASE).findAll(summary).count())
    }

    @Test
    fun xmlCardKeepsSeveralSections() {
        val description =
            """
            <concept>Katya is a 21 years old girl from Voronezh. She is a transfer student at NYU.</concept>
            <appearance>Katya has long white hair and piercing blue eyes.</appearance>
            <personality>Katya is dominant and smug. She mocks everyone.</personality>
            <second_life>Katya is a Bratva assassin. She has killed 21 people.</second_life>
            <additional_lore>Katya likes cats. She drives a red Mazda.</additional_lore>
            """
                .trimIndent()
        val summary = SceneCardSummary.of(description, "", "Katya")
        assertFalse(summary.contains("<"))
        assertTrue(summary.contains("Katya is a 21 years old girl"))
        assertTrue(summary.contains("dominant") || summary.contains("Bratva"))
        assertTrue(summary.length <= SceneCardSummary.MAX_CHARS)
    }

    @Test
    fun wppCardKeepsDescriptionAndPersonality() {
        val description =
            """
            [Character("Rebecca")
            {
            Source("Cyberpunk Edgerunners" + "Cyberpunk 2077")
            Species("Cyborg")
            Personality("Sharp-tongued" + "Crass" + "Loyal")
            Body("Green skin" + "Pigtailed green hair")
            Description("Rebecca is a humanoid female cyborg" + "She speaks with obscenities" + "Loyal member of her crew")
            Likes("Fighting" + "Money")
            }]
            """
                .trimIndent()
        val summary = SceneCardSummary.of(description, "Sharp-tongued, crass, loyal", "Rebecca")
        assertFalse(summary.contains("[Character"))
        assertFalse(summary.contains("Source("))
        assertFalse(summary.contains(" + "))
        assertTrue(summary.contains("Rebecca is a humanoid female cyborg"))
        assertTrue(summary.contains("Sharp-tongued"))
        assertTrue(summary.length <= SceneCardSummary.MAX_CHARS)
    }

    @Test
    fun proseCardIsCutAtSentenceBoundary() {
        val prose = "Fuka is a Japanese schoolgirl nobody knows much about. ".repeat(80)
        val summary = SceneCardSummary.of(prose, "", "Fuka")
        assertTrue(summary.length <= SceneCardSummary.MAX_CHARS)
        assertTrue(summary.startsWith("Fuka is a Japanese schoolgirl"))
        assertFalse(summary.contains("Name:"))
    }

    @Test
    fun emptyCardGivesEmptySummary() {
        assertEquals("", SceneCardSummary.of("", "", "Nadie"))
    }

    @Test
    fun scenePromptStaysSmallWithHugeCards() {
        val huge = "Description: " + "palabra ".repeat(1500)
        val prompt =
            ScenePromptBuilder.build(
                sceneName = "Prueba",
                scenePrompt = "",
                members = listOf(ScenePromptBuilder.Member("Rory", huge, "Cocky, vain")),
                userName = "Héctor",
            )
        assertTrue("el prompt no debe pasar de ~3k caracteres", prompt.length < 3000)
        assertFalse(prompt.contains("Name:", ignoreCase = true))
    }

    // W++ sin comillas (Lara Lightland): no debe llegar crudo al prompt.
    @Test
    fun wppWithoutQuotesIsParsed() {
        val description =
            "Appearance(long flowing blond hair + black glasses + green eyes) Age(23) " +
                "Description(Lara is easily carried away + has leadership skills + likes to tease people) " +
                "Goals(find a cure)"
        val summary = SceneCardSummary.of(description, "", "Lara Lightland")
        assertFalse(summary.contains("Appearance("))
        assertFalse(summary.contains(" + "))
        assertTrue(summary.contains("Lara is easily carried away"))
        assertTrue(summary.length <= SceneCardSummary.MAX_CHARS)
    }

    @Test
    fun manyCharactersShareTheBudget() {
        val members =
            (1..8).map { ScenePromptBuilder.Member("P$it", "Description: " + "palabra ".repeat(500), "") }
        val prompt = ScenePromptBuilder.build("", "", members, "Héctor")
        assertTrue("el prompt con 8 fichas no debe pasar de ~8k", prompt.length < 8000)
        assertTrue(prompt.contains("- P8"))
    }
}
