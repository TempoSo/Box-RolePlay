package com.google.ai.edge.gallery.ui.downloads

import android.app.ActivityManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.work.WorkManager
import com.google.ai.edge.gallery.data.downloads.DownloadLink
import com.google.ai.edge.gallery.data.downloads.DownloadLinkLauncher
import com.google.ai.edge.gallery.data.downloads.DownloadLinkStore
import com.google.ai.edge.gallery.data.downloads.DownloadVariant
import com.google.ai.edge.gallery.data.downloads.DeviceProfile
import com.google.ai.edge.gallery.data.downloads.LinkState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Controla la lista unificada; las descargas viven en WorkManager, no en este ViewModel. */
@HiltViewModel
class DownloadsViewModel @Inject constructor(@ApplicationContext private val context: Context) :
  ViewModel() {
  private val workManager = WorkManager.getInstance(context)

  val links: StateFlow<List<DownloadLink>> = DownloadLinkStore.links
  val device: DeviceProfile by lazy {
    val memory = ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
    DeviceProfile(ramBytes = memory.totalMem, soc = android.os.Build.HARDWARE.ifBlank { "SoC" })
  }

  init {
    DownloadLinkStore.attach(context)
    DownloadLinkStore.reconcileFiles(context)
  }

  /** Unifica el arranque con el navegador HF: un solo productor por archivo. */
  fun download(link: DownloadLink) {
    DownloadLinkLauncher.start(context, link)
  }

  /**
   * Cambia la cuantización de una familia. Solo se descarta lo que quedó a medias del archivo
   * anterior (su `.part`): las cuantizaciones son GGUF distintos y reanudar mezclaría los dos. Un
   * modelo **ya descargado no se borra** al probar otra versión; antes cambiaba el `.part` y de paso
   * borraba el archivo completo, así que al volver a la cuantización anterior aparecía como si nunca
   * se hubiera descargado.
   */
  fun selectVariant(link: DownloadLink, variant: DownloadVariant) {
    if (variant.fileName == link.fileName) return
    workManager.cancelUniqueWork(link.id)
    File(DownloadLinkStore.pathFor(context, link).path + ".part").delete()
    DownloadLinkStore.update(link.id) { it.withVariant(variant) }
    // Si esa cuantización ya está en el dispositivo, la tarjeta vuelve a «Instalado» al instante.
    DownloadLinkStore.reconcileFiles(context)
  }

  /** true si esa cuantización ya está descargada: la tarjeta la marca con un check. */
  fun isVariantInstalled(link: DownloadLink, variant: DownloadVariant): Boolean =
    DownloadLinkStore.pathFor(context, link.withVariant(variant)).isFile

  /** Pausa conservando el `.part`: al reanudar se envía el rango HTTP desde ahí. */
  fun pause(link: DownloadLink) {
    workManager.cancelUniqueWork(link.id)
    DownloadLinkStore.update(link.id) {
      it.copy(state = LinkState.PAUSED, bytesPerSecond = 0L, remainingMs = 0L)
    }
  }

  fun cancel(link: DownloadLink) {
    workManager.cancelUniqueWork(link.id)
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

  /** Borra el archivo final y el parcial; el enlace sigue en la lista para volver a bajarlo. */
  fun deleteFile(link: DownloadLink) {
    workManager.cancelUniqueWork(link.id)
    DownloadLinkStore.pathFor(context, link).delete()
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

  /** Bytes que ocupa la descarga a medias (`.part`) de este enlace; 0 si no quedó nada. */
  fun partialBytes(link: DownloadLink): Long {
    val part = File(DownloadLinkStore.pathFor(context, link).path + ".part")
    return if (part.isFile) part.length() else 0L
  }

  /**
   * Descarta lo descargado a medias y deja el enlace listo para empezar de cero. Se ofrece solo en
   * tarjetas en pausa o fallidas: un modelo completo se gestiona desde «Mis modelos».
   */
  fun discardPartial(link: DownloadLink) {
    workManager.cancelUniqueWork(link.id)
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

  /** Relee el disco: un enlace cuyo archivo ya no está deja de figurar como descargado. */
  fun reconcile() {
    DownloadLinkStore.reconcileFiles(context)
  }

  fun removeLink(link: DownloadLink) {
    workManager.cancelUniqueWork(link.id)
    DownloadLinkStore.pathFor(context, link).delete()
    File(DownloadLinkStore.pathFor(context, link).path + ".part").delete()
    DownloadLinkStore.remove(link.id)
  }

  fun clearError(link: DownloadLink) {
    DownloadLinkStore.update(link.id) { it.copy(state = LinkState.IDLE, receivedBytes = 0L, error = "") }
  }
}
