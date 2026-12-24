package com.google.ai.edge.gallery.ui.whisper

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.runtime.Composable
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.asr.WhisperCatalog
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.whisper.WhisperEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class WhisperTask @Inject constructor(
    @ApplicationContext private val context: Context,
) : CustomTask {
    override val task: Task = Task(
        id = BuiltInTaskId.WHISPER,
        label = context.getString(R.string.misc2_whisper_task_label),
        category = Category.VOICE,
        icon = Icons.Outlined.Mic,
        description = context.getString(R.string.misc2_whisper_task_description),
        shortDescription = context.getString(R.string.misc2_whisper_task_short_description),
        models = WhisperCatalog.models.toMutableList(),
    )

    override fun initializeModelFn(
        context: Context,
        coroutineScope: CoroutineScope,
        model: Model,
        onDone: (String) -> Unit,
    ) {
        coroutineScope.launch(Dispatchers.Default) {
            val engine = WhisperEngine()
            val modelPath = model.getPath(context)
            val ok = engine.loadModel(modelPath)
            if (ok) {
                model.instance = engine
                onDone("")
            } else {
                onDone(context.getString(R.string.misc2_whisper_load_error, modelPath))
            }
        }
    }

    override fun cleanUpModelFn(
        context: Context,
        coroutineScope: CoroutineScope,
        model: Model,
        onDone: () -> Unit,
    ) {
        val engine = model.instance as? WhisperEngine ?: run { onDone(); return }
        coroutineScope.launch(Dispatchers.Default) {
            engine.freeModel()
            onDone()
        }
    }

    @Composable
    override fun MainScreen(data: Any) {
        val myData = data as CustomTaskData
        WhisperScreen(modelManagerViewModel = myData.modelManagerViewModel)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal object WhisperTaskModule {
    @Provides
    @IntoSet
    fun provideTask(@ApplicationContext context: Context): CustomTask = WhisperTask(context)
}
