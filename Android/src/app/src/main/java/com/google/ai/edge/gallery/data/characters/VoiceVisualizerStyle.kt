package com.google.ai.edge.gallery.data.characters

import androidx.annotation.StringRes
import com.google.ai.edge.gallery.R

/** Estilos del visualizador de la pantalla de llamada (modo conversación pro). */
enum class VoiceVisualizerStyle(
    val id: String,
    val label: String,
    val description: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    @StringRes val touchHintRes: Int,
) {
    ORBE(
        "orb",
        "Orbe",
        "Núcleo y halo que respiran con la voz.",
        R.string.ttsx_visualizer_orb_label,
        R.string.ttsx_visualizer_orb_desc,
        R.string.ttsx_visualizer_orb_touch,
    ),
    BARRAS(
        "bars",
        "Barras",
        "Ecualizador central que sube con la voz.",
        R.string.ttsx_visualizer_bars_label,
        R.string.ttsx_visualizer_bars_desc,
        R.string.ttsx_visualizer_bars_touch,
    ),
    ONDA(
        "wave",
        "Onda",
        "Picos y ondas orgánicas en el centro.",
        R.string.ttsx_visualizer_wave_label,
        R.string.ttsx_visualizer_wave_desc,
        R.string.ttsx_visualizer_wave_touch,
    ),
    ANILLO(
        "ring",
        "Anillo",
        "Barras y picos alrededor del orbe.",
        R.string.ttsx_visualizer_ring_label,
        R.string.ttsx_visualizer_ring_desc,
        R.string.ttsx_visualizer_ring_touch,
    );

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
