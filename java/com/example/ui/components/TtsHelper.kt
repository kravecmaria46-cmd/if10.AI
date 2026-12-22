package com.example.ui.components

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.data.ai.VoiceEngine
import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

data class SystemVoiceInfo(
    val id: String,
    val displayName: String,
    val localeTag: String
)

class TtsController(
    private val tts: TextToSpeech?,
    private val isReadyState: State<Boolean>,
    private val speakingIdState: MutableState<String?>,
    private val voiceErrorState: MutableState<String?>,
    private val voiceEngine: VoiceEngine? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val speakingId: String?
        get() = speakingIdState.value

    val lastError: String?
        get() = voiceErrorState.value

    fun clearError() {
        voiceErrorState.value = null
    }

    fun getAvailableVoices(): List<SystemVoiceInfo> {
        val engine = tts ?: return emptyList()
        if (!isReadyState.value) return emptyList()
        return runCatching {
            engine.voices.orEmpty()
                .filter { !it.isNetworkConnectionRequired }
                .sortedWith(
                    compareBy<Voice>(
                        { if (it.locale.language == "ru") 0 else if (it.locale.language == "en") 1 else 2 },
                        { it.name }
                    )
                )
                .map { v ->
                    SystemVoiceInfo(
                        id = v.name,
                        displayName = "${v.locale.displayLanguage} • ${v.name.takeLast(18)}",
                        localeTag = v.locale.toLanguageTag()
                    )
                }
        }.getOrDefault(emptyList())
    }

    fun toggleSpeak(
        id: String,
        rawText: String,
        character: CharacterEntity? = null,
        emotion: CharacterEmotionEntity? = null,
        userId: Long = 0L
    ) {
        if (speakingIdState.value == id) {
            stop()
            return
        }
        speak(id, rawText, character, emotion, userId)
    }

    fun speak(
        id: String,
        rawText: String,
        character: CharacterEntity? = null,
        emotion: CharacterEmotionEntity? = null,
        userId: Long = 0L
    ) {
        voiceErrorState.value = null
        if (character != null && !character.voiceEnabled) {
            voiceErrorState.value = "Озвучка для ${character.name} отключена"
            return
        }
        val cleaned = stripMarkdownForSpeech(rawText)
        if (cleaned.isEmpty()) return

        if (character?.voiceProviderType == "cloud" && voiceEngine != null && userId > 0L) {
            stop()
            speakingIdState.value = id
            scope.launch {
                val res = voiceEngine.synthesizeToCacheFile(userId, cleaned, character, emotion)
                res.onSuccess { audioFile ->
                    if (speakingIdState.value == id) {
                        voiceEngine.playAudioFile(
                            file = audioFile,
                            onComplete = { if (speakingIdState.value == id) speakingIdState.value = null },
                            onError = { err ->
                                voiceErrorState.value = err
                                speakViaSystemTts(id, cleaned, character, emotion)
                            }
                        )
                    }
                }.onFailure { err ->
                    voiceErrorState.value = err.localizedMessage ?: "Cloud TTS недоступен, включён системный голос"
                    speakViaSystemTts(id, cleaned, character, emotion)
                }
            }
            return
        }

        speakViaSystemTts(id, cleaned, character, emotion)
    }

    private fun speakViaSystemTts(
        id: String,
        cleaned: String,
        character: CharacterEntity?,
        emotion: CharacterEmotionEntity?
    ) {
        val engine = tts ?: run {
            speakingIdState.value = null
            return
        }
        if (!isReadyState.value) {
            speakingIdState.value = null
            return
        }
        val params = voiceEngine?.computeDynamicVoiceParams(character, emotion)
        val pitch = params?.pitch ?: (character?.voicePitch ?: 1.0f)
        val rate = params?.rate ?: (character?.voiceRate ?: 1.0f)

        runCatching {
            engine.setPitch(pitch.coerceIn(0.5f, 1.7f))
            engine.setSpeechRate(rate.coerceIn(0.55f, 1.7f))
            val wantedVoiceId = character?.voiceId?.takeIf { it.isNotBlank() }
            if (wantedVoiceId != null && character.voiceProviderType == "system") {
                val match = engine.voices?.firstOrNull { it.name == wantedVoiceId }
                if (match != null) engine.voice = match
            }
        }

        speakingIdState.value = id
        engine.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    fun stop() {
        voiceEngine?.stopMedia()
        tts?.stop()
        speakingIdState.value = null
    }
}

@Composable
fun rememberTtsController(voiceEngine: VoiceEngine? = null): TtsController {
    val context = LocalContext.current
    val isReady = remember { mutableStateOf(false) }
    val speakingId = remember { mutableStateOf<String?>(null) }
    val voiceError = remember { mutableStateOf<String?>(null) }

    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val ruResult = instance?.setLanguage(Locale("ru", "RU"))
                if (ruResult == TextToSpeech.LANG_MISSING_DATA || ruResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    instance?.language = Locale.getDefault()
                }
                isReady.value = true
            }
        }.apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    speakingId.value = utteranceId
                }

                override fun onDone(utteranceId: String?) {
                    if (speakingId.value == utteranceId) speakingId.value = null
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (speakingId.value == utteranceId) speakingId.value = null
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (speakingId.value == utteranceId) speakingId.value = null
                }
            })
        }
        instance
    }

    DisposableEffect(tts, voiceEngine) {
        onDispose {
            voiceEngine?.stopMedia()
            tts.stop()
            tts.shutdown()
        }
    }

    return remember(tts, voiceEngine) {
        TtsController(tts, isReady, speakingId, voiceError, voiceEngine)
    }
}
