package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AnalyzedArtContext
import com.example.data.ai.CharacterDraft
import com.example.data.ai.ContextInspectionReport
import com.example.data.ai.HybridAiRepository
import com.example.data.ai.If10AssistantGuide
import com.example.data.ai.NarrativeSettings
import com.example.data.ai.ProviderTestResult
import com.example.data.ai.RelationshipEngine
import com.example.data.ai.VoiceEngine
import com.example.data.ai.WorldDraft
import com.example.data.ai.sanitizeLlmOutputText
import com.example.data.local.*
import com.example.data.network.NetworkDiagnosticReport
import com.example.data.network.NetworkMode
import com.example.data.network.NetworkStatusSnapshot
import com.example.data.network.PendingRequestEntry
import com.example.data.network.ProviderHealthInfo
import com.example.data.repository.AuthResult
import com.example.data.repository.CaiRepositoryImportOutcome
import com.example.data.repository.HygRepository
import com.example.data.security.LegacyMigrationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class ChatSessionSummary(
    val character: CharacterEntity,
    val lastMessage: String,
    val lastTimestamp: Long,
    val messageCount: Int
)

enum class ChatLengthMode(val label: String, val maxTokens: Int) {
    SHORT("Короткие", 500),
    MEDIUM("Средние", 1500),
    LONG("Длинные", 2500)
}

@OptIn(ExperimentalCoroutinesApi::class)
class HygViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = HygRepository(
        context = application,
        db = AppDatabase.getInstance(application),
        aiRepository = HybridAiRepository()
    )

    val voiceEngine: VoiceEngine get() = repo.voiceEngine
    val characterDevelopmentRepository get() = repo.characterDevelopmentRepository

    fun observeBranchesForCharacter(characterId: Long): Flow<List<ChatBranchEntity>> =
        _activeUserId.flatMapLatest { uid ->
            if (uid == null) flowOf(emptyList()) else repo.observeBranches(uid, characterId)
        }

    val networkStatus: StateFlow<NetworkStatusSnapshot> = repo.networkStatus
    val networkMode: StateFlow<NetworkMode> = repo.networkMode
    val providerHealthMap: StateFlow<Map<String, ProviderHealthInfo>> = repo.providerHealthMap
    val pendingRequests: StateFlow<List<PendingRequestEntry>> = repo.pendingRequests
    val lastDiagnosticReport: StateFlow<NetworkDiagnosticReport?> = repo.lastDiagnosticReport
    val lastContextInspection: StateFlow<ContextInspectionReport?> = repo.lastContextInspection

    private val _isRunningNetworkCheck = MutableStateFlow(false)
    val isRunningNetworkCheck: StateFlow<Boolean> = _isRunningNetworkCheck.asStateFlow()

    private val _checkingProviderId = MutableStateFlow<Long?>(null)
    val checkingProviderId: StateFlow<Long?> = _checkingProviderId.asStateFlow()

    private val _appLanguage = MutableStateFlow(repo.getAppLanguage())
    val appLanguage: StateFlow<String> = _appLanguage.asStateFlow()

    private val _showOnboarding = MutableStateFlow(repo.getSavedUserId()?.let { !repo.hasSeenOnboarding(it) } ?: false)
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    init {
        viewModelScope.launch {
            repo.initLocalModels()
            repo.refreshLocalAiIndicator()
            repo.getSavedUserId()?.let { uid ->
                when (val migration = repo.migrateLegacyPolzaKeyIfNeeded(uid)) {
                    is LegacyMigrationResult.Failed -> _statusMessage.value = migration.safeMessage
                    is LegacyMigrationResult.Conflict -> _statusMessage.value = migration.safeMessage
                    else -> {}
                }
                repo.ensureIf10AssistantExists(uid, _appLanguage.value)
                _showOnboarding.value = !repo.hasSeenOnboarding(uid)
            }
        }
    }

    private val _activeUserId = MutableStateFlow(repo.getSavedUserId())
    val activeUserId: StateFlow<Long?> = _activeUserId.asStateFlow()

    private val _nsfwEnabled = MutableStateFlow(repo.getSavedUserId()?.let { repo.isNsfwEnabled(it) } ?: false)
    val nsfwEnabled: StateFlow<Boolean> = _nsfwEnabled.asStateFlow()

    private val _autoMemoryEnabled = MutableStateFlow(repo.getSavedUserId()?.let { repo.isAutoMemoryEnabled(it) } ?: true)
    val autoMemoryEnabled: StateFlow<Boolean> = _autoMemoryEnabled.asStateFlow()

    private val _memoryContextLimit = MutableStateFlow(repo.getSavedUserId()?.let { repo.getMemoryContextLimit(it) } ?: 8)
    val memoryContextLimit: StateFlow<Int> = _memoryContextLimit.asStateFlow()

    private val _emotionEngineEnabled = MutableStateFlow(repo.getSavedUserId()?.let { repo.isEmotionEngineEnabled(it) } ?: true)
    val emotionEngineEnabled: StateFlow<Boolean> = _emotionEngineEnabled.asStateFlow()

    private val _globalNarrativeSettings = MutableStateFlow(
        repo.getSavedUserId()?.let { repo.getGlobalNarrativeSettings(it) } ?: NarrativeSettings.DEFAULT
    )
    val globalNarrativeSettings: StateFlow<NarrativeSettings> = _globalNarrativeSettings.asStateFlow()

    private val _activeChatNarrativeOverride = MutableStateFlow<NarrativeSettings?>(null)
    val activeChatNarrativeOverride: StateFlow<NarrativeSettings?> = _activeChatNarrativeOverride.asStateFlow()

    val effectiveChatNarrativeSettings: StateFlow<NarrativeSettings> =
        combine(_activeChatNarrativeOverride, _globalNarrativeSettings) { overrideSettings, globalSettings ->
            overrideSettings ?: globalSettings
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NarrativeSettings.DEFAULT)

    private val _showCover = MutableStateFlow(repo.getSavedUserId() == null)
    val showCover: StateFlow<Boolean> = _showCover.asStateFlow()

    private val _appThemeConfig = MutableStateFlow(repo.getAppThemeConfig())
    val appThemeConfig: StateFlow<com.example.ui.theme.AppThemeConfig> = _appThemeConfig.asStateFlow()

    fun setAppLanguage(lang: String) {
        val clean = if (lang == "en") "en" else "ru"
        repo.setAppLanguage(clean)
        _appLanguage.value = clean
        val uid = _activeUserId.value
        if (uid != null) {
            viewModelScope.launch {
                repo.syncIf10GuideLanguage(uid, clean)
            }
        }
    }

    fun completeOnboarding() {
        _showOnboarding.value = false
        val uid = _activeUserId.value ?: return
        repo.setOnboardingSeen(uid, true)
    }

    fun openOnboarding() {
        _showOnboarding.value = true
    }

    fun openIf10GuideChat(onReady: (Long) -> Unit) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            val guideId = repo.ensureIf10AssistantExists(uid, _appLanguage.value)
            openChat(guideId)
            onReady(guideId)
        }
    }

    fun updateAppThemeConfig(config: com.example.ui.theme.AppThemeConfig) {
        repo.saveAppThemeConfig(config)
        _appThemeConfig.value = config
    }

    fun applyThemePreset(presetId: String) {
        val preset = com.example.ui.theme.THEME_PRESETS.firstOrNull { it.id == presetId } ?: return
        val current = _appThemeConfig.value
        val newConfig = current.copy(
            presetId = preset.id,
            primaryColorHex = preset.primaryHex,
            secondaryColorHex = preset.secondaryHex,
            backgroundColorHex = preset.bgHex
        )
        updateAppThemeConfig(newConfig)
    }

    fun resetAppThemeConfig() {
        updateAppThemeConfig(com.example.ui.theme.AppThemeConfig())
    }

    val currentUser: StateFlow<UserEntity?> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else repo.observeUser(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val characters: StateFlow<List<CharacterEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeCharacters(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val worlds: StateFlow<List<WorldEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeWorlds(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCharacterRelationships: StateFlow<List<CharacterRelationshipEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeAllCharacterRelationships(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personas: StateFlow<List<PersonaEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observePersonas(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeMemories(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val loreEntries: StateFlow<List<LoreEntryEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeLore(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rooms: StateFlow<List<RoomEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeRooms(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val allUserChats: StateFlow<List<ChatHistoryEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeAllChatsForUser(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chatSessions: StateFlow<List<ChatSessionSummary>> = combine(allUserChats, characters) { chats, chars ->
        val charMap = chars.associateBy { it.id }
        chats.groupBy { it.characterId }
            .mapNotNull { (cid, list) ->
                val ch = charMap[cid] ?: return@mapNotNull null
                val latest = list.maxByOrNull { it.timestamp } ?: return@mapNotNull null
                ChatSessionSummary(
                    character = ch,
                    lastMessage = sanitizeLlmOutputText(latest.userMessage.ifBlank { latest.botResponse }),
                    lastTimestamp = latest.timestamp,
                    messageCount = list.sumOf {
                        (if (it.userMessage.isNotBlank()) 1 else 0) + (if (it.botResponse.isNotBlank()) 1 else 0)
                    }
                )
            }
            .sortedByDescending { it.lastTimestamp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allLoreLinks: StateFlow<List<LoreLinkEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeAllLoreLinks(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val triggers: StateFlow<List<ChatTriggerEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeTriggers(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active Chat
    private val _activeChatCharacterId = MutableStateFlow<Long?>(null)
    val activeChatCharacterId: StateFlow<Long?> = _activeChatCharacterId.asStateFlow()

    private val _activeBranchId = MutableStateFlow(0L)
    val activeBranchId: StateFlow<Long> = _activeBranchId.asStateFlow()

    val activeChatCharacter: StateFlow<CharacterEntity?> = combine(_activeChatCharacterId, characters) { cid, list ->
        list.find { it.id == cid }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeChatBranches: StateFlow<List<ChatBranchEntity>> = combine(_activeUserId, _activeChatCharacterId) { uid, cid ->
        uid to cid
    }.flatMapLatest { (uid, cid) ->
        if (uid == null || cid == null) flowOf(emptyList()) else repo.observeBranches(uid, cid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeChatHistory: StateFlow<List<ChatHistoryEntity>> = combine(
        _activeUserId,
        _activeChatCharacterId,
        _activeBranchId
    ) { uid, cid, bid -> Triple(uid, cid, bid) }.flatMapLatest { (uid, cid, bid) ->
        if (uid == null || cid == null) flowOf(emptyList()) else repo.observeChatHistory(uid, cid, bid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeChatResponseVersions: StateFlow<Map<Long, List<ResponseVersionEntity>>> = combine(
        _activeUserId,
        _activeChatCharacterId,
        _activeBranchId
    ) { uid, cid, bid -> Triple(uid, cid, bid) }.flatMapLatest { (uid, cid, bid) ->
        if (uid == null || cid == null) flowOf(emptyMap())
        else repo.observeResponseVersions(uid, cid, bid).map { list -> list.groupBy { it.entryId } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val activeChatArchives: StateFlow<List<SavedChatArchiveEntity>> = combine(_activeUserId, _activeChatCharacterId) { uid, cid ->
        uid to cid
    }.flatMapLatest { (uid, cid) ->
        if (uid == null || cid == null) flowOf(emptyList()) else repo.observeSavedArchives(uid, cid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeChatPersonaId = MutableStateFlow<Long?>(null)
    val activeChatPersonaId: StateFlow<Long?> = _activeChatPersonaId.asStateFlow()

    private val _chatTemperature = MutableStateFlow(0.8f)
    val chatTemperature: StateFlow<Float> = _chatTemperature.asStateFlow()

    private val _chatMode = MutableStateFlow("all")
    val chatMode: StateFlow<String> = _chatMode.asStateFlow()

    private val _chatLength = MutableStateFlow(ChatLengthMode.MEDIUM)
    val chatLength: StateFlow<ChatLengthMode> = _chatLength.asStateFlow()

    private val _isSendingChat = MutableStateFlow(false)
    val isSendingChat: StateFlow<Boolean> = _isSendingChat.asStateFlow()

    private val _streamingBotText = MutableStateFlow<String?>(null)
    val streamingBotText: StateFlow<String?> = _streamingBotText.asStateFlow()

    private val _lastRecalledMemories = MutableStateFlow<List<MemoryEntity>>(emptyList())
    val lastRecalledMemories: StateFlow<List<MemoryEntity>> = _lastRecalledMemories.asStateFlow()

    val allEmotions: StateFlow<List<CharacterEmotionEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeAllEmotions(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeChatEmotion: StateFlow<CharacterEmotionEntity?> = combine(
        _activeUserId,
        _activeChatCharacterId
    ) { uid, cid -> uid to cid }.flatMapLatest { (uid, cid) ->
        if (uid == null || cid == null) flowOf(null) else repo.observeCharacterEmotion(uid, cid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val llmProviders: StateFlow<List<LlmProviderEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeProviders(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val llmTaskRoutes: StateFlow<List<LlmTaskRouteEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeTaskRoutes(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val llmUsageLogs: StateFlow<List<LlmUsageLogEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeUsageLogs(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _testingConnection = MutableStateFlow(false)
    val testingConnection: StateFlow<Boolean> = _testingConnection.asStateFlow()

    private val _lastConnectionTestResult = MutableStateFlow<ProviderTestResult?>(null)
    val lastConnectionTestResult: StateFlow<ProviderTestResult?> = _lastConnectionTestResult.asStateFlow()

    // Active Room
    private val _activeRoomId = MutableStateFlow<Long?>(null)
    val activeRoomId: StateFlow<Long?> = _activeRoomId.asStateFlow()

    val activeRoom: StateFlow<RoomEntity?> = combine(_activeRoomId, rooms) { rid, list ->
        list.find { it.id == rid }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeRoomCharacters: StateFlow<List<CharacterEntity>> = combine(_activeUserId, _activeRoomId) { uid, rid ->
        uid to rid
    }.flatMapLatest { (uid, rid) ->
        if (uid == null || rid == null) flowOf(emptyList()) else repo.observeRoomCharacters(uid, rid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeRoomMessages: StateFlow<List<RoomChatMessageEntity>> = combine(_activeUserId, _activeRoomId) { uid, rid ->
        uid to rid
    }.flatMapLatest { (uid, rid) ->
        if (uid == null || rid == null) flowOf(emptyList()) else repo.observeRoomMessages(uid, rid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeRoomMemories: StateFlow<List<MemoryEntity>> = combine(memories, _activeRoomId) { all, rid ->
        if (rid == null) emptyList() else all.filter { it.roomId == rid }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isSendingRoomChat = MutableStateFlow(false)
    val isSendingRoomChat: StateFlow<Boolean> = _isSendingRoomChat.asStateFlow()

    private val _isRoomAutoMode = MutableStateFlow(false)
    val isRoomAutoMode: StateFlow<Boolean> = _isRoomAutoMode.asStateFlow()
    private var roomAutoJob: Job? = null
    private var chatGenerationJob: Job? = null

    // Relationships & Autonomous Goals observed for currently selected character
    private val _selectedCharacterIdForRel = MutableStateFlow<Long?>(null)
    val characterRelationships: StateFlow<List<CharacterRelationshipEntity>> = combine(_activeUserId, _selectedCharacterIdForRel) { uid, cid ->
        uid to cid
    }.flatMapLatest { (uid, cid) ->
        if (uid == null || cid == null) flowOf(emptyList()) else repo.observeCharacterRelationships(uid, cid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val characterGoals: StateFlow<List<CharacterGoalEntity>> = combine(_activeUserId, _selectedCharacterIdForRel) { uid, cid ->
        uid to cid
    }.flatMapLatest { (uid, cid) ->
        if (uid == null || cid == null) flowOf(emptyList()) else repo.observeCharacterGoals(uid, cid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Per-chat theme & Home customization
    val activeChatTheme: StateFlow<ChatThemeEntity?> = combine(_activeUserId, _activeChatCharacterId) { uid, cid ->
        uid to cid
    }.flatMapLatest { (uid, cid) ->
        if (uid == null || cid == null) flowOf(null) else repo.observeChatTheme(uid, "character", cid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeRoomTheme: StateFlow<ChatThemeEntity?> = combine(_activeUserId, _activeRoomId) { uid, rid ->
        uid to rid
    }.flatMapLatest { (uid, rid) ->
        if (uid == null || rid == null) flowOf(null) else repo.observeChatTheme(uid, "room", rid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val homeCustomization: StateFlow<HomeCustomizationEntity?> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else repo.observeHomeCustomization(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Local Models, Art Engine & Voice Provider
    val localModels: StateFlow<List<LocalModelEntity>> = repo.observeLocalModels()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadStates: StateFlow<Map<String, DownloadProgressState>> = repo.localDownloadStates

    private val _preferLocalLlm = MutableStateFlow(repo.isPreferLocalLlm())
    val preferLocalLlm: StateFlow<Boolean> = _preferLocalLlm.asStateFlow()

    val loadedLlamaModelId: StateFlow<String?> = repo.loadedLlamaModelId
    val loadedSdModelId: StateFlow<String?> = repo.loadedSdModelId
    val sdProgressText: StateFlow<String?> = repo.sdProgressText

    private val _testingLocalModelId = MutableStateFlow<String?>(null)
    val testingLocalModelId: StateFlow<String?> = _testingLocalModelId.asStateFlow()

    private val _localModelTestResult = MutableStateFlow<String?>(null)
    val localModelTestResult: StateFlow<String?> = _localModelTestResult.asStateFlow()

    private val _deviceInfo = MutableStateFlow(repo.inspectDevice())
    val deviceInfo: StateFlow<DeviceHardwareInfo> = _deviceInfo.asStateFlow()

    val artGenerations: StateFlow<List<ArtGenerationEntity>> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else repo.observeArtGenerations(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val imageProviderConfig: StateFlow<ImageProviderConfigEntity?> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else repo.observeImageProviderConfig(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val voiceProviderConfig: StateFlow<VoiceProviderConfigEntity?> = _activeUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else repo.observeVoiceProviderConfig(uid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _isGeneratingArt = MutableStateFlow(false)
    val isGeneratingArt: StateFlow<Boolean> = _isGeneratingArt.asStateFlow()

    private val _lastGeneratedArt = MutableStateFlow<ArtGenerationEntity?>(null)
    val lastGeneratedArt: StateFlow<ArtGenerationEntity?> = _lastGeneratedArt.asStateFlow()

    private val _artError = MutableStateFlow<String?>(null)
    val artError: StateFlow<String?> = _artError.asStateFlow()

    private val _testingImageProvider = MutableStateFlow(false)
    val testingImageProvider: StateFlow<Boolean> = _testingImageProvider.asStateFlow()

    private val _imageTestResult = MutableStateFlow<ProviderTestResult?>(null)
    val imageTestResult: StateFlow<ProviderTestResult?> = _imageTestResult.asStateFlow()

    private val _testingVoiceProvider = MutableStateFlow(false)
    val testingVoiceProvider: StateFlow<Boolean> = _testingVoiceProvider.asStateFlow()

    private val _voiceTestResult = MutableStateFlow<ProviderTestResult?>(null)
    val voiceTestResult: StateFlow<ProviderTestResult?> = _voiceTestResult.asStateFlow()

    // Generation & feedback state
    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isImportingCai = MutableStateFlow(false)
    val isImportingCai: StateFlow<Boolean> = _isImportingCai.asStateFlow()

    private val _caiImportError = MutableStateFlow<String?>(null)
    val caiImportError: StateFlow<String?> = _caiImportError.asStateFlow()

    private val _caiWebFallbackUrl = MutableStateFlow<String?>(null)
    val caiWebFallbackUrl: StateFlow<String?> = _caiWebFallbackUrl.asStateFlow()

    val keyVersion: StateFlow<Long> = repo.keyVersion

    val isUsingSampleAi: StateFlow<Boolean> = combine(currentUser, llmProviders, localModels, keyVersion) { user, providers, locals, _ ->
        val uid = user?.id
        val hasProviderKey = uid != null && providers.any {
            repo.hasStoredProviderKey(uid, it.id) || com.example.data.ai.LlmRouter.isLocalKeylessUrl(it.apiUrl)
        }
        val hasInstalledLocalText = locals.any { it.category == "text" && it.status == "installed" }
        !hasProviderKey && !hasInstalledLocalText
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    fun dismissCover() {
        _showCover.value = false
    }

    fun reopenCover() {
        _showCover.value = true
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearAuthError() {
        _authError.value = null
    }

    // ============================================
    // AUTH
    // ============================================
    fun login(username: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _authError.value = null
            when (val res = repo.login(username)) {
                is AuthResult.Success -> {
                    _activeUserId.value = res.user.id
                    _nsfwEnabled.value = repo.isNsfwEnabled(res.user.id)
                    _autoMemoryEnabled.value = repo.isAutoMemoryEnabled(res.user.id)
                    _memoryContextLimit.value = repo.getMemoryContextLimit(res.user.id)
                    _emotionEngineEnabled.value = repo.isEmotionEngineEnabled(res.user.id)
                    _globalNarrativeSettings.value = repo.getGlobalNarrativeSettings(res.user.id)
                    _activeChatNarrativeOverride.value = null
                    _showCover.value = false
                    _showOnboarding.value = !repo.hasSeenOnboarding(res.user.id)
                    _statusMessage.value = repo.consumeLastKeyMigrationWarning() ?: if (_appLanguage.value == "en") {
                        "Welcome to IF 10, ${res.user.displayName}!"
                    } else {
                        "Добро пожаловать в IF10, ${res.user.displayName}!"
                    }
                    onSuccess()
                }
                is AuthResult.Error -> _authError.value = res.message
            }
        }
    }

    fun logout() {
        cancelChatGeneration()
        stopRoomAutoMode()
        repo.logout()
        _activeUserId.value = null
        _nsfwEnabled.value = false
        _autoMemoryEnabled.value = true
        _memoryContextLimit.value = 8
        _emotionEngineEnabled.value = true
        _globalNarrativeSettings.value = NarrativeSettings.DEFAULT
        _activeChatNarrativeOverride.value = null
        _lastRecalledMemories.value = emptyList()
        _streamingBotText.value = null
        _showOnboarding.value = false
        if (_chatMode.value == "nsfw") _chatMode.value = "all"
        _activeChatCharacterId.value = null
        _activeRoomId.value = null
        _showCover.value = true
    }

    fun deleteAccount(confirmUsername: String, onDeleted: () -> Unit) {
        val user = currentUser.value ?: return
        if (confirmUsername.trim() != user.username) {
            _statusMessage.value = if (_appLanguage.value == "en") "Username does not match" else "Имя пользователя не совпадает"
            return
        }
        cancelChatGeneration()
        stopRoomAutoMode()
        viewModelScope.launch {
            repo.deleteAccount(user.id)
            _activeUserId.value = null
            _nsfwEnabled.value = false
            _autoMemoryEnabled.value = true
            _memoryContextLimit.value = 8
            _emotionEngineEnabled.value = true
            _globalNarrativeSettings.value = NarrativeSettings.DEFAULT
            _activeChatNarrativeOverride.value = null
            _lastRecalledMemories.value = emptyList()
            _streamingBotText.value = null
            _showOnboarding.value = false
            if (_chatMode.value == "nsfw") _chatMode.value = "all"
            _activeChatCharacterId.value = null
            _activeRoomId.value = null
            _showCover.value = true
            _statusMessage.value = if (_appLanguage.value == "en") "Account and local data deleted" else "Аккаунт и все локальные данные удалены"
            onDeleted()
        }
    }

    // ============================================
    // PROFILE & API KEYS
    // ============================================
    fun updateProfile(displayName: String, bio: String, avatar: String?) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.updateProfile(uid, displayName, bio, avatar)
            _statusMessage.value = "Профиль сохранён"
        }
    }

    fun updateApiKeys(polzaKey: String, polzaModel: String) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            try {
                repo.updateApiKeys(uid, polzaKey, polzaModel)
                _statusMessage.value = "API ключи сохранены"
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Не удалось сохранить API-ключ: проверьте защиту хранилища"
            }
        }
    }

    fun setNsfwEnabled(enabled: Boolean) {
        val uid = _activeUserId.value ?: return
        repo.setNsfwEnabled(uid, enabled)
        _nsfwEnabled.value = enabled
        if (!enabled && _chatMode.value == "nsfw") {
            _chatMode.value = "all"
        }
        _statusMessage.value = if (enabled) {
            "Режим 18+ (NSFW) включён"
        } else {
            "Режим 18+ (NSFW) отключён (PG-13)"
        }
    }

    suspend fun importLocalImage(uri: Uri): String? = repo.copyImageToLocalStorage(uri)

    // ============================================
    // CHARACTERS & RELATIONSHIPS
    // ============================================
    fun saveCharacter(
        existingId: Long,
        name: String,
        role: String,
        description: String,
        personality: String,
        temperament: String = "",
        backstory: String,
        appearance: String,
        voice: String = "",
        speechStyle: String = "",
        goals: String = "",
        fearsAndSecrets: String = "",
        userRelation: String = "",
        greeting: String,
        keyTraits: String,
        avatar: String,
        worldId: Long?,
        roomId: Long?,
        isPublic: Boolean,
        autonomousEnabled: Boolean = true,
        faceHairEyes: String? = null,
        bodyBuild: String? = null,
        distinguishingFeatures: String? = null,
        baseOutfit: String? = null,
        referenceImagesJson: String? = null,
        voiceEnabled: Boolean? = null,
        voiceProviderType: String? = null,
        voiceId: String? = null,
        voiceName: String? = null,
        voicePitch: Float? = null,
        voiceRate: Float? = null,
        voiceIntonation: String? = null,
        voiceEmotionalColoring: Float? = null,
        onSaved: () -> Unit
    ) {
        val uid = _activeUserId.value ?: return
        if (name.isBlank()) {
            _statusMessage.value = "Введите имя персонажа"
            return
        }
        viewModelScope.launch {
            val prev = if (existingId != 0L) repo.getCharacter(existingId, uid) else null
            val entity = CharacterEntity(
                id = existingId,
                userId = uid,
                name = name.trim(),
                role = role.trim().ifBlank { null },
                description = description.trim().ifBlank { null },
                personality = personality.trim().ifBlank { null },
                temperament = temperament.trim().ifBlank { null },
                backstory = backstory.trim().ifBlank { null },
                appearance = appearance.trim().ifBlank { null },
                voice = voice.trim().ifBlank { null },
                speechStyle = speechStyle.trim().ifBlank { null },
                goals = goals.trim().ifBlank { null },
                fearsAndSecrets = fearsAndSecrets.trim().ifBlank { null },
                userRelation = userRelation.trim().ifBlank { null },
                greeting = greeting.trim().ifBlank { null },
                keyTraits = keyTraits.trim().ifBlank { null },
                avatar = avatar.trim().ifBlank { null },
                worldId = worldId,
                roomId = roomId,
                isPublic = isPublic,
                autonomousEnabled = autonomousEnabled,
                faceHairEyes = faceHairEyes?.trim()?.ifBlank { null } ?: if (faceHairEyes == null) prev?.faceHairEyes else null,
                bodyBuild = bodyBuild?.trim()?.ifBlank { null } ?: if (bodyBuild == null) prev?.bodyBuild else null,
                distinguishingFeatures = distinguishingFeatures?.trim()?.ifBlank { null } ?: if (distinguishingFeatures == null) prev?.distinguishingFeatures else null,
                baseOutfit = baseOutfit?.trim()?.ifBlank { null } ?: if (baseOutfit == null) prev?.baseOutfit else null,
                referenceImagesJson = referenceImagesJson ?: prev?.referenceImagesJson ?: "[]",
                voiceEnabled = voiceEnabled ?: prev?.voiceEnabled ?: true,
                voiceProviderType = voiceProviderType ?: prev?.voiceProviderType ?: "system",
                voiceId = voiceId ?: prev?.voiceId ?: "",
                voiceName = voiceName ?: prev?.voiceName ?: "Системный голос",
                voicePitch = (voicePitch ?: prev?.voicePitch ?: 1.0f).coerceIn(0.6f, 1.5f),
                voiceRate = (voiceRate ?: prev?.voiceRate ?: 1.0f).coerceIn(0.65f, 1.55f),
                voiceIntonation = voiceIntonation ?: prev?.voiceIntonation ?: "natural",
                voiceEmotionalColoring = (voiceEmotionalColoring ?: prev?.voiceEmotionalColoring ?: 0.7f).coerceIn(0f, 1f),
                createdAt = prev?.createdAt ?: System.currentTimeMillis()
            )
            repo.saveCharacter(entity)
            _statusMessage.value = if (existingId == 0L) "Персонаж «${entity.name}» создан" else "Персонаж обновлён"
            onSaved()
        }
    }

    fun updateCharacterGoal(characterId: Long, goals: String) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.updateCharacterGoal(uid, characterId, goals)
            _statusMessage.value = "Цель персонажа обновлена"
        }
    }

    fun setEmotionEngineEnabled(enabled: Boolean) {
        val uid = _activeUserId.value ?: return
        repo.setEmotionEngineEnabled(uid, enabled)
        _emotionEngineEnabled.value = enabled
        _statusMessage.value = if (enabled) "Эмоциональный движок включён" else "Эмоциональный движок отключён"
    }

    fun updateCharacterEmotion(emotion: CharacterEmotionEntity) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.saveEmotion(emotion.copy(userId = uid))
        }
    }

    fun resetCharacterEmotion(characterId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.resetEmotion(uid, characterId)
            _statusMessage.value = "Эмоции персонажа сброшены"
        }
    }

    fun deleteCharacter(id: Long) {
        val uid = _activeUserId.value ?: return
        val target = characters.value.firstOrNull { it.id == id }
        if (If10AssistantGuide.isSystemIf10Guide(target)) {
            _statusMessage.value = if (_appLanguage.value == "en") {
                "The built-in IF 10 Guide cannot be deleted"
            } else {
                "Встроенного Помощника IF 10 нельзя удалить"
            }
            return
        }
        viewModelScope.launch {
            repo.deleteCharacter(id, uid)
            if (_activeChatCharacterId.value == id) _activeChatCharacterId.value = null
            _statusMessage.value = if (_appLanguage.value == "en") "Character deleted" else "Персонаж удалён"
        }
    }

    fun generateCharacterDraft(prompt: String, fastMode: Boolean = true, onResult: (CharacterDraft) -> Unit) {
        val uid = _activeUserId.value ?: return
        if (prompt.isBlank()) {
            _statusMessage.value = "Введите описание для генерации"
            return
        }
        viewModelScope.launch {
            _isGenerating.value = true
            try {
                val draft = repo.generateCharacterDraft(uid, prompt, fastMode)
                onResult(draft)
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка генерации: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun clearCaiImportState() {
        _caiImportError.value = null
        _caiWebFallbackUrl.value = null
    }

    fun openCaiWebFallback(rawInput: String) {
        val linkInfo = CaiImporter.extractCaiLinkInfo(rawInput)
        if (linkInfo == null) {
            _caiImportError.value = "Укажите ссылку character.ai или c.ai"
            return
        }
        _caiImportError.value = null
        _caiWebFallbackUrl.value = linkInfo.normalizedUrl
    }

    fun dismissCaiWebFallback() {
        _caiWebFallbackUrl.value = null
    }

    fun importCaiCharacter(rawInput: String, onImported: (Long) -> Unit = {}) {
        val uid = _activeUserId.value ?: return
        if (_isImportingCai.value) return

        if (CaiImporter.isCaiUrl(rawInput)) {
            viewModelScope.launch {
                _isImportingCai.value = true
                _caiImportError.value = null
                try {
                    when (val outcome = repo.importCaiFromLink(uid, rawInput)) {
                        is CaiRepositoryImportOutcome.Imported -> {
                            _caiWebFallbackUrl.value = null
                            _caiImportError.value = null
                            _statusMessage.value = if (outcome.enrichedByAi) {
                                "Импортирован персонаж «${outcome.name}» (дополнен ИИ)"
                            } else {
                                "Импортирован персонаж «${outcome.name}»"
                            }
                            onImported(outcome.characterId)
                        }
                        is CaiRepositoryImportOutcome.NeedsBrowser -> {
                            _caiImportError.value = outcome.reason
                            _caiWebFallbackUrl.value = outcome.url
                        }
                        is CaiRepositoryImportOutcome.Error -> {
                            _caiImportError.value = outcome.message
                        }
                    }
                } catch (e: Exception) {
                    _caiImportError.value = e.localizedMessage ?: "Ошибка импорта по ссылке"
                } finally {
                    _isImportingCai.value = false
                }
            }
            return
        }

        val card = CaiImporter.parse(rawInput)
        if (card == null) {
            _caiImportError.value = "Не удалось распознать JSON, ссылку или текст Character.AI"
            _statusMessage.value = "Не удалось распознать JSON, ссылку или текст Character.AI"
            return
        }
        viewModelScope.launch {
            _isImportingCai.value = true
            _caiImportError.value = null
            try {
                val (id, _) = repo.saveImportedCard(uid, card, enrichIfSparse = false)
                _statusMessage.value = "Импортирован персонаж «${card.name}»"
                onImported(id)
            } catch (e: Exception) {
                _caiImportError.value = e.localizedMessage ?: "Ошибка сохранения карточки"
            } finally {
                _isImportingCai.value = false
            }
        }
    }

    fun importCaiFromWebView(pageUrl: String, jsonPayload: String, onImported: (Long) -> Unit = {}) {
        val uid = _activeUserId.value ?: return
        if (_isImportingCai.value) return
        viewModelScope.launch {
            _isImportingCai.value = true
            _caiImportError.value = null
            try {
                when (val outcome = repo.importCaiWebViewResult(uid, pageUrl, jsonPayload)) {
                    is CaiRepositoryImportOutcome.Imported -> {
                        _caiWebFallbackUrl.value = null
                        _caiImportError.value = null
                        _statusMessage.value = if (outcome.enrichedByAi) {
                            "Импортирован персонаж «${outcome.name}» (дополнен ИИ)"
                        } else {
                            "Импортирован персонаж «${outcome.name}»"
                        }
                        onImported(outcome.characterId)
                    }
                    is CaiRepositoryImportOutcome.NeedsBrowser -> {
                        _caiImportError.value = outcome.reason
                    }
                    is CaiRepositoryImportOutcome.Error -> {
                        _caiImportError.value = outcome.message
                        _statusMessage.value = outcome.message
                    }
                }
            } catch (e: Exception) {
                _caiImportError.value = e.localizedMessage ?: "Ошибка чтения страницы"
            } finally {
                _isImportingCai.value = false
            }
        }
    }

    fun selectCharacterForRelationships(characterId: Long) {
        _selectedCharacterIdForRel.value = characterId
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.ensureCharacterGoalsSeeded(uid, characterId)
        }
    }

    fun addCharacterRelationship(
        characterId: Long,
        relatedCharacterId: Long,
        type: String,
        description: String,
        strength: Int
    ) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.addCharacterRelationship(
                RelationshipEngine.createBaseline(
                    userId = uid,
                    characterId = characterId,
                    targetType = RelationshipEngine.TARGET_CHARACTER,
                    relatedCharacterId = relatedCharacterId,
                    targetPersonaId = null,
                    relationshipType = type,
                    description = description.trim().ifBlank { null },
                    strength = strength,
                    isManualOverride = true
                )
            )
            _statusMessage.value = "Связь добавлена"
        }
    }

    fun addPersonaRelationship(
        characterId: Long,
        personaId: Long?,
        type: String,
        description: String,
        strength: Int
    ) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.addCharacterRelationship(
                RelationshipEngine.createBaseline(
                    userId = uid,
                    characterId = characterId,
                    targetType = RelationshipEngine.TARGET_PERSONA,
                    relatedCharacterId = 0L,
                    targetPersonaId = personaId,
                    relationshipType = type,
                    description = description.trim().ifBlank { null },
                    strength = strength,
                    isManualOverride = true
                )
            )
            _statusMessage.value = "Отношение к персоне сохранено"
        }
    }

    fun toggleRelationshipManualLock(rel: CharacterRelationshipEntity) {
        viewModelScope.launch {
            repo.updateCharacterRelationshipManual(
                rel.copy(isManualOverride = !rel.isManualOverride)
            )
            _statusMessage.value = if (!rel.isManualOverride) {
                "Включён ручной приоритет отношения"
            } else {
                "Включено динамическое развитие отношения"
            }
        }
    }

    fun deleteCharacterRelationship(id: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch { repo.deleteCharacterRelationship(id, uid) }
    }

    fun toggleGoalPause(goalId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.toggleGoalPause(goalId, uid)
            _statusMessage.value = if (_appLanguage.value == "en") "Goal status updated" else "Статус цели обновлён"
        }
    }

    fun adjustGoalPriority(goalId: Long, delta: Int) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.adjustGoalPriority(goalId, uid, delta)
            _statusMessage.value = if (_appLanguage.value == "en") "Goal priority updated" else "Приоритет цели обновлён"
        }
    }

    fun abandonGoal(goalId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.abandonGoal(goalId, uid)
            _statusMessage.value = if (_appLanguage.value == "en") "Goal marked as abandoned (history kept)" else "Цель отменена (история сохранена)"
        }
    }

    fun deleteGoal(goalId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.deleteGoal(goalId, uid)
        }
    }

    // ============================================
    // WORLDS (3 NARRATIVE MODES)
    // ============================================
    fun saveWorld(
        existingId: Long,
        name: String,
        worldMode: String,
        genre: String,
        description: String,
        setting: String,
        rules: String,
        storyPremise: String,
        milestonesJson: String,
        geography: String = "",
        worldHistory: String = "",
        organizations: String = "",
        npcsSummary: String = "",
        playerConsequences: String = "",
        avatar: String,
        isPublic: Boolean,
        onSaved: () -> Unit
    ) {
        val uid = _activeUserId.value ?: return
        if (name.isBlank()) {
            _statusMessage.value = "Введите название мира"
            return
        }
        viewModelScope.launch {
            repo.saveWorld(
                WorldEntity(
                    id = existingId,
                    userId = uid,
                    name = name.trim(),
                    worldMode = WorldMode.fromId(worldMode).id,
                    genre = genre.trim().ifBlank { null },
                    description = description.trim().ifBlank { null },
                    setting = setting.trim().ifBlank { null },
                    rules = rules.trim().ifBlank { null },
                    storyPremise = storyPremise.trim().ifBlank { null },
                    milestonesJson = milestonesJson.ifBlank { "[]" },
                    geography = geography.trim().ifBlank { null },
                    worldHistory = worldHistory.trim().ifBlank { null },
                    organizations = organizations.trim().ifBlank { null },
                    npcsSummary = npcsSummary.trim().ifBlank { null },
                    playerConsequences = playerConsequences.trim().ifBlank { null },
                    avatar = avatar.trim().ifBlank { null },
                    isPublic = isPublic
                )
            )
            _statusMessage.value = if (existingId == 0L) "Мир создан" else "Мир обновлён"
            onSaved()
        }
    }

    fun recordWorldConsequence(worldId: Long, consequenceText: String) {
        val uid = _activeUserId.value ?: return
        if (consequenceText.isBlank()) return
        viewModelScope.launch {
            repo.recordWorldConsequence(uid, worldId, consequenceText)
            _statusMessage.value = "Последствие зафиксировано в истории мира"
        }
    }

    fun deleteWorld(id: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.deleteWorld(id, uid)
            _statusMessage.value = "Мир удалён"
        }
    }

    fun assignCharacterToWorld(characterId: Long, worldId: Long?) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.assignCharacterToWorld(uid, characterId, worldId)
            _statusMessage.value = if (worldId != null) "Персонаж добавлен в мир" else "Персонаж отвязан от мира"
        }
    }

    fun toggleWorldMilestone(worldId: Long, index: Int) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch { repo.toggleWorldMilestone(uid, worldId, index) }
    }

    fun addWorldMilestone(worldId: Long, title: String, description: String) {
        val uid = _activeUserId.value ?: return
        if (title.isBlank()) return
        viewModelScope.launch {
            repo.addWorldMilestone(uid, worldId, WorldMilestone(title = title.trim(), description = description.trim()))
            _statusMessage.value = "Веха добавлена"
        }
    }

    fun generateWorldDraft(prompt: String, worldMode: String = WorldMode.SANDBOX.id, onResult: (WorldDraft) -> Unit) {
        val uid = _activeUserId.value ?: return
        if (prompt.isBlank()) {
            _statusMessage.value = "Введите описание мира"
            return
        }
        viewModelScope.launch {
            _isGenerating.value = true
            try {
                val draft = repo.generateWorldDraft(uid, prompt, worldMode)
                onResult(draft)
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка генерации: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                _isGenerating.value = false
            }
        }
    }

    // ============================================
    // PERSONAS
    // ============================================
    fun savePersona(
        existingId: Long,
        name: String,
        age: Int?,
        appearance: String,
        personality: String,
        backstory: String,
        skills: String,
        goal: String,
        avatar: String,
        onSaved: () -> Unit
    ) {
        val uid = _activeUserId.value ?: return
        if (name.isBlank()) {
            _statusMessage.value = "Введите имя персоны"
            return
        }
        viewModelScope.launch {
            val currentExisting = if (existingId != 0L) repo.getPersona(existingId, uid) else null
            repo.savePersona(
                PersonaEntity(
                    id = existingId,
                    userId = uid,
                    name = name.trim(),
                    age = age,
                    appearance = appearance.trim().ifBlank { null },
                    personality = personality.trim().ifBlank { null },
                    backstory = backstory.trim().ifBlank { null },
                    skills = skills.trim().ifBlank { null },
                    goal = goal.trim().ifBlank { null },
                    avatar = avatar.trim().ifBlank { null },
                    isActive = currentExisting?.isActive ?: false
                )
            )
            _statusMessage.value = if (existingId == 0L) "Персона создана" else "Персона обновлена"
            onSaved()
        }
    }

    fun activatePersona(personaId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.activatePersona(uid, personaId)
            _statusMessage.value = "Активная персона переключена"
        }
    }

    fun deletePersona(personaId: Long, onDeleted: () -> Unit = {}) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.deletePersona(personaId, uid)
            if (_activeChatPersonaId.value == personaId) {
                val activeFallback = repo.observePersonas(uid).first().firstOrNull { it.isActive }?.id
                _activeChatPersonaId.value = activeFallback
            }
            _statusMessage.value = "Персона удалена"
            onDeleted()
        }
    }

    // ============================================
    // MEMORIES
    // ============================================
    fun setAutoMemoryEnabled(enabled: Boolean) {
        val uid = _activeUserId.value ?: return
        repo.setAutoMemoryEnabled(uid, enabled)
        _autoMemoryEnabled.value = enabled
        _statusMessage.value = if (enabled) "Авто-запоминание включено" else "Авто-запоминание выключено"
    }

    fun setMemoryContextLimit(limit: Int) {
        val uid = _activeUserId.value ?: return
        val clamped = limit.coerceIn(4, 16)
        repo.setMemoryContextLimit(uid, clamped)
        _memoryContextLimit.value = clamped
    }

    fun saveMemory(
        content: String,
        importance: Float,
        memoryType: String,
        characterId: Long?,
        existingId: Long = 0L,
        category: String = "general",
        isPinned: Boolean = false,
        isEnabled: Boolean = true,
        onSaved: () -> Unit = {}
    ) {
        val uid = _activeUserId.value ?: return
        if (content.isBlank()) {
            _statusMessage.value = "Введите содержание воспоминания"
            return
        }
        viewModelScope.launch {
            repo.saveMemory(
                MemoryEntity(
                    id = existingId,
                    userId = uid,
                    characterId = characterId,
                    content = content.trim(),
                    importance = importance.coerceIn(0.1f, 2.0f),
                    memoryType = memoryType,
                    category = category,
                    isPinned = isPinned,
                    isEnabled = isEnabled
                )
            )
            _statusMessage.value = if (existingId == 0L) "Воспоминание сохранено" else "Воспоминание обновлено"
            onSaved()
        }
    }

    fun toggleMemoryPinned(id: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch { repo.toggleMemoryPinned(uid, id) }
    }

    fun toggleMemoryEnabled(id: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch { repo.toggleMemoryEnabled(uid, id) }
    }

    fun updateMemoryContent(memory: MemoryEntity, newContent: String) {
        val clean = newContent.trim()
        if (clean.isBlank()) {
            _statusMessage.value = "Введите содержание воспоминания"
            return
        }
        viewModelScope.launch {
            repo.saveMemory(memory.copy(content = clean))
            _statusMessage.value = "Воспоминание обновлено (история сохранена)"
        }
    }

    fun pinMessageToMemory(characterId: Long, text: String, isBot: Boolean) {
        val uid = _activeUserId.value ?: return
        val clean = text.trim().take(240)
        if (clean.isBlank()) return
        val prefix = if (isBot) "Слова персонажа" else "Игрок сказал"
        saveMemory(
            content = "$prefix: «$clean»",
            importance = 1.6f,
            memoryType = if (isBot) "long" else "personal",
            characterId = characterId,
            category = "event",
            isPinned = true
        )
    }

    fun extractMemoriesFromChat(characterId: Long, branchId: Long = _activeBranchId.value) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            _isGenerating.value = true
            try {
                val added = repo.extractMemoriesFromChat(uid, characterId, branchId)
                _statusMessage.value = when {
                    added > 0 -> "Сохранено новых фактов в память: $added"
                    else -> "Новых уникальных фактов не найдено или диалог пуст"
                }
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка анализа памяти: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun consolidateDuplicateMemories(characterId: Long? = null) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            val removed = repo.consolidateDuplicateMemories(uid, characterId)
            _statusMessage.value = if (removed > 0) {
                "Объединено дубликатов памяти: $removed"
            } else {
                "Дубликатов в памяти не найдено"
            }
        }
    }

    fun deleteMemory(id: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch { repo.deleteMemory(id, uid) }
    }

    fun semanticFilterMemories(list: List<MemoryEntity>, query: String): List<Pair<MemoryEntity, Float>> =
        repo.searchMemoriesSemantic(list, query)

    // ============================================
    // LOREBOOK, NESTING, LINKS & AUTO-GENERATION
    // ============================================
    fun saveLore(
        existingId: Long,
        title: String,
        content: String,
        loreType: String,
        category: String,
        subcategory: String,
        importance: Int,
        timelineDate: String,
        location: String,
        tagsCsv: String,
        isSecret: Boolean,
        characterId: Long?,
        worldId: Long?,
        roomId: Long?,
        parentId: Long? = null,
        onSaved: () -> Unit
    ) {
        val uid = _activeUserId.value ?: return
        if (title.isBlank() || content.isBlank()) {
            _statusMessage.value = "Заполните заголовок и содержание"
            return
        }
        viewModelScope.launch {
            repo.saveLore(
                LoreEntryEntity(
                    id = existingId,
                    userId = uid,
                    title = title.trim(),
                    content = content.trim(),
                    loreType = loreType,
                    category = category,
                    subcategory = subcategory.trim().ifBlank { null },
                    importance = importance.coerceIn(1, 5),
                    timelineDate = timelineDate.trim().ifBlank { null },
                    location = location.trim().ifBlank { null },
                    tagsCsv = tagsCsv.trim(),
                    isSecret = isSecret,
                    characterId = characterId,
                    worldId = worldId,
                    roomId = roomId,
                    parentId = parentId?.takeIf { it != existingId }
                )
            )
            _statusMessage.value = if (existingId == 0L) "Запись лорбука добавлена" else "Запись лорбука обновлена"
            onSaved()
        }
    }

    fun deleteLore(id: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.deleteLore(id, uid)
            _statusMessage.value = "Запись удалена"
        }
    }

    fun addLoreLink(sourceLoreId: Long, targetLoreId: Long, linkType: String, note: String) {
        val uid = _activeUserId.value ?: return
        if (sourceLoreId == targetLoreId) return
        viewModelScope.launch {
            repo.addLoreLink(uid, sourceLoreId, targetLoreId, linkType, note)
            _statusMessage.value = "Связь между записями добавлена"
        }
    }

    fun deleteLoreLink(linkId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch { repo.deleteLoreLink(linkId, uid) }
    }

    fun generateLoreFromChat(characterId: Long, branchId: Long = _activeBranchId.value) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            _isGenerating.value = true
            try {
                val count = repo.generateLoreFromChat(uid, characterId, branchId)
                _statusMessage.value = if (count > 0) "Создано записей лора из чата: $count" else "Сначала проведите диалог с персонажем"
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка генерации лора: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                _isGenerating.value = false
            }
        }
    }

    // ============================================
    // ROOMS & GROUP CHAT + AUTO-MODE
    // ============================================
    fun openRoom(roomId: Long) {
        if (_activeRoomId.value != roomId) stopRoomAutoMode()
        _activeRoomId.value = roomId
    }

    fun saveRoom(existingId: Long, name: String, description: String, worldId: Long?, onSaved: () -> Unit) {
        val uid = _activeUserId.value ?: return
        if (name.isBlank()) {
            _statusMessage.value = "Введите название комнаты"
            return
        }
        viewModelScope.launch {
            repo.saveRoom(
                RoomEntity(
                    id = existingId,
                    ownerId = uid,
                    name = name.trim(),
                    description = description.trim().ifBlank { null },
                    worldId = worldId
                )
            )
            _statusMessage.value = if (existingId == 0L) "Комната создана" else "Комната обновлена"
            onSaved()
        }
    }

    fun deleteRoom(roomId: Long) {
        val uid = _activeUserId.value ?: return
        if (_activeRoomId.value == roomId) stopRoomAutoMode()
        viewModelScope.launch {
            repo.deleteRoom(roomId, uid)
            if (_activeRoomId.value == roomId) _activeRoomId.value = null
            _statusMessage.value = "Комната удалена"
        }
    }

    fun addCharacterToRoom(characterId: Long, roomId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.assignCharacterToRoom(uid, characterId, roomId)
        }
    }

    fun removeCharacterFromRoom(characterId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.assignCharacterToRoom(uid, characterId, null)
        }
    }

    fun sendRoomMessage(roomId: Long, message: String, onSent: () -> Unit = {}) {
        val uid = _activeUserId.value ?: return
        if (message.isBlank() || _isSendingRoomChat.value) return
        if (activeRoomCharacters.value.isEmpty()) {
            _statusMessage.value = "Добавьте хотя бы одного персонажа в комнату"
            return
        }
        viewModelScope.launch {
            _isSendingRoomChat.value = true
            try {
                repo.sendRoomMessage(
                    userId = uid,
                    roomId = roomId,
                    messageText = message.trim(),
                    onUserMessagePersisted = { onSent() }
                )
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Ошибка генерации ответа"
            } finally {
                _isSendingRoomChat.value = false
            }
        }
    }

    fun triggerRoomCharacterDialogue(roomId: Long) {
        val uid = _activeUserId.value ?: return
        if (_isSendingRoomChat.value) return
        if (activeRoomCharacters.value.isEmpty()) {
            _statusMessage.value = "Добавьте хотя бы одного персонажа в комнату"
            return
        }
        viewModelScope.launch {
            _isSendingRoomChat.value = true
            try {
                repo.runRoomAutoTurn(uid, roomId)
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                _isSendingRoomChat.value = false
            }
        }
    }

    fun saveRoomMemory(roomId: Long, content: String, memoryType: String = "episodic") {
        val uid = _activeUserId.value ?: return
        if (content.isBlank()) return
        viewModelScope.launch {
            repo.saveRoomMemory(uid, roomId, content, memoryType)
            _statusMessage.value = "Добавлено в общую память комнаты"
        }
    }

    fun extractRoomMemories(roomId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            _isGenerating.value = true
            try {
                val added = repo.extractRoomMemories(uid, roomId)
                _statusMessage.value = if (added > 0) "Сохранено событий комнаты: $added" else "Новых общих событий не найдено"
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка анализа сцены: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun toggleRoomAutoMode(roomId: Long) {
        if (_isRoomAutoMode.value) {
            stopRoomAutoMode()
            return
        }
        val uid = _activeUserId.value ?: return
        if (activeRoomCharacters.value.isEmpty()) {
            _statusMessage.value = "Добавьте хотя бы одного персонажа для авто-режима"
            return
        }
        _isRoomAutoMode.value = true
        _statusMessage.value = "Авто-режим комнаты запущен"
        roomAutoJob = viewModelScope.launch {
            var turns = 0
            while (isActive && _isRoomAutoMode.value && turns < 20) {
                if (!_isSendingRoomChat.value) {
                    _isSendingRoomChat.value = true
                    try {
                        val ok = repo.runRoomAutoTurn(uid, roomId)
                        if (!ok) {
                            _isRoomAutoMode.value = false
                            break
                        }
                        turns++
                    } catch (e: Exception) {
                        _statusMessage.value = "Авто-режим: ${e.localizedMessage ?: "ошибка"}"
                        _isRoomAutoMode.value = false
                        break
                    } finally {
                        _isSendingRoomChat.value = false
                    }
                }
                delay(2400)
            }
            _isRoomAutoMode.value = false
        }
    }

    fun stopRoomAutoMode() {
        roomAutoJob?.cancel()
        roomAutoJob = null
        _isRoomAutoMode.value = false
    }

    // ============================================
    // CHARACTER CHAT, BRANCHES, REWIND & TRIGGERS
    // ============================================
    fun openChat(characterId: Long, personaId: Long? = null) {
        val uid = _activeUserId.value ?: return
        if (_activeChatCharacterId.value != characterId) {
            _lastRecalledMemories.value = emptyList()
        }
        _activeChatCharacterId.value = characterId
        _activeBranchId.value = 0L
        val resolvedPersona = personaId
            ?: repo.getChatPersonaId(uid, characterId)
            ?: personas.value.firstOrNull { it.isActive }?.id
        if (personaId != null) {
            repo.setChatPersonaId(uid, characterId, personaId)
        }
        _activeChatPersonaId.value = resolvedPersona
        _activeChatNarrativeOverride.value = repo.getChatNarrativeOverride(uid, characterId)
        viewModelScope.launch {
            repo.ensureGreetingInserted(uid, characterId)
        }
    }

    fun updateGlobalNarrativeSettings(settings: NarrativeSettings) {
        val uid = _activeUserId.value ?: return
        val normalized = settings.normalized()
        repo.setGlobalNarrativeSettings(uid, normalized)
        _globalNarrativeSettings.value = normalized
    }

    fun resetGlobalNarrativeSettings() {
        val uid = _activeUserId.value ?: return
        _globalNarrativeSettings.value = repo.resetGlobalNarrativeSettings(uid)
    }

    fun updateActiveChatNarrativeOverride(settings: NarrativeSettings?) {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        val normalized = settings?.normalized()
        repo.setChatNarrativeOverride(uid, cid, normalized)
        _activeChatNarrativeOverride.value = normalized
    }

    fun resetActiveChatNarrativeToGlobal() {
        updateActiveChatNarrativeOverride(null)
    }

    fun deleteChatMessage(messageId: Long, isBot: Boolean) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.deleteChatMessage(uid, messageId, isBot)
            _statusMessage.value = "Сообщение удалено"
        }
    }

    fun deleteRoomMessage(messageId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.deleteRoomMessage(uid, messageId)
            _statusMessage.value = "Сообщение удалено"
        }
    }

    fun selectBranch(branchId: Long) {
        _activeBranchId.value = branchId
    }

    fun forkBranchFromEntry(branchName: String, forkedFromEntryId: Long?) {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        val currentBranch = _activeBranchId.value
        viewModelScope.launch {
            val newId = repo.createBranchFromEntry(uid, cid, branchName, currentBranch, forkedFromEntryId)
            _activeBranchId.value = newId
            _statusMessage.value = "Создана ветка «$branchName»"
        }
    }

    fun deleteBranch(branchId: Long) {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        viewModelScope.launch {
            repo.deleteBranch(uid, cid, branchId)
            if (_activeBranchId.value == branchId) _activeBranchId.value = 0L
            _statusMessage.value = "Ветка удалена"
        }
    }

    fun rewindToEntry(entryId: Long) {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        val bid = _activeBranchId.value
        viewModelScope.launch {
            repo.rewindChatToEntry(uid, cid, bid, entryId)
            _statusMessage.value = "Диалог перемотан до выбранного сообщения"
        }
    }

    fun addTrigger(word: String, action: String, replacement: String, characterId: Long?) {
        val uid = _activeUserId.value ?: return
        if (word.isBlank()) return
        viewModelScope.launch {
            repo.saveTrigger(
                ChatTriggerEntity(
                    userId = uid,
                    characterId = characterId,
                    word = word.trim(),
                    action = action,
                    replacement = replacement.trim().ifBlank { "***" }
                )
            )
            _statusMessage.value = "Триггер добавлен"
        }
    }

    fun deleteTrigger(id: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch { repo.deleteTrigger(id, uid) }
    }

    fun getSavedPersonaForChat(characterId: Long): Long? {
        val uid = _activeUserId.value ?: return null
        return repo.getChatPersonaId(uid, characterId)
    }

    fun setChatPersona(personaId: Long?) {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        repo.setChatPersonaId(uid, cid, personaId)
        _activeChatPersonaId.value = personaId
    }

    fun setChatTemperature(temp: Float) {
        _chatTemperature.value = temp
    }

    fun setChatMode(mode: String) {
        if (mode == "nsfw" && !_nsfwEnabled.value) {
            _statusMessage.value = "Сначала включите режим 18+ (NSFW)"
            return
        }
        _chatMode.value = mode
    }

    fun setChatLength(len: ChatLengthMode) {
        _chatLength.value = len
    }

    fun cancelChatGeneration() {
        val job = chatGenerationJob ?: return
        chatGenerationJob = null
        job.cancel()
        _streamingBotText.value = null
        _isSendingChat.value = false
    }

    fun sendChatMessage(message: String, onSent: () -> Unit = {}) {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        val bid = _activeBranchId.value
        if (message.isBlank() || _isSendingChat.value) return
        val job = viewModelScope.launch {
            _isSendingChat.value = true
            _streamingBotText.value = ""
            try {
                val outcome = repo.sendChatMessage(
                    userId = uid,
                    characterId = cid,
                    branchId = bid,
                    personaId = _activeChatPersonaId.value,
                    userMessage = message.trim(),
                    mode = _chatMode.value,
                    temperature = _chatTemperature.value,
                    maxTokens = _chatLength.value.maxTokens,
                    onStreamChunk = { chunk -> _streamingBotText.value = chunk },
                    onUserMessagePersisted = { onSent() }
                )
                _lastRecalledMemories.value = outcome.recalledMemories
            } catch (_: CancellationException) {
                // User cancelled generation; recover UI cleanly without error banner
            } catch (e: IllegalArgumentException) {
                _statusMessage.value = e.message ?: "Сообщение заблокировано триггером"
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Ошибка генерации ответа"
            } finally {
                if (chatGenerationJob === coroutineContext[Job]) {
                    chatGenerationJob = null
                }
                _streamingBotText.value = null
                _isSendingChat.value = false
            }
        }
        chatGenerationJob = job
    }

    fun triggerAutonomousTurn() {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        val bid = _activeBranchId.value
        if (_isSendingChat.value) return
        val job = viewModelScope.launch {
            _isSendingChat.value = true
            _streamingBotText.value = ""
            try {
                val outcome = repo.triggerAutonomousTurn(
                    userId = uid,
                    characterId = cid,
                    branchId = bid,
                    personaId = _activeChatPersonaId.value,
                    mode = _chatMode.value,
                    temperature = _chatTemperature.value,
                    maxTokens = _chatLength.value.maxTokens,
                    onStreamChunk = { chunk -> _streamingBotText.value = chunk }
                )
                _lastRecalledMemories.value = outcome.recalledMemories
            } catch (_: CancellationException) {
                // User cancelled autonomous turn cleanly
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка инициативы: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                if (chatGenerationJob === coroutineContext[Job]) {
                    chatGenerationJob = null
                }
                _streamingBotText.value = null
                _isSendingChat.value = false
            }
        }
        chatGenerationJob = job
    }

    fun summarizeChatHistory() {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        val bid = _activeBranchId.value
        viewModelScope.launch {
            _isGenerating.value = true
            try {
                val summary = repo.summarizeChatToEpisodicMemory(uid, cid, bid)
                _statusMessage.value = if (!summary.isNullOrBlank()) {
                    "История сжата в эпизодическую память"
                } else {
                    "Сначала проведите диалог для суммаризации"
                }
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка суммаризации: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun regenerateEntry(entryId: Long) {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        val bid = _activeBranchId.value
        if (_isSendingChat.value) return
        val job = viewModelScope.launch {
            _isSendingChat.value = true
            _streamingBotText.value = ""
            try {
                val outcome = repo.regenerateEntry(
                    userId = uid,
                    entryId = entryId,
                    characterId = cid,
                    branchId = bid,
                    personaId = _activeChatPersonaId.value,
                    mode = _chatMode.value,
                    temperature = _chatTemperature.value,
                    maxTokens = _chatLength.value.maxTokens,
                    onStreamChunk = { chunk -> _streamingBotText.value = chunk }
                )
                _lastRecalledMemories.value = outcome.recalledMemories
            } catch (_: CancellationException) {
                // User cancelled regeneration cleanly
            } catch (e: Exception) {
                _statusMessage.value = "Ошибка перегенерации: ${e.localizedMessage ?: "неизвестно"}"
            } finally {
                if (chatGenerationJob === coroutineContext[Job]) {
                    chatGenerationJob = null
                }
                _streamingBotText.value = null
                _isSendingChat.value = false
            }
        }
        chatGenerationJob = job
    }

    fun editMessage(entryId: Long, isBot: Boolean, newContent: String, regenerateAfterUserEdit: Boolean = true) {
        val uid = _activeUserId.value ?: return
        if (newContent.isBlank()) return
        viewModelScope.launch {
            repo.editMessage(uid, entryId, isBot, newContent.trim())
            if (!isBot && regenerateAfterUserEdit) {
                regenerateEntry(entryId)
            }
        }
    }

    fun switchResponseVersion(entryId: Long, versionId: Long, onHasSubsequent: (Long) -> Unit = {}) {
        val uid = _activeUserId.value ?: return
        if (_isSendingChat.value) return
        viewModelScope.launch {
            try {
                val result = repo.switchResponseVersion(uid, entryId, versionId)
                if (result != null && result.hasSubsequentMessages) {
                    onHasSubsequent(entryId)
                }
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Не удалось переключить версию ответа"
            }
        }
    }

    fun deleteResponseVersion(entryId: Long, versionId: Long) {
        val uid = _activeUserId.value ?: return
        if (_isSendingChat.value) return
        viewModelScope.launch {
            try {
                val deleted = repo.deleteResponseVersion(uid, entryId, versionId)
                _statusMessage.value = if (deleted) {
                    "Вариант ответа удалён"
                } else {
                    "Нельзя удалить единственную версию ответа"
                }
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Не удалось удалить вариант ответа"
            }
        }
    }

    fun clearActiveChat() {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        val bid = _activeBranchId.value
        viewModelScope.launch {
            repo.clearChat(uid, cid, bid)
            _statusMessage.value = "Чат очищен — новая сессия началась"
        }
    }

    fun deleteChatWithCharacter(characterId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.clearChat(uid, characterId, 0L)
            if (_activeChatCharacterId.value == characterId) _activeChatCharacterId.value = null
            _statusMessage.value = "Диалог удалён"
        }
    }

    fun saveCurrentChatToArchive() {
        val uid = _activeUserId.value ?: return
        val ch = activeChatCharacter.value ?: return
        val bid = _activeBranchId.value
        viewModelScope.launch {
            val saved = repo.saveChatArchive(uid, ch.id, ch.name, bid)
            _statusMessage.value = if (saved) "Чат сохранён в архив" else "Чат пуст, нечего сохранять"
        }
    }

    fun restoreArchive(archive: SavedChatArchiveEntity) {
        val uid = _activeUserId.value ?: return
        val bid = _activeBranchId.value
        viewModelScope.launch {
            repo.restoreChatArchive(uid, archive, bid)
            _statusMessage.value = "Диалог загружен из архива"
        }
    }

    fun deleteArchive(archiveId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch { repo.deleteArchive(uid, archiveId) }
    }

    fun deleteAllArchives() {
        val uid = _activeUserId.value ?: return
        val cid = _activeChatCharacterId.value ?: return
        viewModelScope.launch {
            repo.deleteAllArchivesForCharacter(uid, cid)
            _statusMessage.value = "Архив диалогов очищен"
        }
    }

    // ============================================
    // CUSTOMIZATION: CHAT THEMES & HOME PAGE
    // ============================================
    fun saveChatTheme(targetType: String, targetId: Long, theme: ChatThemeEntity) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.saveChatTheme(
                theme.copy(
                    userId = uid,
                    targetType = targetType,
                    targetId = targetId
                )
            )
            _statusMessage.value = "Оформление чата сохранено"
        }
    }

    fun resetChatTheme(targetType: String, targetId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.resetChatTheme(uid, targetType, targetId)
            _statusMessage.value = "Оформление чата сброшено"
        }
    }

    fun saveHomeCustomization(customization: HomeCustomizationEntity) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.saveHomeCustomization(customization.copy(userId = uid))
            _statusMessage.value = "Главная страница обновлена"
        }
    }

    fun resetHomeCustomization() {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.resetHomeCustomization(uid)
            _statusMessage.value = "Главная страница сброшена"
        }
    }

    // ============================================
    // MULTI-PROVIDER LLM ROUTER & COST CONTROL
    // ============================================
    fun clearConnectionTestResult() {
        _lastConnectionTestResult.value = null
    }

    fun getProviderMaskedKey(providerId: Long): String {
        val uid = _activeUserId.value ?: return "Не задан"
        return repo.getProviderMaskedKey(uid, providerId)
    }

    fun getProviderRawKey(providerId: Long): String {
        val uid = _activeUserId.value ?: return ""
        return repo.getProviderRawKey(uid, providerId)
    }

    fun saveProvider(
        existingId: Long,
        name: String,
        apiUrl: String,
        apiKey: String,
        defaultModel: String,
        topP: Float,
        timeoutSec: Int,
        streamingEnabled: Boolean,
        inputPricePer1M: Double,
        outputPricePer1M: Double,
        isDefault: Boolean,
        onSaved: () -> Unit = {}
    ) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            try {
                repo.saveProvider(
                    LlmProviderEntity(
                        id = existingId,
                        userId = uid,
                        name = name,
                        apiUrl = apiUrl,
                        defaultModel = defaultModel,
                        topP = topP,
                        timeoutSec = timeoutSec,
                        streamingEnabled = streamingEnabled,
                        inputPricePer1M = inputPricePer1M,
                        outputPricePer1M = outputPricePer1M,
                        isDefault = isDefault
                    ),
                    rawApiKey = apiKey
                )
                _statusMessage.value = "Провайдер сохранён"
                onSaved()
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Ошибка сохранения провайдера"
            }
        }
    }

    fun testAndSaveProvider(
        existingId: Long,
        name: String,
        apiUrl: String,
        apiKey: String,
        defaultModel: String,
        topP: Float,
        timeoutSec: Int,
        streamingEnabled: Boolean,
        inputPricePer1M: Double,
        outputPricePer1M: Double,
        isDefault: Boolean,
        onSaved: () -> Unit = {}
    ) {
        val uid = _activeUserId.value ?: return
        if (_testingConnection.value) return
        viewModelScope.launch {
            _testingConnection.value = true
            _lastConnectionTestResult.value = null
            try {
                val res = repo.testProviderConnection(
                    userId = uid,
                    existingProviderId = existingId.takeIf { it > 0L },
                    apiUrl = apiUrl,
                    rawApiKey = apiKey,
                    model = defaultModel,
                    timeoutSec = timeoutSec
                )
                _lastConnectionTestResult.value = res
                if (res.success) {
                    repo.saveProvider(
                        LlmProviderEntity(
                            id = existingId,
                            userId = uid,
                            name = name,
                            apiUrl = apiUrl,
                            defaultModel = defaultModel,
                            topP = topP,
                            timeoutSec = timeoutSec,
                            streamingEnabled = streamingEnabled,
                            inputPricePer1M = inputPricePer1M,
                            outputPricePer1M = outputPricePer1M,
                            isDefault = isDefault,
                            lastTestStatus = "OK (${res.latencyMs} мс)",
                            lastTestedAt = System.currentTimeMillis()
                        ),
                        rawApiKey = apiKey
                    )
                    _statusMessage.value = "Подключение успешно (${res.latencyMs} мс) и сохранено"
                    onSaved()
                } else {
                    _statusMessage.value = "Проверка не пройдена: ${res.error ?: "ошибка"}"
                }
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Ошибка теста"
                _lastConnectionTestResult.value = ProviderTestResult(false, 0L, "", msg)
                _statusMessage.value = msg
            } finally {
                _testingConnection.value = false
            }
        }
    }

    fun testExistingProvider(provider: LlmProviderEntity) {
        val uid = _activeUserId.value ?: return
        if (_testingConnection.value) return
        viewModelScope.launch {
            _testingConnection.value = true
            try {
                val res = repo.testProviderConnection(
                    userId = uid,
                    existingProviderId = provider.id,
                    apiUrl = provider.apiUrl,
                    rawApiKey = "",
                    model = provider.defaultModel,
                    timeoutSec = provider.timeoutSec
                )
                _lastConnectionTestResult.value = res
                _statusMessage.value = if (res.success) {
                    "${provider.name}: OK (${res.latencyMs} мс)"
                } else {
                    "${provider.name}: ${res.error ?: "ошибка"}"
                }
            } finally {
                _testingConnection.value = false
            }
        }
    }

    fun setDefaultProvider(providerId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.setDefaultProvider(uid, providerId)
            _statusMessage.value = "Основной провайдер обновлён"
        }
    }

    fun deleteProvider(providerId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.deleteProvider(uid, providerId)
            _statusMessage.value = "Провайдер удалён"
        }
    }

    fun saveTaskRoute(
        taskType: String,
        providerId: Long?,
        modelName: String,
        topP: Float,
        timeoutSec: Int,
        streamingEnabled: Boolean,
        fallbackProviderId: Long?,
        fallbackModel: String
    ) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.saveTaskRoute(
                LlmTaskRouteEntity(
                    userId = uid,
                    taskType = taskType,
                    providerId = providerId,
                    modelName = modelName.trim(),
                    topP = topP,
                    timeoutSec = timeoutSec,
                    streamingEnabled = streamingEnabled,
                    fallbackProviderId = fallbackProviderId,
                    fallbackModel = fallbackModel.trim()
                )
            )
            _statusMessage.value = "Маршрут задачи обновлён"
        }
    }

    fun clearUsageLogs() {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.clearUsageLogs(uid)
            _statusMessage.value = "Журнал расходов очищен"
        }
    }

    // ============================================
    // LOCAL MODELS ACTIONS
    // ============================================
    fun refreshDeviceInfo() {
        _deviceInfo.value = repo.inspectDevice()
    }

    fun setPreferLocalLlm(enabled: Boolean) {
        repo.setPreferLocalLlm(enabled)
        _preferLocalLlm.value = enabled
        _statusMessage.value = if (enabled) {
            "Приоритет локальной LLM (llama.cpp) включён"
        } else {
            "Приоритет переключён на облачный ИИ-Роутер"
        }
    }

    fun startOrResumeLocalModel(modelId: String) {
        repo.startOrResumeLocalModel(modelId)
    }

    fun pauseLocalModel(modelId: String) {
        viewModelScope.launch { repo.pauseLocalModel(modelId) }
    }

    fun deleteLocalModel(modelId: String) {
        viewModelScope.launch {
            repo.deleteLocalModel(modelId)
            refreshDeviceInfo()
            _statusMessage.value = "Файлы модели удалены"
        }
    }

    fun importLocalModelFile(modelId: String, uri: Uri) {
        viewModelScope.launch {
            val res = repo.importLocalModel(modelId, uri)
            res.onSuccess {
                refreshDeviceInfo()
                _statusMessage.value = "Модель «${it.name}» импортирована (SHA-256 посчитан)"
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "Ошибка импорта модели"
            }
        }
    }

    fun importCustomLocalModel(category: String, uri: Uri) {
        viewModelScope.launch {
            val res = repo.importCustomLocalModel(category, uri)
            res.onSuccess {
                refreshDeviceInfo()
                _statusMessage.value = "Добавлена своя модель: ${it.name}"
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "Ошибка импорта файла GGUF"
            }
        }
    }

    fun testLocalModel(modelId: String) {
        if (_testingLocalModelId.value != null) return
        viewModelScope.launch {
            _testingLocalModelId.value = modelId
            _localModelTestResult.value = null
            try {
                val res = repo.testLocalModel(modelId)
                res.onSuccess { msg ->
                    _localModelTestResult.value = "OK: $msg"
                    _statusMessage.value = "Локальный движок работает"
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Ошибка локального запуска"
                    _localModelTestResult.value = "ERROR: $msg"
                    _statusMessage.value = msg
                }
            } finally {
                _testingLocalModelId.value = null
                refreshDeviceInfo()
            }
        }
    }

    fun clearLocalModelTestResult() {
        _localModelTestResult.value = null
    }

    fun unloadLlama() {
        viewModelScope.launch {
            repo.unloadLlama()
            refreshDeviceInfo()
            _statusMessage.value = "llama.cpp выгружен из ОЗУ"
        }
    }

    fun unloadStableDiffusion() {
        viewModelScope.launch {
            repo.unloadStableDiffusion()
            refreshDeviceInfo()
            _statusMessage.value = "stable-diffusion.cpp выгружен из ОЗУ"
        }
    }

    fun activateLocalModel(modelId: String) {
        viewModelScope.launch {
            val res = repo.activateLocalModel(_activeUserId.value, modelId)
            res.onSuccess {
                _preferLocalLlm.value = repo.isPreferLocalLlm()
                _statusMessage.value = if (it.category == "art") {
                    "Активирован SD.cpp: ${it.name}"
                } else {
                    "Активирован llama.cpp: ${it.name}"
                }
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "Не удалось активировать модель"
            }
        }
    }

    fun deactivateLocalModelCategory(category: String) {
        viewModelScope.launch {
            repo.deactivateLocalModelCategory(category)
            _preferLocalLlm.value = repo.isPreferLocalLlm()
            refreshDeviceInfo()
            _statusMessage.value = "Локальная модель отключена"
        }
    }

    // ============================================
    // ART ENGINE & IMAGE PROVIDER ACTIONS
    // ============================================
    fun getImageProviderMaskedKey(): String {
        val uid = _activeUserId.value ?: return "Не задан"
        return repo.getImageProviderMaskedKey(uid)
    }

    fun getImageProviderRawKey(): String {
        val uid = _activeUserId.value ?: return ""
        return repo.getImageProviderRawKey(uid)
    }

    fun saveImageProviderConfig(
        engineMode: String,
        providerName: String,
        apiUrl: String,
        apiKey: String,
        modelName: String,
        imageSize: String,
        supportsReferences: Boolean,
        timeoutSec: Int
    ) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            try {
                repo.saveImageProviderConfig(
                    ImageProviderConfigEntity(
                        userId = uid,
                        engineMode = engineMode,
                        providerName = providerName.trim().ifBlank { "Image Provider" },
                        apiUrl = apiUrl.trim(),
                        modelName = modelName.trim().ifBlank { "gpt-image-1" },
                        imageSize = imageSize.trim().ifBlank { "1024x1024" },
                        supportsReferences = supportsReferences,
                        timeoutSec = timeoutSec.coerceIn(15, 180)
                    ),
                    rawKey = apiKey
                )
                _statusMessage.value = "Настройки Image Provider сохранены"
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Не удалось сохранить ключ Image Provider"
            }
        }
    }

    fun testImageProviderConnection(apiUrl: String, apiKey: String, model: String, timeoutSec: Int) {
        val uid = _activeUserId.value ?: return
        if (_testingImageProvider.value) return
        viewModelScope.launch {
            _testingImageProvider.value = true
            _imageTestResult.value = null
            try {
                val res = repo.testImageProvider(uid, apiUrl, apiKey, model, timeoutSec)
                _imageTestResult.value = res
                _statusMessage.value = if (res.success) "Image Provider OK (${res.latencyMs} мс)" else (res.error ?: "Ошибка проверки")
            } finally {
                _testingImageProvider.value = false
            }
        }
    }

    suspend fun analyzeChatArtContext(characterId: Long, roomId: Long? = null): AnalyzedArtContext? {
        val uid = _activeUserId.value ?: return null
        return repo.analyzeChatArtContext(uid, characterId, _activeBranchId.value, roomId)
    }

    fun clearArtDialogState() {
        _artError.value = null
        _lastGeneratedArt.value = null
    }

    fun generateManualArt(
        characterId: Long,
        roomId: Long? = null,
        scenePrompt: String,
        extraPrompt: String,
        overrideEngineMode: String? = null
    ) {
        val uid = _activeUserId.value ?: return
        if (_isGeneratingArt.value) return
        viewModelScope.launch {
            _isGeneratingArt.value = true
            _artError.value = null
            try {
                val result = repo.generateManualArt(
                    userId = uid,
                    characterId = characterId,
                    roomId = roomId,
                    scenePrompt = scenePrompt,
                    extraPrompt = extraPrompt,
                    overrideEngineMode = overrideEngineMode
                )
                _lastGeneratedArt.value = result
                if (result.status == "success") {
                    _statusMessage.value = "Арт создан и сохранён в галерею"
                } else {
                    _artError.value = result.errorMessage ?: "Не удалось создать арт"
                }
            } catch (e: Exception) {
                _artError.value = e.localizedMessage ?: "Ошибка генерации арта"
            } finally {
                _isGeneratingArt.value = false
            }
        }
    }

    fun deleteArt(artId: Long) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            repo.deleteArt(uid, artId)
            if (_lastGeneratedArt.value?.id == artId) _lastGeneratedArt.value = null
            _statusMessage.value = "Арт удалён"
        }
    }

    fun exportArtToGallery(art: ArtGenerationEntity, onNeedSafFallback: (ArtGenerationEntity) -> Unit = {}) {
        viewModelScope.launch {
            val res = repo.exportArtToGallery(art)
            res.onSuccess { msg ->
                _statusMessage.value = msg
            }.onFailure { err ->
                if (err.message == "USE_SAF_EXPORT") {
                    onNeedSafFallback(art)
                } else {
                    _statusMessage.value = err.localizedMessage ?: "Не удалось экспортировать арт"
                }
            }
        }
    }

    fun copyArtToUri(art: ArtGenerationEntity, uri: Uri) {
        viewModelScope.launch {
            repo.copyArtToUri(art, uri)
                .onSuccess { _statusMessage.value = "Изображение сохранено" }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Ошибка сохранения" }
        }
    }

    fun getArtShareUri(imagePath: String): Uri? = repo.getArtShareUri(imagePath)

    // ============================================
    // VOICE PROVIDER ACTIONS
    // ============================================
    fun getVoiceProviderMaskedKey(): String {
        val uid = _activeUserId.value ?: return "Не задан"
        return repo.getVoiceProviderMaskedKey(uid)
    }

    fun getVoiceProviderRawKey(): String {
        val uid = _activeUserId.value ?: return ""
        return repo.getVoiceProviderRawKey(uid)
    }

    fun saveVoiceProviderConfig(
        providerName: String,
        apiUrl: String,
        apiKey: String,
        modelName: String,
        defaultVoiceId: String,
        timeoutSec: Int
    ) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            try {
                repo.saveVoiceProviderConfig(
                    VoiceProviderConfigEntity(
                        userId = uid,
                        providerName = providerName.trim().ifBlank { "Voice Provider" },
                        apiUrl = apiUrl.trim(),
                        modelName = modelName.trim().ifBlank { "tts-1" },
                        defaultVoiceId = defaultVoiceId.trim().ifBlank { "alloy" },
                        timeoutSec = timeoutSec.coerceIn(10, 120)
                    ),
                    rawKey = apiKey
                )
                _statusMessage.value = "Настройки Voice Provider сохранены"
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Не удалось сохранить ключ Voice Provider"
            }
        }
    }

    fun testVoiceProviderConnection(
        apiUrl: String,
        apiKey: String,
        modelName: String,
        voiceId: String,
        timeoutSec: Int
    ) {
        val uid = _activeUserId.value ?: return
        if (_testingVoiceProvider.value) return
        viewModelScope.launch {
            _testingVoiceProvider.value = true
            _voiceTestResult.value = null
            try {
                val res = repo.testVoiceProvider(uid, apiUrl, apiKey, modelName, voiceId, timeoutSec)
                _voiceTestResult.value = res
                _statusMessage.value = if (res.success) "Voice Provider OK (${res.latencyMs} мс)" else (res.error ?: "Ошибка проверки")
            } finally {
                _testingVoiceProvider.value = false
            }
        }
    }

    // ============================================
    // NETWORK MANAGER & PROVIDER DIAGNOSTICS
    // ============================================
    fun setNetworkMode(mode: NetworkMode) {
        repo.setNetworkMode(mode)
        val label = when (mode) {
            NetworkMode.AUTO -> if (_appLanguage.value == "en") "Automatic mode enabled" else "Включён автоматический режим сети"
            NetworkMode.WHITELIST -> if (_appLanguage.value == "en") "Whitelist mode enabled" else "Включён режим белых списков"
            NetworkMode.VPN -> if (_appLanguage.value == "en") "VPN mode enabled" else "Включён режим VPN"
        }
        _statusMessage.value = label
    }

    fun runNetworkDiagnostics() {
        val uid = _activeUserId.value ?: return
        if (_isRunningNetworkCheck.value) return
        viewModelScope.launch {
            _isRunningNetworkCheck.value = true
            try {
                repo.runNetworkDiagnostics(uid)
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Ошибка диагностики"
            } finally {
                _isRunningNetworkCheck.value = false
            }
        }
    }

    fun checkSingleProviderHealth(provider: LlmProviderEntity) {
        val uid = _activeUserId.value ?: return
        if (_checkingProviderId.value != null) return
        viewModelScope.launch {
            _checkingProviderId.value = provider.id
            try {
                val res = repo.checkSingleProvider(uid, provider)
                _statusMessage.value = if (res.success) {
                    "${provider.name}: OK (${res.latencyMs} мс)"
                } else {
                    "${provider.name}: ${res.error ?: "недоступен"}"
                }
            } finally {
                _checkingProviderId.value = null
            }
        }
    }

    fun retryPendingRequest(entry: PendingRequestEntry) {
        val uid = _activeUserId.value ?: return
        if (_isSendingChat.value) return
        viewModelScope.launch {
            _isSendingChat.value = true
            try {
                repo.sendChatMessage(
                    userId = uid,
                    characterId = entry.characterId,
                    branchId = entry.branchId,
                    personaId = entry.personaId,
                    userMessage = entry.messageText,
                    mode = entry.mode,
                    temperature = entry.temperature,
                    maxTokens = entry.maxTokens,
                    onStreamChunk = { chunk -> _streamingBotText.value = chunk }
                )
                repo.dismissPendingRequest(entry.id)
                _statusMessage.value = if (_appLanguage.value == "en") "Queued message sent" else "Отложенный запрос выполнен"
            } catch (e: Exception) {
                repo.networkManager.markPendingAttemptFailed(entry.id, e.localizedMessage ?: "Ошибка повтора")
                _statusMessage.value = e.localizedMessage ?: "Не удалось повторить запрос"
            } finally {
                _streamingBotText.value = null
                _isSendingChat.value = false
            }
        }
    }

    fun dismissPendingRequest(requestId: String) {
        repo.dismissPendingRequest(requestId)
    }

    fun clearPendingRequests() {
        repo.clearPendingRequests()
    }

    fun providerHealthKey(provider: LlmProviderEntity): String =
        repo.providerManager.keyForProvider(provider.id, provider.apiUrl)

    fun deleteImageProviderKey() {
        val uid = _activeUserId.value ?: return
        repo.deleteImageProviderKey(uid)
        _statusMessage.value = "API-ключ Image Provider удалён"
    }

    fun deleteVoiceProviderKey() {
        val uid = _activeUserId.value ?: return
        repo.deleteVoiceProviderKey(uid)
        _statusMessage.value = "API-ключ Voice Provider удалён"
    }

    fun exportUserData(uri: Uri) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            val res = repo.exportUserDataToUri(uid, uri)
            res.onSuccess { summary ->
                _statusMessage.value = if (_appLanguage.value == "en") {
                    "Backup saved (no API keys): ${summary.charactersCount} chars, ${summary.chatMessagesCount} messages, ${summary.memoriesCount} memories"
                } else {
                    "Копия сохранена (без API-ключей): ${summary.charactersCount} перс., ${summary.chatMessagesCount} сообщ., ${summary.memoriesCount} пам."
                }
            }.onFailure { err ->
                _statusMessage.value = if (_appLanguage.value == "en") {
                    "Export failed: ${err.localizedMessage ?: "unknown error"}"
                } else {
                    "Ошибка экспорта: ${err.localizedMessage ?: "неизвестно"}"
                }
            }
        }
    }

    fun restoreUserData(
        uri: Uri,
        mode: com.example.data.backup.BackupRestoreMode = com.example.data.backup.BackupRestoreMode.SKIP_DUPLICATES
    ) {
        val uid = _activeUserId.value ?: return
        viewModelScope.launch {
            val res = repo.restoreUserDataFromUri(uid, uri, mode)
            res.onSuccess { summary ->
                _appLanguage.value = repo.getAppLanguage()
                _nsfwEnabled.value = repo.isNsfwEnabled(uid)
                _autoMemoryEnabled.value = repo.isAutoMemoryEnabled(uid)
                _memoryContextLimit.value = repo.getMemoryContextLimit(uid)
                _emotionEngineEnabled.value = repo.isEmotionEngineEnabled(uid)
                _globalNarrativeSettings.value = repo.getGlobalNarrativeSettings(uid)
                val skippedSuffixRu = if (summary.skippedDuplicatesCount > 0) ", пропущено дублей: ${summary.skippedDuplicatesCount}" else ""
                val skippedSuffixEn = if (summary.skippedDuplicatesCount > 0) ", skipped dupes: ${summary.skippedDuplicatesCount}" else ""
                _statusMessage.value = if (_appLanguage.value == "en") {
                    "Restored: ${summary.charactersCount} chars, ${summary.chatMessagesCount} msgs, ${summary.worldsCount} worlds$skippedSuffixEn"
                } else {
                    "Восстановлено: ${summary.charactersCount} перс., ${summary.chatMessagesCount} сообщ., ${summary.worldsCount} миров$skippedSuffixRu"
                }
            }.onFailure { err ->
                _statusMessage.value = if (_appLanguage.value == "en") {
                    "Restore failed: ${err.localizedMessage ?: "unknown error"}"
                } else {
                    "Ошибка восстановления: ${err.localizedMessage ?: "неизвестно"}"
                }
            }
        }
    }

    override fun onCleared() {
        cancelChatGeneration()
        stopRoomAutoMode()
        repo.cleanup()
        super.onCleared()
    }
}
