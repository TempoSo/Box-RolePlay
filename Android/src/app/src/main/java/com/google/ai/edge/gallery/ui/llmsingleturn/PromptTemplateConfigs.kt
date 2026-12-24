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

import androidx.compose.ui.graphics.Brush.Companion.linearGradient
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle

enum class PromptTemplateInputEditorType {
  SINGLE_SELECT
}

enum class RewriteToneType(val label: String) {
  FORMAL(label = "Formal"),
  CASUAL(label = "Informal"),
  FRIENDLY(label = "Amistoso"),
  POLITE(label = "Cortés"),
  ENTHUSIASTIC(label = "Entusiasta"),
  CONCISE(label = "Conciso"),
}

enum class SummarizationType(val label: String) {
  KEY_BULLET_POINT(label = "Puntos clave (3-5)"),
  SHORT_PARAGRAPH(label = "Párrafo corto (1-2 frases)"),
  CONCISE_SUMMARY(label = "Resumen conciso (~50 palabras)"),
  HEADLINE_TITLE(label = "Titular o título"),
  ONE_SENTENCE_SUMMARY(label = "Resumen en una frase"),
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

enum class InputEditorLabel(val label: String) {
  TONE(label = "Tono"),
  STYLE(label = "Estilo"),
  LANGUAGE(label = "Lenguaje"),
}

open class PromptTemplateInputEditor(
  open val label: String,
  open val type: PromptTemplateInputEditorType,
  open val defaultOption: String = "",
)

/** Single select that shows options in bottom sheet. */
class PromptTemplateSingleSelectInputEditor(
  override val label: String,
  val options: List<String> = listOf(),
  override val defaultOption: String = "",
) :
  PromptTemplateInputEditor(
    label = label,
    type = PromptTemplateInputEditorType.SINGLE_SELECT,
    defaultOption = defaultOption,
  )

data class PromptTemplateConfig(val inputEditors: List<PromptTemplateInputEditor> = listOf())

private val GEMINI_GRADIENT_STYLE =
  SpanStyle(
    brush = linearGradient(colors = listOf(Color(0xFF4285f4), Color(0xFF9b72cb), Color(0xFFd96570)))
  )

@Suppress("ImmutableEnum")
enum class PromptTemplateType(
  val label: String,
  val config: PromptTemplateConfig,
  val genFullPrompt: (userInput: String, inputEditorValues: Map<String, Any>) -> AnnotatedString =
    { _, _ ->
      AnnotatedString("")
    },
  val examplePrompts: List<String> = listOf(),
) {
  FREE_FORM(
    label = "Texto libre",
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
    label = "Reescribir con tono",
    config =
      PromptTemplateConfig(
        inputEditors =
          listOf(
            PromptTemplateSingleSelectInputEditor(
              label = InputEditorLabel.TONE.label,
              options = RewriteToneType.entries.map { it.label },
              defaultOption = RewriteToneType.FORMAL.label,
            )
          )
      ),
    genFullPrompt = { userInput, inputEditorValues ->
      val tone = inputEditorValues[InputEditorLabel.TONE.label] as String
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
    label = "Resumir texto",
    config =
      PromptTemplateConfig(
        inputEditors =
          listOf(
            PromptTemplateSingleSelectInputEditor(
              label = InputEditorLabel.STYLE.label,
              options = SummarizationType.entries.map { it.label },
              defaultOption = SummarizationType.KEY_BULLET_POINT.label,
            )
          )
      ),
    genFullPrompt = { userInput, inputEditorValues ->
      val style = inputEditorValues[InputEditorLabel.STYLE.label] as String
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
    label = "Fragmento de código",
    config =
      PromptTemplateConfig(
        inputEditors =
          listOf(
            PromptTemplateSingleSelectInputEditor(
              label = InputEditorLabel.LANGUAGE.label,
              options = LanguageType.entries.map { it.label },
              defaultOption = LanguageType.JAVASCRIPT.label,
            )
          )
      ),
    genFullPrompt = { userInput, inputEditorValues ->
      val language = inputEditorValues[InputEditorLabel.LANGUAGE.label] as String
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
