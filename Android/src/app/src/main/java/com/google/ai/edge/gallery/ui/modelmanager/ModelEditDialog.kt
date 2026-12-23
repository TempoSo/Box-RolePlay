/*
 * Copyright 2026 Google LLC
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

package com.google.ai.edge.gallery.ui.modelmanager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import android.app.ActivityManager
import android.content.Context
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.characters.ModelOverridesStore
import com.google.ai.edge.gallery.data.characters.RecommendedContext
import com.google.ai.edge.gallery.engine.InferenceEngineType
import kotlin.math.roundToInt

/**
 * Diálogo «Editar» de «Mis modelos»: qué capacidades tiene el modelo (imagen, audio, pensamiento)
 * y con qué motor se ejecuta (CPU/GPU/NPU). Lo elegido se guarda en [ModelOverridesStore] para que
 * no se pierda al reiniciar. La capacidad de Mobile Actions se conserva internamente pero su
 * interruptor está oculto hasta que se integre.
 */
@Composable
fun ModelEditDialog(
  model: Model,
  savedOverrides: ModelOverridesStore.Overrides?,
  onDismiss: () -> Unit,
  onSave: (ModelOverridesStore.Overrides) -> Unit,
) {
  val isGguf = InferenceEngineType.fromModelPath(model.downloadFileName) == InferenceEngineType.LLAMA_CPP
  // LiteRT puede usar CPU y GPU con el mismo archivo. Se ofrecen siempre para que un modelo
  // importado antes (cuando el diálogo solo marcaba CPU) no quede atrapado en «Solo admite CPU»:
  // si la GPU falla en este teléfono, se vuelve a CPU. NPU solo si el modelo lo declara.
  val acceleratorOptions =
    if (isGguf) {
      listOf(Accelerator.CPU.label)
    } else {
      (listOf(Accelerator.CPU.label, Accelerator.GPU.label) + model.accelerators.map { it.label })
        .distinct()
    }
  val currentAccelerator =
    savedOverrides?.accelerator?.takeIf { it in acceleratorOptions }
      ?: model.getStringConfigValue(
        key = ConfigKeys.ACCELERATOR,
        defaultValue = acceleratorOptions.firstOrNull() ?: Accelerator.CPU.label,
      )
  // La visión (codificador de imagen) solo existe en LiteRT y admite CPU o GPU.
  val visionOptions = listOf(Accelerator.CPU.label, Accelerator.GPU.label)
  val currentVisionAccelerator =
    savedOverrides?.visionAccelerator?.takeIf { it in visionOptions }
      ?: model.getStringConfigValue(
        key = ConfigKeys.VISION_ACCELERATOR,
        defaultValue = model.visionAccelerator.label,
      ).takeIf { it in visionOptions }
      ?: Accelerator.CPU.label

  var supportImage by remember { mutableStateOf(savedOverrides?.supportImage ?: model.llmSupportImage) }
  var supportAudio by remember { mutableStateOf(savedOverrides?.supportAudio ?: model.llmSupportAudio) }
  var supportThinking by remember {
    mutableStateOf(savedOverrides?.supportThinking ?: model.llmSupportThinking)
  }
  var supportMobileActions by remember {
    mutableStateOf(savedOverrides?.supportMobileActions ?: model.llmSupportMobileActions)
  }
  var accelerator by remember { mutableStateOf(currentAccelerator) }
  var visionAccelerator by remember { mutableStateOf(currentVisionAccelerator) }

  // Contexto: si el usuario ya lo eligió, se respeta; si no, se propone el recomendado por RAM y
  // tamaño del modelo. El slider solo llega a 10240, pero el texto admite hasta 32768.
  val appContext = LocalContext.current
  val ramGb =
    remember {
      val info = ActivityManager.MemoryInfo()
      (appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
        .getMemoryInfo(info)
      (info.totalMem / (1024L * 1024L * 1024L)).toInt()
    }
  val recommendedContext = remember { RecommendedContext.forDevice(ramGb, model.sizeInBytes) }
  var contextTokens by remember {
    mutableStateOf(savedOverrides?.contextTokens ?: recommendedContext)
  }
  var contextText by remember { mutableStateOf(contextTokens.toString()) }
  // Lo que se guardará de verdad: el texto puede estar a medio escribir.
  val effectiveContext = RecommendedContext.clampText(contextTokens)

  Dialog(onDismissRequest = onDismiss) {
    Card(shape = RoundedCornerShape(16.dp)) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          "Editar ${model.displayName.ifBlank { model.name }}",
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          "Marca solo lo que el modelo sabe hacer de verdad: las capacidades activas añaden " +
            "opciones en el chat y en las apps.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(
          // El límite de alto va ANTES del scroll. Al revés (scroll y luego `heightIn`) el scroll
          // medía un bloque ya recortado a 380 dp: el aviso de visión aparecía cortado y el motor
          // de imagen no se podía alcanzar porque no había nada que desplazar.
          modifier =
            Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          CapabilitySwitch(
            title = "Imágenes",
            hint = "Puede leer fotos que le adjuntes en el chat.",
            checked = supportImage,
            onCheckedChange = { supportImage = it },
          )
          CapabilitySwitch(
            title = "Audio",
            hint = "Puede escuchar notas de voz o audios.",
            checked = supportAudio,
            onCheckedChange = { supportAudio = it },
          )
          CapabilitySwitch(
            title = "Pensamiento (thinking)",
            hint = "Muestra su razonamiento antes de responder.",
            checked = supportThinking,
            onCheckedChange = { supportThinking = it },
          )
          // Mobile Actions está oculto por ahora: no se ofrece el interruptor, pero se conserva el
          // valor guardado (o detectado) para no cambiarlo al editar otras capacidades.
          Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Motor", style = MaterialTheme.typography.titleSmall)
            when {
              isGguf ->
                Text(
                  "Este modelo es GGUF y siempre se ejecuta con llama.cpp en CPU.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              acceleratorOptions.size <= 1 ->
                Text(
                  "Solo admite ${acceleratorOptions.firstOrNull() ?: Accelerator.CPU.label}.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              else -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  acceleratorOptions.forEach { label ->
                    FilterChip(
                      selected = accelerator == label,
                      onClick = { accelerator = label },
                      label = { Text(label) },
                    )
                  }
                }
                if (accelerator.equals(Accelerator.NPU.label, ignoreCase = true)) {
                  Text(
                    "Experimental: requiere hardware con NPU y puede fallar en este dispositivo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }

          // Motor del codificador de imagen: solo tiene sentido si el modelo lee fotos y no es GGUF
          // (en GGUF el proyector mmproj corre dentro de llama.cpp, siempre en CPU).
          if (supportImage && !isGguf) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("Motor de imagen (visión)", style = MaterialTheme.typography.titleSmall)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                visionOptions.forEach { label ->
                  FilterChip(
                    selected = visionAccelerator == label,
                    onClick = { visionAccelerator = label },
                    label = { Text(label) },
                  )
                }
              }
              Text(
                "Es el codificador que «lee» las fotos. Si la visión falla o el modelo se cae al " +
                  "adjuntar una imagen, prueba CPU. Se aplica al reabrir el chat o Visión.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          // Contexto: vale para GGUF y LiteRT. Es la ventana de historial y también la caché KV.
          if (model.isLlm) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("Contexto máximo", style = MaterialTheme.typography.titleSmall)
                Text(
                  "$effectiveContext tokens",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Slider(
                value = RecommendedContext.sliderValue(contextTokens).toFloat(),
                onValueChange = { raw ->
                  val snapped = (raw / 256f).roundToInt() * 256
                  contextTokens =
                    snapped.coerceIn(RecommendedContext.SLIDER_MIN, RecommendedContext.SLIDER_MAX)
                  contextText = contextTokens.toString()
                },
                valueRange =
                  RecommendedContext.SLIDER_MIN.toFloat()..RecommendedContext.SLIDER_MAX.toFloat(),
              )
              OutlinedTextField(
                value = contextText,
                onValueChange = { text ->
                  val digits = text.filter { it.isDigit() }.take(6)
                  contextText = digits
                  if (digits.isNotBlank()) contextTokens = digits.toIntOrNull() ?: 0
                },
                label = { Text("Tokens (512–32768)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
              )
              Text(
                "Recomendado para tu móvil ($ramGb GB): $recommendedContext",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "Más contexto = más RAM y más lento. Menos contexto = menos historial y peor memoria.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (contextText.isNotBlank() && effectiveContext != contextTokens) {
                Text(
                  "Se guardará $effectiveContext: el mínimo es 512 y el máximo 32768.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
              if (effectiveContext < 2048) {
                Text(
                  "Muy poco: el personaje olvidará rápido lo que pasó hace unos mensajes.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              } else if (effectiveContext > recommendedContext) {
                Text(
                  "Por encima de lo recomendado puede cerrarse por falta de memoria; bájalo si " +
                    "ves cierres.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              } else if (effectiveContext > 8192) {
                Text(
                  "Alto: gasta bastante RAM y suele ir más lento.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
              if (effectiveContext >= RecommendedContext.TEXT_MAX) {
                Text(
                  "Valor máximo: solo tiene sentido en modelos pequeños. Puede ir muy lento o " +
                    "cerrarse.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(onClick = onDismiss) { Text("Cancelar") }
          Button(
            onClick = {
              onSave(
                ModelOverridesStore.Overrides(
                  supportImage = supportImage,
                  supportAudio = supportAudio,
                  supportThinking = supportThinking,
                  supportMobileActions = supportMobileActions,
                  accelerator = if (isGguf || acceleratorOptions.size <= 1) null else accelerator,
                  visionAccelerator = if (supportImage && !isGguf) visionAccelerator else null,
                  // Si se queda en el recomendado no se guarda: así sigue adaptándose a la RAM y
                  // al tamaño del modelo, y editar solo las capacidades no lo congela.
                  contextTokens =
                    if (model.isLlm && effectiveContext != recommendedContext) effectiveContext
                    else null,
                )
              )
            }
          ) {
            Text("Guardar")
          }
        }
      }
    }
  }
}

@Composable
private fun CapabilitySwitch(
  title: String,
  hint: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(
        hint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}
