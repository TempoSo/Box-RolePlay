package com.google.ai.edge.gallery.data.characters

import kotlin.math.roundToInt

/**
 * Diagnóstico del tamaño de un personaje: cuántos caracteres y tokens aproximados aporta cada
 * campo y cuánto del contexto del modelo se come el prompt fijo antes de empezar a hablar.
 *
 * Es lógica pura (no depende de Android) para poder probarla y para que la ficha solo pinte el
 * resultado. Los tokens se estiman con [ContextWindowPlanner.estimateTokens], el mismo cálculo que
 * usa el indicador de contexto del chat, para que ambos números no se contradigan.
 *
 * Distingue lo que **entra en cada turno** (descripción, personalidad, escenario, diálogo de
 * ejemplo, prompt propio, instrucciones y **un** saludo) de lo que solo vive en la tarjeta
 * (saludos alternativos, lorebook, notas del creador). Los saludos alternativos no ocupan el
 * contexto actual: solo entra el que se elige al abrir el chat; medirlos igualmente evita que el
 * usuario crea que una tarjeta ligera pesa 30 KB en el prompt.
 */
object CharacterBudget {

  enum class Severity { OK, WARNING, CRITICAL }

  /**
   * Textos visibles del diagnóstico. Se inyectan desde la capa de interfaz para traducirlos con
   * recursos; [DefaultStrings] conserva el español original para pruebas y usos sin Android.
   */
  interface Strings {
    val partDescription: String
    val partPersonality: String
    val partScenario: String
    val partExampleDialogue: String
    val partSystemPrompt: String
    val partAuthorInstructions: String
    val partChosenGreeting: String
    val partAlternateGreetings: String
    val partLorebook: String
    val partCreatorNotes: String

    fun warningNoModel(): String
    fun warningOverflow(promptTokens: String, maxTokens: String, percent: Int): String
    fun warningHighUsage(
      percent: Int,
      promptTokens: String,
      maxTokens: String,
      freeTokens: String,
    ): String
    fun warningHeaviestPart(label: String, chars: String, tokens: String, percent: Int): String
    fun warningHugeGreeting(tokens: String, percent: Int): String
    fun warningManyAlternates(count: String, chars: String): String
    fun warningExampleBlocks(blocks: String, biggest: String): String
    fun warningLoreTooBig(entries: String, tokens: String, maxEntries: String): String
    fun warningLoreBig(
      entries: String,
      tokens: String,
      maxEntries: String,
      biggest: String,
    ): String
  }

  object DefaultStrings : Strings {
    override val partDescription = "Descripción"
    override val partPersonality = "Personalidad"
    override val partScenario = "Escenario"
    override val partExampleDialogue = "Diálogo de ejemplo"
    override val partSystemPrompt = "Prompt propio"
    override val partAuthorInstructions = "Instrucciones del autor"
    override val partChosenGreeting = "Saludo elegido"
    override val partAlternateGreetings = "Saludos alternativos"
    override val partLorebook = "Lorebook"
    override val partCreatorNotes = "Notas del creador"

    override fun warningNoModel(): String =
      "Elige un modelo para medir el contexto de este personaje."

    override fun warningOverflow(promptTokens: String, maxTokens: String, percent: Int): String =
      "El prompt fijo ya no cabe: ~$promptTokens de $maxTokens tokens ($percent %). El chat " +
        "empezará recortando el saludo; reduce los campos más pesados o sube el contexto."

    override fun warningHighUsage(
      percent: Int,
      promptTokens: String,
      maxTokens: String,
      freeTokens: String,
    ): String =
      "El prompt fijo ocupa ~$percent % del contexto ($promptTokens de $maxTokens tokens). " +
        "Solo quedan ~$freeTokens tokens para la conversación."

    override fun warningHeaviestPart(
      label: String,
      chars: String,
      tokens: String,
      percent: Int,
    ): String =
      "«$label» es lo que más pesa: $chars caracteres (~$tokens tokens, $percent % del contexto)."

    override fun warningHugeGreeting(tokens: String, percent: Int): String =
      "El saludo que se usará mide ~$tokens tokens ($percent % del contexto)."

    override fun warningManyAlternates(count: String, chars: String): String =
      "La tarjeta guarda $count saludos alternativos ($chars caracteres en total). Solo entra el " +
        "que elijas al abrir el chat, pero conviene conservar pocos y cortos."

    override fun warningExampleBlocks(blocks: String, biggest: String): String =
      "El diálogo de ejemplo tiene $blocks bloques (<START>); el más largo mide $biggest caracteres."

    override fun warningLoreTooBig(entries: String, tokens: String, maxEntries: String): String =
      "El lorebook tiene $entries entradas ($tokens tokens en total): más que todo el contexto. " +
        "Entran como máximo $maxEntries por turno."

    override fun warningLoreBig(
      entries: String,
      tokens: String,
      maxEntries: String,
      biggest: String,
    ): String =
      "El lorebook tiene $entries entradas ($tokens tokens); entran como máximo $maxEntries por " +
        "turno y la más larga mide $biggest caracteres."
  }

  /** Una parte de la tarjeta. [inPrompt] = se envía al modelo en cada turno (o en el saludo). */
  data class Part(
    val label: String,
    val chars: Int,
    val tokens: Int,
    val inPrompt: Boolean,
    /** Elementos que agrupa: bloques de ejemplo, saludos alternativos, entradas de lore. */
    val items: Int = 0,
  )

  data class Warning(val text: String, val severity: Severity)

  data class Report(
    /** Tokens que ocupará el prompt fijo al abrir el chat: sistema + instrucciones + saludo. */
    val promptTokens: Int,
    val maxTokens: Int,
    /** Tokens del saludo que se usará (el elegido o, si no se sabe, el más largo). */
    val greetingTokens: Int,
    /** true si [greetingTokens] mide un saludo concreto y no el peor caso. */
    val greetingPicked: Boolean,
    val greetingCount: Int,
    /** Caracteres de todos los saludos de la tarjeta (inicial + alternativos, sin resolver macros). */
    val greetingChars: Int,
    val loreEntries: Int,
    val loreTokens: Int,
    val loreMaxEntries: Int,
    val parts: List<Part>,
    val warnings: List<Warning>,
  ) {
    val fraction: Float
      get() = if (maxTokens <= 0) 0f else (promptTokens.toFloat() / maxTokens).coerceIn(0f, 1f)

    val percent: Int
      get() = if (maxTokens <= 0) 0 else (promptTokens.toFloat() * 100f / maxTokens).roundToInt()

    val level: Severity
      get() =
        when {
          maxTokens <= 0 -> Severity.OK
          percent >= 100 -> Severity.CRITICAL
          percent >= 70 -> Severity.WARNING
          else -> Severity.OK
        }

    /** Tokens que quedan para la conversación (nunca negativo). */
    val freeTokens: Int
      get() = (maxTokens - promptTokens).coerceAtLeast(0)
  }

  /**
   * @param card tarjeta completa (los saludos alternativos son la lista `alternateGreetings`).
   * @param maxTokens contexto del modelo activo, en tokens. 0 o menos = no se puede medir.
   * @param greeting saludo concreto que se va a usar; null = peor caso (el más largo).
   * @param loreMaxEntries cuántas entradas de lorebook como máximo caben por turno.
   */
  fun analyze(
    card: CharacterCard,
    userName: String = CharacterPromptBuilder.DEFAULT_USER_NAME,
    maxTokens: Int,
    greeting: String? = null,
    loreMaxEntries: Int = 3,
    userDescription: String = "",
    strings: Strings = DefaultStrings,
  ): Report {
    val built =
      CharacterPromptBuilder.build(
        card = card,
        userName = userName,
        userDescription = userDescription,
        memory = "",
      )

    val chosen =
      greeting
        ?.takeIf { it.isNotBlank() }
        ?.let { applyMacros(it, card.name, userName) }
        ?: built.greetings.maxByOrNull { it.length }
    val greetingTokens = chosen?.let { tokens(it) } ?: 0

    val systemTokens =
      (if (built.systemPrompt.isBlank()) 0 else tokens(built.systemPrompt)) +
        (if (built.postHistoryInstructions.isBlank()) 0
        else tokens(built.postHistoryInstructions))
    val promptTokens = systemTokens + greetingTokens
    val percentValue = if (maxTokens > 0) promptTokens * 100 / maxTokens else 0

    val exampleBlocks =
      card.exampleMessages
        .split(Regex("""<START>""", RegexOption.IGNORE_CASE))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val alternateChars = card.alternateGreetings.sumOf { it.length }

    val lore = LorebookMatcher.parse(card.characterBookJson)
    val loreTokens = lore.sumOf { tokens(it.content) }
    val loreChars = lore.sumOf { it.content.length }

    val parts =
      buildList {
        add(Part(strings.partDescription, card.description.length, tokens(card.description), true))
        add(Part(strings.partPersonality, card.personality.length, tokens(card.personality), true))
        add(Part(strings.partScenario, card.scenario.length, tokens(card.scenario), true))
        if (exampleBlocks.isNotEmpty()) {
          add(
            Part(
              strings.partExampleDialogue,
              card.exampleMessages.length,
              tokens(card.exampleMessages),
              true,
              items = exampleBlocks.size,
            )
          )
        }
        if (card.systemPrompt.isNotBlank()) {
          add(
            Part(
              strings.partSystemPrompt,
              card.systemPrompt.length,
              tokens(card.systemPrompt),
              true,
            )
          )
        }
        if (card.postHistoryInstructions.isNotBlank()) {
          add(
            Part(
              strings.partAuthorInstructions,
              card.postHistoryInstructions.length,
              tokens(card.postHistoryInstructions),
              true,
            )
          )
        }
        add(
          Part(
            strings.partChosenGreeting,
            chosen?.length ?: 0,
            greetingTokens,
            inPrompt = true,
          )
        )
        if (card.alternateGreetings.isNotEmpty()) {
          add(
            Part(
              strings.partAlternateGreetings,
              alternateChars,
              card.alternateGreetings.sumOf { tokens(it) },
              inPrompt = false,
              items = card.alternateGreetings.size,
            )
          )
        }
        if (lore.isNotEmpty()) {
          add(Part(strings.partLorebook, loreChars, loreTokens, inPrompt = false, items = lore.size))
        }
        if (card.creatorNotes.isNotBlank()) {
          add(
            Part(
              strings.partCreatorNotes,
              card.creatorNotes.length,
              tokens(card.creatorNotes),
              inPrompt = false,
            )
          )
        }
      }

    val warnings = mutableListOf<Warning>()

    when {
      maxTokens <= 0 ->
        warnings += Warning(strings.warningNoModel(), Severity.WARNING)
      promptTokens >= maxTokens ->
        warnings +=
          Warning(
            strings.warningOverflow(
              promptTokens = group(promptTokens),
              maxTokens = group(maxTokens),
              percent = percentValue,
            ),
            Severity.CRITICAL,
          )
      percentValue >= 70 ->
        warnings +=
          Warning(
            strings.warningHighUsage(
              percent = percentValue,
              promptTokens = group(promptTokens),
              maxTokens = group(maxTokens),
              freeTokens = group((maxTokens - promptTokens).coerceAtLeast(0)),
            ),
            Severity.WARNING,
          )
    }

    // Campo que más pesa de los que entran en cada turno (el saludo se avisa aparte).
    val heaviest =
      parts.filter { it.inPrompt && it.label != strings.partChosenGreeting }.maxByOrNull { it.tokens }
    if (maxTokens > 0 && heaviest != null && heaviest.tokens >= 300 &&
      heaviest.tokens * 100 >= maxTokens * 25
    ) {
      warnings +=
        Warning(
          strings.warningHeaviestPart(
            label = heaviest.label,
            chars = group(heaviest.chars),
            tokens = group(heaviest.tokens),
            percent = heaviest.tokens * 100 / maxTokens,
          ),
          Severity.WARNING,
        )
    }

    // Un saludo gigante deja la primera respuesta sin espacio.
    if (maxTokens > 0 && greetingTokens >= 400 && greetingTokens * 100 >= maxTokens * 25) {
      warnings +=
        Warning(
          strings.warningHugeGreeting(
            tokens = group(greetingTokens),
            percent = greetingTokens * 100 / maxTokens,
          ),
          Severity.WARNING,
        )
    }

    if (card.alternateGreetings.size >= 3 && alternateChars >= 6000) {
      warnings +=
        Warning(
          strings.warningManyAlternates(
            count = group(card.alternateGreetings.size),
            chars = group(alternateChars),
          ),
          Severity.WARNING,
        )
    }

    val biggestBlock = exampleBlocks.maxOfOrNull { it.length } ?: 0
    if (exampleBlocks.size > 1 && biggestBlock >= 1500) {
      warnings +=
        Warning(
          strings.warningExampleBlocks(
            blocks = group(exampleBlocks.size),
            biggest = group(biggestBlock),
          ),
          Severity.OK,
        )
    }

    if (lore.isNotEmpty()) {
      val biggestEntry = lore.maxOf { it.content.length }
      if (maxTokens > 0 && loreTokens >= maxTokens) {
        warnings +=
          Warning(
            strings.warningLoreTooBig(
              entries = group(lore.size),
              tokens = group(loreTokens),
              maxEntries = group(loreMaxEntries),
            ),
            Severity.CRITICAL,
          )
      } else if (lore.size > loreMaxEntries || biggestEntry >= 1500) {
        warnings +=
          Warning(
            strings.warningLoreBig(
              entries = group(lore.size),
              tokens = group(loreTokens),
              maxEntries = group(loreMaxEntries),
              biggest = group(biggestEntry),
            ),
            Severity.WARNING,
          )
      }
    }

    return Report(
      promptTokens = promptTokens,
      maxTokens = maxTokens,
      greetingTokens = greetingTokens,
      greetingPicked = greeting?.isNotBlank() == true,
      greetingCount = built.greetings.size,
      greetingChars = card.firstMessage.length + alternateChars,
      loreEntries = lore.size,
      loreTokens = loreTokens,
      loreMaxEntries = loreMaxEntries,
      parts = parts,
      warnings = warnings.sortedByDescending { it.severity.ordinal },
    )
  }

  private fun applyMacros(text: String, charName: String, userName: String): String =
    CharacterPromptBuilder.applyMacros(
      text,
      charName.trim().ifEmpty { "Character" },
      userName.trim().ifEmpty { CharacterPromptBuilder.DEFAULT_USER_NAME },
    )

  private fun tokens(text: String): Int =
    if (text.isBlank()) 0 else ContextWindowPlanner.estimateTokens(text)

  /** 12345 -> "12.345" (separador de miles español, sin depender de Android). */
  fun group(value: Int): String {
    val negative = value < 0
    val digits = kotlin.math.abs(value).toString()
    val sb = StringBuilder()
    digits.forEachIndexed { i, c ->
      if (i > 0 && (digits.length - i) % 3 == 0) sb.append('.')
      sb.append(c)
    }
    return if (negative) "-$sb" else sb.toString()
  }
}
