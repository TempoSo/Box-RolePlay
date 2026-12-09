package com.google.ai.edge.gallery.data.characters

import kotlin.random.Random

/**
 * Escenas de roleplay con varios personajes: la IA lleva a todos los personajes de la escena (y
 * opcionalmente al narrador) y el usuario habla como su persona. Lógica pura y sin Android.
 */
object ScenePromptBuilder {
    const val NARRATOR = "Narrator"

    /**
     * Instrucción oculta de un turno fuera de personaje: el usuario escribe `((texto))` para hablar
     * con el modelo sin continuar la escena (ajustes, aclaraciones). El texto no se muestra.
     */
    const val OOC_INSTRUCTION =
        "(This message is out of character (OOC). Answer it briefly, out of character and in the " +
            "language of the message. Do not continue the scene, do not write any character or " +
            "narrator lines and do not use the scene format.)"

    /** `((texto))` = mensaje fuera de personaje; los corchetes simples no cuentan. */
    fun isOoc(text: String): Boolean {
        val t = text.trim()
        return t.length > 4 && t.startsWith("((") && t.endsWith("))")
    }

    class Member(val name: String, val description: String = "", val personality: String = "")

    /** Quién habla en el siguiente turno. */
    sealed class Speaker {
        /** Elige la app al azar entre los personajes (como "Aleatorio" de Layla). */
        object Random : Speaker()
        object Narrator : Speaker()
        /** Habla el propio usuario (su persona). */
        object User : Speaker()
        data class Character(val name: String) : Speaker()
        /** La IA escribe un turno como la persona del usuario (Layla permite elegirla como hablante). */
        data class Persona(val name: String) : Speaker()
    }

    fun build(
        sceneName: String,
        scenePrompt: String,
        members: List<Member>,
        userName: String,
        userDescription: String = "",
        narrator: Boolean = true,
        persona: Member? = null,
        muted: List<String> = emptyList(),
        language: String = SceneLanguage.AUTO,
    ): String {
        val user = userName.trim().ifEmpty { CharacterPromptBuilder.DEFAULT_USER_NAME }
        // El ejemplo del formato usa un nombre real: con "Name:" literal el modelo copiaba
        // "Name: Rory:" y el detector de encabezados no reconocía a nadie.
        val exampleName =
            members.firstOrNull()?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Character"
        // Sin persona, las macros {{user}} de las fichas no deben inventar un «player» aparte.
        val anonymousUser = persona == null && user.equals("the player", ignoreCase = true)
        val userForCards = if (anonymousUser) "the user" else user
        val parts = mutableListOf<String>()
        val languageLine =
            if (language == SceneLanguage.AUTO) {
                "Reply in the language the user writes in."
            } else {
                "Write ALL narration and dialogue in ${SceneLanguage.name(language)}, even if the " +
                    "character descriptions or the user's messages are in another language."
            }
        val title = sceneName.trim()
        parts += "This is a multi-character roleplay" + if (title.isNotEmpty()) " called \"$title\"." else "."
        CharacterPromptBuilder.applyMacros(scenePrompt, "", userForCards).trim().takeIf { it.isNotEmpty() }
            ?.let { parts += "Scene: $it" }

        val perCard = SceneCardSummary.budgetFor(members.size)
        val lines = members.map { m ->
            val name = m.name.trim().ifEmpty { "Character" }
            // Join compacto: la ficha entera (XML, W++, etiquetas o prosa) se resume; con muchos
            // personajes el presupuesto total se reparte para no reventar el contexto.
            val summary = SceneCardSummary.of(m.description, m.personality, name, userForCards, perCard)
            buildString {
                append("- $name")
                summary.takeIf { it.isNotEmpty() }?.let { append(": $it") }
            }
        }
        if (lines.isNotEmpty()) parts += "Characters you control:\n" + lines.joinToString("\n")
        val mutedNames = muted.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (mutedNames.isNotEmpty()) {
            parts += "Muted characters (present but do not write for them): " + mutedNames.joinToString(", ") + "."
        }
        if (narrator) parts += "You may also write as the $NARRATOR to describe the setting, events and actions."
        val quien =
            if (persona != null) persona.name.trim().ifEmpty { user }
            else "the character the user is playing"
        parts +=
            buildString {
                append("Writing format:\n")
                if (narrator) {
                    append("- The Narrator writes inside square brackets: [description]. It is an omniscient observer: ")
                    append("it describes the setting, time, weather, off-screen events and the observable actions and ")
                    append("consequences of the characters. It never writes dialogue, inner thoughts or decisions for ")
                    append("any character or for $quien.\n")
                }
                append("- Character and persona actions/thoughts: *action*.\n")
                append("- Dialogue: \"spoken words\".\n")
                append("- A scene break is --- on its own line.")
                if (narrator) {
                    append("\n- Only when the user explicitly asks for a suggestion may the Narrator propose ONE ")
                    append("concrete action for $quien inside [ ... ], without dialogue or inner thoughts.")
                }
            }
        if (persona != null) {
            val name = persona.name.trim().ifEmpty { user }
            fun r(t: String) = CharacterPromptBuilder.applyMacros(t, "", user).trim()
            val detailParts =
                buildList {
                    r(persona.description).takeIf { it.isNotEmpty() }?.let { add(it) }
                    r(persona.personality).takeIf { it.isNotEmpty() }?.let { add("Personality: $it") }
                }
            val detail = if (detailParts.isEmpty()) "" else ". " + detailParts.joinToString(". ")
            parts += "The player's persona: $name$detail"
            parts += "The player controls $user. You control the characters listed" +
                (if (narrator) " and the $NARRATOR" else "") +
                ". You may write as $user only when the turn explicitly asks for it; otherwise never speak, " +
                "think or act for $user. Write every message as lines that start with the speaker's name and a colon, " +
                "like \"$exampleName: text\". " +
                (if (narrator) "A standalone $NARRATOR block may be written as [ ... ] without a name. " else "") +
                "Only write for the characters listed, for the $NARRATOR when allowed, " +
                "or for $user when the turn asks for it. If a message from the User starts with a speaker's " +
                "name and a colon (the User is speaking as that name), never write lines for that same " +
                "name in your reply; answer as the others. $languageLine"
        } else {
            val anonymous = anonymousUser
            if (!anonymous) {
                userDescription.trim().takeIf { it.isNotEmpty() }
                    ?.let { parts += "Information about $user: ${CharacterPromptBuilder.applyMacros(it, "", user)}" }
            }
            val intro =
                if (anonymous) {
                    "The user has no fixed persona: they play one of the characters listed, and their " +
                        "message starts with that character's name. Do not invent or mention a separate " +
                        "\"player\"; refer to the user only through the character they are playing."
                } else {
                    "The User is $user."
                }
            val whoUser = if (anonymous) "the character the user is playing" else user
            parts += "$intro Write every message as lines that start with the speaker's name and a colon, " +
                "like \"$exampleName: text\". " +
                (if (narrator) "A standalone $NARRATOR block may be written as [ ... ] without a name. " else "") +
                "Only write for the characters listed" +
                (if (narrator) " and the $NARRATOR" else "") +
                ". Never speak, think or act for $whoUser. " +
                "If a message from the User starts with a speaker's name and a colon (the User is " +
                "speaking as that name), never write lines for that same name in your reply; answer " +
                "as the others. $languageLine"
        }
        return parts.joinToString("\n\n")
    }

    /**
     * Instrucción para el botón «Sugerir»: el narrador omnisciente propone una acción concreta para
     * la persona del jugador cuando este se atasca. Es una sugerencia de un solo turno; no convierte
     * al narrador en un modo permanente que decida por el jugador.
     */
    fun suggestionInstruction(personaName: String?, narrator: Boolean = true): String? {
        if (!narrator) return null
        val who = personaName?.trim()?.takeIf { it.isNotEmpty() } ?: "the character the user is playing"
        return "(Next message: you are the omniscient $NARRATOR. Write one or two blocks inside " +
            "[square brackets]: first describe the current scene in one or two sentences, then " +
            "propose ONE concrete, plausible action for $who to unblock the story. Do not write " +
            "dialogue or inner thoughts for $who, do not write as any character, and do not repeat " +
            "this instruction or announce what you are doing.)"
    }

    /**
     * Texto que recibe el motor en un turno (BUG-033). Con texto del usuario va tal cual más la
     * instrucción oculta; sin texto (Aleatorio / hablante forzado) lleva delante los mensajes que el
     * usuario escribió como contexto y el motor aún no ha visto.
     */
    fun engineInput(input: String, suffix: String?, contextTail: List<String>): String =
        when {
            suffix.isNullOrBlank() -> input
            input.isBlank() -> (contextTail.filter { it.isNotBlank() } + suffix).joinToString("\n\n")
            else -> "$input\n\n$suffix"
        }

    /** Elige un personaje al azar, evitando repetir al que habló en último lugar si hay más de uno. */
    fun pickRandom(names: List<String>, last: String?, random: Random = Random.Default): String? {
        if (names.isEmpty()) return null
        val pool = if (names.size > 1) names.filterNot { it.equals(last, ignoreCase = true) } else names
        return pool[random.nextInt(pool.size)]
    }

    /** Charlatanería de un personaje sin valor propio (0-100). */
    const val DEFAULT_TALKATIVENESS = 50

    /**
     * Elige al azar con peso de charlatanería (0-100): un 100 habla el doble de a menudo que un 50.
     * Los de peso 0 no salen al azar (solo se les fuerza con su chip). Se evita repetir al último
     * si hay más de uno con peso. Devuelve null si nadie puede hablar al azar.
     */
    fun pickWeighted(
        names: List<String>,
        talkativeness: Map<String, Int>,
        last: String? = null,
        random: Random = Random.Default,
    ): String? {
        val weighted =
            names.map { it to (talkativeness[it] ?: DEFAULT_TALKATIVENESS).coerceIn(0, 100) }
                .filter { it.second > 0 }
        if (weighted.isEmpty()) return null
        val pool =
            if (weighted.size > 1) weighted.filterNot { it.first.equals(last, ignoreCase = true) }
            else weighted
        val usable = pool.ifEmpty { weighted }
        var roll = random.nextInt(usable.sumOf { it.second })
        for ((name, weight) in usable) {
            if (roll < weight) return name
            roll -= weight
        }
        return usable.last().first
    }

    /**
     * ¿El texto menciona a [name] como palabra completa? No distingue mayúsculas ni tildes, y evita
     * que «Ana» case dentro de «Anabel».
     */
    fun mentions(text: String, name: String): Boolean {
        val needle = matchKey(name)
        if (needle.isEmpty()) return false
        val haystack = matchKey(text)
        return Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(needle) + "(?![\\p{L}\\p{N}])")
            .containsMatchIn(haystack)
    }

    private fun matchKey(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()
            .trim()

    /**
     * Elige **un solo** hablante para contestar al mensaje del usuario (Natural). Prioridad:
     * 1) los personajes nombrados en el texto (aunque tengan charlatanería 0, si no están
     * silenciados), 2) un personaje por peso de charlatanería, evitando al último que habló,
     * 3) el narrador si está activo. [writingAs] es el hablante con el que escribe el usuario:
     * no puede responder él mismo. Null = nadie puede responder.
     */
    fun naturalSpeaker(
        text: String,
        names: List<String>,
        narrator: Boolean = true,
        muted: List<String> = emptyList(),
        talkativeness: Map<String, Int> = emptyMap(),
        writingAs: String? = null,
        last: String? = null,
        random: Random = Random.Default,
    ): Speaker? {
        val silenciados = muted.map { it.trim() }.filter { it.isNotEmpty() }
        fun disponible(name: String) =
            silenciados.none { it.equals(name, ignoreCase = true) } &&
                !name.equals(writingAs, ignoreCase = true)

        val candidates = names.distinct().filter { it.isNotBlank() && disponible(it) }
        val mentioned = candidates.filter { mentions(text, it) }
        if (mentioned.isNotEmpty()) {
            return Speaker.Character(pickWeighted(mentioned, talkativeness, null, random) ?: mentioned.first())
        }
        val asksNarrator =
            narrator &&
                !NARRATOR.equals(writingAs, ignoreCase = true) &&
                NARRATOR_ALIASES.any { mentions(text, it) }
        if (asksNarrator) return Speaker.Narrator
        val picked = pickWeighted(candidates, talkativeness, last, random)
        if (picked != null) return Speaker.Character(picked)
        return if (narrator && !NARRATOR.equals(writingAs, ignoreCase = true)) Speaker.Narrator else null
    }

    /**
     * Instrucción oculta para el turno (se añade tras el mensaje del usuario). Null = no hace falta:
     * habla el usuario y la IA responde libremente.
     *
     * BUG-003/BUG-004: ya no se manda como mensaje visible; se inyecta al prompt del turno. La
     * restricción es fuerte (una sola respuesta, solo ese hablante) porque el system prompt solo
     * pedía "Only write for the characters listed" y el modelo lo ignoraba.
     */
    fun turnInstruction(speaker: Speaker, names: List<String>, last: String?, random: Random = Random.Default): String? =
        when (speaker) {
            Speaker.User -> null
            Speaker.Narrator -> "(Next message: write ONLY as the $NARRATOR. One single response, formatted as \"$NARRATOR: text\". Do not write as any character and do not add lines for anyone else.)"
            is Speaker.Character ->
                "(Next message: write ONLY as ${speaker.name}. One single response, formatted as \"${speaker.name}: text\". Do not write as any other character, do not add the $NARRATOR, and do not describe events outside ${speaker.name}'s words and actions.)"
            is Speaker.Persona ->
                "(Next message: write ONLY as ${speaker.name}, the player's persona. One single response, formatted as \"${speaker.name}: text\". Do not write as any other character and do not add the $NARRATOR.)"
            Speaker.Random -> pickRandom(names, last, random)?.let { turnInstruction(Speaker.Character(it), names, last, random) }
        }

    /**
     * Restricción del turno de una escena: quién puede hablar y la instrucción que se inyecta al
     * prompt sin crear mensaje. Null = sin restricción (habla el usuario, chat 1 a 1 o respuesta libre).
     */
    data class TurnRestriction(
        /** Hablantes permitidos en la respuesta. */
        val allowed: List<String>,
        /** Todos los hablantes conocidos de la escena (personajes + narrador). */
        val known: List<String>,
        /** Texto que se concatena al prompt del turno (nunca se muestra ni se persiste). */
        val instruction: String,
        /** Natural: hablante principal. El filtro deja una reacción breve de un segundo personaje. */
        val naturalPrimary: String? = null,
        /** Persona del jugador: nunca puede ser un bloque de la respuesta. */
        val playerName: String? = null,
        /** Personaje que interpreta el usuario en este turno; tampoco puede ser un bloque. */
        val userCharacter: String? = null,
    )

    /** Restricción para un hablante concreto. [speaker] debe ser el hablante ya resuelto. */
    fun restriction(
        speaker: Speaker,
        names: List<String>,
        narrator: Boolean = true,
        personaName: String? = null,
        muted: List<String> = emptyList(),
        natural: Boolean = false,
        writingAs: String? = null,
    ): TurnRestriction? {
        val persona = personaName?.trim()?.takeIf { it.isNotEmpty() }
        val allowed =
            when (speaker) {
                Speaker.User -> return null
                Speaker.Narrator -> if (narrator) listOf(NARRATOR) else return null
                is Speaker.Character -> listOf(speaker.name)
                is Speaker.Persona -> listOf(speaker.name)
                Speaker.Random -> return null
            }
        val known = (names + listOfNotNull(persona) + NARRATOR).distinct()
        val isNaturalCharacter = natural && speaker is Speaker.Character
        val instruction =
            if (isNaturalCharacter) naturalTurnInstruction(speaker.name)
            else turnInstruction(speaker, names, null) ?: return null
        return TurnRestriction(
            allowed = allowed,
            known = known,
            instruction = instruction,
            naturalPrimary = if (isNaturalCharacter) speaker.name else null,
            playerName = persona,
            userCharacter = writingAs?.trim()?.takeIf { it.isNotEmpty() && !it.equals(NARRATOR, true) },
        )
    }

    /**
     * Instrucción de un turno Natural: el personaje elegido habla y, si se dirige a otro (o el
     * jugador nombra a varios), ese otro puede responder brevemente. El filtro después deja como
     * mucho dos hablantes, así no vuelve el bug de «el modelo habla por todos».
     */
    private fun naturalTurnInstruction(primary: String): String =
        "(Next message: write as $primary. Then add ONE short reaction from another character " +
            "(at most two characters total); if $primary asks someone, that character answers. Do " +
            "not write for the user's character or their persona, do not add the $NARRATOR, and do " +
            "not write lines for anyone else. Use the format \"$primary: text\".)"

    /**
     * Restricción deducida de una respuesta anterior (para regenerar/swipe): se reutiliza el primer
     * hablante conocido que aparezca como `Nombre:`. Null si la respuesta no tiene encabezados.
     */
    fun restrictionForReply(
        reply: String,
        names: List<String>,
        narrator: Boolean = true,
        personaName: String? = null,
        muted: List<String> = emptyList(),
    ): TurnRestriction? {
        if (reply.isBlank()) return null
        val persona = personaName?.trim()?.takeIf { it.isNotEmpty() }
        val known = (names + listOfNotNull(persona) + NARRATOR).distinct()
        val first =
            reply.replace("\r\n", "\n").split("\n").firstNotNullOfOrNull { headerSpeaker(it, known) }
                ?: return null
        val speaker =
            when {
                first == NARRATOR -> Speaker.Narrator
                persona != null && first.equals(persona, ignoreCase = true) -> Speaker.Persona(persona)
                else -> Speaker.Character(first)
            }
        return restriction(speaker = speaker, names = names, narrator = narrator, personaName = persona, muted = muted)
    }

    /** Nombres de personaje que aparecen como `Nombre:` en un texto (para el aleatorio «pooled»). */
    fun speakersIn(text: String, names: List<String>): Set<String> {
        if (text.isBlank() || names.isEmpty()) return emptySet()
        val known = names.distinct()
        return text.replace("\r\n", "\n").split("\n").mapNotNull { headerSpeaker(it, known) }.toSet()
    }

    /** Un bloque de una respuesta de escena, ya sin el encabezado `Nombre:`. */
    data class SceneBlock(
        val speaker: String,
        val text: String,
        val narrator: Boolean = false,
        /** Separador de escena `---`; no lleva hablante. */
        val breakLine: Boolean = false,
    )

    /**
     * Trocea una respuesta de escena en bloques por `Nombre:` y por el formato de la escena:
     * `[...]` es un bloque del narrador, `---` un separador y el resto sigue al hablante actual.
     * El texto previo al primer encabezado se asigna a [fallbackSpeaker] (la persona en un mensaje
     * del usuario, el narrador en uno de la IA). Los encabezados desconocidos se dejan como texto.
     */
    fun parseSceneBlocks(
        text: String,
        names: List<String>,
        personaName: String? = null,
        fallbackSpeaker: String? = null,
    ): List<SceneBlock> {
        if (text.isBlank()) return emptyList()
        val persona = personaName?.trim()?.takeIf { it.isNotEmpty() }
        val known = (names + listOfNotNull(persona) + NARRATOR).distinct()
        val blocks = mutableListOf<SceneBlock>()
        var speaker: String? = null
        var enCorchetes = false
        val buffer = StringBuilder()
        fun flush() {
            val body = buffer.toString().trim()
            if (body.isNotEmpty()) {
                val who = speaker ?: fallbackSpeaker.orEmpty()
                blocks += SceneBlock(who, body, who.equals(NARRATOR, ignoreCase = true))
            }
            buffer.setLength(0)
        }
        for (raw in text.replace("\r\n", "\n").split("\n")) {
            // El modelo copia el ejemplo del prompt y escribe "Name: Rory: ..."; se limpia antes de
            // trocear para que el texto visible no arrastre el prefijo.
            val line = stripNamePrefix(raw, known)
            val trimmed = line.trim()
            if (trimmed == "---") {
                flush()
                blocks += SceneBlock("", "", breakLine = true)
                speaker = null
                enCorchetes = false
                continue
            }
            val parts = headerParts(line, known)
            if (parts != null) {
                flush()
                speaker = parts.first
                enCorchetes = false
                buffer.append(parts.second)
            } else if (enCorchetes) {
                if (buffer.isNotEmpty()) buffer.append('\n')
                buffer.append(line)
                if (trimmed.endsWith("]")) enCorchetes = false
            } else if (trimmed.startsWith("[")) {
                // Bloque de narrador suelto: [El viento cruza la sala.]
                flush()
                speaker = NARRATOR
                buffer.append(line)
                enCorchetes = !trimmed.endsWith("]")
            } else {
                if (buffer.isNotEmpty()) buffer.append('\n')
                buffer.append(line)
            }
        }
        flush()
        if (blocks.isEmpty()) {
            val who = fallbackSpeaker.orEmpty()
            return listOf(SceneBlock(who, text.trim(), who.equals(NARRATOR, ignoreCase = true)))
        }
        return blocks
    }

    /**
     * Post-filtrado defensivo de la respuesta (BUG-004): el formato es `Nombre: texto`. Elimina las
     * líneas/bloques de hablantes conocidos que no estén permitidos en el turno y limpia los huecos.
     * El texto que aparece antes del primer encabezado se conserva (el modelo puede haber omitido
     * el nombre); solo se descartan los bloques explícitos de otros hablantes.
     */
    fun filterReply(text: String, restriction: TurnRestriction): String {
        if (text.isEmpty() || restriction.allowed.isEmpty()) return text
        restriction.naturalPrimary?.let { primary ->
            return filterNaturalReply(
                text,
                primary,
                restriction.known,
                restriction.playerName,
                restriction.userCharacter,
            )
        }
        val lines = text.replace("\r\n", "\n").split("\n")
        val out = StringBuilder()
        var keep = true
        val narratorAllowed = restriction.allowed.any { it.equals(NARRATOR, ignoreCase = true) }
        var inNarrator = false
        for (line in lines) {
            val trimmed = line.trim()
            // Si el narrador no está permitido, sus bloques `[...]` también se tiran: el filtro no
            // debe dejar narración cuando la restricción pide un solo personaje.
            if (!narratorAllowed && (inNarrator || trimmed.startsWith("["))) {
                inNarrator = !trimmed.endsWith("]")
                continue
            }
            val cleaned = stripNamePrefix(line, restriction.known)
            val parts = headerParts(cleaned, restriction.known)
            val lineOut =
                if (parts == null) cleaned
                else if (parts.first == NARRATOR) cleaned
                else "${parts.first}: ${parts.second}".trimEnd()
            if (parts != null) keep = restriction.allowed.any { it.equals(parts.first, ignoreCase = true) }
            if (!keep) continue
            // El modelo a veces repite la instrucción de Sugerir como si fuera narración. Si la
            // meta lleva la acción detrás de los dos puntos, se conserva solo la acción.
            if (parts != null && parts.first == NARRATOR && META_NARRATOR.containsMatchIn(parts.second)) {
                val meta = parts.second.trim().removeSurrounding("[", "]").trim()
                val action = meta.substringAfterLast(':', "").trim()
                if (action.isBlank()) continue
                if (out.isNotEmpty()) out.append('\n')
                out.append("[$action]")
                continue
            }
            if (lineOut.isBlank() && out.isNotEmpty() && out.endsWith("\n\n")) continue
            if (out.isNotEmpty()) out.append('\n')
            out.append(lineOut)
        }
        return out.toString().trim().replace(Regex("\n{3,}"), "\n\n")
    }

    /**
     * Filtro del turno Natural: deja al hablante principal y, como mucho, un segundo personaje que
     * el principal haya mencionado o que el jugador haya nombrado en su mensaje. Así Katya puede
     * preguntar a Rebecca y Rebecca responder, sin que el modelo vuelva a escribir por todos.
     */
    fun filterNaturalReply(
        text: String,
        primary: String,
        known: List<String>,
        playerName: String? = null,
        userCharacter: String? = null,
        maxSpeakers: Int = 2,
    ): String {
        if (text.isBlank()) return text
        val names = known.filterNot { it.equals(NARRATOR, ignoreCase = true) }
        val blocks = parseSceneBlocks(text, names, personaName = null, fallbackSpeaker = primary)
        val speakers = linkedSetOf<String>()
        val out = mutableListOf<String>()
        for (block in blocks) {
            if (block.breakLine) {
                if (out.isNotEmpty()) out += "---"
                continue
            }
            val speaker = block.speaker.trim().ifEmpty { primary }
            if (speaker.equals(NARRATOR, ignoreCase = true)) continue
            if (playerName != null && speaker.equals(playerName, ignoreCase = true)) continue
            if (userCharacter != null && speaker.equals(userCharacter, ignoreCase = true)) continue
            val isPrimary = speaker.equals(primary, ignoreCase = true)
            if (!isPrimary && speakers.size >= maxSpeakers) continue
            speakers += speaker
            out += "$speaker: ${block.text.trim()}"
        }
        return out.joinToString("\n").trim()
    }

    /**
     * Separa el hablante del texto. Además de `Nombre: texto`, entiende el quirk del modelo
     * `Narrador: Fuka Shikuzaki: texto`: si tras el narrador viene un personaje conocido, el bloque
     * es de ese personaje (y se limpia el prefijo).
     */
    private fun headerParts(line: String, known: List<String>): Pair<String, String>? {
        val cleaned = stripNamePrefix(line, known)
        val header =
            directHeader(cleaned, known)
                ?: (if (cleaned != line) directHeader(line, known) else null)
                ?: knownHeaderOnly(cleaned, known)
                ?: return null
        val colon = cleaned.indexOf(':')
        var rest = if (colon >= 0) cleaned.substring(colon + 1).trimStart() else ""
        rest = rest.removePrefix("**").trimStart()
        if (header == NARRATOR) {
            val nested =
                known.filterNot { it.equals(NARRATOR, ignoreCase = true) }
                    .sortedByDescending { it.length }
                    .firstOrNull { name ->
                        rest.startsWith("$name:", ignoreCase = true) ||
                            rest.startsWith("$name ", ignoreCase = true) ||
                            rest.equals(name, ignoreCase = true)
                    }
            if (nested != null) {
                rest = rest.substring(nested.length).trimStart().removePrefix(":").trimStart()
                return nested to rest
            }
        }
        return header to rest
    }

    /** Nombre del hablante si la línea empieza por `Nombre:` (también `**Nombre:**`) y es conocido. */
    private fun headerSpeaker(line: String, known: List<String>): String? {
        directHeader(line, known)?.let { return it }
        val cleaned = stripNamePrefix(line, known)
        if (cleaned != line) directHeader(cleaned, known)?.let { return it }
        return knownHeaderOnly(cleaned, known)
    }

    /**
     * Quita un `Name:`/`Nombre:` delante del hablante real (`Name: Rory: ...`), que es lo que copia
     * el modelo del ejemplo del prompt. Solo se quita si detrás hay un hablante conocido.
     */
    private fun stripNamePrefix(line: String, known: List<String>): String {
        val plain = line.replace("*", "")
        val stripped = NAME_PREFIX.replace(plain, "")
        if (stripped == plain) return line
        val hasHeader = directHeader(stripped, known) != null || knownHeaderOnly(stripped, known) != null
        return if (hasHeader) stripped else line
    }

    /** La línea es exactamente un nombre conocido (con dos puntos opcional), no una frase. */
    private fun knownHeaderOnly(text: String, known: List<String>): String? {
        val clean = text.replace("*", "").trim().trimEnd(':').trim()
        return known.firstOrNull { it.equals(clean, ignoreCase = true) }
    }

    private fun directHeader(line: String, known: List<String>): String? {
        // `**Ana:**` y `**Ana**:` son equivalentes: se ignoran los `*` para detectar el encabezado.
        val match = HEADER.find(line.replace("*", "")) ?: return null
        val name = match.groupValues[1].trim()
        if (name.isEmpty()) return null
        // BUG-037: el narrador se muestra como "Narrador" en la interfaz y el modelo suele responder
        // así; internamente se llama NARRATOR. Se aceptan los alias en español y se devuelve el
        // nombre canónico para que `filterReply` lo compare bien con los hablantes permitidos.
        if (NARRATOR_ALIASES.any { it.equals(name, ignoreCase = true) } && known.contains(NARRATOR)) {
            return NARRATOR
        }
        return known.firstOrNull { it.equals(name, ignoreCase = true) }
    }

    /** Variantes con las que el modelo (o el usuario) puede escribir el encabezado del narrador. */
    private val NARRATOR_ALIASES = listOf("Narrator", "Narrador", "Narradora")

    /** Meta-instrucción que algunos modelos escriben dentro de un bloque del narrador. */
    private val META_NARRATOR =
        Regex(
            """(?i)^\s*\[?\s*(?:el\s+|the\s+)?narrador(?:a)?\s+(describe|describes|propone|proposes)"""
        )

    /** `Nombre:` al principio de la línea, con `*` opcionales de markdown. */
    private val HEADER = Regex("^\\s*\\*{0,2}([\\p{L}\\p{N}][\\p{L}\\p{N}' ._-]{0,39})\\*{0,2}:(\\s|$)")

    /** El modelo copia el ejemplo del prompt: `Name: Rory: ...` / `Nombre: Rory: ...`. */
    private val NAME_PREFIX = Regex("^\\s*(Name|Nombre)\\s*:\\s*", RegexOption.IGNORE_CASE)
}
