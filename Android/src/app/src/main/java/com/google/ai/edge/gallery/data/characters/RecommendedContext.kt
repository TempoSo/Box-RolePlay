package com.google.ai.edge.gallery.data.characters

/**
 * Contexto máximo recomendado y límites del editor de modelos.
 *
 * El slider cubre el rango normal (1024–10240). El campo de texto permite valores extremos
 * (512–32768); 0 o cualquier valor por debajo de 512 se corrige a 512 y cualquier valor por encima
 * de 32768 se corrige a 32768. El valor recomendado se calcula con la RAM del teléfono y el tamaño
 * del modelo: más contexto gasta más RAM en la caché KV y suele ir más lento; menos contexto deja
 * menos historial.
 */
object RecommendedContext {
  const val TEXT_MIN = 512
  const val TEXT_MAX = 32768
  const val SLIDER_MIN = 1024
  const val SLIDER_MAX = 10240
  const val DEFAULT = 4096

  /** Escalones que usamos para recomendar; el slider puede moverse entre ellos. */
  private val STEPS = intArrayOf(1024, 2048, 3072, 4096, 6144, 8192, 10240)

  /**
   * Contexto recomendado para un móvil con [ramGb] GB de RAM y un modelo de [modelSizeBytes].
   * Los modelos grandes bajan un escalón y los muy pequeños suben uno.
   */
  fun forDevice(ramGb: Int, modelSizeBytes: Long = 0L): Int {
    val base =
      when {
        ramGb <= 4 -> 1 // 2048
        ramGb <= 6 -> 2 // 3072
        ramGb <= 8 -> 3 // 4096
        ramGb <= 12 -> 5 // 8192
        ramGb <= 16 -> 5 // 8192
        else -> 6 // 10240
      }
    val adjust =
      when {
        modelSizeBytes >= 3_500_000_000L -> -1
        modelSizeBytes in 1L..1_500_000_000L -> 1
        else -> 0
      }
    return STEPS[(base + adjust).coerceIn(0, STEPS.lastIndex)]
  }

  /** Corrige el valor escrito a mano: 0 o <512 → 512; >32768 → 32768. */
  fun clampText(value: Int): Int =
    when {
      value <= 0 -> TEXT_MIN
      value < TEXT_MIN -> TEXT_MIN
      value > TEXT_MAX -> TEXT_MAX
      else -> value
    }

  /** Valor que puede mostrar el slider (el texto puede estar fuera de este rango). */
  fun sliderValue(value: Int): Int = value.coerceIn(SLIDER_MIN, SLIDER_MAX)

  fun format(value: Int): String = value.toString()
}
