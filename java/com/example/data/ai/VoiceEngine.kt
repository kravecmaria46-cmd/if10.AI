package com.example.data.ai

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import com.example.data.local.AppDatabase
import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.VoiceProviderConfigEntity
import com.example.data.network.ErrorSanitizer
import com.example.data.security.SecureKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class TunedVoiceParams(
    val pitch: Float,
    val rate: Float
)

data class CloudVoicePreset(
    val id: String,
    val label: String,
    val hint: String
)

class VoiceEngine(
    context: Context,
    private val db: AppDatabase,
    private val secureKeyStore: SecureKeyStore
) {
    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.filesDir, "voice_cache").apply { mkdirs() }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private var mediaPlayer: MediaPlayer? = null

    fun computeDynamicVoiceParams(
        character: CharacterEntity?,
        emotion: CharacterEmotionEntity?
    ): TunedVoiceParams {
        val basePitch = (character?.voicePitch ?: 1.0f).coerceIn(0.6f, 1.5f)
        val baseRate = (character?.voiceRate ?: 1.0f).coerceIn(0.65f, 1.55f)
        val colorWeight = (character?.voiceEmotionalColoring ?: 0.7f).coerceIn(0f, 1f)

        var pitchDelta = 0f
        var rateDelta = 0f

        when (character?.voiceIntonation ?: "natural") {
            "calm" -> {
                pitchDelta -= 0.04f
                rateDelta -= 0.08f
            }
            "energetic" -> {
                pitchDelta += 0.07f
                rateDelta += 0.12f
            }
            "dramatic" -> {
                pitchDelta += 0.04f
                rateDelta -= 0.05f
            }
            "whisper" -> {
                pitchDelta -= 0.08f
                rateDelta -= 0.15f
            }
        }

        if (emotion != null && colorWeight > 0.05f) {
            if (emotion.irritation > 55) {
                pitchDelta += 0.08f * colorWeight
                rateDelta += 0.10f * colorWeight
            }
            if (emotion.fear > 50) {
                pitchDelta += 0.11f * colorWeight
                rateDelta += 0.12f * colorWeight
            }
            if (emotion.affection > 60) {
                pitchDelta -= 0.03f * colorWeight
                rateDelta -= 0.05f * colorWeight
            }
            if (emotion.fatigue > 60) {
                pitchDelta -= 0.07f * colorWeight
                rateDelta -= 0.12f * colorWeight
            }
        }

        return TunedVoiceParams(
            pitch = (basePitch + pitchDelta).coerceIn(0.55f, 1.6f),
            rate = (baseRate + rateDelta).coerceIn(0.6f, 1.65f)
        )
    }

    suspend fun testVoiceConnection(
        apiUrl: String,
        apiKey: String,
        model: String,
        voiceId: String,
        timeoutSec: Int
    ): ProviderTestResult = withContext(Dispatchers.IO) {
        val url = normalizeSpeechUrl(apiUrl)
            ?: return@withContext ProviderTestResult(false, 0L, "", "Некорректный URL Voice Provider")
        val cleanKey = SecureKeyStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank()) {
            return@withContext ProviderTestResult(false, 0L, "", "Введите API ключ Voice Provider")
        }
        val started = System.currentTimeMillis()
        try {
            val payload = JSONObject()
                .put("model", model.trim().ifBlank { "tts-1" })
                .put("voice", voiceId.trim().ifBlank { "alloy" })
                .put("input", "Проверка голоса IF10.")
                .put("response_format", "mp3")
            val callClient = client.newBuilder()
                .connectTimeout(timeoutSec.coerceIn(10, 60).toLong(), TimeUnit.SECONDS)
                .readTimeout(timeoutSec.coerceIn(10, 60).toLong(), TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $cleanKey")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            callClient.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    val safeErr = ErrorSanitizer.sanitize(err.take(220), cleanKey).take(150)
                    return@withContext ProviderTestResult(false, latency, "", "HTTP ${resp.code}: $safeErr")
                }
                val bytes = resp.body?.bytes()
                if (bytes == null || bytes.isEmpty()) {
                    return@withContext ProviderTestResult(false, latency, "", "Получен пустой аудиофайл")
                }
                ProviderTestResult(true, latency, "OK • Получено ${bytes.size / 1024} КБ аудио")
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            val safeErr = ErrorSanitizer.sanitize(e.localizedMessage, cleanKey).ifBlank { "Ошибка подключения Voice Provider" }
            ProviderTestResult(false, latency, "", safeErr)
        }
    }

    suspend fun synthesizeToCacheFile(
        userId: Long,
        cleanText: String,
        character: CharacterEntity?,
        emotion: CharacterEmotionEntity?
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val config = db.voiceProviderConfigDao().get(userId)
                ?: VoiceProviderConfigEntity(userId = userId)
            val apiKey = secureKeyStore.getVoiceProviderApiKey(userId)
            if (apiKey.isBlank()) {
                throw IllegalStateException("Cloud Voice Provider не настроен (нет API ключа)")
            }
            val url = normalizeSpeechUrl(config.apiUrl)
                ?: throw IllegalStateException("Некорректный URL Voice Provider")

            val voiceId = character?.voiceId?.takeIf { it.isNotBlank() } ?: config.defaultVoiceId.ifBlank { "alloy" }
            val tuned = computeDynamicVoiceParams(character, emotion)
            val keyHash = sha256("${config.apiUrl}|${config.modelName}|$voiceId|${tuned.rate}|$cleanText")
            val cachedFile = File(cacheDir, "$keyHash.mp3")
            if (cachedFile.exists() && cachedFile.length() > 0L) {
                return@runCatching cachedFile
            }

            val payload = JSONObject()
                .put("model", config.modelName.ifBlank { "tts-1" })
                .put("voice", voiceId)
                .put("input", cleanText.take(2200))
                .put("speed", tuned.rate.coerceIn(0.5f, 2.0f).toDouble())
                .put("response_format", "mp3")

            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    val safeErr = ErrorSanitizer.sanitize(err.take(220), apiKey).take(150)
                    throw IllegalStateException("Cloud TTS (${resp.code}): $safeErr")
                }
                val bytes = resp.body?.bytes() ?: throw IllegalStateException("Пустой ответ от Voice Provider")
                if (bytes.isEmpty()) throw IllegalStateException("Пустые аудиоданные")
                FileOutputStream(cachedFile).use { it.write(bytes) }
                trimCacheIfOversized()
                cachedFile
            }
        }
    }

    fun playAudioFile(file: File, onComplete: () -> Unit, onError: (String) -> Unit) {
        stopMedia()
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopMedia()
                    onComplete()
                }
                setOnErrorListener { _, _, _ ->
                    stopMedia()
                    onError("Ошибка воспроизведения аудио")
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
        }.onFailure {
            stopMedia()
            onError(it.localizedMessage ?: "Не удалось воспроизвести аудио")
        }
    }

    fun stopMedia() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    private fun trimCacheIfOversized() {
        val files = cacheDir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        val maxBytes = 64L * 1024L * 1024L
        var idx = 0
        while (total > maxBytes && idx < files.size - 1) {
            total -= files[idx].length()
            files[idx].delete()
            idx++
        }
    }

    private fun normalizeSpeechUrl(raw: String): String? {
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
        if (path.endsWith("/audio/speech", ignoreCase = true)) return "$base$path"
        val normPath = when {
            (host == "polza.ai" || host.endsWith(".polza.ai")) && (path.isEmpty() || path.equals("/api", true)) ->
                "/api/v1/audio/speech"
            path.isEmpty() -> "/v1/audio/speech"
            path.endsWith("/v1", true) || path.endsWith("/api/v1", true) -> "$path/audio/speech"
            else -> "$path/audio/speech"
        }
        return "$base$normPath"
    }

    private fun sha256(s: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }.take(32)
    }

    companion object {
        val CLOUD_VOICE_PRESETS = listOf(
            CloudVoicePreset("alloy", "Alloy (нейтральный)", "Универсальный сбалансированный тембр"),
            CloudVoicePreset("ash", "Ash (уверенный мужской)", "Выразительный тёплый мужской голос"),
            CloudVoicePreset("ballad", "Ballad (мягкий)", "Спокойный повествовательный голос"),
            CloudVoicePreset("coral", "Coral (яркий женский)", "Живой и эмоциональный женский тембр"),
            CloudVoicePreset("echo", "Echo (глубокий)", "Бархатистый спокойный тембр"),
            CloudVoicePreset("fable", "Fable (сказочный)", "Театральная выразительная подача"),
            CloudVoicePreset("nova", "Nova (энергичный женский)", "Динамичный и чёткий голос"),
            CloudVoicePreset("onyx", "Onyx (низкий)", "Серьёзный низкий голос"),
            CloudVoicePreset("sage", "Sage (мудрый)", "Размеренный интеллигентный тон"),
            CloudVoicePreset("shimmer", "Shimmer (нежный)", "Мягкий мелодичный голос")
        )
    }
}
