package com.google.ai.edge.gallery.data.characters

/**
 * Prompt y límites del modo llamada (pro). El modelo escribe para que un TTS lo lea en voz alta:
 * respuestas cortas, texto plano y cifras/unidades pronunciables. Las reglas son cortas y
 * positivas a propósito: los modelos pequeños (~4B) siguen mejor un contrato breve que una lista
 * larga de prohibiciones. Lógica pura, sin Android.
 */
object CallMode {
    /**
     * Instrucción que se añade al final del system prompt mientras la llamada está activa. No se
     * guarda en la conversación: al salir del modo llamada el chat vuelve a su prompt normal.
     */
    const val SYSTEM_PROMPT =
        "Estás en una llamada de voz: hablas por teléfono, no escribes un documento. " +
            "Responde en español natural, en una o dos frases cortas y directas, como en una " +
            "conversación real. Usa solo texto plano: sin listas, sin viñetas, sin markdown, sin " +
            "paréntesis, sin emojis ni símbolos técnicos. Di los números, porcentajes, fechas y " +
            "unidades como se pronuncian en español. Si hay varios pasos, da solo el primero y " +
            "pregunta si continúas. Si no entiendes o se corta, pídelo en una frase breve. Cuando " +
            "encaje, termina con una pregunta breve."

    /** Tope de tokens por turno de voz en el motor GGUF (equivale a ~60-70 palabras en español). */
    const val MAX_RESPONSE_TOKENS = 96

    /**
     * Tope duro de caracteres por respuesta hablada, aplicable también a motores que ignoran el
     * tope de tokens (LiteRT). Corta respuestas que se van a monólogos.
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
