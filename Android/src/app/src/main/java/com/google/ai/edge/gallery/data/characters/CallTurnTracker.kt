package com.google.ai.edge.gallery.data.characters

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Identificador del turno de conversación activo por modelo.
 *
 * Sirve para que un watchdog, un callback de streaming o una limpieza de una generación ya
 * interrumpida no puedan cortar ni ensuciar la respuesta nueva que el usuario acaba de pedir
 * (p. ej. al interrumpir por texto y enviar otro mensaje). Lógica pura y thread-safe.
 */
class CallTurnTracker {
  private val sequence = AtomicLong(0L)
  private val active = ConcurrentHashMap<String, Long>()

  /** Empieza un turno nuevo para [model]; cualquier turno anterior deja de ser actual. */
  fun begin(model: String): Long {
    val id = sequence.incrementAndGet()
    active[model] = id
    return id
  }

  /** Invalida el turno activo de [model] (parada manual, error o cierre). */
  fun cancel(model: String) {
    active.remove(model)
  }

  /** true solo si [id] sigue siendo el turno vigente de [model]. */
  fun isCurrent(model: String, id: Long): Boolean = active[model] == id
}
