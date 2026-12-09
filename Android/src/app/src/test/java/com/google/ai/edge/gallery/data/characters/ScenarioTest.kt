package com.google.ai.edge.gallery.data.characters

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenarioTest {
    private val members = listOf(
        ScenePromptBuilder.Member("Ana", "{{char}} es médica.", "seria"),
        ScenePromptBuilder.Member("Luis", "Un ladrón."),
    )

    @Test fun promptHasEverything() {
        val p = ScenePromptBuilder.build("Noche", "Un hospital en ruinas.", members, "Héctor", "Un curioso.", narrator = true)
        assertTrue(p.contains("called \"Noche\""))
        assertTrue(p.contains("Scene: Un hospital en ruinas."))
        assertTrue(p.contains("- Ana: Ana es médica. Personality: seria"))
        assertTrue(p.contains("- Luis: Un ladrón."))
        assertTrue(p.contains("Narrator"))
        assertTrue(p.contains("Information about Héctor: Un curioso."))
        assertTrue(p.contains("Never speak, think or act for Héctor"))
    }

    @Test fun noNarrator() {
        val p = ScenePromptBuilder.build("", "", members, "", narrator = false)
        assertFalse(p.contains("Narrator"))
        assertTrue(p.contains("The User is User."))
    }

    @Test fun sinPersonaUsaThePlayer() {
        val p = ScenePromptBuilder.build(
            "",
            "",
            listOf(ScenePromptBuilder.Member("Ana", "Conoce a {{user}}.")),
            "the player",
            narrator = true,
        )
        assertTrue(p.contains("Conoce a the player."))
        assertTrue(p.contains("The player has no name set; refer to them as \"the player\"."))
        assertFalse(p.contains("The player's persona"))
    }

    @Test fun randomAvoidsLast() {
        repeat(50) { assertEquals("Luis", ScenePromptBuilder.pickRandom(listOf("Ana", "Luis"), "Ana", Random(it))) }
        assertEquals("Solo", ScenePromptBuilder.pickRandom(listOf("Solo"), "Solo"))
        assertNull(ScenePromptBuilder.pickRandom(emptyList(), null))
    }

    @Test fun turnInstructions() {
        assertNull(ScenePromptBuilder.turnInstruction(ScenePromptBuilder.Speaker.User, listOf("Ana"), null))
        assertTrue(ScenePromptBuilder.turnInstruction(ScenePromptBuilder.Speaker.Narrator, listOf("Ana"), null)!!.contains("Narrator"))
        assertTrue(ScenePromptBuilder.turnInstruction(ScenePromptBuilder.Speaker.Character("Luis"), listOf("Ana", "Luis"), null)!!.contains("Luis"))
        assertTrue(ScenePromptBuilder.turnInstruction(ScenePromptBuilder.Speaker.Random, listOf("Ana", "Luis"), "Ana", Random(1))!!.contains("Luis"))
    }

    @Test fun restrictionForReplyKeepsFirstSpeaker() {
        val r = ScenePromptBuilder.restrictionForReply("Narrator: llueve.\nAna: hola.", listOf("Ana", "Luis"))!!
        assertEquals(listOf(ScenePromptBuilder.NARRATOR), r.allowed)
        val a = ScenePromptBuilder.restrictionForReply("**Ana:** hola.", listOf("Ana", "Luis"))!!
        assertEquals(listOf("Ana"), a.allowed)
        assertNull(ScenePromptBuilder.restrictionForReply("sin encabezado", listOf("Ana")))
    }

    @Test fun filterDropsOtherSpeakers() {
        val r = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Character("Akiko"), listOf("KIP", "Akiko"))!!
        val raw = "Narrator: la puerta se abre.\nKIP: ¿quién anda ahí?\nAkiko: soy yo.\nKIP: no te creo."
        assertEquals("Akiko: soy yo.", ScenePromptBuilder.filterReply(raw, r))
        // El texto previo al primer encabezado se conserva (el modelo omitió el nombre).
        assertEquals("Hola.\nAkiko: soy yo.", ScenePromptBuilder.filterReply("Hola.\nKIP: x\nAkiko: soy yo.", r))
        // Varias líneas del hablante permitido y huecos colapsados.
        val multi = "KIP: a\n\n\nAkiko: uno\ndos\n\nKIP: b"
        assertEquals("Akiko: uno\ndos", ScenePromptBuilder.filterReply(multi, r))
    }

    @Test fun userTurnRestrictionExcludesUserSpeaker() {
        val r = ScenePromptBuilder.userTurnRestriction("Akiko", listOf("KIP", "Akiko"))!!
        assertEquals(listOf("KIP", ScenePromptBuilder.NARRATOR), r.allowed)
        assertTrue(r.instruction.contains("Do not write any line as Akiko"))
        val raw = "KIP: hola.\nAkiko: no debería salir.\nNarrator: el viento sopla."
        assertEquals("KIP: hola.\nNarrator: el viento sopla.", ScenePromptBuilder.filterReply(raw, r))

        val narrator = ScenePromptBuilder.userTurnRestriction(ScenePromptBuilder.NARRATOR, listOf("KIP", "Akiko"))!!
        assertEquals(listOf("KIP", "Akiko"), narrator.allowed)

        // "Yo": habla el usuario como su persona, sin restricción.
        assertNull(ScenePromptBuilder.userTurnRestriction(null, listOf("KIP")))
    }

    @Test fun personaHasNameAndCanBeACharacterTurn() {
        val persona = ScenePromptBuilder.Member("Héctor", "Un curioso.")
        val prompt = ScenePromptBuilder.build("Noche", "", members, "Héctor", "", narrator = true, persona = persona)
        assertTrue(prompt.contains("The player's persona: Héctor. Un curioso."))
        assertTrue(prompt.contains("You may write as Héctor only when the turn explicitly asks for it"))
        assertFalse(prompt.contains("Information about Héctor"))

        val personaTurn =
            ScenePromptBuilder.restriction(
                ScenePromptBuilder.Speaker.Persona("Héctor"),
                listOf("Ana", "Luis"),
                narrator = true,
                personaName = "Héctor",
            )!!
        assertEquals(listOf("Héctor"), personaTurn.allowed)
        assertTrue(personaTurn.instruction.contains("player's persona"))

        val userTurn =
            ScenePromptBuilder.userTurnRestriction(null, listOf("Ana", "Luis"), narrator = true, personaName = "Héctor")!!
        assertEquals(listOf("Ana", "Luis", ScenePromptBuilder.NARRATOR), userTurn.allowed)
        assertTrue(userTurn.instruction.contains("Do not write any line as Héctor"))
        val raw = "Ana: hola.\nHéctor: no debería salir.\nNarrator: llueve."
        assertEquals("Ana: hola.\nNarrator: llueve.", ScenePromptBuilder.filterReply(raw, userTurn))

        val reply = ScenePromptBuilder.restrictionForReply("Héctor: hola.", listOf("Ana", "Luis"), true, "Héctor")!!
        assertEquals(listOf("Héctor"), reply.allowed)
    }

    @Test fun jsonRoundTrip() {
        val s = Scenario(id = "1", name = "Escena \"uno\"", prompt = "línea1\nlínea2", tags = listOf("a", "b"), participantIds = listOf("x", "y"), mutedParticipantIds = listOf("y"), narrator = false, updatedAt = 5L)
        val back = ScenarioJson.decode(ScenarioJson.encode(listOf(s)))
        assertEquals(listOf(s), back)
        assertNotEquals(emptyList<Scenario>(), back)
        assertEquals(emptyList<Scenario>(), ScenarioJson.decode("no es json"))
    }

    @Test fun mutedCharactersAreMarkedAndExcluded() {
        val prompt = ScenePromptBuilder.build("", "", members, "", narrator = true, muted = listOf("Luis"))
        assertTrue(prompt.contains("Muted characters (present but do not write for them): Luis."))

        val turn =
            ScenePromptBuilder.userTurnRestriction(
                null,
                listOf("Ana", "Luis"),
                narrator = true,
                personaName = "Héctor",
                muted = listOf("Luis"),
            )!!
        assertEquals(listOf("Ana", ScenePromptBuilder.NARRATOR), turn.allowed)

        // Forzar a un personaje silenciado sigue funcionando (Force Talk).
        val forced =
            ScenePromptBuilder.restriction(
                ScenePromptBuilder.Speaker.Character("Luis"),
                listOf("Ana", "Luis"),
                narrator = true,
                muted = listOf("Luis"),
            )!!
        assertEquals(listOf("Luis"), forced.allowed)
    }

    @Test fun sceneBlocksSplitBySpeaker() {
        val blocks =
            ScenePromptBuilder.parseSceneBlocks(
                "Ana: hola.\n**Luis:** ey.\nNarrador: llueve.\nlínea extra",
                listOf("Ana", "Luis"),
                personaName = "Héctor",
                fallbackSpeaker = "Héctor",
            )
        assertEquals(listOf("Ana", "Luis", ScenePromptBuilder.NARRATOR), blocks.map { it.speaker })
        assertEquals("hola.", blocks[0].text)
        assertEquals("ey.", blocks[1].text)
        assertEquals("llueve.\nlínea extra", blocks[2].text)
        assertTrue(blocks[2].narrator)

        val pre = ScenePromptBuilder.parseSceneBlocks("texto suelto\nAna: hola", listOf("Ana"), fallbackSpeaker = "the player")
        assertEquals("the player", pre[0].speaker)
        assertEquals("texto suelto", pre[0].text)
    }

    @Test fun suggestionOnlyWorksWithNarrator() {
        val s = ScenePromptBuilder.suggestionInstruction("Héctor", narrator = true)!!
        assertTrue(s.contains("Héctor"))
        assertTrue(s.contains("propose ONE concrete"))
        assertNull(ScenePromptBuilder.suggestionInstruction("Héctor", narrator = false))
    }

    @Test fun sceneFormatNarratorAndBreak() {
        val prompt =
            ScenePromptBuilder.build(
                "",
                "",
                members,
                "Héctor",
                narrator = true,
                persona = ScenePromptBuilder.Member("Héctor", ""),
            )
        assertTrue(prompt.contains("Writing format"))
        assertTrue(prompt.contains("square brackets"))
        assertTrue(prompt.contains("*action*"))
        assertTrue(prompt.contains("---"))

        val blocks =
            ScenePromptBuilder.parseSceneBlocks(
                "Ana: hola.\n---\n[El viento sopla.]\nLuis: ey.",
                listOf("Ana", "Luis"),
                fallbackSpeaker = ScenePromptBuilder.NARRATOR,
            )
        assertTrue(blocks.any { it.breakLine })
        assertTrue(blocks.any { it.narrator && it.text == "[El viento sopla.]" })
    }

    // BUG-037: el modelo escribe "Narrador:" aunque el nombre interno sea "Narrator".
    @Test fun filterRecognisesSpanishNarratorAlias() {
        val names = listOf("KIP", "Tohru")
        val soloKip = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Character("KIP"), names)!!
        // El bloque del narrador, que no está permitido, se elimina aunque venga en español.
        assertEquals("KIP: hola", ScenePromptBuilder.filterReply("KIP: hola\nNarrador: se ríen\nse oye un ruido", soloKip))
        assertEquals("KIP: hola", ScenePromptBuilder.filterReply("KIP: hola\nNarradora: se ríen", soloKip))
        // Cuando el narrador sí está permitido, se conserva en cualquiera de sus formas.
        val soloNarrador = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Narrator, names)!!
        assertEquals("Narrador: llueve\nlejos truena", ScenePromptBuilder.filterReply("Narrador: llueve\nlejos truena\nKIP: hola", soloNarrador))
        // Sin narrador en la escena, "Narrador:" no es un hablante conocido y no se recorta.
        val sinNarrador = ScenePromptBuilder.TurnRestriction(allowed = listOf("KIP"), known = names, instruction = "")
        assertEquals("KIP: hola\nNarrador: texto", ScenePromptBuilder.filterReply("KIP: hola\nNarrador: texto", sinNarrador))
    }

    // BUG-033: sin texto del usuario, el turno lleva delante el contexto escrito y aún no enviado.
    @Test fun engineInputCarriesContextTail() {
        val inst = "(Next message: write ONLY as KIP.)"
        assertEquals("hola\n\n$inst", ScenePromptBuilder.engineInput("hola", inst, listOf("ignorado")))
        assertEquals("KIP: a\n\nTohru: b\n\n$inst", ScenePromptBuilder.engineInput("", inst, listOf("KIP: a", "Tohru: b")))
        assertEquals(inst, ScenePromptBuilder.engineInput("", inst, emptyList()))
        assertEquals("solo texto", ScenePromptBuilder.engineInput("solo texto", null, listOf("x")))
    }

    // BUG-035/033: las escenas antiguas (sin los campos nuevos) siguen leyéndose; persona activa y sin respuesta automática.
    @Test fun oldScenesGetNewDefaults() {
        val old = """[{"id":"1","name":"A","prompt":"","tags":[],"participants":[],"narrator":true,"updatedAt":1}]"""
        val s = ScenarioJson.decode(old).single()
        assertTrue(s.usePersona)
        assertFalse(s.replyToUser)
        assertTrue(s.mutedParticipantIds.isEmpty())
        val flipped = Scenario(id = "2", name = "B", usePersona = false, replyToUser = true, updatedAt = 3L)
        assertEquals(listOf(flipped), ScenarioJson.decode(ScenarioJson.encode(listOf(flipped))))
    }

    // OOC: `((texto))` es una pregunta fuera de personaje; los paréntesis simples no.
    @Test fun oocIsDoubleParentheses() {
        assertTrue(ScenePromptBuilder.isOoc("((haz que llueva))"))
        assertTrue(ScenePromptBuilder.isOoc("  (( ¿puedo hablar contigo? ))\n"))
        assertFalse(ScenePromptBuilder.isOoc("(haz que llueva)"))
        assertFalse(ScenePromptBuilder.isOoc("((("))
        assertFalse(ScenePromptBuilder.isOoc("(())"))
        assertFalse(ScenePromptBuilder.isOoc("KIP: ((hola))"))
        assertTrue(ScenePromptBuilder.OOC_INSTRUCTION.contains("out of character"))
    }

    // Charlatanería: 0 = nunca al azar, ausente = 50, el peso decide y se evita repetir al último.
    @Test fun talkativenessWeightsTheRandomPick() {
        val names = listOf("Ana", "Luis", "Kip")
        // Un 0 no sale nunca al azar; los demás usan 50 por defecto.
        repeat(50) {
            assertNotEquals("Kip", ScenePromptBuilder.pickWeighted(names, mapOf("Kip" to 0), null, Random(it)))
        }
        // Todos a 0: nadie puede hablar al azar (se fuerza con su chip).
        assertNull(ScenePromptBuilder.pickWeighted(names, names.associateWith { 0 }))
        // 100 frente a 0: siempre el de 100, sin importar el orden de la lista.
        repeat(50) {
            assertEquals(
                "Ana",
                ScenePromptBuilder.pickWeighted(names, mapOf("Ana" to 100, "Luis" to 0, "Kip" to 0), null, Random(it)),
            )
        }
        // Se evita repetir al que habló en último lugar si hay más de uno con peso.
        repeat(50) {
            assertEquals(
                "Luis",
                ScenePromptBuilder.pickWeighted(listOf("Ana", "Luis"), mapOf("Ana" to 50, "Luis" to 50), "Ana", Random(it)),
            )
        }
        // Peso ausente = 50; fuera de rango se recorta (negativo = 0).
        assertEquals("Solo", ScenePromptBuilder.pickWeighted(listOf("Solo"), emptyMap()))
        assertNull(ScenePromptBuilder.pickWeighted(listOf("Solo"), mapOf("Solo" to -5)))
        var ana = 0
        repeat(1000) {
            if (ScenePromptBuilder.pickWeighted(listOf("A", "B"), mapOf("A" to 99, "B" to 1), null, Random(it)) == "A") ana++
        }
        assertTrue("A debería ganar casi siempre: $ana", ana > 900)
    }

    // La charlatanería se guarda en el JSON de la escena y las escenas antiguas leen un mapa vacío.
    @Test fun talkativenessRoundTrips() {
        val s = Scenario(id = "1", name = "A", talkativeness = mapOf("x" to 70, "y" to 0), updatedAt = 1L)
        val back = ScenarioJson.decode(ScenarioJson.encode(listOf(s))).single()
        assertEquals(mapOf("x" to 70, "y" to 0), back.talkativeness)
        val old = """[{"id":"1","name":"A","prompt":"","tags":[],"participants":[],"narrator":true,"updatedAt":1}]"""
        assertTrue(ScenarioJson.decode(old).single().talkativeness.isEmpty())
        val outOfRange = """[{"id":"1","name":"A","talkativeness":{"x":500,"y":-3}}]"""
        assertEquals(mapOf("x" to 100, "y" to 0), ScenarioJson.decode(outOfRange).single().talkativeness)
    }
}
