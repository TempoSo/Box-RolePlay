package com.google.ai.edge.gallery.data.downloads

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.google.ai.edge.gallery.worker.KEY_LINK_FILE
import com.google.ai.edge.gallery.worker.KEY_LINK_ID
import com.google.ai.edge.gallery.worker.KEY_LINK_KIND
import com.google.ai.edge.gallery.worker.KEY_LINK_LABEL
import com.google.ai.edge.gallery.worker.KEY_LINK_SIZE
import com.google.ai.edge.gallery.worker.KEY_LINK_TARGET
import com.google.ai.edge.gallery.worker.KEY_LINK_URL
import com.google.ai.edge.gallery.worker.DownloadLinkWorker
import java.io.File

/**
 * Punto único por el que pasan todas las descargas de enlaces, tanto desde «Descargas» como desde
 * el navegador de Hugging Face. Antes HF descargaba por su cuenta con un progreso local: al volver
 * a «Descargas» no aparecía y, si se pulsaba descargar allí, los dos escribían el mismo `.part`.
 */
object DownloadLinkLauncher {
  /** Registra el enlace si no existía y encola un único trabajo. No reanuda uno ya en curso. */
  fun start(context: Context, link: DownloadLink): Boolean {
    DownloadLinkStore.attach(context)
    val current = DownloadLinkStore.snapshot().firstOrNull { it.id == link.id }
    if (current?.state == LinkState.DOWNLOADING || current?.state == LinkState.COMPLETED) return false
    // Dos repos pueden compartir nombre de archivo: un segundo productor rompería el `.part`.
    if (DownloadLinkStore.snapshot().any { it.id != link.id && it.fileName == link.fileName && it.state == LinkState.DOWNLOADING }) {
      return false
    }
    val toStore =
      if (current == null) link.copy(state = LinkState.DOWNLOADING, error = "")
      else current.copy(state = LinkState.DOWNLOADING, error = "")
    DownloadLinkStore.upsert(toStore)
    val data =
      Data.Builder()
        .putString(KEY_LINK_ID, link.id)
        .putString(KEY_LINK_URL, link.url)
        .putString(KEY_LINK_FILE, link.fileName)
        .putLong(KEY_LINK_SIZE, link.sizeBytes)
        .putString(KEY_LINK_KIND, link.kind.name)
        .putString(KEY_LINK_TARGET, link.target.name)
        .putString(KEY_LINK_LABEL, link.label)
        .build()
    val request =
      OneTimeWorkRequestBuilder<DownloadLinkWorker>()
        .setInputData(data)
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .addTag("nexo_link:${link.id}")
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(link.id, ExistingWorkPolicy.KEEP, request)
    return true
  }

  /** Cancela el trabajo y borra solo el parcial; el enlace queda listo para volver a intentarlo. */
  fun cancel(context: Context, link: DownloadLink) {
    DownloadLinkStore.attach(context)
    WorkManager.getInstance(context).cancelUniqueWork(link.id)
    File(DownloadLinkStore.pathFor(context, link).path + ".part").delete()
    DownloadLinkStore.update(link.id) {
      it.copy(
        state = LinkState.IDLE,
        receivedBytes = 0L,
        bytesPerSecond = 0L,
        remainingMs = 0L,
        error = "",
      )
    }
  }
}
