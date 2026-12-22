package com.example.data.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ArtGenerationEntity
import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.DeviceCompatibilityManager
import com.example.data.local.ImageProviderConfigEntity
import com.example.data.local.LocalModelManager
import com.example.data.local.RoomChatMessageEntity
import com.example.data.local.WorldEntity
import com.example.data.network.ErrorSanitizer
import com.example.data.security.SecureKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

data class AnalyzedArtContext(
    val participants: String,
    val setting: String,
    val actionsAndPoses: String,
    val emotionAndAtmosphere: String,
    val outfitDetails: String,
    val scenePrompt: String
)

object ArtContextAnalyzer {

    fun analyzeChatContext(
        character: CharacterEntity,
        personaName: String?,
        history: List<ChatHistoryEntity>,
        roomMessages: List<RoomChatMessageEntity> = emptyList(),
        emotion: CharacterEmotionEntity? = null,
        world: WorldEntity? = null
    ): AnalyzedArtContext {
        val recentTurnsText = if (roomMessages.isNotEmpty()) {
            roomMessages.takeLast(18).joinToString("\n") { "${it.senderName}: ${it.content}" }
        } else {
            history.takeLast(16).joinToString("\n") { turn ->
                buildString {
                    if (turn.userMessage.isNotBlank()) append("${personaName ?: "Собеседник"}: ${turn.userMessage}")
                    if (turn.botResponse.isNotBlank()) {
                        if (isNotEmpty()) append('\n')
                        append("${character.name}: ${turn.botResponse}")
                    }
                }
            }
        }

        val actionMatches = Regex("\\*([^*\\n]{4,110})\\*")
            .findAll(recentTurnsText)
            .map { it.groupValues[1].trim() }
            .toList()
            .takeLast(4)

        val settingHint = buildString {
            if (world != null) {
                append(world.name)
                world.setting?.takeIf { it.isNotBlank() }?.let { append(" — ${it.take(90)}") }
            } else {
                append("атмосферная сцена из диалога")
            }
        }

        val moodStr = emotion?.let {
            "${it.moodLabel} (доверие ${it.trust}, симпатия ${it.affection}, напряжение ${it.irritation})"
        } ?: "выразительная живая эмоция"

        val participants = listOfNotNull(
            character.name,
            personaName?.takeIf { it.isNotBlank() }
        ).distinct().joinToString(", ")

        val actionsSummary = if (actionMatches.isNotEmpty()) {
            actionMatches.joinToString("; ")
        } else {
            history.lastOrNull()?.botResponse?.take(120)
                ?: roomMessages.lastOrNull()?.content?.take(120)
                ?: character.greeting?.take(100)
                ?: "живое взаимодействие в моменте"
        }

        val outfit = character.baseOutfit?.takeIf { it.isNotBlank() }
            ?: character.appearance?.take(90)
            ?: "характерный повседневный/сюжетный наряд"

        val scenePrompt = buildString {
            append("Участники: $participants. ")
            append("Локация: $settingHint. ")
            append("Действие и поза: $actionsSummary. ")
            append("Настроение и свет: $moodStr. ")
            append("Детали образа: $outfit.")
        }.trim()

        return AnalyzedArtContext(
            participants = participants,
            setting = settingHint,
            actionsAndPoses = actionsSummary,
            emotionAndAtmosphere = moodStr,
            outfitDetails = outfit,
            scenePrompt = scenePrompt
        )
    }
}

object ArtPromptBuilder {
    const val STYLE_VERSION = "IF10-Anime-v1"
    const val FIXED_STYLE_PROMPT =
        "modern realistic anime digital illustration, detailed expressive eyes, crisp clean lineart, " +
            "cinematic volumetric lighting, atmospheric depth, refined hair strands, consistent character identity, " +
            "high quality key visual artwork, no text, no watermark"

    fun decodeReferences(jsonStr: String): List<String> = runCatching {
        val arr = JSONArray(jsonStr.ifBlank { "[]" })
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() && s != "null" } }
    }.getOrDefault(emptyList())

    fun encodeReferences(list: List<String>): String =
        JSONArray().apply { list.distinct().take(6).forEach { put(it) } }.toString()

    fun buildFullPrompt(
        character: CharacterEntity,
        emotion: CharacterEmotionEntity?,
        scenePrompt: String,
        extraPrompt: String,
        references: List<String>
    ): String {
        val visualProfile = buildList {
            add("Character: ${character.name}")
            character.faceHairEyes?.takeIf { it.isNotBlank() }?.let { add("Face/Hair/Eyes: $it") }
            character.bodyBuild?.takeIf { it.isNotBlank() }?.let { add("Build: $it") }
            character.distinguishingFeatures?.takeIf { it.isNotBlank() }?.let { add("Features: $it") }
            character.baseOutfit?.takeIf { it.isNotBlank() }?.let { add("Outfit: $it") }
            character.appearance?.takeIf { it.isNotBlank() }?.let { add("Appearance notes: $it") }
        }.joinToString(", ")

        val emotionPrompt = emotion?.let {
            "Mood: ${it.moodLabel}, facial expression reflecting trust=${it.trust}/100, affection=${it.affection}/100, tension=${it.irritation}/100"
        }.orEmpty()

        val refNote = if (references.isNotEmpty()) {
            "Reference consistency active (${references.size} reference portrait(s) attached)."
        } else ""

        return listOf(
            "Style [$STYLE_VERSION]: $FIXED_STYLE_PROMPT",
            visualProfile,
            emotionPrompt,
            "Scene context: $scenePrompt",
            extraPrompt.takeIf { it.isNotBlank() }?.let { "User direction: $it" }.orEmpty(),
            refNote
        ).filter { it.isNotBlank() }.joinToString("\n")
    }
}

class ArtEngine(
    context: Context,
    private val db: AppDatabase,
    private val secureKeyStore: SecureKeyStore,
    private val localModelManager: LocalModelManager
) {
    private val appContext = context.applicationContext
    private val artsDir = File(appContext.filesDir, "arts").apply { mkdirs() }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun testImageProviderConnection(
        apiUrl: String,
        apiKey: String,
        model: String,
        timeoutSec: Int
    ): ProviderTestResult = withContext(Dispatchers.IO) {
        val normalizedImageUrl = normalizeImageUrl(apiUrl)
            ?: return@withContext ProviderTestResult(false, 0L, "", "Некорректный URL провайдера изображений")
        val cleanKey = SecureKeyStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank()) {
            return@withContext ProviderTestResult(false, 0L, "", "Введите API ключ Image Provider")
        }
        val started = System.currentTimeMillis()
        val modelsEndpoint = deriveModelsUrl(normalizedImageUrl)
        val hostLabel = runCatching { java.net.URI(normalizedImageUrl).host }.getOrNull().orEmpty()
        try {
            val client = baseClient.newBuilder()
                .connectTimeout(timeoutSec.coerceIn(10, 90).toLong(), TimeUnit.SECONDS)
                .readTimeout(timeoutSec.coerceIn(10, 90).toLong(), TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url(modelsEndpoint)
                .addHeader("Authorization", "Bearer $cleanKey")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                if (resp.isSuccessful) {
                    return@withContext ProviderTestResult(
                        success = true,
                        latencyMs = latency,
                        preview = "OK • Модель $model готова"
                    )
                }
                val errBody = resp.body?.string().orEmpty()
                val msg = when (resp.code) {
                    401, 403 -> "Неверный API ключ (${resp.code})"
                    404 -> "Конечная точка /models недоступна, но ключ и хост отвечают (404)"
                    429 -> "Превышен лимит запросов (429)"
                    else -> "HTTP ${resp.code}: ${ErrorSanitizer.sanitize(errBody.take(200), cleanKey).take(140)}"
                }
                ProviderTestResult(
                    success = resp.code == 404,
                    latencyMs = latency,
                    preview = if (resp.code == 404) "Сервер доступен ($hostLabel)" else "",
                    error = if (resp.code == 404) null else msg
                )
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            val safeErr = ErrorSanitizer.sanitize(e.localizedMessage, cleanKey).ifBlank { "Ошибка подключения" }
            ProviderTestResult(false, latency, "", safeErr)
        }
    }

    /**
     * Generates an artwork strictly on explicit manual user request. Never called automatically.
     */
    suspend fun generateArt(
        userId: Long,
        character: CharacterEntity,
        roomId: Long? = null,
        emotion: CharacterEmotionEntity?,
        scenePrompt: String,
        extraPrompt: String,
        overrideEngineMode: String? = null
    ): ArtGenerationEntity = withContext(Dispatchers.IO) {
        val config = db.imageProviderConfigDao().get(userId) ?: ImageProviderConfigEntity(userId = userId)
        val rawEngineMode = overrideEngineMode?.takeIf { it.isNotBlank() } ?: config.engineMode
        val engineMode = if (rawEngineMode == "local_litert" || rawEngineMode == "local_qnn") "local_sd" else rawEngineMode
        val references = ArtPromptBuilder.decodeReferences(character.referenceImagesJson)
        val fullPrompt = ArtPromptBuilder.buildFullPrompt(
            character = character,
            emotion = emotion,
            scenePrompt = scenePrompt,
            extraPrompt = extraPrompt,
            references = references
        )

        try {
            val (filePath, providerLabel, modelLabel) = when (engineMode) {
                "local_sd" -> {
                    val pack = localModelManager.getActiveArtModel()
                        ?: throw IllegalStateException("Локальная модель изображений не установлена. Откройте «Библиотеку моделей» и скачайте Stable Diffusion GGUF.")
                    val compat = DeviceCompatibilityManager.evaluate(pack, localModelManager.inspectDevice())
                    if (!compat.canRun) throw IllegalStateException(compat.reason)
                    val sdPrompt = buildStableDiffusionPrompt(
                        character = character,
                        emotion = emotion,
                        scenePrompt = scenePrompt,
                        extraPrompt = extraPrompt
                    )
                    val isTurbo = pack.id.contains("turbo", ignoreCase = true) ||
                        pack.name.contains("turbo", ignoreCase = true)
                    val steps = if (isTurbo) 6 else 16
                    val cfgScale = if (isTurbo) 1.8f else 7.0f
                    val outFile = File(artsDir, "art_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.png")
                    localModelManager.executeLocalImageGeneration(
                        model = pack,
                        prompt = sdPrompt,
                        negativePrompt = "lowres, bad anatomy, bad hands, text, watermark, blurry, worst quality, deformed",
                        width = 512,
                        height = 512,
                        steps = steps,
                        cfgScale = cfgScale,
                        seed = -1L,
                        outFile = outFile
                    )
                    Triple(outFile.absolutePath, "stable-diffusion.cpp", pack.name)
                }
                else -> {
                    val apiKey = secureKeyStore.getImageProviderApiKey(userId)
                    if (apiKey.isBlank()) {
                        throw IllegalStateException("Не задан API ключ Image Provider. Укажите его в «ИИ-Роутер → Арт и Голос» или выберите Local SD.cpp (GGUF).")
                    }
                    val path = callCloudImageApi(
                        config = config,
                        apiKey = apiKey,
                        fullPrompt = fullPrompt
                    )
                    Triple(path, config.providerName, config.modelName)
                }
            }

            val saved = ArtGenerationEntity(
                userId = userId,
                characterId = character.id,
                roomId = roomId,
                characterName = character.name,
                engineMode = engineMode,
                providerName = providerLabel,
                modelName = modelLabel,
                scenePrompt = scenePrompt,
                extraPrompt = extraPrompt,
                fullPrompt = fullPrompt,
                styleVersion = ArtPromptBuilder.STYLE_VERSION,
                imagePath = filePath,
                referencesJson = character.referenceImagesJson,
                status = "success"
            )
            val id = db.artGenerationDao().insert(saved)
            saved.copy(id = id)
        } catch (e: Exception) {
            val failed = ArtGenerationEntity(
                userId = userId,
                characterId = character.id,
                roomId = roomId,
                characterName = character.name,
                engineMode = engineMode,
                providerName = if (engineMode == "local_sd") "stable-diffusion.cpp" else config.providerName,
                modelName = config.modelName,
                scenePrompt = scenePrompt,
                extraPrompt = extraPrompt,
                fullPrompt = fullPrompt,
                styleVersion = ArtPromptBuilder.STYLE_VERSION,
                imagePath = "",
                referencesJson = character.referenceImagesJson,
                status = "error",
                errorMessage = e.localizedMessage ?: "Ошибка генерации арта"
            )
            val id = db.artGenerationDao().insert(failed)
            failed.copy(id = id)
        }
    }

    private fun callCloudImageApi(
        config: ImageProviderConfigEntity,
        apiKey: String,
        fullPrompt: String
    ): String {
        val url = normalizeImageUrl(config.apiUrl)
            ?: throw IllegalStateException("Некорректный URL Image Provider")

        val payload = JSONObject()
            .put("model", config.modelName.ifBlank { "gpt-image-1" })
            .put("prompt", fullPrompt.take(3800))
            .put("n", 1)
            .put("size", config.imageSize.ifBlank { "1024x1024" })
            .put("response_format", "b64_json")

        val client = baseClient.newBuilder()
            .connectTimeout(config.timeoutSec.coerceIn(15, 120).toLong(), TimeUnit.SECONDS)
            .readTimeout(config.timeoutSec.coerceIn(15, 180).toLong(), TimeUnit.SECONDS)
            .build()

        val cleanKey = SecureKeyStore.sanitizeApiKey(apiKey)
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $cleanKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val safeErr = ErrorSanitizer.sanitize(bodyStr.take(260), cleanKey).take(200)
                throw IllegalStateException("Image API (${resp.code}): $safeErr")
            }
            val json = JSONObject(bodyStr)
            val dataArr = json.optJSONArray("data")
                ?: throw IllegalStateException("Провайдер вернул пустой массив data")
            if (dataArr.length() == 0) throw IllegalStateException("Изображение не получено")
            val item = dataArr.getJSONObject(0)
            val b64 = item.optNonNullString("b64_json")
            val imageUrl = item.optNonNullString("url")

            val bytes: ByteArray = when {
                b64.isNotBlank() -> Base64.decode(b64, Base64.DEFAULT)
                imageUrl.isNotBlank() -> {
                    val imgReq = Request.Builder().url(imageUrl).get().build()
                    client.newCall(imgReq).execute().use { imgResp ->
                        if (!imgResp.isSuccessful) throw IllegalStateException("Не удалось скачать изображение (${imgResp.code})")
                        imgResp.body?.bytes() ?: throw IllegalStateException("Пустые байты изображения")
                    }
                }
                else -> throw IllegalStateException("В ответе отсутствует b64_json или url")
            }

            val outFile = File(artsDir, "art_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.png")
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bmp != null) {
                FileOutputStream(outFile).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 96, fos)
                }
                bmp.recycle()
            } else {
                FileOutputStream(outFile).use { fos -> fos.write(bytes) }
            }
            return outFile.absolutePath
        }
    }

    private fun buildStableDiffusionPrompt(
        character: CharacterEntity,
        emotion: CharacterEmotionEntity?,
        scenePrompt: String,
        extraPrompt: String
    ): String {
        val parts = listOfNotNull(
            "anime illustration, masterpiece, best quality, expressive eyes, cinematic lighting",
            character.faceHairEyes?.takeIf { it.isNotBlank() }?.take(80),
            character.bodyBuild?.takeIf { it.isNotBlank() }?.take(45),
            character.distinguishingFeatures?.takeIf { it.isNotBlank() }?.take(55),
            character.baseOutfit?.takeIf { it.isNotBlank() }?.take(65),
            character.appearance?.takeIf { it.isNotBlank() && character.faceHairEyes.isNullOrBlank() }?.take(75),
            emotion?.moodLabel?.takeIf { it.isNotBlank() }?.let { "expression: $it" },
            extraPrompt.takeIf { it.isNotBlank() }?.take(90),
            scenePrompt.takeIf { it.isNotBlank() }?.take(90)
        )
        return parts.joinToString(", ").take(320)
    }

    suspend fun deleteArt(userId: Long, artId: Long) = withContext(Dispatchers.IO) {
        val art = db.artGenerationDao().getById(artId, userId) ?: return@withContext
        if (art.imagePath.isNotBlank()) {
            runCatching {
                val f = File(art.imagePath)
                if (f.canonicalPath.startsWith(artsDir.canonicalPath) && f.exists()) {
                    f.delete()
                }
            }
        }
        db.artGenerationDao().deleteById(artId, userId)
    }

    suspend fun deleteAllUserArts(userId: Long, arts: List<ArtGenerationEntity>) = withContext(Dispatchers.IO) {
        arts.forEach { art ->
            if (art.imagePath.isNotBlank()) {
                runCatching {
                    val f = File(art.imagePath)
                    if (f.canonicalPath.startsWith(artsDir.canonicalPath) && f.exists()) f.delete()
                }
            }
        }
        db.artGenerationDao().deleteAllForUser(userId)
    }

    suspend fun exportToGallery(art: ArtGenerationEntity): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(art.imagePath)
            if (!source.exists()) throw IllegalStateException("Файл изображения не найден")
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                throw IllegalStateException("USE_SAF_EXPORT")
            }
            val fileName = "IF10_${art.characterName.replace(Regex("[^a-zA-Zа-яА-Я0-9_-]"), "_")}_${art.id}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/IF10")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Не удалось создать запись в Галерее")
            resolver.openOutputStream(destUri)?.use { out ->
                source.inputStream().use { inp -> inp.copyTo(out) }
            } ?: throw IllegalStateException("Ошибка записи в Галерею")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(destUri, values, null, null)
            "Сохранено в Pictures/IF10/$fileName"
        }
    }

    suspend fun copyArtToUri(art: ArtGenerationEntity, targetUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(art.imagePath)
            if (!source.exists()) throw IllegalStateException("Файл изображения не найден")
            appContext.contentResolver.openOutputStream(targetUri)?.use { out ->
                source.inputStream().use { inp -> inp.copyTo(out) }
            } ?: throw IllegalStateException("Не удалось записать файл")
            Unit
        }
    }

    fun getShareUri(imagePath: String): Uri? {
        val file = File(imagePath)
        if (!file.exists()) return null
        return runCatching {
            FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        }.getOrNull()
    }

    private fun normalizeImageUrl(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val withScheme = if (t.contains("://")) t else "https://$t"
        val u = runCatching { java.net.URI(withScheme) }.getOrNull() ?: return null
        val s = u.scheme?.lowercase()
        val host = u.host?.lowercase()
        val auth = u.rawAuthority
        if ((s != "http" && s != "https") || host.isNullOrBlank() || auth.isNullOrBlank()) return null
        val base = "$s://$auth"
        val path = (u.path ?: "").trimEnd('/')
        if (path.endsWith("/images/generations", ignoreCase = true)) return "$base$path"
        val normPath = when {
            (host == "polza.ai" || host.endsWith(".polza.ai")) && (path.isEmpty() || path.equals("/api", true)) ->
                "/api/v1/images/generations"
            path.isEmpty() -> "/v1/images/generations"
            path.endsWith("/v1", true) || path.endsWith("/api/v1", true) -> "$path/images/generations"
            else -> "$path/images/generations"
        }
        return "$base$normPath"
    }

    private fun deriveModelsUrl(normalizedUrl: String): String {
        val clean = normalizedUrl.trim().trimEnd('/')
        return when {
            clean.endsWith("/images/generations", ignoreCase = true) ->
                clean.dropLast("/images/generations".length) + "/models"
            clean.contains("/v1/") -> clean.substringBefore("/v1/") + "/v1/models"
            clean.endsWith("/v1") -> "$clean/models"
            else -> "$clean/v1/models"
        }
    }
}
