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
        class Character(val name: String) : Speaker()
        /** La IA escribe un turno como la persona del usuario (Layla permite elegirla como hablante). */
        class Persona(val name: String) : Speaker()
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
    ): String {
        val user = userName.trim().ifEmpty { CharacterPromptBuilder.DEFAULT_USER_NAME }
        val parts = mutableListOf<String>()
        val title = sceneName.trim()
        parts += "This is a multi-character roleplay" + if (title.isNotEmpty()) " called \"$title\"." else "."
        CharacterPromptBuilder.applyMacros(scenePrompt, "", user).trim().takeIf { it.isNotEmpty() }
            ?.let { parts += "Scene: $it" }

        val lines = members.map { m ->
            val name = m.name.trim().ifEmpty { "Character" }
            fun r(t: String) = CharacterPromptBuilder.applyMacros(t, name, user).trim()
            buildString {
                append("- $name")
                r(m.description).takeIf { it.isNotEmpty() }?.let { append(": $it") }
                r(m.personality).takeIf { it.isNotEmpty() }?.let { append(" Personality: $it") }
            }
        }
        if (lines.isNotEmpty()) parts += "Characters you control:\n" + lines.joinToString("\n")
        val mutedNames = muted.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (mutedNames.isNotEmpty()) {
            parts += "Muted characters (present but do not write for them): " + mutedNames.joinToString(", ") + "."
        }
        if (narrator) parts += "You may also write as the $NARRATOR to describe the setting, events and actions."
        val quien = if (persona != null) persona.name.trim().ifEmpty { user } else "the player"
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
                    append("\n- Only when the player explicitly asks for a suggestion may the Narrator propose ONE ")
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
                "like \"Name: text\". " +
                (if (narrator) "A standalone $NARRATOR block may be written as [ ... ] without a name. " else "") +
                "Only write for the characters listed, for the $NARRATOR when allowed, " +
                "or for $user when the turn asks for it. If a message from the User starts with \"Name:\" " +
                "(the User is speaking as that name), never write lines for that same name in your reply; " +
                "answer as the others. Reply in the language $user writes in."
        } else {
            userDescription.trim().takeIf { it.isNotEmpty() }
                ?.let { parts += "Information about $user: ${CharacterPromptBuilder.applyMacros(it, "", user)}" }
            val intro =
                if (user.equals("the player", ignoreCase = true)) {
                    "The player has no name set; refer to them as \"the player\"."
                } else {
                    "The User is $user."
                }
            parts += "$intro Write every message as lines that start with the speaker's name and a colon, " +
                "like \"Name: text\". " +
                (if (narrator) "A standalone $NARRATOR block may be written as [ ... ] without a name. " else "") +
                "Only write for the characters listed" +
                (if (narrator) " and the $NARRATOR" else "") +
                ". Never speak, think or act for $user. " +
                "If a message from the User starts with \"Name:\" (the User is speaking as that name), " +
                "never write lines for that same name in your reply; answer as the others. " +
                "Reply in the language $user writes in."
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
        val who = personaName?.trim()?.takeIf { it.isNotEmpty() } ?: "the player"
        return "(Next message: you are the omniscient Narrator. Describe the immediate scene and propose " +
            "ONE concrete, plausible action for $who to unblock the story, in third person inside " +
            "[square brackets]. Do not write dialogue or inner thoughts for $who. Do not write as any " +
            "character; only the $NARRATOR.)"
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
    )

    /** Restricción para un hablante concreto. [speaker] debe ser el hablante ya resuelto. */
    fun restriction(
        speaker: Speaker,
        names: List<String>,
        narrator: Boolean = true,
        personaName: String? = null,
        muted: List<String> = emptyList(),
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
        val instruction = turnInstruction(speaker, names, null) ?: return null
        return TurnRestriction(allowed = allowed, known = known, instruction = instruction)
    }

    /**
     * Restricción cuando escribe el usuario: la IA contesta como los demás. [speaker] es el hablante
     * elegido en la barra de escena (null = la persona del usuario: la IA no puede escribir por ella).
     * El texto que el usuario ya firmó con `Nombre:` no debe repetirse en la respuesta.
     */
    fun userTurnRestriction(
        speaker: String?,
        names: List<String>,
        narrator: Boolean = true,
        personaName: String? = null,
        muted: List<String> = emptyList(),
    ): TurnRestriction? {
        val persona = personaName?.trim()?.takeIf { it.isNotEmpty() }
        val known = (names + listOfNotNull(persona) + NARRATOR).distinct()
        val silenciados = muted.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val hablantes = names.distinct().filterNot { n -> silenciados.any { it.equals(n, ignoreCase = true) } }
        val who = speaker?.trim()?.takeIf { it.isNotEmpty() }
        if (who == null) {
            // El usuario escribió como su persona: la IA responde como los personajes, nunca por ella.
            if (persona == null) return null
            val allowed = hablantes + (if (narrator) listOf(NARRATOR) else emptyList())
            if (allowed.isEmpty()) return null
            val list = allowed.joinToString(", ")
            val instruction =
                "(Next message: the User already wrote as $persona. Do not write any line as $persona. " +
                    "Write ONLY as $list, one single response, each block starting with \"Name:\".)"
            return TurnRestriction(allowed = allowed, known = known, instruction = instruction)
        }
        val isNarrator = who.equals(NARRATOR, ignoreCase = true)
        // Nunca se permite repetir al hablante del usuario ni a los silenciados.
        val allowed =
            if (isNarrator) hablantes
            else
                hablantes.filterNot { it.equals(who, ignoreCase = true) } +
                    (if (narrator) listOf(NARRATOR) else emptyList())
        if (allowed.isEmpty()) return null
        val list = allowed.joinToString(", ")
        val instruction =
            if (isNarrator) {
                "(Next message: the User already wrote as the $NARRATOR. Do not narrate. Write ONLY as the " +
                    "characters of the scene ($list), one single response, each block starting with " +
                    "\"Name:\". Do not write as the $NARRATOR.)"
            } else {
                "(Next message: the User already wrote as $who. Do not write any line as $who. Write ONLY " +
                    "as $list, one single response, each block starting with \"Name:\".)"
            }
        return TurnRestriction(allowed = allowed, known = known, instruction = instruction)
    }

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
            val trimmed = raw.trim()
            if (trimmed == "---") {
                flush()
                blocks += SceneBlock("", "", breakLine = true)
                speaker = null
                enCorchetes = false
                continue
            }
            val header = headerSpeaker(raw, known)
            if (header != null) {
                flush()
                speaker = header
                enCorchetes = false
                val colon = raw.indexOf(':')
                val rest = if (colon >= 0) raw.substring(colon + 1).trimStart() else ""
                buffer.append(rest.removePrefix("**").trimStart())
            } else if (enCorchetes) {
                if (buffer.isNotEmpty()) buffer.append('\n')
                buffer.append(raw)
                if (trimmed.endsWith("]")) enCorchetes = false
            } else if (trimmed.startsWith("[")) {
                // Bloque de narrador suelto: [El viento cruza la sala.]
                flush()
                speaker = NARRATOR
                buffer.append(raw)
                enCorchetes = !trimmed.endsWith("]")
            } else {
                if (buffer.isNotEmpty()) buffer.append('\n')
                buffer.append(raw)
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
        val lines = text.replace("\r\n", "\n").split("\n")
        val out = StringBuilder()
        var keep = true
        for (line in lines) {
            val name = headerSpeaker(line, restriction.known)
            if (name != null) keep = restriction.allowed.any { it.equals(name, ignoreCase = true) }
            if (!keep) continue
            if (line.isBlank() && out.isNotEmpty() && out.endsWith("\n\n")) continue
            if (out.isNotEmpty()) out.append('\n')
            out.append(line)
        }
        return out.toString().trim().replace(Regex("\n{3,}"), "\n\n")
    }

    /** Nombre del hablante si la línea empieza por `Nombre:` (también `**Nombre:**`) y es conocido. */
    private fun headerSpeaker(line: String, known: List<String>): String? {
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

    /** `Nombre:` al principio de la línea, con `*` opcionales de markdown. */
    private val HEADER = Regex("^\\s*\\*{0,2}([\\p{L}\\p{N}][\\p{L}\\p{N}' ._-]{0,39})\\*{0,2}:(\\s|$)")
}
