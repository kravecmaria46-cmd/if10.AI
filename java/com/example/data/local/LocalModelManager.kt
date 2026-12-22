package com.example.data.local

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.data.ai.LlmCallResponse
import com.example.data.ai.optNonNullString
import com.example.data.ai.sanitizeLlmOutputText
import com.llamatik.core.platform.GenStream
import com.llamatik.core.platform.LlamaBridge
import com.llamatik.core.platform.SdProgress
import com.llamatik.core.platform.SdProgressListener
import com.llamatik.core.platform.StableDiffusionBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DeviceHardwareInfo(
    val manufacturer: String,
    val model: String,
    val socName: String,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val sdkInt: Int,
    val totalRamGb: Float,
    val availRamGb: Float,
    val freeStorageGb: Float,
    val hasQualcommNpu: Boolean,
    val is64BitArm: Boolean
)

data class ModelCompatibilityResult(
    val canDownload: Boolean,
    val canRun: Boolean,
    val level: String, // "ok", "warn", "incompatible"
    val reason: String
)

data class DownloadProgressState(
    val modelId: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long = 0L,
    val isDownloading: Boolean = false
) {
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

object DeviceCompatibilityManager {

    fun inspect(context: Context): DeviceHardwareInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamGb = (memInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat().coerceAtLeast(1.0f)
        val availRamGb = (memInfo.availMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat().coerceAtLeast(0.2f)

        val modelsDir = File(context.filesDir, "local_models").apply { mkdirs() }
        val statFs = StatFs(modelsDir.absolutePath)
        val freeStorageGb = (statFs.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat().coerceAtLeast(0f)

        val socRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOfNotNull(Build.SOC_MANUFACTURER, Build.SOC_MODEL, Build.HARDWARE, Build.BOARD)
                .filter { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
                .joinToString(" ")
        } else {
            listOfNotNull(Build.HARDWARE, Build.BOARD).joinToString(" ")
        }.ifBlank { Build.HARDWARE }

        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val is64BitArm = abis.any { it.equals("arm64-v8a", ignoreCase = true) }

        val socLower = socRaw.lowercase()
        val hasQnn = is64BitArm && (
            socLower.contains("qcom") ||
                socLower.contains("qualcomm") ||
                socLower.contains("snapdragon") ||
                socLower.contains("adreno") ||
                socLower.contains("sm8") ||
                socLower.contains("sm7") ||
                socLower.contains("sm6") ||
                socLower.contains("sdm") ||
                socLower.contains("qcs")
            )

        return DeviceHardwareInfo(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            socName = socRaw,
            primaryAbi = abis.firstOrNull() ?: "unknown",
            supportedAbis = abis,
            sdkInt = Build.VERSION.SDK_INT,
            totalRamGb = totalRamGb,
            availRamGb = availRamGb,
            freeStorageGb = freeStorageGb,
            hasQualcommNpu = hasQnn,
            is64BitArm = is64BitArm
        )
    }

    fun evaluate(model: LocalModelEntity, info: DeviceHardwareInfo): ModelCompatibilityResult {
        val neededGb = (model.sizeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat() + 0.35f
        if (info.freeStorageGb < neededGb && model.status != "installed") {
            return ModelCompatibilityResult(
                canDownload = false,
                canRun = false,
                level = "incompatible",
                reason = "Недостаточно памяти: нужно ${"%.2f".format(neededGb)} ГБ, свободно ${"%.2f".format(info.freeStorageGb)} ГБ"
            )
        }
        if (model.requiresNpu && !info.hasQualcommNpu) {
            return ModelCompatibilityResult(
                canDownload = true,
                canRun = false,
                level = "incompatible",
                reason = "Требуется Qualcomm Snapdragon NPU. На текущем чипе (${info.socName}) выберите GGUF для CPU."
            )
        }
        if (info.totalRamGb + 0.25f < model.minRamGb) {
            return ModelCompatibilityResult(
                canDownload = true,
                canRun = false,
                level = "incompatible",
                reason = "Мало ОЗУ: нужно от ${"%.1f".format(model.minRamGb)} ГБ, на устройстве ${"%.1f".format(info.totalRamGb)} ГБ"
            )
        }
        if (!info.is64BitArm && model.sizeBytes > 1_000_000_000L) {
            return ModelCompatibilityResult(
                canDownload = true,
                canRun = true,
                level = "warn",
                reason = "Архитектура ${info.primaryAbi} (не arm64-v8a) — возможен медленный запуск"
            )
        }
        if (info.availRamGb < (model.minRamGb * 0.45f)) {
            return ModelCompatibilityResult(
                canDownload = true,
                canRun = true,
                level = "warn",
                reason = "Сейчас свободно мало ОЗУ (${"%.1f".format(info.availRamGb)} ГБ) — закройте фоновые приложения"
            )
        }
        return ModelCompatibilityResult(
            canDownload = true,
            canRun = true,
            level = "ok",
            reason = if (model.category == "art") "Совместимо • stable-diffusion.cpp готов" else "Совместимо • llama.cpp готов"
        )
    }
}

class LocalModelManager(
    context: Context,
    private val db: AppDatabase
) {
    private val appContext = context.applicationContext
    private val modelsDir = File(appContext.filesDir, "local_models").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val apiMetaClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val activeJobs = mutableMapOf<String, Job>()
    private val _downloadStates = MutableStateFlow<Map<String, DownloadProgressState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadProgressState>> = _downloadStates.asStateFlow()

    private val llamaMutex = Mutex()
    private val sdMutex = Mutex()

    @Volatile
    private var loadedLlamaModelPath: String? = null
    @Volatile
    private var loadedSdModelPath: String? = null

    private val _loadedLlamaModelId = MutableStateFlow<String?>(null)
    val loadedLlamaModelId: StateFlow<String?> = _loadedLlamaModelId.asStateFlow()

    private val _loadedSdModelId = MutableStateFlow<String?>(null)
    val loadedSdModelId: StateFlow<String?> = _loadedSdModelId.asStateFlow()

    private val _sdProgressText = MutableStateFlow<String?>(null)
    val sdProgressText: StateFlow<String?> = _sdProgressText.asStateFlow()

    fun observeModels(): Flow<List<LocalModelEntity>> = db.localModelDao().observeAll()

    fun inspectDevice(): DeviceHardwareInfo = DeviceCompatibilityManager.inspect(appContext)

    fun loadEmbeddedCatalog(): List<LocalModelEntity> {
        val fromAssets = runCatching {
            val rawJson = appContext.assets.open("model_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("models") ?: JSONArray()
            val out = mutableListOf<LocalModelEntity>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optNonNullString("id").trim()
                val name = obj.optNonNullString("name").trim()
                val url = obj.optNonNullString("downloadUrl").trim()
                if (id.isBlank() || name.isBlank() || url.isBlank()) continue
                val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
                val tagsCsv = (0 until tagsArr.length())
                    .mapNotNull { tagsArr.optString(it).takeIf { t -> t.isNotBlank() && t != "null" } }
                    .joinToString(",")
                out += LocalModelEntity(
                    id = id,
                    name = name,
                    description = obj.optNonNullString("description"),
                    category = obj.optNonNullString("category").ifBlank { "text" },
                    backendType = obj.optNonNullString("backendType").ifBlank { "llama_gguf" },
                    repoId = obj.optNonNullString("repoId"),
                    quantization = obj.optNonNullString("quantization").ifBlank { "Q4_K_M" },
                    format = obj.optNonNullString("format").ifBlank { "gguf" },
                    tagsCsv = tagsCsv,
                    sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(1L),
                    minRamGb = obj.optDouble("minRamGb", 3.0).toFloat().coerceAtLeast(1.0f),
                    requiresNpu = obj.optBoolean("requiresNpu", false),
                    downloadUrl = url,
                    expectedSha256 = obj.optNonNullString("sha256").lowercase()
                )
            }
            out
        }.getOrNull()

        return if (!fromAssets.isNullOrEmpty()) fromAssets else FALLBACK_CATALOG
    }

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val catalog = loadEmbeddedCatalog()
        val catalogIds = catalog.map { it.id }.toSet()
        val dao = db.localModelDao()

        dao.insertAllIgnore(catalog)

        // Sync metadata for existing catalog items & clean stale non-installed legacy placeholders
        val existingAll = dao.getAll()
        val existingMap = existingAll.associateBy { it.id }

        catalog.forEach { catItem ->
            val cur = existingMap[catItem.id]
            if (cur != null) {
                if (cur.status == "not_installed") {
                    dao.upsert(
                        cur.copy(
                            name = catItem.name,
                            description = catItem.description,
                            category = catItem.category,
                            backendType = catItem.backendType,
                            repoId = catItem.repoId,
                            quantization = catItem.quantization,
                            format = catItem.format,
                            tagsCsv = catItem.tagsCsv,
                            sizeBytes = catItem.sizeBytes,
                            minRamGb = catItem.minRamGb,
                            requiresNpu = catItem.requiresNpu,
                            downloadUrl = catItem.downloadUrl,
                            expectedSha256 = catItem.expectedSha256
                        )
                    )
                } else {
                    dao.upsert(
                        cur.copy(
                            repoId = cur.repoId.ifBlank { catItem.repoId },
                            quantization = cur.quantization.ifBlank { catItem.quantization },
                            format = cur.format.ifBlank { catItem.format },
                            tagsCsv = cur.tagsCsv.ifBlank { catItem.tagsCsv },
                            expectedSha256 = cur.expectedSha256.ifBlank { catItem.expectedSha256 }
                        )
                    )
                }
            }
        }

        existingAll.forEach { m ->
            val isCustom = m.id.startsWith("custom_")
            if (!isCustom && m.id !in catalogIds && m.status != "installed") {
                safeDeleteFileInModelsDir(partFileFor(m))
                dao.deleteById(m.id)
                return@forEach
            }
            if (m.status == "downloading" && activeJobs[m.id]?.isActive != true) {
                val partFile = partFileFor(m)
                val bytes = if (partFile.exists()) partFile.length() else m.downloadedBytes
                dao.upsert(
                    m.copy(
                        status = if (bytes > 0L) "paused" else "not_installed",
                        downloadedBytes = bytes,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            } else if (m.status == "installed" && (m.localFilePath.isBlank() || !File(m.localFilePath).exists())) {
                dao.upsert(
                    m.copy(
                        status = "not_installed",
                        isActive = false,
                        localFilePath = "",
                        downloadedBytes = 0L,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun startOrResumeDownload(modelId: String) {
        if (activeJobs[modelId]?.isActive == true) return
        val job = scope.launch {
            val dao = db.localModelDao()
            val model = dao.getById(modelId) ?: return@launch
            val info = inspectDevice()
            val compat = DeviceCompatibilityManager.evaluate(model, info)
            if (!compat.canDownload) {
                dao.upsert(model.copy(status = "error", errorMessage = compat.reason, updatedAt = System.currentTimeMillis()))
                return@launch
            }
            val urlErr = validateModelUrl(model.downloadUrl)
            if (urlErr != null) {
                dao.upsert(model.copy(status = "error", errorMessage = urlErr, updatedAt = System.currentTimeMillis()))
                return@launch
            }

            val partFile = partFileFor(model)
            val finalFile = finalFileFor(model)
            var existingBytes = if (partFile.exists()) partFile.length() else 0L
            if (existingBytes > model.sizeBytes && model.sizeBytes > 0L) {
                partFile.delete()
                existingBytes = 0L
            }

            dao.upsert(
                model.copy(
                    status = "downloading",
                    downloadedBytes = existingBytes,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            updateProgress(modelId, existingBytes, model.sizeBytes, 0L, true)

            try {
                // Resolve official Hugging Face SHA-256 either from catalog or from HF API / X-Linked-ETag
                var expectedHash = model.expectedSha256.trim().lowercase()
                if (expectedHash.isBlank() && model.repoId.isNotBlank()) {
                    expectedHash = fetchHuggingFaceLfsSha256(model.repoId, model.downloadUrl).orEmpty()
                }

                val reqBuilder = Request.Builder()
                    .url(model.downloadUrl)
                    .addHeader("User-Agent", "IF10-Android/1.0")
                if (existingBytes > 0L) {
                    reqBuilder.addHeader("Range", "bytes=$existingBytes-")
                }

                downloadClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        val msg = when (resp.code) {
                            404 -> "Файл не найден на Hugging Face (404). Можно импортировать GGUF вручную."
                            403, 401 -> "Доступ к репозиторию ограничен (${resp.code}). Импортируйте файл вручную."
                            else -> "Ошибка загрузки HTTP ${resp.code}"
                        }
                        dao.upsert(
                            model.copy(
                                status = if (existingBytes > 0L) "paused" else "error",
                                downloadedBytes = existingBytes,
                                errorMessage = msg,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        updateProgress(modelId, existingBytes, model.sizeBytes, 0L, false)
                        return@launch
                    }

                    if (expectedHash.isBlank()) {
                        expectedHash = extractSha256FromResponseChain(resp).orEmpty()
                    }

                    val body = resp.body ?: throw IllegalStateException("Пустой поток ответа")
                    val appendMode = resp.code == 206 && existingBytes > 0L
                    if (!appendMode && existingBytes > 0L) {
                        partFile.delete()
                        existingBytes = 0L
                    }
                    val contentLength = body.contentLength().let { if (it > 0L) it else 0L }
                    val totalBytes = if (appendMode && contentLength > 0L) {
                        existingBytes + contentLength
                    } else if (contentLength > 0L) {
                        contentLength
                    } else {
                        model.sizeBytes
                    }

                    var currentBytes = existingBytes
                    var lastReportTime = System.currentTimeMillis()
                    var lastReportBytes = currentBytes

                    body.byteStream().use { input ->
                        FileOutputStream(partFile, appendMode).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                currentBytes += read
                                val now = System.currentTimeMillis()
                                val dt = now - lastReportTime
                                if (dt >= 400L) {
                                    val speed = ((currentBytes - lastReportBytes) * 1000L) / dt.coerceAtLeast(1L)
                                    lastReportTime = now
                                    lastReportBytes = currentBytes
                                    updateProgress(modelId, currentBytes, totalBytes, speed, true)
                                    dao.upsert(
                                        model.copy(
                                            status = "downloading",
                                            downloadedBytes = currentBytes,
                                            sizeBytes = if (totalBytes > 0L) totalBytes else model.sizeBytes,
                                            updatedAt = now
                                        )
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    if (partFile.length() <= 0L) {
                        throw IllegalStateException("Загруженный файл пуст")
                    }

                    val sha = computeSha256(partFile)
                    if (expectedHash.isNotBlank() && !expectedHash.equals(sha, ignoreCase = true)) {
                        partFile.delete()
                        throw IllegalStateException(
                            "Контрольная сумма SHA-256 не совпала (ожидалось ${expectedHash.take(12)}…, получено ${sha.take(12)}…)"
                        )
                    }

                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    val finalLen = finalFile.length()
                    val shouldAutoActivate = compat.canRun && dao.getActiveForCategory(model.category) == null
                    dao.upsert(
                        model.copy(
                            status = "installed",
                            isActive = shouldAutoActivate || model.isActive,
                            localFilePath = finalFile.absolutePath,
                            downloadedBytes = finalLen,
                            sizeBytes = finalLen,
                            expectedSha256 = expectedHash.ifBlank { model.expectedSha256 },
                            actualSha256 = sha,
                            errorMessage = null,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    updateProgress(modelId, finalLen, finalLen, 0L, false)
                }
            } catch (ce: CancellationException) {
                val cur = if (partFile.exists()) partFile.length() else 0L
                val latest = dao.getById(modelId)
                if (latest != null && latest.status == "downloading") {
                    dao.upsert(latest.copy(status = if (cur > 0L) "paused" else "not_installed", downloadedBytes = cur, updatedAt = System.currentTimeMillis()))
                }
                updateProgress(modelId, cur, model.sizeBytes, 0L, false)
                throw ce
            } catch (e: Exception) {
                val cur = if (partFile.exists()) partFile.length() else 0L
                dao.upsert(
                    model.copy(
                        status = if (cur > 0L) "paused" else "error",
                        downloadedBytes = cur,
                        errorMessage = e.localizedMessage ?: "Сбой загрузки",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                updateProgress(modelId, cur, model.sizeBytes, 0L, false)
            } finally {
                activeJobs.remove(modelId)
            }
        }
        activeJobs[modelId] = job
    }

    suspend fun pauseDownload(modelId: String) = withContext(Dispatchers.IO) {
        activeJobs[modelId]?.cancel()
        activeJobs.remove(modelId)
        val model = db.localModelDao().getById(modelId) ?: return@withContext
        val partFile = partFileFor(model)
        val bytes = if (partFile.exists()) partFile.length() else model.downloadedBytes
        db.localModelDao().upsert(
            model.copy(
                status = if (bytes > 0L) "paused" else "not_installed",
                downloadedBytes = bytes,
                updatedAt = System.currentTimeMillis()
            )
        )
        updateProgress(modelId, bytes, model.sizeBytes, 0L, false)
    }

    suspend fun cancelOrDeleteModel(modelId: String) = withContext(Dispatchers.IO) {
        activeJobs[modelId]?.cancel()
        activeJobs.remove(modelId)
        val model = db.localModelDao().getById(modelId) ?: return@withContext

        if (loadedLlamaModelPath == model.localFilePath && model.localFilePath.isNotBlank()) {
            unloadLlama()
        }
        if (loadedSdModelPath == model.localFilePath && model.localFilePath.isNotBlank()) {
            unloadStableDiffusion()
        }

        safeDeleteFileInModelsDir(partFileFor(model))
        safeDeleteFileInModelsDir(finalFileFor(model))
        if (model.localFilePath.isNotBlank()) {
            safeDeleteFileInModelsDir(File(model.localFilePath))
        }

        if (model.id.startsWith("custom_")) {
            db.localModelDao().deleteById(model.id)
            _downloadStates.update { it - modelId }
            return@withContext
        }

        val origSize = loadEmbeddedCatalog().find { it.id == modelId }?.sizeBytes ?: model.sizeBytes
        db.localModelDao().upsert(
            model.copy(
                status = "not_installed",
                isActive = false,
                localFilePath = "",
                actualSha256 = "",
                downloadedBytes = 0L,
                sizeBytes = origSize,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
        )
        updateProgress(modelId, 0L, origSize, 0L, false)
    }

    suspend fun importLocalModelFile(modelId: String, uri: Uri): Result<LocalModelEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val dao = db.localModelDao()
            val model = dao.getById(modelId) ?: throw IllegalArgumentException("Модель не найдена")
            val displayName = resolveDisplayName(uri) ?: "imported_model.gguf"
            val lower = displayName.lowercase()
            if (FORBIDDEN_EXTENSIONS.any { lower.endsWith(it) }) {
                throw SecurityException("Исполняемые файлы ($lower) запрещены политикой безопасности")
            }
            if (!ALLOWED_MODEL_EXTENSIONS.any { lower.endsWith(it) }) {
                throw IllegalArgumentException("Допустимы только веса моделей (.gguf, .safetensors, .bin)")
            }

            val dest = finalFileFor(model)
            val temp = partFileFor(model)
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalStateException("Не удалось прочитать выбранный файл")

            if (temp.length() <= 0L) {
                temp.delete()
                throw IllegalStateException("Выбранный файл пуст")
            }

            val sha = computeSha256(temp)
            if (dest.exists()) dest.delete()
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }

            val shouldAutoActivate = DeviceCompatibilityManager.evaluate(model, inspectDevice()).canRun &&
                dao.getActiveForCategory(model.category) == null
            val updated = model.copy(
                status = "installed",
                isActive = shouldAutoActivate || model.isActive,
                localFilePath = dest.absolutePath,
                downloadedBytes = dest.length(),
                sizeBytes = dest.length(),
                actualSha256 = sha,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
            dao.upsert(updated)
            updated
        }
    }

    suspend fun importCustomModel(category: String, uri: Uri): Result<LocalModelEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(uri) ?: "custom_model.gguf"
            val lower = displayName.lowercase()
            if (FORBIDDEN_EXTENSIONS.any { lower.endsWith(it) }) {
                throw SecurityException("Исполняемые файлы ($lower) запрещены политикой безопасности")
            }
            if (!ALLOWED_MODEL_EXTENSIONS.any { lower.endsWith(it) }) {
                throw IllegalArgumentException("Выберите файл весов (.gguf или .safetensors)")
            }

            val customId = "custom_${System.currentTimeMillis()}"
            val ext = lower.substringAfterLast('.', "gguf")
            val dest = File(modelsDir, "$customId.$ext")
            val temp = File(modelsDir, "$customId.$ext.part")

            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalStateException("Не удалось открыть файл")

            if (temp.length() <= 0L) {
                temp.delete()
                throw IllegalStateException("Выбранный файл пуст")
            }
            val sha = computeSha256(temp)
            if (dest.exists()) dest.delete()
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }

            val sizeBytes = dest.length()
            val estRam = ((sizeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)) * 1.45 + 0.8)
                .toFloat()
                .coerceIn(1.5f, 12.0f)

            val entityBase = LocalModelEntity(
                id = customId,
                name = displayName.substringBeforeLast('.'),
                description = if (category == "art") {
                    "Пользовательская модель генерации изображений ($displayName) для stable-diffusion.cpp."
                } else {
                    "Пользовательская GGUF-модель ($displayName) для запуска через встроенный llama.cpp."
                },
                category = category,
                backendType = if (category == "art") "sd_gguf" else "llama_gguf",
                repoId = "Импорт с устройства",
                quantization = Regex("(Q[0-9]_[A-Z0-9_]+|F16|FP16)", RegexOption.IGNORE_CASE)
                    .find(displayName)?.value?.uppercase() ?: ext.uppercase(),
                format = ext,
                tagsCsv = "Локальный импорт,${ext.uppercase()}",
                sizeBytes = sizeBytes,
                minRamGb = estRam,
                requiresNpu = false,
                downloadUrl = "local://import/$displayName",
                expectedSha256 = sha,
                actualSha256 = sha,
                localFilePath = dest.absolutePath,
                downloadedBytes = sizeBytes,
                status = "installed",
                isActive = false
            )
            val dao = db.localModelDao()
            val shouldAutoActivate = DeviceCompatibilityManager.evaluate(entityBase, inspectDevice()).canRun &&
                dao.getActiveForCategory(category) == null
            val entity = entityBase.copy(isActive = shouldAutoActivate)
            dao.upsert(entity)
            entity
        }
    }

    suspend fun activateModel(modelId: String): Result<LocalModelEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val dao = db.localModelDao()
            val model = dao.getById(modelId) ?: throw IllegalArgumentException("Модель не найдена")
            if (model.status != "installed" || model.localFilePath.isBlank() || !File(model.localFilePath).exists()) {
                throw IllegalStateException("Сначала скачайте или импортируйте веса модели")
            }
            val compat = DeviceCompatibilityManager.evaluate(model, inspectDevice())
            if (!compat.canRun) {
                throw IllegalStateException(compat.reason)
            }
            dao.setActiveForCategory(model.category, model.id)
            dao.getById(modelId) ?: model.copy(isActive = true)
        }
    }

    suspend fun deactivateCategory(category: String) = withContext(Dispatchers.IO) {
        db.localModelDao().clearActiveForCategory(category)
        if (category == "text") {
            unloadLlama()
        } else if (category == "art") {
            unloadStableDiffusion()
        }
    }

    suspend fun getActiveTextModel(): LocalModelEntity? = withContext(Dispatchers.IO) {
        val m = db.localModelDao().getActiveForCategory("text")
        if (m != null && m.localFilePath.isNotBlank() && File(m.localFilePath).exists()) {
            return@withContext m
        }
        val info = inspectDevice()
        db.localModelDao().getAll().firstOrNull {
            it.category == "text" &&
                it.status == "installed" &&
                it.localFilePath.isNotBlank() &&
                File(it.localFilePath).exists() &&
                DeviceCompatibilityManager.evaluate(it, info).canRun
        }
    }

    suspend fun getActiveArtModel(): LocalModelEntity? = withContext(Dispatchers.IO) {
        val m = db.localModelDao().getActiveForCategory("art")
        if (m != null && m.localFilePath.isNotBlank() && File(m.localFilePath).exists()) {
            return@withContext m
        }
        db.localModelDao().getAll().firstOrNull {
            it.category == "art" &&
                it.status == "installed" &&
                it.localFilePath.isNotBlank() &&
                File(it.localFilePath).exists()
        }
    }

    suspend fun unloadLlama() = withContext(Dispatchers.IO) {
        llamaMutex.withLock {
            runCatching { LlamaBridge.shutdown() }
            loadedLlamaModelPath = null
            _loadedLlamaModelId.value = null
        }
    }

    suspend fun unloadStableDiffusion() = withContext(Dispatchers.IO) {
        sdMutex.withLock {
            runCatching { StableDiffusionBridge.release() }
            loadedSdModelPath = null
            _loadedSdModelId.value = null
            _sdProgressText.value = null
        }
    }

    /**
     * Loads and executes a local GGUF text model directly inside the app via native llama.cpp (LlamaBridge).
     */
    suspend fun executeLocalTextCompletion(
        model: LocalModelEntity,
        messages: JSONArray,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)? = null
    ): LlmCallResponse = withContext(Dispatchers.IO) {
        val modelFile = File(model.localFilePath)
        if (!modelFile.exists()) {
            throw IllegalStateException("Файл модели «${model.name}» не найден. Скачайте его заново в «Библиотеке моделей».")
        }

        val started = System.currentTimeMillis()
        val info = inspectDevice()
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val ctxLen = if (info.totalRamGb >= 5.5f) 4096 else 2048

        // Ensure Stable Diffusion frees RAM on phones < 7 GB before loading LLM
        if (loadedSdModelPath != null && info.totalRamGb < 7.0f) {
            unloadStableDiffusion()
        }

        val generatedText = llamaMutex.withLock {
            LlamaBridge.updateGenerateParams(
                temperature = temperature.coerceIn(0.1f, 1.5f),
                maxTokens = maxTokens.coerceIn(64, 1500),
                topP = 0.92f,
                topK = 40,
                repeatPenalty = 1.12f,
                contextLength = ctxLen,
                numThreads = threads,
                useMmap = true,
                flashAttention = false,
                batchSize = 256,
                gpuLayers = 0
            )

            if (loadedLlamaModelPath != modelFile.absolutePath) {
                if (loadedLlamaModelPath != null) {
                    runCatching { LlamaBridge.shutdown() }
                    loadedLlamaModelPath = null
                    _loadedLlamaModelId.value = null
                }
                val loaded = LlamaBridge.initGenerateModel(modelFile.absolutePath)
                if (!loaded) {
                    throw IllegalStateException(
                        "llama.cpp не смог загрузить «${model.name}». Проверьте свободное ОЗУ (${"%.1f".format(info.availRamGb)} ГБ)."
                    )
                }
                loadedLlamaModelPath = modelFile.absolutePath
                _loadedLlamaModelId.value = model.id
            }

            val chatPairs = mutableListOf<Pair<String, String>>()
            var sysPrompt = ""
            var lastUserMsg = ""
            val historyLines = mutableListOf<String>()
            for (i in 0 until messages.length()) {
                val obj = messages.optJSONObject(i) ?: continue
                val role = obj.optNonNullString("role").ifBlank { "user" }
                val content = obj.optNonNullString("content")
                if (content.isBlank()) continue
                chatPairs += (role to content)
                when (role) {
                    "system" -> sysPrompt = if (sysPrompt.isBlank()) content else "$sysPrompt\n$content"
                    "user" -> {
                        if (lastUserMsg.isNotBlank()) historyLines += "Пользователь: $lastUserMsg"
                        lastUserMsg = content
                    }
                    "assistant" -> historyLines += "Ассистент: $content"
                }
            }
            if (lastUserMsg.isBlank()) lastUserMsg = "Продолжай."

            val formattedPrompt = runCatching {
                LlamaBridge.applyChatTemplate(chatPairs, true)
            }.getOrNull()?.takeIf { it.isNotBlank() }

            val accumulated = StringBuilder()
            var lastEmit = 0L

            suspendCancellableCoroutine<String> { cont ->
                cont.invokeOnCancellation {
                    runCatching { LlamaBridge.nativeCancelGenerate() }
                }
                val callback = object : GenStream {
                    override fun onDelta(text: String) {
                        if (text.isEmpty() || text == "null") return
                        accumulated.append(text)
                        val now = System.currentTimeMillis()
                        if (onStreamChunk != null && now - lastEmit >= 50L) {
                            lastEmit = now
                            val snapshot = sanitizeLlmOutputText(accumulated.toString())
                            scope.launch(Dispatchers.Main.immediate) {
                                runCatching { onStreamChunk(snapshot) }
                            }
                        }
                    }

                    override fun onComplete() {
                        if (cont.isActive) {
                            cont.resume(sanitizeLlmOutputText(accumulated.toString()))
                        }
                    }

                    override fun onError(message: String) {
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException(message.ifBlank { "Ошибка llama.cpp" }))
                        }
                    }
                }

                if (formattedPrompt != null) {
                    LlamaBridge.generateStream(formattedPrompt, callback)
                } else {
                    LlamaBridge.generateStreamWithContext(
                        sysPrompt.ifBlank { "Ты — выразительный и внимательный собеседник." },
                        historyLines.joinToString("\n"),
                        lastUserMsg,
                        callback
                    )
                }
            }
        }

        val cleanOut = generatedText.ifBlank {
            throw IllegalStateException("llama.cpp вернул пустой ответ")
        }
        onStreamChunk?.invoke(cleanOut)

        val dur = (System.currentTimeMillis() - started).coerceAtLeast(1L)
        val promptChars = messages.toString().length
        LlmCallResponse(
            text = cleanOut,
            providerName = "llama.cpp (${model.name})",
            modelName = model.id,
            usedFallback = false,
            promptTokens = (promptChars / 4).coerceAtLeast(1),
            completionTokens = (cleanOut.length / 4).coerceAtLeast(1),
            estimatedCostUsd = 0.0,
            durationMs = dur
        )
    }

    /**
     * Quick smoke-test inside «Библиотека моделей»: loads the GGUF model via llama.cpp and runs a short test prompt.
     */
    suspend fun testTextModelWithLlamaCpp(modelId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val model = db.localModelDao().getById(modelId)
                ?: throw IllegalArgumentException("Модель не найдена")
            if (model.status != "installed") {
                throw IllegalStateException("Сначала скачайте или импортируйте модель")
            }
            val msgs = JSONArray()
                .put(JSONObject().put("role", "system").put("content", "Отвечай кратко на русском."))
                .put(JSONObject().put("role", "user").put("content", "Скажи: Привет, llama.cpp работает!"))
            val resp = executeLocalTextCompletion(model, msgs, temperature = 0.3f, maxTokens = 64)
            "${resp.durationMs} мс • ${resp.text.take(120)}"
        }
    }

    /**
     * Loads and executes local Stable Diffusion GGUF via native stable-diffusion.cpp (StableDiffusionBridge).
     */
    suspend fun executeLocalImageGeneration(
        model: LocalModelEntity,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        steps: Int,
        cfgScale: Float,
        seed: Long,
        outFile: File
    ): File = withContext(Dispatchers.IO) {
        val modelFile = File(model.localFilePath)
        if (!modelFile.exists()) {
            throw IllegalStateException("Файл модели «${model.name}» не найден")
        }
        val info = inspectDevice()
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)

        // Yield llama.cpp RAM before loading Stable Diffusion on phones < 7.5 GB
        if (loadedLlamaModelPath != null && info.totalRamGb < 7.5f) {
            unloadLlama()
        }

        sdMutex.withLock {
            _sdProgressText.value = "Загрузка весов в stable-diffusion.cpp..."
            StableDiffusionBridge.setProgressListener(
                object : SdProgressListener {
                    override fun onProgress(progress: SdProgress) {
                        val stepInfo = if (progress.total > 0L) {
                            "${progress.stage}: ${progress.completed}/${progress.total}"
                        } else {
                            progress.stage
                        }
                        _sdProgressText.value = stepInfo
                    }
                }
            )
            try {
                if (loadedSdModelPath != modelFile.absolutePath) {
                    if (loadedSdModelPath != null) {
                        runCatching { StableDiffusionBridge.release() }
                        loadedSdModelPath = null
                        _loadedSdModelId.value = null
                    }
                    val ok = StableDiffusionBridge.initModel(
                        modelPath = modelFile.absolutePath,
                        threads = threads
                    )
                    if (!ok) {
                        throw IllegalStateException(
                            "stable-diffusion.cpp не смог инициализировать «${model.name}». Проверьте формат GGUF и ОЗУ."
                        )
                    }
                    loadedSdModelPath = modelFile.absolutePath
                    _loadedSdModelId.value = model.id
                }

                _sdProgressText.value = "Генерация изображения ($steps шагов)..."
                val bytes = StableDiffusionBridge.txt2img(
                    prompt = prompt,
                    negativePrompt = negativePrompt,
                    width = width,
                    height = height,
                    steps = steps,
                    cfgScale = cfgScale,
                    seed = seed
                )
                if (bytes.isEmpty()) {
                    throw IllegalStateException("stable-diffusion.cpp вернул пустой буфер изображения")
                }

                val bitmap = decodeSdOutputToBitmap(bytes, width, height)
                    ?: throw IllegalStateException("Не удалось декодировать результат (${bytes.size} байт)")

                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
                }
                bitmap.recycle()
                outFile
            } finally {
                _sdProgressText.value = null
                if (info.totalRamGb < 8.0f) {
                    runCatching { StableDiffusionBridge.release() }
                    loadedSdModelPath = null
                    _loadedSdModelId.value = null
                }
            }
        }
    }

    /**
     * Quick check inside «Библиотека моделей»: verifies that stable-diffusion.cpp loads the GGUF model cleanly.
     */
    suspend fun testSdModelLoad(modelId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val model = db.localModelDao().getById(modelId)
                ?: throw IllegalArgumentException("Модель не найдена")
            if (model.status != "installed") {
                throw IllegalStateException("Сначала скачайте или импортируйте модель")
            }
            val modelFile = File(model.localFilePath)
            if (!modelFile.exists()) throw IllegalStateException("Файл модели не найден")

            val info = inspectDevice()
            if (loadedLlamaModelPath != null && info.totalRamGb < 7.5f) {
                unloadLlama()
            }

            val started = System.currentTimeMillis()
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            sdMutex.withLock {
                if (loadedSdModelPath != null) {
                    runCatching { StableDiffusionBridge.release() }
                    loadedSdModelPath = null
                    _loadedSdModelId.value = null
                }
                val ok = StableDiffusionBridge.initModel(modelFile.absolutePath, threads)
                if (!ok) throw IllegalStateException("stable-diffusion.cpp не смог открыть ${model.name}")
                loadedSdModelPath = modelFile.absolutePath
                _loadedSdModelId.value = model.id
            }
            val dur = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            "Загружено в stable-diffusion.cpp за $dur мс (готово к генерации артов)"
        }
    }

    private fun decodeSdOutputToBitmap(bytes: ByteArray, width: Int, height: Int): Bitmap? {
        val rgbaExpected = width * height * 4
        val rgbExpected = width * height * 3
        return when {
            bytes.size == rgbaExpected -> {
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                    copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
                }
            }
            bytes.size == rgbExpected -> {
                val pixels = IntArray(width * height)
                var j = 0
                for (i in pixels.indices) {
                    val r = bytes[j++].toInt() and 0xFF
                    val g = bytes[j++].toInt() and 0xFF
                    val b = bytes[j++].toInt() and 0xFF
                    pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
            }
            else -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    private fun fetchHuggingFaceLfsSha256(repoId: String, downloadUrl: String): String? {
        return runCatching {
            val filePath = downloadUrl.substringAfter("/resolve/main/", missingDelimiterValue = "").trim()
            if (repoId.isBlank() || filePath.isBlank()) return@runCatching null
            val apiUrl = "https://huggingface.co/api/models/$repoId/paths-info/main"
            val body = JSONObject().put("paths", JSONArray().put(filePath)).toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url(apiUrl)
                .addHeader("User-Agent", "IF10-Android/1.0")
                .post(body)
                .build()
            apiMetaClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JSONArray(resp.body?.string().orEmpty())
                if (arr.length() == 0) return@use null
                val item = arr.getJSONObject(0)
                val oid = item.optJSONObject("lfs")?.optNonNullString("oid").orEmpty().lowercase()
                oid.takeIf { SHA256_REGEX.matches(it) }
            }
        }.getOrNull()
    }

    private fun extractSha256FromResponseChain(resp: Response): String? {
        var cur: Response? = resp
        while (cur != null) {
            listOfNotNull(cur.header("X-Linked-ETag"), cur.header("ETag")).forEach { raw ->
                val cleaned = raw.replace("W/", "").replace("\"", "").trim().lowercase()
                if (SHA256_REGEX.matches(cleaned)) return cleaned
            }
            cur = cur.priorResponse
        }
        return null
    }

    private fun updateProgress(
        modelId: String,
        downloaded: Long,
        total: Long,
        speed: Long,
        isDownloading: Boolean
    ) {
        _downloadStates.update { cur ->
            cur + (modelId to DownloadProgressState(modelId, downloaded, total, speed, isDownloading))
        }
    }

    private fun partFileFor(model: LocalModelEntity): File {
        val ext = model.format.ifBlank {
            when (model.backendType) {
                "litert" -> "tflite"
                "qnn" -> "bin"
                else -> "gguf"
            }
        }
        return File(modelsDir, "${model.id}.$ext.part")
    }

    private fun finalFileFor(model: LocalModelEntity): File {
        val ext = model.format.ifBlank {
            when (model.backendType) {
                "litert" -> "tflite"
                "qnn" -> "bin"
                else -> "gguf"
            }
        }
        return File(modelsDir, "${model.id}.$ext")
    }

    private fun safeDeleteFileInModelsDir(file: File) {
        runCatching {
            val baseCanonical = modelsDir.canonicalPath
            val targetCanonical = file.canonicalPath
            if (targetCanonical.startsWith(baseCanonical) && file.exists()) {
                file.delete()
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx != -1 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    private fun validateModelUrl(url: String): String? {
        val trimmed = url.trim()
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return "Некорректный URL модели"
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return "Разрешены только HTTP/HTTPS ссылки"
        if (parsed.host.isNullOrBlank()) return "Не указан хост загрузки"
        val pathLower = (parsed.path ?: "").lowercase()
        if (FORBIDDEN_EXTENSIONS.any { pathLower.endsWith(it) }) {
            return "Запрещённый тип файла для загрузки (DCL)"
        }
        return null
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = fis.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
        private val FORBIDDEN_EXTENSIONS = listOf(".apk", ".dex", ".jar", ".so", ".exe")
        private val ALLOWED_MODEL_EXTENSIONS = listOf(".gguf", ".safetensors", ".bin", ".tflite", ".task")

        private val FALLBACK_CATALOG = listOf(
            LocalModelEntity(
                id = "qwen2_5_0_5b",
                name = "Qwen 2.5 0.5B Instruct (Q4_K_M)",
                description = "Сверхлёгкая GGUF-модель для быстрого запуска на любом смартфоне.",
                category = "text",
                backendType = "llama_gguf",
                repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
                quantization = "Q4_K_M",
                format = "gguf",
                tagsCsv = "Быстрая,Русский,От 2 ГБ ОЗУ",
                sizeBytes = 490_475_360L,
                minRamGb = 2.0f,
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
                expectedSha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db"
            ),
            LocalModelEntity(
                id = "sd15_q4_0",
                name = "Stable Diffusion 1.5 (Q4_0 GGUF)",
                description = "Автономный GGUF-пакет Stable Diffusion 1.5 для генерации артов через stable-diffusion.cpp.",
                category = "art",
                backendType = "sd_gguf",
                repoId = "gpustack/stable-diffusion-v1-5-GGUF",
                quantization = "Q4_0",
                format = "gguf",
                tagsCsv = "SD 1.5,Всё-в-одном GGUF,512×512",
                sizeBytes = 1_570_000_000L,
                minRamGb = 4.0f,
                downloadUrl = "https://huggingface.co/gpustack/stable-diffusion-v1-5-GGUF/resolve/main/stable-diffusion-v1-5-Q4_0.gguf",
                expectedSha256 = "8277631427b91c9674c9ab12e72a5d523d5ad3ac8773ffbd75f66947fffc748b"
            )
        )
    }
}
