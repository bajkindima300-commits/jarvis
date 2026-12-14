package com.openjarvis.local

import android.app.ActivityManager
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class ModelManager(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var unloadJob: kotlinx.coroutines.Job? = null
    private val downloadMutex = Mutex()
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val _state = MutableStateFlow<ModelState>(ModelState.Unloaded)
    val state: StateFlow<ModelState> = _state

    private val modelDir: File
        get() = File(context.filesDir, "models").also { it.mkdirs() }

    fun getModelPath(tier: ModelTier): String =
        File(modelDir, tier.fileName).absolutePath

    fun isModelDownloaded(tier: ModelTier): Boolean {
        val file = File(modelDir, tier.fileName)
        return file.isFile && file.length() >= tier.minSize
    }

    fun getDownloadedTier(): ModelTier? =
        ModelTier.entries.firstOrNull { isModelDownloaded(it) }

    fun canLoadModel(tier: ModelTier): Boolean {
        if (!isModelDownloaded(tier)) return false
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val availableMB = memInfo.availMem / (1024 * 1024)
        return availableMB > tier.ramRequiredMB + 500
    }

    /**
     * A model file being present does not mean that inference is available.
     * This build does not bundle or start a llama.cpp runtime, so never report
     * a model as Loaded when no inference engine has actually loaded it.
     */
    suspend fun loadModel(tier: ModelTier): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isModelDownloaded(tier)) {
            return@withContext Result.failure(IllegalStateException("Model file is not downloaded"))
        }
        if (!canLoadModel(tier)) {
            return@withContext Result.failure(
                IllegalStateException("Not enough available RAM. Need about ${tier.ramRequiredMB} MB.")
            )
        }
        Result.failure(
            IllegalStateException("Local inference runtime is not included in this build. The model file cannot be run yet.")
        )
    }

    fun unloadModel() {
        unloadJob?.cancel()
        scope.coroutineContext[kotlinx.coroutines.Job]?.let { parent ->
            unloadJob = kotlinx.coroutines.CoroutineScope(Dispatchers.IO + parent).launch {
                _state.value = ModelState.Unloading
                delay(250)
                _state.value = ModelState.Unloaded
            }
        }
    }

    private fun resetUnloadTimer() {
        unloadJob?.cancel()
        unloadJob = scope.launch {
            delay(UNLOAD_TIMEOUT_MS)
            _state.value = ModelState.Unloaded
        }
    }

    suspend fun downloadModel(
        tier: ModelTier,
        onProgress: (Float) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!downloadMutex.tryLock()) {
            return@withContext Result.failure(IllegalStateException("Another model download is already running"))
        }

        try {
            val destination = File(modelDir, tier.fileName)
            val partial = File(modelDir, "${tier.fileName}.part")
            if (isModelDownloaded(tier)) {
                _state.value = ModelState.Downloaded(tier)
                return@withContext Result.success(destination.length())
            }

            _state.value = ModelState.Downloading(tier, 0f)
            val existingSize = if (partial.isFile) partial.length() else 0L
            val request = Request.Builder()
                .url(tier.downloadUrl)
                .apply { if (existingSize > 0L) header("Range", "bytes=$existingSize-") }
                .header("Accept-Encoding", "identity")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val append: Boolean
                when {
                    response.code == 206 && existingSize > 0L -> append = true
                    response.code == 200 -> {
                        append = false
                        if (partial.exists()) partial.delete()
                    }
                    response.code == 206 && existingSize == 0L -> append = false
                    else -> throw IllegalStateException("Model download failed: HTTP ${response.code}")
                }

                val body = response.body ?: throw IllegalStateException("Server returned an empty response")
                val contentLength = body.contentLength()
                val contentRangeTotal = response.header("Content-Range")
                    ?.substringAfterLast("/")
                    ?.toLongOrNull()
                val expectedTotal = contentRangeTotal
                    ?: if (contentLength >= 0L) contentLength + if (append) existingSize else 0L
                    else tier.minSize.toLong()

                body.byteStream().use { input ->
                    FileOutputStream(partial, append).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                        var downloaded = if (append) existingSize else 0L
                        var lastReported = -1
                        while (true) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            output.write(buffer, 0, count)
                            downloaded += count
                            if (expectedTotal > 0L) {
                                val progress = (downloaded.toDouble() / expectedTotal).coerceIn(0.0, 1.0).toFloat()
                                val percent = (progress * 100).toInt()
                                if (percent != lastReported) {
                                    _state.value = ModelState.Downloading(tier, progress)
                                    onProgress(progress)
                                    lastReported = percent
                                }
                            }
                        }
                        output.fd.sync()
                    }
                }
            }

            if (partial.length() < tier.minSize) {
                throw IllegalStateException(
                    "Downloaded file is incomplete: ${partial.length()} bytes; expected at least ${tier.minSize}"
                )
            }
            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("Could not replace the previous model file")
            }
            if (!partial.renameTo(destination)) {
                throw IllegalStateException("Could not finalize the downloaded model file")
            }

            _state.value = ModelState.Downloaded(tier)
            onProgress(1f)
            Result.success(destination.length())
        } catch (cancelled: CancellationException) {
            _state.value = ModelState.Unloaded
            throw cancelled
        } catch (error: Exception) {
            _state.value = ModelState.Unloaded
            Result.failure(error)
        } finally {
            downloadMutex.unlock()
        }
    }

    enum class ModelTier(
        val displayName: String,
        val fileName: String,
        val downloadUrl: String,
        val minSize: Long,
        val ramRequiredMB: Int,
        val description: String
    ) {
        MINIMUM(
            "Gemma 2B",
            "gemma-2-2b-q5.gguf",
            "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-q5_k_m.gguf",
            1_800_000_000,
            1800,
            "Fast, 1.8GB, good for daily tasks"
        ),
        BALANCED(
            "Phi-3 Mini",
            "phi-3-mini-q4.gguf",
            "https://huggingface.co/microsoft/Phi-3-mini-4k-instruct-GGUF/resolve/main/Phi-3-mini-4k-instruct-q4.gguf",
            3_800_000_000,
            2500,
            "Balanced, 3.8GB, best accuracy"
        ),
        POWER(
            "Llama 3 8B",
            "llama-3-8b-q5.gguf",
            "https://huggingface.co/bartowski/Meta-Llama-3-8B-Instruct-GGUF/resolve/main/Meta-Llama-3-8B-Instruct-Q5_K_M.gguf",
            4_800_000_000,
            3500,
            "Powerful, 4.8GB, complex reasoning"
        );

        companion object {
            fun fromName(name: String): ModelTier? =
                entries.find { it.displayName.equals(name, ignoreCase = true) }
        }
    }

    sealed class ModelState {
        object Unloaded : ModelState()
        data class Loading(val tier: ModelTier) : ModelState()
        data class Loaded(val tier: ModelTier) : ModelState()
        object Unloading : ModelState()
        data class Downloading(val tier: ModelTier, val progress: Float) : ModelState()
        data class Downloaded(val tier: ModelTier) : ModelState()
    }

    companion object {
        private const val UNLOAD_TIMEOUT_MS = 5 * 60 * 1000L
    }
}
