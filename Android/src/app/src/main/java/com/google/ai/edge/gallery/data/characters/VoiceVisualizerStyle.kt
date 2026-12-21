package com.google.ai.edge.gallery.data.characters

/** Estilos del visualizador de la pantalla de llamada (modo conversación pro). */
enum class VoiceVisualizerStyle(val id: String, val label: String, val description: String) {
    ORBE("orb", "Orbe", "Núcleo y halo que respiran con la voz."),
    BARRAS("bars", "Barras", "Ecualizador central que sube con la voz."),
    ONDA("wave", "Onda", "Picos y ondas orgánicas en el centro."),
    ANILLO("ring", "Anillo", "Barras y picos alrededor del orbe.");

    /** Indicación que menciona el estilo elegido (orbe, barras, onda o anillo). */
    val touchHint: String
        get() = "Toca ${articleAndNoun()} o desliza para ver la conversación"

    private fun articleAndNoun(): String =
        when (this) {
            ORBE -> "el orbe"
            BARRAS -> "las barras"
            ONDA -> "la onda"
            ANILLO -> "el anillo"
        }

    companion object {
        fun fromId(id: String?): VoiceVisualizerStyle =
            entries.firstOrNull { it.id == id } ?: ORBE
    }
}
