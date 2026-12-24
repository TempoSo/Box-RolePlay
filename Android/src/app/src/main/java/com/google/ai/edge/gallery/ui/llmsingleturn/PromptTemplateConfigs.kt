/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.ai.edge.gallery.ui.llmsingleturn

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Brush.Companion.linearGradient
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.google.ai.edge.gallery.R

enum class PromptTemplateInputEditorType {
  SINGLE_SELECT
}

data class PromptTemplateSelectOption(
  @StringRes val labelRes: Int? = null,
  val value: String = "",
)

enum class RewriteToneType(@StringRes val labelRes: Int) {
  FORMAL(labelRes = R.string.misc1_tone_formal),
  CASUAL(labelRes = R.string.misc1_tone_casual),
  FRIENDLY(labelRes = R.string.misc1_tone_friendly),
  POLITE(labelRes = R.string.misc1_tone_polite),
  ENTHUSIASTIC(labelRes = R.string.misc1_tone_enthusiastic),
  CONCISE(labelRes = R.string.misc1_tone_concise),
}

enum class SummarizationType(@StringRes val labelRes: Int) {
  KEY_BULLET_POINT(labelRes = R.string.misc1_summary_key_points),
  SHORT_PARAGRAPH(labelRes = R.string.misc1_summary_short_paragraph),
  CONCISE_SUMMARY(labelRes = R.string.misc1_summary_concise),
  HEADLINE_TITLE(labelRes = R.string.misc1_summary_headline),
  ONE_SENTENCE_SUMMARY(labelRes = R.string.misc1_summary_one_sentence),
}

enum class LanguageType(val label: String) {
  CPP(label = "C++"),
  JAVA(label = "Java"),
  JAVASCRIPT(label = "JavaScript"),
  KOTLIN(label = "Kotlin"),
  PYTHON(label = "Python"),
  SWIFT(label = "Swift"),
  TYPESCRIPT(label = "TypeScript"),
}

enum class InputEditorLabel(@StringRes val labelRes: Int) {
  TONE(labelRes = R.string.misc1_editor_tone),
  STYLE(labelRes = R.string.misc1_editor_style),
  LANGUAGE(labelRes = R.string.misc1_editor_language),
}

open class PromptTemplateInputEditor(
  open val key: String,
  @StringRes open val labelRes: Int,
  open val type: PromptTemplateInputEditorType,
)

/** Single select that shows options in bottom sheet. */
class PromptTemplateSingleSelectInputEditor(
  override val key: String,
  @StringRes override val labelRes: Int,
  val options: List<PromptTemplateSelectOption> = listOf(),
  val defaultOption: PromptTemplateSelectOption,
) :
  PromptTemplateInputEditor(
    key = key,
    labelRes = labelRes,
    type = PromptTemplateInputEditorType.SINGLE_SELECT,
  )

data class PromptTemplateConfig(val inputEditors: List<PromptTemplateInputEditor> = listOf())

private val GEMINI_GRADIENT_STYLE =
  SpanStyle(
    brush = linearGradient(colors = listOf(Color(0xFF4285f4), Color(0xFF9b72cb), Color(0xFFd96570)))
  )

@Suppress("ImmutableEnum")
enum class PromptTemplateType(
  @StringRes val labelRes: Int,
  val config: PromptTemplateConfig,
  val genFullPrompt: (userInput: String, inputEditorValues: Map<String, Any>) -> AnnotatedString =
    { _, _ ->
      AnnotatedString("")
    },
  val examplePrompts: List<String> = listOf(),
) {
  FREE_FORM(
    labelRes = R.string.misc1_template_free_form,
    config = PromptTemplateConfig(),
    genFullPrompt = { userInput, _ -> AnnotatedString(userInput) },
    examplePrompts =
      listOf(
        "Propón 3 temas para un pódcast sobre «amistades a los 20».",
        "Esboza las secciones clave que necesita un encargo básico de diseño de logotipo.",
        "Enumera 3 ventajas y 3 desventajas que tener en cuenta antes de comprar un reloj inteligente.",
        "Escribe una frase breve y optimista sobre el futuro de la tecnología.",
        "Genera 3 nombres posibles para una app móvil que ayuda a identificar plantas.",
        "Explica en 2 frases la diferencia entre IA y aprendizaje automático.",
        "Crea un haiku sencillo sobre un gato durmiendo al sol.",
        "Enumera 3 formas de que los fideos instantáneos sepan mejor usando ingredientes habituales de cocina.",
      ),
  ),
  REWRITE_TONE(
    labelRes = R.string.misc1_template_rewrite_tone,
    config =
      PromptTemplateConfig(
        inputEditors =
          listOf(
            PromptTemplateSingleSelectInputEditor(
              key = InputEditorLabel.TONE.name,
              labelRes = InputEditorLabel.TONE.labelRes,
              options =
                RewriteToneType.entries.map { PromptTemplateSelectOption(labelRes = it.labelRes) },
              defaultOption = PromptTemplateSelectOption(labelRes = RewriteToneType.FORMAL.labelRes),
            )
          )
      ),
    genFullPrompt = { userInput, inputEditorValues ->
      val tone = inputEditorValues[InputEditorLabel.TONE.name] as String
      buildAnnotatedString {
        withStyle(GEMINI_GRADIENT_STYLE) {
          append("Reescribe el siguiente texto con un tono ${tone.lowercase()}: ")
        }
        append(userInput)
      }
    },
    examplePrompts =
      listOf(
        "Hola, equipo: solo quería recordar a todos que mañana hay reunión a las 10. ¡Venid!",
        "Nuestra nueva actualización de software incluye varias correcciones de errores y mejoras de rendimiento.",
        "Debido a que el tiempo fue malo, decidimos posponer el evento.",
        "Te adjunto la documentación solicitada para que la revises.",
        "Bienvenido al equipo. Revisa los materiales de incorporación.",
      ),
  ),
  SUMMARIZE_TEXT(
    labelRes = R.string.misc1_template_summarize,
    config =
      PromptTemplateConfig(
        inputEditors =
          listOf(
            PromptTemplateSingleSelectInputEditor(
              key = InputEditorLabel.STYLE.name,
              labelRes = InputEditorLabel.STYLE.labelRes,
              options =
                SummarizationType.entries.map { PromptTemplateSelectOption(labelRes = it.labelRes) },
              defaultOption =
                PromptTemplateSelectOption(labelRes = SummarizationType.KEY_BULLET_POINT.labelRes),
            )
          )
      ),
    genFullPrompt = { userInput, inputEditorValues ->
      val style = inputEditorValues[InputEditorLabel.STYLE.name] as String
      buildAnnotatedString {
        withStyle(GEMINI_GRADIENT_STYLE) {
          append("Resume lo siguiente en este formato: ${style.lowercase()}: ")
        }
        append(userInput)
      }
    },
    examplePrompts =
      listOf(
        "El nuevo teléfono Pixel cuenta con un sistema de cámara avanzado, con mejor rendimiento con poca luz y herramientas de edición con IA. La pantalla es más brillante y eficiente energéticamente. Funciona con el último chip Tensor, que ofrece un procesamiento más rápido y mejores funciones de seguridad. La batería también dura más y ofrece energía para todo el día a la mayoría de los usuarios.",
        "Desde este viernes 24 de enero, los osos pandas gigantes Bao Li y Qing Bao pueden visitarse públicamente en el Parque Zoológico Nacional y el Instituto de Biología de la Conservación Smithsonian (NZCBI). Los dos osos, de 3 años, llegaron a Washington el pasado mes de octubre y pasaron un período de cuarentena antes de debutar. Según el nuevo acuerdo del NZCBI con la CWCA, Qing Bao y Bao Li permanecerán en Estados Unidos diez años, hasta abril de 2034, a cambio de una cuota anual de \$1 millón. La pareja aún es demasiado joven para reproducirse, ya que los pandas alcanzan la madurez sexual entre los 4 y los 7 años. «Ahora mismo son como adolescentes incómodos», declaró Lally a WUSA9. «Todavía faltan unos dos años para empezar a ver señales de que estén listos para aparearse».",
      ),
  ),
  CODE_SNIPPET(
    labelRes = R.string.misc1_template_code,
    config =
      PromptTemplateConfig(
        inputEditors =
          listOf(
            PromptTemplateSingleSelectInputEditor(
              key = InputEditorLabel.LANGUAGE.name,
              labelRes = InputEditorLabel.LANGUAGE.labelRes,
              options = LanguageType.entries.map { PromptTemplateSelectOption(value = it.label) },
              defaultOption = PromptTemplateSelectOption(value = LanguageType.JAVASCRIPT.label),
            )
          )
      ),
    genFullPrompt = { userInput, inputEditorValues ->
      val language = inputEditorValues[InputEditorLabel.LANGUAGE.name] as String
      buildAnnotatedString {
        withStyle(GEMINI_GRADIENT_STYLE) { append("Escribe un fragmento de código en $language para ") }
        append(userInput)
      }
    },
    examplePrompts =
      listOf(
        "Crear un cuadro de alerta que diga \"¡Hola, mundo!\"",
        "Declarar una variable inmutable llamada 'appName' con el valor \"Galería de IA\"",
        "Imprimir los números del 1 al 5 usando un bucle for.",
        "Escribir una función que devuelva el cuadrado de un número entero.",
      ),
  ),
}
