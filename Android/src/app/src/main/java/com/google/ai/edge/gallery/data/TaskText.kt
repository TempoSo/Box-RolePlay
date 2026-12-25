package com.google.ai.edge.gallery.data

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.google.ai.edge.gallery.R

/**
 * Textos visibles de las tareas integradas. Las tareas se construyen una sola vez en módulos Hilt
 * con el contexto de arranque, así que sus campos [Task.label], [Task.description] y
 * [Task.shortDescription] conservan el idioma con el que se inició el proceso. La interfaz usa
 * estos helpers para resolver el texto en el idioma actual de Nexo; si la tarea no es integrada (o
 * no tiene recurso) se muestra el texto original.
 *
 * Para añadir una tarea integrada traducible, añade sus tres claves en `values/strings.xml` y
 * `values-en/strings.xml` y su id en los mapas de abajo.
 */
object TaskText {
  @StringRes
  private fun labelRes(taskId: String): Int? =
    when (taskId) {
      BuiltInTaskId.LLM_CHAT -> R.string.common_llm_chat_label
      BuiltInTaskId.LLM_ASK_IMAGE -> R.string.common_ask_image_label
      BuiltInTaskId.LLM_ASK_AUDIO -> R.string.common_ask_audio_label
      BuiltInTaskId.LLM_AGENT_CHAT -> R.string.ct_agent_task_label
      BuiltInTaskId.LLM_PROMPT_LAB -> R.string.misc1_task_label
      BuiltInTaskId.WHISPER -> R.string.misc2_whisper_task_label
      BuiltInTaskId.IMAGE_GEN -> R.string.misc2_imagegen_task_label
      BuiltInTaskId.LLM_TINY_GARDEN -> R.string.tiny_garden_task_label
      BuiltInTaskId.LLM_MOBILE_ACTIONS -> R.string.mobile_actions_task_label
      else -> null
    }

  @StringRes
  private fun descriptionRes(taskId: String): Int? =
    when (taskId) {
      BuiltInTaskId.LLM_CHAT -> R.string.common_llm_chat_description
      BuiltInTaskId.LLM_ASK_IMAGE -> R.string.common_ask_image_description
      BuiltInTaskId.LLM_ASK_AUDIO -> R.string.common_ask_audio_description
      BuiltInTaskId.LLM_AGENT_CHAT -> R.string.ct_agent_task_description
      BuiltInTaskId.LLM_PROMPT_LAB -> R.string.misc1_task_description
      BuiltInTaskId.WHISPER -> R.string.misc2_whisper_task_description
      BuiltInTaskId.IMAGE_GEN -> R.string.misc2_imagegen_task_description
      BuiltInTaskId.LLM_TINY_GARDEN -> R.string.tiny_garden_task_description
      BuiltInTaskId.LLM_MOBILE_ACTIONS -> R.string.mobile_actions_task_description
      else -> null
    }

  @StringRes
  private fun shortDescriptionRes(taskId: String): Int? =
    when (taskId) {
      BuiltInTaskId.LLM_CHAT -> R.string.common_llm_chat_short_description
      BuiltInTaskId.LLM_ASK_IMAGE -> R.string.common_ask_image_short_description
      BuiltInTaskId.LLM_ASK_AUDIO -> R.string.common_ask_audio_short_description
      BuiltInTaskId.LLM_AGENT_CHAT -> R.string.ct_agent_task_short_description
      BuiltInTaskId.LLM_PROMPT_LAB -> R.string.misc1_task_short_description
      BuiltInTaskId.WHISPER -> R.string.misc2_whisper_task_short_description
      BuiltInTaskId.IMAGE_GEN -> R.string.misc2_imagegen_task_short_description
      BuiltInTaskId.LLM_TINY_GARDEN -> R.string.tiny_garden_task_short_description
      BuiltInTaskId.LLM_MOBILE_ACTIONS -> R.string.mobile_actions_task_short_description
      else -> null
    }

  fun label(context: Context, task: Task): String =
    labelRes(task.id)?.let { context.getString(it) } ?: task.label

  fun description(context: Context, task: Task): String =
    descriptionRes(task.id)?.let { context.getString(it) } ?: task.description

  fun shortDescription(context: Context, task: Task): String =
    shortDescriptionRes(task.id)?.let { context.getString(it) } ?: task.shortDescription

  @Composable
  fun label(task: Task): String =
    labelRes(task.id)?.let { stringResource(it) } ?: task.label

  @Composable
  fun description(task: Task): String =
    descriptionRes(task.id)?.let { stringResource(it) } ?: task.description

  @Composable
  fun shortDescription(task: Task): String =
    shortDescriptionRes(task.id)?.let { stringResource(it) } ?: task.shortDescription
}
