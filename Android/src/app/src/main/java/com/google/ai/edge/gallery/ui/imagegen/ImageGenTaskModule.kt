package com.google.ai.edge.gallery.ui.imagegen

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.runtime.Composable
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Config
import com.google.ai.edge.gallery.data.ConfigKey
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.NumberSliderConfig
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.ValueType
import com.google.ai.edge.gallery.stablediffusion.StableDiffusion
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

private fun buildSdStepsConfig(label: String) = NumberSliderConfig(
    key = ConfigKey("sd_steps", label),
    sliderMin = 1f,
    sliderMax = 50f,
    defaultValue = 20f,
    valueType = ValueType.INT,
    needReinitialization = false,
)
private fun buildSdCfgConfig(label: String) = NumberSliderConfig(
    key = ConfigKey("sd_cfg", label),
    sliderMin = 1f,
    sliderMax = 20f,
    defaultValue = 7.5f,
    valueType = ValueType.FLOAT,
    needReinitialization = false,
)

private fun sdModel(
    name: String,
    modelId: String,
    modelFile: String,
    commitHash: String,
    description: String,
    sizeInBytes: Long,
    configs: List<Config>,
): Model = Model(
    name = name,
    info = description,
    url = "https://huggingface.co/$modelId/resolve/$commitHash/$modelFile?download=true",
    sizeInBytes = sizeInBytes,
    downloadFileName = modelFile,
    version = commitHash,
    configs = configs,
    learnMoreUrl = "https://huggingface.co/$modelId",
    showBenchmarkButton = false,
    showRunAgainButton = false,
)

class ImageGenTask @Inject constructor(
    @ApplicationContext private val context: Context,
) : CustomTask {
    private val sdStepsConfig = buildSdStepsConfig(context.getString(R.string.misc2_imagegen_steps))
    private val sdCfgConfig = buildSdCfgConfig(context.getString(R.string.misc2_imagegen_cfg_scale))

    override val task: Task = Task(
        id = BuiltInTaskId.IMAGE_GEN,
        label = context.getString(R.string.misc2_imagegen_task_label),
        category = Category.IMAGE_GEN,
        icon = Icons.Outlined.AutoAwesome,
        description = context.getString(R.string.misc2_imagegen_task_description),
        shortDescription = context.getString(R.string.misc2_imagegen_task_short_description),
        models = mutableListOf(
            sdModel(
                name = "SD 1.5 Q4_0",
                modelId = "second-state/stable-diffusion-v1-5-GGUF",
                modelFile = "stable-diffusion-v1-5-pruned-emaonly-Q4_0.gguf",
                commitHash = "main",
                description = context.getString(R.string.misc2_imagegen_model_q4_description),
                sizeInBytes = 2_127_000_000L,
                configs = listOf(sdStepsConfig, sdCfgConfig),
            ),
            sdModel(
                name = "SD 1.5 Q8_0",
                modelId = "second-state/stable-diffusion-v1-5-GGUF",
                modelFile = "stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                commitHash = "main",
                description = context.getString(R.string.misc2_imagegen_model_q8_description),
                sizeInBytes = 4_028_000_000L,
                configs = listOf(sdStepsConfig, sdCfgConfig),
            ),
        ),
    )

    override fun initializeModelFn(
        context: Context,
        coroutineScope: CoroutineScope,
        model: Model,
        onDone: (String) -> Unit,
    ) {
        coroutineScope.launch(Dispatchers.Default) {
            val sd = StableDiffusion()
            val modelPath = model.getPath(context)
            val nThreads = Runtime.getRuntime().availableProcessors().coerceIn(4, 8)
            val ok = sd.loadModel(modelPath, nThreads)
            if (ok) {
                model.instance = sd
                onDone("")
            } else {
                onDone(context.getString(R.string.misc2_imagegen_load_error, modelPath))
            }
        }
    }

    override fun cleanUpModelFn(
        context: Context,
        coroutineScope: CoroutineScope,
        model: Model,
        onDone: () -> Unit,
    ) {
        val sd = model.instance as? StableDiffusion ?: run {
            onDone()
            return
        }
        coroutineScope.launch(Dispatchers.Default) {
            sd.freeModel()
            onDone()
        }
    }

    @Composable
    override fun MainScreen(data: Any) {
        val myData = data as CustomTaskData
        ImageGenScreen(modelManagerViewModel = myData.modelManagerViewModel)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal object ImageGenTaskModule {
    @Provides
    @IntoSet
    fun provideTask(@ApplicationContext context: Context): CustomTask = ImageGenTask(context)
}
