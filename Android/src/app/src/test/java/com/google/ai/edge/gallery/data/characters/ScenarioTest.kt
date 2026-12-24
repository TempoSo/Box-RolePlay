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
        assertTrue(p.contains("Never write for Héctor"))
    }

    @Test fun noNarrator() {
        val p = ScenePromptBuilder.build("", "", members, "", narrator = false)
        assertFalse(p.contains("Narrator"))
        assertTrue(p.contains("The User is Usuario."))
    }

    @Test fun sinPersonaUsaThePlayer() {
        val p = ScenePromptBuilder.build(
            "",
            "",
            listOf(ScenePromptBuilder.Member("Ana", "Conoce a {{user}}.")),
            "the player",
            narrator = true,
        )
        assertTrue(p.contains("Conoce a the user."))
        assertTrue(p.contains("The user has no fixed persona"))
        assertTrue(p.contains("Do not invent or mention a separate \"player\""))
        assertFalse(p.contains("The player has no name set"))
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

    @Test fun naturalPicksOneSpeaker() {
        val names = listOf("KIP", "Akiko")
        // Mención: responde el nombrado, aunque su charlatanería sea 0.
        assertEquals(
            ScenePromptBuilder.Speaker.Character("KIP"),
            ScenePromptBuilder.naturalSpeaker(
                "KIP, ¿qué ves?",
                names,
                talkativeness = mapOf("KIP" to 0, "Akiko" to 100),
                random = Random(1),
            ),
        )
        // Sin mención: manda el peso; el que está a 0 no sale.
        assertEquals(
            ScenePromptBuilder.Speaker.Character("Akiko"),
            ScenePromptBuilder.naturalSpeaker(
                "¿qué pasa?",
                names,
                talkativeness = mapOf("KIP" to 0, "Akiko" to 100),
                random = Random(1),
            ),
        )
        // El hablante con el que escribe el usuario no puede responder.
        assertEquals(
            ScenePromptBuilder.Speaker.Character("KIP"),
            ScenePromptBuilder.naturalSpeaker(
                "hola",
                names,
                writingAs = "Akiko",
                talkativeness = mapOf("KIP" to 100, "Akiko" to 100),
                random = Random(1),
            ),
        )
        // Mencionar al narrador lo elige a él.
        assertEquals(
            ScenePromptBuilder.Speaker.Narrator,
            ScenePromptBuilder.naturalSpeaker("Narrador, describe la sala", names),
        )
        // Sin nadie disponible cae al narrador; sin narrador, no responde nadie.
        assertEquals(
            ScenePromptBuilder.Speaker.Narrator,
            ScenePromptBuilder.naturalSpeaker("hola", names, talkativeness = mapOf("KIP" to 0, "Akiko" to 0)),
        )
        assertNull(
            ScenePromptBuilder.naturalSpeaker(
                "hola",
                names,
                narrator = false,
                talkativeness = mapOf("KIP" to 0, "Akiko" to 0),
            )
        )
    }

    @Test fun mentionsAreWholeWordsWithoutAccents() {
        assertTrue(ScenePromptBuilder.mentions("KIP, ¿qué ves?", "KIP"))
        assertTrue(ScenePromptBuilder.mentions("tóhru sonríe", "Tohru"))
        assertFalse(ScenePromptBuilder.mentions("Anabel llega", "Ana"))
        assertFalse(ScenePromptBuilder.mentions("", "Ana"))
    }

    @Test fun personaHasNameAndCanBeACharacterTurn() {
        val persona = ScenePromptBuilder.Member("Héctor", "Un curioso.")
        val prompt = ScenePromptBuilder.build("Noche", "", members, "Héctor", "", narrator = true, persona = persona)
        assertTrue(prompt.contains("The player's persona: Héctor. Un curioso."))
        assertTrue(prompt.contains("The player plays Héctor"))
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

        // Natural: el silenciado no entra aunque tenga charlatanería alta.
        assertEquals(
            ScenePromptBuilder.Speaker.Character("Ana"),
            ScenePromptBuilder.naturalSpeaker(
                "hola",
                listOf("Ana", "Luis"),
                muted = listOf("Luis"),
                talkativeness = mapOf("Luis" to 100),
                random = Random(1),
            ),
        )
        // Si solo queda el silenciado, no habla: cae al narrador.
        assertEquals(
            ScenePromptBuilder.Speaker.Narrator,
            ScenePromptBuilder.naturalSpeaker("hola", listOf("Luis"), muted = listOf("Luis")),
        )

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
        assertTrue(prompt.contains("Format"))
        assertTrue(prompt.contains("square brackets"))
        assertTrue(prompt.contains("characters never use [ ]"))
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
        assertEquals(1, s.groupTurns)
        // Una escena nueva responde por defecto con Natural (un solo personaje).
        assertTrue(Scenario(id = "nueva").replyToUser)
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

    // El modelo copia "Name: Rory:" del ejemplo del prompt: hay que reconocerlo y limpiarlo.
    @Test fun namePrefixCopiedFromPromptIsUnderstood() {
        val r = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Character("Rory"), listOf("Rory", "Katya"))!!
        val raw = "Name: Rory: ¡Hola!\nName: Katya: no debería salir.\nName: Rory: otra línea."
        assertEquals("Rory: ¡Hola!\nRory: otra línea.", ScenePromptBuilder.filterReply(raw, r))
        val blocks = ScenePromptBuilder.parseSceneBlocks("Name: Rory: hola.\nName: Katya: ey.", listOf("Rory", "Katya"))
        assertEquals(listOf("Rory" to "hola.", "Katya" to "ey."), blocks.map { it.speaker to it.text })
        // Nombre en su propia línea, sin segundo dos puntos.
        val soloNombre = ScenePromptBuilder.parseSceneBlocks("Name: Rory\nHola.", listOf("Rory"))
        assertEquals("Rory", soloNombre.first().speaker)
        assertEquals("Hola.", soloNombre.first().text)
    }

    // El filtro no debe dejar narración cuando el turno es de un solo personaje.
    @Test fun filterDropsNarratorWhenNotAllowed() {
        val r = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Character("Rory"), listOf("Rory", "Katya"))!!
        assertEquals(
            "Rory: hola.",
            ScenePromptBuilder.filterReply("Rory: hola.\n[El viento sopla.]\nKatya: ey.", r),
        )
        val narrator = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Narrator, listOf("Rory", "Katya"))!!
        assertEquals("[El viento sopla.]", ScenePromptBuilder.filterReply("[El viento sopla.]\nRory: hola.", narrator))
    }

    @Test fun sceneLanguageIsForcedInPrompt() {
        val es = ScenePromptBuilder.build("", "", members, "Héctor", language = "es")
        assertTrue(es.contains("Write ALL narration and dialogue in Spanish"))
        assertFalse(es.contains("Reply in the language Héctor writes in"))
        val auto = ScenePromptBuilder.build("", "", members, "Héctor")
        assertTrue(auto.contains("Reply in the language the user writes in"))
    }

    @Test fun detectsSpanishAndEnglish() {
        assertEquals("es", SceneLanguage.detect("Hola, ¿cómo estás? El viento sopla y la puerta está abierta."))
        assertEquals("en", SceneLanguage.detect("Hello, how are you? The wind is blowing and the door is open."))
        assertNull(SceneLanguage.detect("..."))
        assertEquals("Spanish", SceneLanguage.name("es"))
    }

    @Test fun scenarioLanguageRoundTrips() {
        val s = Scenario(id = "1", name = "A", language = "es", updatedAt = 1L)
        assertEquals("es", ScenarioJson.decode(ScenarioJson.encode(listOf(s))).single().language)
        assertEquals(SceneLanguage.AUTO, ScenarioJson.decode("""[{"id":"1","name":"A"}]""").single().language)
        assertEquals(
            SceneLanguage.AUTO,
            ScenarioJson.decode("""[{"id":"1","name":"A","language":"xx"}]""").single().language,
        )
    }

    // El modelo a veces escribe "Narrador: Fuka Shikuzaki: ...": debe quedar como Fuka, no como narrador.
    @Test fun narratorWrappedSpeakerIsUnderstood() {
        val blocks = ScenePromptBuilder.parseSceneBlocks("Narrador: Fuka Shikuzaki: hola.", listOf("Fuka Shikuzaki"))
        assertEquals("Fuka Shikuzaki", blocks.first().speaker)
        assertEquals("hola.", blocks.first().text)
        val r = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Character("Fuka Shikuzaki"), listOf("Fuka Shikuzaki"))!!
        assertEquals("Fuka Shikuzaki: hola.", ScenePromptBuilder.filterReply("Narrador: Fuka Shikuzaki: hola.", r))
    }

    // Encadenado Natural: si la respuesta pregunta a otro personaje, ese otro recibe un turno.
    @Test fun autoChainFindsWhoIsAsked() {
        val names = listOf("Katya", "Rebecca", "Fuka")
        assertEquals(
            "Rebecca",
            ScenePromptBuilder.nextAddressedSpeaker(
                "Katya: Rebecca, ¿tú qué piensas?",
                primary = "Katya",
                names = names,
            ),
        )
        // Una orden directa también cuenta: «Rebecca, ven aquí».
        assertEquals(
            "Rebecca",
            ScenePromptBuilder.nextAddressedSpeaker(
                "Katya: Rebecca, ven aquí en este instante.",
                primary = "Katya",
                names = names,
            ),
        )
        assertEquals(
            "Rebecca",
            ScenePromptBuilder.nextAddressedSpeaker(
                "Katya: Ven aquí ahora, Rebecca.",
                primary = "Katya",
                names = names,
            ),
        )
        // Sin coma también: «Rebecca ven aquí».
        assertEquals(
            "Rebecca",
            ScenePromptBuilder.nextAddressedSpeaker(
                "Katya: Rebecca ven aquí en este instante",
                primary = "Katya",
                names = names,
            ),
        )
        // Una mención de pasada no encadena.
        assertNull(
            ScenePromptBuilder.nextAddressedSpeaker(
                "Katya: Ayer vi a Rebecca en el bar.",
                primary = "Katya",
                names = names,
            ),
        )
        // No se encadena al que habló ni al personaje del usuario.
        assertNull(
            ScenePromptBuilder.nextAddressedSpeaker(
                "Katya: Fuka, ¿tú qué piensas?",
                primary = "Katya",
                names = names,
                userCharacter = "Fuka",
            ),
        )
        // Silenciados fuera.
        assertNull(
            ScenePromptBuilder.nextAddressedSpeaker(
                "Katya: Rebecca, ¿tú qué piensas?",
                primary = "Katya",
                names = names,
                muted = listOf("Rebecca"),
            ),
        )
    }

    @Test fun suggestionDoesNotEchoTheInstruction() {
        val i = ScenePromptBuilder.suggestionInstruction("Héctor", true)!!
        assertFalse(i.contains("Describe the immediate scene and propose"))
        assertTrue(i.contains("do not repeat", ignoreCase = true))
    }

    // El bloque meta de Sugerir ("El Narrador describe...") no debe quedar en el chat.
    @Test fun suggestionMetaBlockIsDropped() {
        val r = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Narrator, listOf("Rory"))!!
        val raw =
            "[El aire está cargado.]\n" +
                "Narrator: [El Narrador describe la escena y propone una acción para Héctor: Héctor se acerca.]"
        // La meta desaparece, pero la acción que llevaba detrás se conserva.
        assertEquals(
            "[El aire está cargado.]\n[Héctor se acerca.]",
            ScenePromptBuilder.filterReply(raw, r),
        )
        assertEquals(
            "[El aire está cargado.]",
            ScenePromptBuilder.filterReply("[El aire está cargado.]\nNarrator: [El Narrador describe la escena.]", r),
        )
    }

    // Si nombras a varios, responde el primero al que te diriges (Fuka, no Rebecca).
    @Test fun naturalPicksTheFirstAddressed() {
        val names = listOf("Raven", "Fuka", "Rebecca")
        assertEquals(
            ScenePromptBuilder.Speaker.Character("Fuka"),
            ScenePromptBuilder.naturalSpeaker(
                "Raven: Fuka, despierta a Rebecca y pregúntale qué pasó ayer.",
                names,
                writingAs = "Raven",
                talkativeness = mapOf("Fuka" to 10, "Rebecca" to 100),
                random = Random(1),
            ),
        )
        assertEquals(
            ScenePromptBuilder.Speaker.Character("Rebecca"),
            ScenePromptBuilder.naturalSpeaker("Rebecca, ¿tú qué crees?", names),
        )
    }

    // Los personajes no usan corchetes: sus [acciones] se convierten en *acciones*.
    @Test fun characterBracketsBecomeActions() {
        val r = ScenePromptBuilder.restriction(ScenePromptBuilder.Speaker.Character("Rachel"), listOf("Rachel", "Rebecca"))!!
        assertEquals(
            "Rachel: *Sintiendo un rubor, se ajusta el vestido.* \"No lo sé.\"",
            ScenePromptBuilder.filterReply(
                "Rachel: [Sintiendo un rubor, se ajusta el vestido.] \"No lo sé.\"",
                r,
            ),
        )
        // Un enlace markdown no se toca.
        assertEquals(
            "Rachel: *sonríe* [texto](url)",
            ScenePromptBuilder.filterReply("Rachel: [sonríe] [texto](url)", r),
        )
    }

    @Test fun groupTurnsRoundTripsAndDefaultsToOne() {
        val s = Scenario(id = "1", name = "A", groupTurns = 3, updatedAt = 1L)
        assertEquals(3, ScenarioJson.decode(ScenarioJson.encode(listOf(s))).single().groupTurns)
        assertEquals(1, ScenarioJson.decode("""[{"id":"1","name":"A"}]""").single().groupTurns)
        assertEquals(
            3,
            ScenarioJson.decode("""[{"id":"1","name":"A","groupTurns":9}]""").single().groupTurns,
        )
    }
}
