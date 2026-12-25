package com.google.ai.edge.gallery.ui.modelmanager

import android.app.ActivityManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.characters.HfApi
import com.google.ai.edge.gallery.data.characters.HfClient
import com.google.ai.edge.gallery.data.characters.HfFile
import com.google.ai.edge.gallery.data.characters.HfFileKind
import com.google.ai.edge.gallery.data.characters.HfRepo
import com.google.ai.edge.gallery.data.downloads.DownloadLinkStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Buscar modelos en Hugging Face, ver sus archivos y descargarlos (solo repositorios públicos). */
@HiltViewModel
class HfBrowserViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _results = MutableStateFlow<List<HfRepo>>(emptyList())
    val results: StateFlow<List<HfRepo>> = _results.asStateFlow()
    private val _repo = MutableStateFlow<String?>(null)
    val repo: StateFlow<String?> = _repo.asStateFlow()
    private val _files = MutableStateFlow<List<HfFile>>(emptyList())
    val files: StateFlow<List<HfFile>> = _files.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
      // El progreso se lee del store compartido: la misma descarga se ve aquí y en «Descargas».
      DownloadLinkStore.attach(context)
    }

    val ramBytes: Long by lazy {
        val mi = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        mi.totalMem
    }

    fun clearMessage() { _message.value = null }

    /** Texto que parece "usuario/repo" o un enlace abre ese repositorio; si no, es una búsqueda. */
    fun searchOrOpen(input: String) {
        val q = input.trim()
        if (q.isEmpty()) return
        HfApi.parseRepoId(q)?.takeIf { q.contains('/') && !q.contains(' ') }?.let { openRepo(it); return }
        viewModelScope.launch(Dispatchers.IO) {
            _loading.value = true; _repo.value = null
            try {
                _results.value = HfClient.search(q, context).also {
                    if (it.isEmpty()) _message.value = context.getString(R.string.misc1_hf_no_results, q)
                }
            } catch (e: Exception) {
                _message.value = context.getString(
                    R.string.misc1_hf_search_failed,
                    e.message ?: context.getString(R.string.misc1_no_connection),
                )
            }
            finally { _loading.value = false }
        }
    }

    fun openRepo(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _loading.value = true
            try {
                val f = HfClient.files(id, context)
                _files.value = f; _repo.value = id
                if (f.isEmpty()) _message.value = context.getString(R.string.misc1_hf_empty_repo)
            } catch (e: Exception) {
                _message.value = context.getString(
                    R.string.misc1_hf_open_failed,
                    id,
                    e.message ?: context.getString(R.string.misc1_no_connection),
                )
            }
            finally { _loading.value = false }
        }
    }

    fun closeRepo() { _repo.value = null }

    /** Aviso para archivos partidos: el worker de la lista unificada tampoco los soporta. */
    fun warnIfSplit(file: HfFile): Boolean {
        val split = HfApi.kind(file) == HfFileKind.SPLIT
        if (split) {
            _message.value = context.getString(R.string.misc1_hf_split_warning)
        }
        return split
    }
}
