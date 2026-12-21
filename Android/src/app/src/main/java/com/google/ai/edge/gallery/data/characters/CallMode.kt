package com.google.ai.edge.gallery.data.characters

/**
 * Prompt y límites del modo llamada (pro). El modelo escribe para que un TTS lo lea en voz alta:
 * respuestas naturales pero completas, texto plano y cifras/unidades pronunciables. Las reglas son
 * cortas y positivas a propósito: los modelos pequeños (~4B) siguen mejor un contrato breve que
 * una lista larga de prohibiciones.
 */
object CallMode {
    /**
     * Instrucción que se añade al final del system prompt mientras la llamada está activa. No se
     * guarda en la conversación: al salir del modo llamada el chat vuelve a su prompt normal.
     *
     * Pide respuestas de varias frases (no una sola) para que el personaje explique de verdad
     * cuando le preguntan algo, pero sin llegar a un monólogo y terminando la última frase entera.
     */
    const val SYSTEM_PROMPT =
        "Estás en una llamada de voz: hablas por teléfono, no escribes un documento. " +
            "Responde en el mismo idioma en el que te habla el usuario (si te habla en inglés, " +
            "en inglés; si en español, en español), de forma natural y conversacional, " +
            "normalmente con tres a cinco frases claras y completas, sin discursos ni textos " +
            "largos. Si te piden explicar o contar algo, da una explicación útil con datos " +
            "concretos y ejemplos, sin repetirte ni alargarla de más, y termina la última frase " +
            "completa. Usa solo texto plano: sin listas, sin viñetas, sin markdown, sin " +
            "paréntesis, sin emojis ni símbolos técnicos. Di los números, porcentajes, fechas y " +
            "unidades como se pronuncian en el idioma de la conversación. Si hay varios pasos, " +
            "da un breve resumen de todos y usa la pregunta final para preguntar por cuál " +
            "empezamos. Si no entiendes o se corta, pídelo en una frase breve. Cuando encaje, " +
            "termina con una pregunta breve."

    /**
     * Tope de tokens por turno de voz en el motor GGUF. **0 = sin tope de tokens**: en llamada el
     * modelo puede extenderse lo necesario para explicar algo (planetas, historia, cómo hacer
     * algo) sin quedarse a medias por el marcador de longitud. El estilo de llamada lo marca el
     * prompt; en código solo quedan el guardarraíl anti-bucle y [CallGuard.MAX_RESPONSE_CHARS]
     * (0 = sin tope de caracteres).
     */
    const val MAX_RESPONSE_TOKENS = 0

    /**
     * Tope duro de caracteres por respuesta hablada. **0 = sin tope** en llamada: se confía en el
     * prompt conversacional y en el guardarraíl anti-bucle, sin cortar una explicación útil a
     * mitad. Se mantiene el parámetro para el resto de usos de [CallGuard].
     */
    const val MAX_RESPONSE_CHARS = CallGuard.MAX_RESPONSE_CHARS

    /** Watchdog de llamada: espera máxima al primer token (carga/prefill del prompt). */
    const val WATCHDOG_FIRST_TOKEN_MS = 60_000L

    /** Watchdog de llamada: silencio máximo entre tokens una vez empezada la respuesta. */
    const val WATCHDOG_IDLE_MS = 25_000L

    /** Añade el contrato de llamada al prompt base (al final, donde el modelo lo lee último). */
    fun appendTo(basePrompt: String, callMode: Boolean = true): String {
        if (!callMode) return basePrompt
        val base = basePrompt.trim()
        return if (base.isEmpty()) SYSTEM_PROMPT else "$base\n\n$SYSTEM_PROMPT"
    }
}
