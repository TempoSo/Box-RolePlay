package com.google.ai.edge.gallery.data.characters

/** Estilos del visualizador de la pantalla de llamada (modo conversación pro). */
enum class VoiceVisualizerStyle(val id: String, val label: String, val description: String) {
    ORBE("orb", "Orbe", "Núcleo y halo que respiran con la voz."),
    BARRAS("bars", "Barras", "Ecualizador central que sube con la voz."),
    ONDA("wave", "Onda", "Picos y ondas orgánicas en el centro."),
    ANILLO("ring", "Anillo", "Barras y picos alrededor del orbe.");

    companion object {
        fun fromId(id: String?): VoiceVisualizerStyle =
            entries.firstOrNull { it.id == id } ?: ORBE
    }
}
