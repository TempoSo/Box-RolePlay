package com.google.ai.edge.gallery.runtime

import android.content.Context
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.characters.EnginePerfStore
import com.google.ai.edge.gallery.data.characters.MmprojFiles
import java.io.File

/**
 * ¿El modelo puede recibir imágenes de verdad en este dispositivo?
 *
 * En GGUF el catálogo marca `llmSupportImage` aunque falte el proyector (`mmproj`): el motor de
 * llama.cpp solo activa la visión si hay un mmproj importado y seleccionado en «Rendimiento». Sin
 * él, adjuntar una imagen hace que el modelo no responda o se detenga. Se comprueba el archivo
 * real para no ofrecer el selector de imágenes ni enviar adjuntos que el motor ignoraría.
 */
fun visionAvailable(context: Context, model: Model): Boolean {
  if (!model.llmSupportImage) return false
  if (model.runtimeHelper is LlamaCppModelHelper) {
    val mmproj = EnginePerfStore(context).load().mmproj
    if (mmproj.isBlank()) return false
    return File(MmprojFiles.dir(context), mmproj).exists()
  }
  return true
}
