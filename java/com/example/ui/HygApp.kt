package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.components.GlobalThemeCustomizationDialog
import com.example.ui.components.OnboardingTutorialDialog
import com.example.ui.components.PortalAvatar
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.i18n.trFor
import com.example.ui.screens.*
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HygTheme
import kotlinx.coroutines.launch

sealed interface HygRoute {
    data object Home : HygRoute
    data object Chats : HygRoute
    data class CharacterChat(val characterId: Long) : HygRoute
    data object Personas : HygRoute
    data class PersonaEditor(val personaId: Long? = null) : HygRoute
    data class Memory(val initialCharacterId: Long? = null) : HygRoute
    data object Rooms : HygRoute
    data class RoomDetail(val roomId: Long) : HygRoute
    data object Characters : HygRoute
    data class CharacterEditor(val characterId: Long? = null) : HygRoute
    data class CharacterDevelopment(val characterId: Long) : HygRoute
    data object Worlds : HygRoute
    data class WorldDetail(val worldId: Long) : HygRoute
    data class WorldEditor(val worldId: Long? = null) : HygRoute
    data object Lorebook : HygRoute
    data class LoreEditor(val entryId: Long? = null) : HygRoute
    data object AiRouter : HygRoute
    data object NarrativeSettings : HygRoute
    data object NetworkSettings : HygRoute
    data object LocalModels : HygRoute
    data object ArtGallery : HygRoute
    data object Profile : HygRoute
}

private data class DrawerSection(
    val titleRu: String,
    val titleEn: String,
    val route: HygRoute,
    val icon: ImageVector,
    val tag: String
) {
    fun localizedTitle(lang: String): String = trFor(lang, titleRu, titleEn)
}

private val TOP_SECTIONS = listOf(
    DrawerSection("Главная", "Home", HygRoute.Home, Icons.Default.Home, "nav_home"),
    DrawerSection("Чаты", "Chats", HygRoute.Chats, Icons.AutoMirrored.Filled.Chat, "nav_chats"),
    DrawerSection("Персоны", "Personas", HygRoute.Personas, Icons.Default.Face, "nav_personas"),
    DrawerSection("Память", "Memory", HygRoute.Memory(), Icons.Default.Psychology, "nav_memory"),
    DrawerSection("Комнаты", "Rooms", HygRoute.Rooms, Icons.Default.MeetingRoom, "nav_rooms"),
    DrawerSection("Персонажи", "Characters", HygRoute.Characters, Icons.Default.Groups, "nav_characters"),
    DrawerSection("Миры", "Worlds", HygRoute.Worlds, Icons.Default.Public, "nav_worlds"),
    DrawerSection("Лорбук", "Lorebook", HygRoute.Lorebook, Icons.Default.AutoStories, "nav_lorebook"),
    DrawerSection("ИИ-Роутер", "AI Router", HygRoute.AiRouter, Icons.Default.Hub, "nav_ai_router"),
    DrawerSection("Сеть и подключение", "Network", HygRoute.NetworkSettings, Icons.Default.Wifi, "nav_network_settings"),
    DrawerSection("Библиотека моделей", "Model Library", HygRoute.LocalModels, Icons.Default.Memory, "nav_local_models"),
    DrawerSection("Галерея артов", "Art Gallery", HygRoute.ArtGallery, Icons.Default.Palette, "nav_art_gallery"),
    DrawerSection("Квартира", "Profile", HygRoute.Profile, Icons.Default.Settings, "nav_profile")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HygApp(
    viewModel: HygViewModel = viewModel()
) {
    val showCover by viewModel.showCover.collectAsStateWithLifecycle()
    val activeUserId by viewModel.activeUserId.collectAsStateWithLifecycle()
    val nsfwEnabled by viewModel.nsfwEnabled.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isUsingSampleAi by viewModel.isUsingSampleAi.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val isImportingCai by viewModel.isImportingCai.collectAsStateWithLifecycle()
    val caiImportError by viewModel.caiImportError.collectAsStateWithLifecycle()
    val caiWebFallbackUrl by viewModel.caiWebFallbackUrl.collectAsStateWithLifecycle()
    val appThemeConfig by viewModel.appThemeConfig.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val showOnboarding by viewModel.showOnboarding.collectAsStateWithLifecycle()
    var showGlobalThemeDialog by remember { mutableStateOf(false) }


    val characters by viewModel.characters.collectAsStateWithLifecycle()
    val worlds by viewModel.worlds.collectAsStateWithLifecycle()
    val allCharacterRelationships by viewModel.allCharacterRelationships.collectAsStateWithLifecycle()
    val personas by viewModel.personas.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val loreEntries by viewModel.loreEntries.collectAsStateWithLifecycle()
    val rooms by viewModel.rooms.collectAsStateWithLifecycle()
    val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
    val allLoreLinks by viewModel.allLoreLinks.collectAsStateWithLifecycle()
    val triggers by viewModel.triggers.collectAsStateWithLifecycle()
    val autoMemoryEnabled by viewModel.autoMemoryEnabled.collectAsStateWithLifecycle()
    val memoryContextLimit by viewModel.memoryContextLimit.collectAsStateWithLifecycle()
    val lastRecalledMemories by viewModel.lastRecalledMemories.collectAsStateWithLifecycle()

    val activeChatCharacter by viewModel.activeChatCharacter.collectAsStateWithLifecycle()
    val activeBranchId by viewModel.activeBranchId.collectAsStateWithLifecycle()
    val activeChatBranches by viewModel.activeChatBranches.collectAsStateWithLifecycle()
    val activeChatHistory by viewModel.activeChatHistory.collectAsStateWithLifecycle()
    val activeChatResponseVersions by viewModel.activeChatResponseVersions.collectAsStateWithLifecycle()
    val activeChatArchives by viewModel.activeChatArchives.collectAsStateWithLifecycle()
    val activeChatPersonaId by viewModel.activeChatPersonaId.collectAsStateWithLifecycle()
    val chatTemperature by viewModel.chatTemperature.collectAsStateWithLifecycle()
    val chatMode by viewModel.chatMode.collectAsStateWithLifecycle()
    val chatLength by viewModel.chatLength.collectAsStateWithLifecycle()
    val isSendingChat by viewModel.isSendingChat.collectAsStateWithLifecycle()

    val activeRoom by viewModel.activeRoom.collectAsStateWithLifecycle()
    val activeRoomCharacters by viewModel.activeRoomCharacters.collectAsStateWithLifecycle()
    val activeRoomMessages by viewModel.activeRoomMessages.collectAsStateWithLifecycle()
    val isSendingRoomChat by viewModel.isSendingRoomChat.collectAsStateWithLifecycle()
    val isRoomAutoMode by viewModel.isRoomAutoMode.collectAsStateWithLifecycle()

    val characterRelationships by viewModel.characterRelationships.collectAsStateWithLifecycle()
    val characterGoals by viewModel.characterGoals.collectAsStateWithLifecycle()
    val activeChatTheme by viewModel.activeChatTheme.collectAsStateWithLifecycle()
    val activeRoomTheme by viewModel.activeRoomTheme.collectAsStateWithLifecycle()
    val homeCustomization by viewModel.homeCustomization.collectAsStateWithLifecycle()

    val emotionEngineEnabled by viewModel.emotionEngineEnabled.collectAsStateWithLifecycle()
    val allEmotions by viewModel.allEmotions.collectAsStateWithLifecycle()
    val activeChatEmotion by viewModel.activeChatEmotion.collectAsStateWithLifecycle()
    val streamingBotText by viewModel.streamingBotText.collectAsStateWithLifecycle()
    val activeRoomMemories by viewModel.activeRoomMemories.collectAsStateWithLifecycle()
    val llmProviders by viewModel.llmProviders.collectAsStateWithLifecycle()
    val llmTaskRoutes by viewModel.llmTaskRoutes.collectAsStateWithLifecycle()
    val llmUsageLogs by viewModel.llmUsageLogs.collectAsStateWithLifecycle()
    val testingConnection by viewModel.testingConnection.collectAsStateWithLifecycle()
    val lastConnectionTestResult by viewModel.lastConnectionTestResult.collectAsStateWithLifecycle()
    val keyVersion by viewModel.keyVersion.collectAsStateWithLifecycle()
    val globalNarrativeSettings by viewModel.globalNarrativeSettings.collectAsStateWithLifecycle()
    val activeChatNarrativeOverride by viewModel.activeChatNarrativeOverride.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val networkMode by viewModel.networkMode.collectAsStateWithLifecycle()
    val providerHealthMap by viewModel.providerHealthMap.collectAsStateWithLifecycle()
    val pendingRequests by viewModel.pendingRequests.collectAsStateWithLifecycle()
    val lastDiagnosticReport by viewModel.lastDiagnosticReport.collectAsStateWithLifecycle()
    val lastContextInspection by viewModel.lastContextInspection.collectAsStateWithLifecycle()
    val isRunningNetworkCheck by viewModel.isRunningNetworkCheck.collectAsStateWithLifecycle()
    val checkingProviderId by viewModel.checkingProviderId.collectAsStateWithLifecycle()

    val localModels by viewModel.localModels.collectAsStateWithLifecycle()
    val localDownloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val preferLocalLlm by viewModel.preferLocalLlm.collectAsStateWithLifecycle()
    val loadedLlamaModelId by viewModel.loadedLlamaModelId.collectAsStateWithLifecycle()
    val loadedSdModelId by viewModel.loadedSdModelId.collectAsStateWithLifecycle()
    val sdProgressText by viewModel.sdProgressText.collectAsStateWithLifecycle()
    val testingLocalModelId by viewModel.testingLocalModelId.collectAsStateWithLifecycle()
    val localModelTestResult by viewModel.localModelTestResult.collectAsStateWithLifecycle()
    val deviceInfo by viewModel.deviceInfo.collectAsStateWithLifecycle()
    val artGenerations by viewModel.artGenerations.collectAsStateWithLifecycle()
    val imageProviderConfig by viewModel.imageProviderConfig.collectAsStateWithLifecycle()
    val voiceProviderConfig by viewModel.voiceProviderConfig.collectAsStateWithLifecycle()
    val isGeneratingArt by viewModel.isGeneratingArt.collectAsStateWithLifecycle()
    val lastGeneratedArt by viewModel.lastGeneratedArt.collectAsStateWithLifecycle()
    val artError by viewModel.artError.collectAsStateWithLifecycle()
    val testingImageProvider by viewModel.testingImageProvider.collectAsStateWithLifecycle()
    val imageTestResult by viewModel.imageTestResult.collectAsStateWithLifecycle()
    val testingVoiceProvider by viewModel.testingVoiceProvider.collectAsStateWithLifecycle()
    val voiceTestResult by viewModel.voiceTestResult.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    HygTheme(themeConfig = appThemeConfig) {
        CompositionLocalProvider(LocalAppLanguage provides appLanguage) {
        if (showCover) {
            PortalCoverScreen(
                appLanguage = appLanguage,
                onSetLanguage = { viewModel.setAppLanguage(it) },
                onEnter = { viewModel.dismissCover() }
            )
            return@CompositionLocalProvider
        }

        if (activeUserId == null) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0)
            ) { _ ->
                AuthScreen(
                    authError = authError,
                    appLanguage = appLanguage,
                    onSetLanguage = { viewModel.setAppLanguage(it) },
                    onClearError = { viewModel.clearAuthError() },
                    onLogin = { u -> viewModel.login(u) {} }
                )
            }
            return@CompositionLocalProvider
        }

    var backStack by remember(activeUserId) { mutableStateOf<List<HygRoute>>(listOf(HygRoute.Home)) }
    val currentRoute = backStack.lastOrNull() ?: HygRoute.Home

    val popBack: () -> Unit = {
        if (currentRoute is HygRoute.RoomDetail) viewModel.stopRoomAutoMode()
        if (backStack.size > 1) {
            backStack = backStack.dropLast(1)
        }
    }

    BackHandler(enabled = backStack.size > 1) {
        popBack()
    }

    fun navigateTopLevel(route: HygRoute) {
        if (route !is HygRoute.RoomDetail) viewModel.stopRoomAutoMode()
        backStack = if (route == HygRoute.Home) listOf(HygRoute.Home) else listOf(HygRoute.Home, route)
    }

    fun pushRoute(route: HygRoute) {
        backStack = backStack + route
    }

    fun openCharacterChat(characterId: Long) {
        viewModel.openChat(characterId)
        pushRoute(HygRoute.CharacterChat(characterId))
    }

    fun openCharacterEditor(characterId: Long?) {
        if (characterId != null) {
            viewModel.selectCharacterForRelationships(characterId)
        }
        pushRoute(HygRoute.CharacterEditor(characterId))
    }

    fun openRoom(roomId: Long) {
        viewModel.openRoom(roomId)
        pushRoute(HygRoute.RoomDetail(roomId))
    }

    fun navigateByString(key: String) {
        when (key) {
            "home" -> navigateTopLevel(HygRoute.Home)
            "chats" -> navigateTopLevel(HygRoute.Chats)
            "personas" -> navigateTopLevel(HygRoute.Personas)
            "memory" -> navigateTopLevel(HygRoute.Memory())
            "rooms" -> navigateTopLevel(HygRoute.Rooms)
            "characters" -> navigateTopLevel(HygRoute.Characters)
            "worlds" -> navigateTopLevel(HygRoute.Worlds)
            "lore" -> navigateTopLevel(HygRoute.Lorebook)
            "ai_router" -> navigateTopLevel(HygRoute.AiRouter)
            "network_settings" -> navigateTopLevel(HygRoute.NetworkSettings)
            "local_models" -> navigateTopLevel(HygRoute.LocalModels)
            "art_gallery" -> navigateTopLevel(HygRoute.ArtGallery)
            "profile" -> navigateTopLevel(HygRoute.Profile)
        }
    }

    val isFullScreenChat = currentRoute is HygRoute.CharacterChat || currentRoute is HygRoute.RoomDetail
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val routeTitle = when (currentRoute) {
        HygRoute.Home -> homeCustomization?.heroTitle?.ifBlank { "IF10" } ?: "IF10"
        HygRoute.Chats -> tr("Чаты", "Chats")
        is HygRoute.CharacterChat -> activeChatCharacter?.name ?: tr("Чат", "Chat")
        HygRoute.Personas -> tr("Персоны", "Personas")
        is HygRoute.PersonaEditor -> if (currentRoute.personaId == null) tr("Новая персона", "New Persona") else tr("Персона", "Persona")
        is HygRoute.Memory -> tr("Память", "Memory")
        HygRoute.Rooms -> tr("Комнаты", "Rooms")
        is HygRoute.RoomDetail -> activeRoom?.name ?: tr("Комната", "Room")
        HygRoute.Characters -> tr("Персонажи", "Characters")
        is HygRoute.CharacterEditor -> if (currentRoute.characterId == null) tr("Новый персонаж", "New Character") else tr("Персонаж", "Character")
        is HygRoute.CharacterDevelopment -> tr("Развитие личности", "Character Development")
        HygRoute.Worlds -> tr("Миры", "Worlds")
        is HygRoute.WorldDetail -> worlds.find { it.id == currentRoute.worldId }?.name ?: tr("Мир", "World")
        is HygRoute.WorldEditor -> if (currentRoute.worldId == null) tr("Новый мир", "New World") else tr("Мир", "World")
        HygRoute.Lorebook -> tr("Лорбук", "Lorebook")
        is HygRoute.LoreEditor -> if (currentRoute.entryId == null) tr("Новая запись", "New Entry") else tr("Лорбук", "Lorebook")
        HygRoute.AiRouter -> tr("ИИ-Роутер", "AI Router")
        HygRoute.NarrativeSettings -> tr("Стиль повествования", "Narrative Style")
        HygRoute.NetworkSettings -> tr("Сеть и подключение", "Network & Connection")
        HygRoute.LocalModels -> tr("Библиотека моделей", "Model Library")
        HygRoute.ArtGallery -> tr("Галерея артов", "Art Gallery")
        HygRoute.Profile -> tr("Квартира", "Profile")
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedScreen = maxWidth >= 840.dp

        val mainContent: @Composable (Modifier) -> Unit = { containerModifier ->
            Scaffold(
                modifier = containerModifier.imePadding(),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = if (isFullScreenChat) {
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                } else {
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                },
                topBar = {
                    if (!isFullScreenChat) {
                        TopAppBar(
                            title = {
                                Text(
                                    text = routeTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            navigationIcon = {
                                if (backStack.size > 1 && currentRoute !is HygRoute.Chats &&
                                    currentRoute !is HygRoute.Personas && currentRoute !is HygRoute.Memory &&
                                    currentRoute !is HygRoute.Rooms && currentRoute !is HygRoute.Characters &&
                                    currentRoute !is HygRoute.Worlds &&
                                    currentRoute !is HygRoute.Lorebook && currentRoute !is HygRoute.AiRouter &&
                                    currentRoute !is HygRoute.NetworkSettings &&
                                    currentRoute !is HygRoute.LocalModels && currentRoute !is HygRoute.ArtGallery &&
                                    currentRoute !is HygRoute.Profile
                                ) {
                                    IconButton(onClick = popBack, modifier = Modifier.testTag("topbar_back_btn")) {
                                        Icon(Icons.Default.ArrowBackIosNew, contentDescription = tr("Назад", "Back"))
                                    }
                                } else if (!isExpandedScreen) {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("open_drawer_btn")
                                    ) {
                                        Icon(Icons.Default.Menu, contentDescription = tr("Меню", "Menu"))
                                    }
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { showGlobalThemeDialog = true },
                                    modifier = Modifier.testTag("global_theme_picker_btn")
                                ) {
                                    Icon(
                                        Icons.Default.Palette,
                                        contentDescription = tr("Оформление всех вкладок", "All-Tabs Theme"),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                currentUser?.let { u ->
                                    IconButton(onClick = { navigateTopLevel(HygRoute.Profile) }) {
                                        PortalAvatar(u.avatar, "◌", size = 32.dp)
                                    }
                                }
                            }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .let {
                                if (isFullScreenChat) it else it.widthIn(max = 920.dp)
                            }
                    ) {
                        when (val route = currentRoute) {
                            HygRoute.Home -> HomeScreen(
                                username = currentUser?.displayName ?: currentUser?.username ?: "Путник",
                                characters = characters,
                                recentSessions = chatSessions,
                                worldsCount = worlds.size,
                                roomsCount = rooms.size,
                                loreCount = loreEntries.size,
                                isUsingSampleAi = isUsingSampleAi,
                                customization = homeCustomization,
                                onPickImageUri = { uri -> viewModel.importLocalImage(uri) },
                                onSaveCustomization = { viewModel.saveHomeCustomization(it) },
                                onResetCustomization = { viewModel.resetHomeCustomization() },
                                onOpenCharacterChat = { openCharacterChat(it) },
                                onCreateCharacter = { openCharacterEditor(null) },
                                onNavigateTo = { navigateByString(it) }
                            )

                            HygRoute.Chats -> ChatsListScreen(
                                sessions = chatSessions,
                                characters = characters,
                                onOpenChat = { openCharacterChat(it) },
                                onDeleteChat = { viewModel.deleteChatWithCharacter(it) },
                                onGoCharacters = { navigateTopLevel(HygRoute.Characters) }
                            )

                            is HygRoute.CharacterChat -> CharacterChatScreen(
                                character = activeChatCharacter,
                                characterWorld = activeChatCharacter?.worldId?.let { wid -> worlds.find { it.id == wid } },
                                userAvatar = currentUser?.avatar,
                                userId = activeUserId ?: 0L,
                                voiceEngine = viewModel.voiceEngine,
                                characterArts = artGenerations.filter { it.characterId == route.characterId },
                                imageEngineMode = imageProviderConfig?.engineMode ?: "cloud",
                                isGeneratingArt = isGeneratingArt,
                                sdProgressText = sdProgressText,
                                lastGeneratedArt = lastGeneratedArt,
                                artError = artError,
                                onAnalyzeArtContext = { viewModel.analyzeChatArtContext(route.characterId) },
                                onGenerateArt = { scene, extra, engine ->
                                    viewModel.generateManualArt(
                                        characterId = route.characterId,
                                        roomId = null,
                                        scenePrompt = scene,
                                        extraPrompt = extra,
                                        overrideEngineMode = engine
                                    )
                                },
                                onClearArtDialogState = { viewModel.clearArtDialogState() },
                                onOpenArtGallery = { navigateTopLevel(HygRoute.ArtGallery) },
                                personas = personas,
                                activePersonaId = activeChatPersonaId,
                                history = activeChatHistory,
                                branches = activeChatBranches,
                                activeBranchId = activeBranchId,
                                archives = activeChatArchives,
                                triggers = triggers,
                                chatTheme = activeChatTheme,
                                temperature = chatTemperature,
                                mode = chatMode,
                                lengthMode = chatLength,
                                isSending = isSendingChat,
                                isUsingSampleAi = isUsingSampleAi,
                                nsfwEnabled = nsfwEnabled,
                                characterMemoriesCount = memories.count {
                                    it.isEnabled && (it.characterId == null || it.characterId == route.characterId)
                                },
                                lastRecalledMemories = lastRecalledMemories,
                                contextInspection = lastContextInspection,
                                autoMemoryEnabled = autoMemoryEnabled,
                                memoryContextLimit = memoryContextLimit,
                                isExtractingMemory = isGenerating,
                                activeEmotion = activeChatEmotion,
                                emotionEngineEnabled = emotionEngineEnabled,
                                streamingText = streamingBotText,
                                onSetNsfwEnabled = { viewModel.setNsfwEnabled(it) },
                                onToggleEmotionEngine = { viewModel.setEmotionEngineEnabled(it) },
                                onUpdateEmotion = { viewModel.updateCharacterEmotion(it) },
                                onResetEmotion = { viewModel.resetCharacterEmotion(route.characterId) },
                                onTriggerAutonomousTurn = { viewModel.triggerAutonomousTurn() },
                                onSummarizeChatHistory = { viewModel.summarizeChatHistory() },
                                onToggleAutoMemory = { viewModel.setAutoMemoryEnabled(it) },
                                onMemoryContextLimitChange = { viewModel.setMemoryContextLimit(it) },
                                onPinMessageToMemory = { text, isBot ->
                                    viewModel.pinMessageToMemory(route.characterId, text, isBot)
                                },
                                onExtractMemoriesFromChat = {
                                    viewModel.extractMemoriesFromChat(route.characterId)
                                },
                                onToggleWorldMilestone = { wid, idx -> viewModel.toggleWorldMilestone(wid, idx) },
                                onOpenWorldDetail = { wid -> pushRoute(HygRoute.WorldDetail(wid)) },
                                onBack = popBack,
                                onSelectPersona = { viewModel.setChatPersona(it) },
                                onSelectBranch = { viewModel.selectBranch(it) },
                                onForkBranch = { name, entryId -> viewModel.forkBranchFromEntry(name, entryId) },
                                onDeleteBranch = { viewModel.deleteBranch(it) },
                                onRewindToEntry = { viewModel.rewindToEntry(it) },
                                onAddTrigger = { word, action, rep, cid -> viewModel.addTrigger(word, action, rep, cid) },
                                onDeleteTrigger = { viewModel.deleteTrigger(it) },
                                onGenerateLoreFromChat = { viewModel.generateLoreFromChat(route.characterId) },
                                onTemperatureChange = { viewModel.setChatTemperature(it) },
                                onModeChange = { viewModel.setChatMode(it) },
                                onLengthChange = { viewModel.setChatLength(it) },
                                onSendMessage = { text, onSent -> viewModel.sendChatMessage(text, onSent) },
                                onCancelGeneration = { viewModel.cancelChatGeneration() },
                                onEditMessage = { entryId, isBot, text ->
                                    viewModel.editMessage(entryId, isBot, text)
                                },
                                onDeleteMessage = { entryId, isBot ->
                                    viewModel.deleteChatMessage(entryId, isBot)
                                },
                                onRegenerateEntry = { viewModel.regenerateEntry(it) },
                                onClearChat = { viewModel.clearActiveChat() },
                                onSaveArchive = { viewModel.saveCurrentChatToArchive() },
                                onRestoreArchive = { viewModel.restoreArchive(it) },
                                onDeleteArchive = { viewModel.deleteArchive(it) },
                                onDeleteAllArchives = { viewModel.deleteAllArchives() },
                                onPickImageUri = { uri -> viewModel.importLocalImage(uri) },
                                onSaveChatTheme = { viewModel.saveChatTheme("character", route.characterId, it) },
                                onResetChatTheme = { viewModel.resetChatTheme("character", route.characterId) },
                                onOpenMemory = { pushRoute(HygRoute.Memory(route.characterId)) },
                                onOpenLore = { pushRoute(HygRoute.Lorebook) },
                                onOpenEditor = { openCharacterEditor(it) },
                                onOpenAiRouter = { pushRoute(HygRoute.AiRouter) },
                                onOpenLocalModels = { pushRoute(HygRoute.LocalModels) },
                                narrativeGlobalSettings = globalNarrativeSettings,
                                narrativeChatOverride = activeChatNarrativeOverride,
                                onUpdateChatNarrativeOverride = { viewModel.updateActiveChatNarrativeOverride(it) },
                                onResetChatNarrativeToGlobal = { viewModel.resetActiveChatNarrativeToGlobal() },
                                onOpenNarrativeSettings = { pushRoute(HygRoute.NarrativeSettings) },
                                responseVersionsByEntry = activeChatResponseVersions,
                                onSwitchResponseVersion = { entryId, versionId, onConflict ->
                                    viewModel.switchResponseVersion(entryId, versionId, onConflict)
                                },
                                onDeleteResponseVersion = { entryId, versionId ->
                                    viewModel.deleteResponseVersion(entryId, versionId)
                                },
                                onEditMemory = { mem, newContent ->
                                    viewModel.updateMemoryContent(mem, newContent)
                                }
                            )

                            HygRoute.Characters -> CharactersListScreen(
                                characters = characters,
                                worlds = worlds,
                                rooms = rooms,
                                isImportingCai = isImportingCai,
                                caiImportError = caiImportError,
                                caiWebFallbackUrl = caiWebFallbackUrl,
                                onCreate = { openCharacterEditor(null) },
                                onImportCai = { raw, onDone ->
                                    viewModel.importCaiCharacter(raw) { onDone() }
                                },
                                onOpenCaiWebFallback = { raw -> viewModel.openCaiWebFallback(raw) },
                                onDismissCaiWebFallback = { viewModel.dismissCaiWebFallback() },
                                onImportCaiFromWebView = { pageUrl, payload, onDone ->
                                    viewModel.importCaiFromWebView(pageUrl, payload) { onDone() }
                                },
                                onClearCaiImportState = { viewModel.clearCaiImportState() },
                                onEdit = { openCharacterEditor(it) },
                                onChat = { openCharacterChat(it) },
                                onOpenRoom = { openRoom(it) },
                                onDelete = { viewModel.deleteCharacter(it) }
                            )

                            is HygRoute.CharacterEditor -> CharacterEditorScreen(
                                existingCharacter = route.characterId?.let { cid -> characters.find { it.id == cid } },
                                allCharacters = characters,
                                personas = personas,
                                worlds = worlds,
                                rooms = rooms,
                                relationships = characterRelationships,
                                goalsList = characterGoals,
                                isGenerating = isGenerating,
                                isUsingSampleAi = isUsingSampleAi,
                                voiceEngine = viewModel.voiceEngine,
                                onPickImageUri = { uri -> viewModel.importLocalImage(uri) },
                                onGenerateDraft = { prompt, fastMode, cb -> viewModel.generateCharacterDraft(prompt, fastMode, cb) },
                                onAddRelationship = { cid, oid, type, desc, strength ->
                                    viewModel.addCharacterRelationship(cid, oid, type, desc, strength)
                                },
                                onAddPersonaRelationship = { cid, pid, type, desc, strength ->
                                    viewModel.addPersonaRelationship(cid, pid, type, desc, strength)
                                },
                                onToggleRelationshipLock = { rel -> viewModel.toggleRelationshipManualLock(rel) },
                                onDeleteRelationship = { viewModel.deleteCharacterRelationship(it) },
                                onToggleGoalPause = { viewModel.toggleGoalPause(it) },
                                onAdjustGoalPriority = { gid, delta -> viewModel.adjustGoalPriority(gid, delta) },
                                onAbandonGoal = { viewModel.abandonGoal(it) },
                                onDeleteGoal = { viewModel.deleteGoal(it) },
                                onOpenDevelopment = { cid -> pushRoute(HygRoute.CharacterDevelopment(cid)) },
                                onSave = { existingId, name, role, desc, pers, temp, back, app, voice, speech, goals, secrets, userRel, greet, traits, avatar, worldId, roomId, isPublic, autonomous, faceHairEyes, bodyBuild, distinguishingFeatures, baseOutfit, referenceImagesJson, voiceEnabled, voiceProviderType, voiceId, voiceName, voicePitch, voiceRate, voiceIntonation, voiceEmotionalColoring ->
                                    viewModel.saveCharacter(
                                        existingId = existingId,
                                        name = name,
                                        role = role,
                                        description = desc,
                                        personality = pers,
                                        temperament = temp,
                                        backstory = back,
                                        appearance = app,
                                        voice = voice,
                                        speechStyle = speech,
                                        goals = goals,
                                        fearsAndSecrets = secrets,
                                        userRelation = userRel,
                                        greeting = greet,
                                        keyTraits = traits,
                                        avatar = avatar,
                                        worldId = worldId,
                                        roomId = roomId,
                                        isPublic = isPublic,
                                        autonomousEnabled = autonomous,
                                        faceHairEyes = faceHairEyes,
                                        bodyBuild = bodyBuild,
                                        distinguishingFeatures = distinguishingFeatures,
                                        baseOutfit = baseOutfit,
                                        referenceImagesJson = referenceImagesJson,
                                        voiceEnabled = voiceEnabled,
                                        voiceProviderType = voiceProviderType,
                                        voiceId = voiceId,
                                        voiceName = voiceName,
                                        voicePitch = voicePitch,
                                        voiceRate = voiceRate,
                                        voiceIntonation = voiceIntonation,
                                        voiceEmotionalColoring = voiceEmotionalColoring,
                                        onSaved = popBack
                                    )
                                },
                                onBack = popBack
                            )

                            is HygRoute.CharacterDevelopment -> {
                                val devChar = characters.find { it.id == route.characterId }
                                val uid = activeUserId
                                if (devChar != null && uid != null) {
                                    val devBranches by viewModel.observeBranchesForCharacter(devChar.id)
                                        .collectAsStateWithLifecycle(initialValue = emptyList())
                                    val devVm: CharacterDevelopmentViewModel = viewModel(
                                        key = "dev_${uid}_${devChar.id}",
                                        factory = CharacterDevelopmentViewModel.Factory(
                                            repository = viewModel.characterDevelopmentRepository,
                                            userId = uid,
                                            character = devChar
                                        )
                                    )
                                    CharacterDevelopmentScreen(
                                        viewModel = devVm,
                                        branches = devBranches,
                                        onBack = popBack
                                    )
                                }
                            }

                            HygRoute.Worlds -> WorldsListScreen(
                                worlds = worlds,
                                characters = characters,
                                rooms = rooms,
                                onCreate = { pushRoute(HygRoute.WorldEditor(null)) },
                                onOpenDetail = { pushRoute(HygRoute.WorldDetail(it)) },
                                onEdit = { pushRoute(HygRoute.WorldEditor(it)) },
                                onDelete = { viewModel.deleteWorld(it) }
                            )

                            is HygRoute.WorldDetail -> WorldDetailScreen(
                                world = worlds.find { it.id == route.worldId },
                                allCharacters = characters,
                                rooms = rooms,
                                loreEntries = loreEntries,
                                allRelationships = allCharacterRelationships,
                                onBack = popBack,
                                onEdit = { pushRoute(HygRoute.WorldEditor(it)) },
                                onOpenCharacterChat = { openCharacterChat(it) },
                                onEditCharacter = { openCharacterEditor(it) },
                                onAssignCharacterToWorld = { cid, wid -> viewModel.assignCharacterToWorld(cid, wid) },
                                onOpenRoom = { openRoom(it) },
                                onCreateRoom = { name, desc, wid, onDone -> viewModel.saveRoom(0L, name, desc, wid, onDone) },
                                onToggleMilestone = { wid, idx -> viewModel.toggleWorldMilestone(wid, idx) },
                                onAddMilestone = { wid, title, desc -> viewModel.addWorldMilestone(wid, title, desc) },
                                onAddRelationship = { cid, oid, type, desc, strength ->
                                    viewModel.addCharacterRelationship(cid, oid, type, desc, strength)
                                },
                                onDeleteRelationship = { viewModel.deleteCharacterRelationship(it) },
                                onRecordConsequence = { wid, txt -> viewModel.recordWorldConsequence(wid, txt) },
                                onOpenLore = { navigateTopLevel(HygRoute.Lorebook) }
                            )

                            is HygRoute.WorldEditor -> WorldEditorScreen(
                                existingWorld = route.worldId?.let { wid -> worlds.find { it.id == wid } },
                                isGenerating = isGenerating,
                                isUsingSampleAi = isUsingSampleAi,
                                onPickImageUri = { uri -> viewModel.importLocalImage(uri) },
                                onGenerateDraft = { prompt, mode, cb -> viewModel.generateWorldDraft(prompt, mode, cb) },
                                onSave = { existingId, name, worldMode, genre, desc, setting, rules, premise, milestonesJson, geography, worldHistory, organizations, npcsSummary, playerConsequences, avatar, isPublic ->
                                    viewModel.saveWorld(
                                        existingId = existingId,
                                        name = name,
                                        worldMode = worldMode,
                                        genre = genre,
                                        description = desc,
                                        setting = setting,
                                        rules = rules,
                                        storyPremise = premise,
                                        milestonesJson = milestonesJson,
                                        geography = geography,
                                        worldHistory = worldHistory,
                                        organizations = organizations,
                                        npcsSummary = npcsSummary,
                                        playerConsequences = playerConsequences,
                                        avatar = avatar,
                                        isPublic = isPublic,
                                        onSaved = popBack
                                    )
                                },
                                onBack = popBack
                            )

                            HygRoute.Personas -> PersonasListScreen(
                                personas = personas,
                                onCreate = { pushRoute(HygRoute.PersonaEditor(null)) },
                                onEdit = { pushRoute(HygRoute.PersonaEditor(it)) },
                                onActivate = { viewModel.activatePersona(it) },
                                onDelete = { viewModel.deletePersona(it) }
                            )

                            is HygRoute.PersonaEditor -> PersonaEditorScreen(
                                existingPersona = route.personaId?.let { pid -> personas.find { it.id == pid } },
                                onPickImageUri = { uri -> viewModel.importLocalImage(uri) },
                                onSave = { existingId, name, age, app, pers, back, skills, goal, avatar ->
                                    viewModel.savePersona(
                                        existingId, name, age, app, pers, back, skills, goal, avatar,
                                        onSaved = popBack
                                    )
                                },
                                onDelete = { pid ->
                                    viewModel.deletePersona(pid)
                                    popBack()
                                },
                                onBack = popBack
                            )

                            is HygRoute.Memory -> MemoriesScreen(
                                memories = memories,
                                characters = characters,
                                initialCharacterId = route.initialCharacterId,
                                autoMemoryEnabled = autoMemoryEnabled,
                                memoryContextLimit = memoryContextLimit,
                                isGenerating = isGenerating,
                                onToggleAutoMemory = { viewModel.setAutoMemoryEnabled(it) },
                                onMemoryContextLimitChange = { viewModel.setMemoryContextLimit(it) },
                                onSemanticSearch = { list, q -> viewModel.semanticFilterMemories(list, q) },
                                onSaveMemory = { content, imp, type, charId, existingId, cat, pinned, enabled, onDone ->
                                    viewModel.saveMemory(
                                        content = content,
                                        importance = imp,
                                        memoryType = type,
                                        characterId = charId,
                                        existingId = existingId,
                                        category = cat,
                                        isPinned = pinned,
                                        isEnabled = enabled,
                                        onSaved = onDone
                                    )
                                },
                                onTogglePinned = { viewModel.toggleMemoryPinned(it) },
                                onToggleEnabled = { viewModel.toggleMemoryEnabled(it) },
                                onExtractFromChat = { cid -> viewModel.extractMemoriesFromChat(cid) },
                                onConsolidateDuplicates = { cid -> viewModel.consolidateDuplicateMemories(cid) },
                                onDeleteMemory = { viewModel.deleteMemory(it) }
                            )

                            HygRoute.Rooms -> RoomsListScreen(
                                rooms = rooms,
                                worlds = worlds,
                                allCharacters = characters,
                                onOpenRoom = { openRoom(it) },
                                onSaveRoom = { id, name, desc, worldId, onDone ->
                                    viewModel.saveRoom(id, name, desc, worldId, onDone)
                                },
                                onDeleteRoom = { viewModel.deleteRoom(it) }
                            )

                            is HygRoute.RoomDetail -> RoomDetailScreen(
                                room = activeRoom,
                                roomCharacters = activeRoomCharacters,
                                allCharacters = characters,
                                worlds = worlds,
                                messages = activeRoomMessages,
                                chatTheme = activeRoomTheme,
                                isSending = isSendingRoomChat,
                                isAutoMode = isRoomAutoMode,
                                isUsingSampleAi = isUsingSampleAi,
                                nsfwEnabled = nsfwEnabled,
                                onSetNsfwEnabled = { viewModel.setNsfwEnabled(it) },
                                onBack = popBack,
                                onAddCharacterToRoom = { cid, rid -> viewModel.addCharacterToRoom(cid, rid) },
                                onRemoveCharacterFromRoom = { cid -> viewModel.removeCharacterFromRoom(cid) },
                                onEditRoom = { id, name, desc, worldId, onDone ->
                                    viewModel.saveRoom(id, name, desc, worldId, onDone)
                                },
                                onDeleteRoom = { viewModel.deleteRoom(it) },
                                onPickImageUri = { uri -> viewModel.importLocalImage(uri) },
                                onSaveChatTheme = { viewModel.saveChatTheme("room", route.roomId, it) },
                                onResetChatTheme = { viewModel.resetChatTheme("room", route.roomId) },
                                onSendMessage = { rid, msg, onSent -> viewModel.sendRoomMessage(rid, msg, onSent) },
                                onToggleAutoMode = { rid -> viewModel.toggleRoomAutoMode(rid) },
                                onStopAutoMode = { viewModel.stopRoomAutoMode() },
                                onToggleWorldMilestone = { wid, idx -> viewModel.toggleWorldMilestone(wid, idx) },
                                onOpenWorldDetail = { wid -> pushRoute(HygRoute.WorldDetail(wid)) },
                                roomMemories = activeRoomMemories,
                                contextInspection = lastContextInspection,
                                allEmotions = allEmotions,
                                onTriggerCharDialogue = { rid -> viewModel.triggerRoomCharacterDialogue(rid) },
                                onSaveRoomMemory = { rid, content, type -> viewModel.saveRoomMemory(rid, content, type) },
                                onExtractRoomMemories = { rid -> viewModel.extractRoomMemories(rid) },
                                onDeleteRoomMemory = { mid -> viewModel.deleteMemory(mid) },
                                onUpdateCharacterGoal = { cid, goal -> viewModel.updateCharacterGoal(cid, goal) },
                                userId = activeUserId ?: 0L,
                                voiceEngine = viewModel.voiceEngine,
                                imageEngineMode = imageProviderConfig?.engineMode ?: "cloud",
                                isGeneratingArt = isGeneratingArt,
                                sdProgressText = sdProgressText,
                                lastGeneratedArt = lastGeneratedArt,
                                artError = artError,
                                onAnalyzeArtContext = { cid -> viewModel.analyzeChatArtContext(cid, route.roomId) },
                                onGenerateArt = { cid, scene, extra, engine ->
                                    viewModel.generateManualArt(
                                        characterId = cid,
                                        roomId = route.roomId,
                                        scenePrompt = scene,
                                        extraPrompt = extra,
                                        overrideEngineMode = engine
                                    )
                                },
                                onClearArtDialogState = { viewModel.clearArtDialogState() },
                                onOpenArtGallery = { navigateTopLevel(HygRoute.ArtGallery) },
                                onDeleteMessage = { msgId -> viewModel.deleteRoomMessage(msgId) },
                                onOpenAiRouter = { pushRoute(HygRoute.AiRouter) },
                                onOpenLocalModels = { pushRoute(HygRoute.LocalModels) }
                            )

                            HygRoute.Lorebook -> LorebookScreen(
                                entries = loreEntries,
                                allLinks = allLoreLinks,
                                characters = characters,
                                worlds = worlds,
                                isGenerating = isGenerating,
                                onCreate = { pushRoute(HygRoute.LoreEditor(null)) },
                                onEdit = { pushRoute(HygRoute.LoreEditor(it)) },
                                onDelete = { viewModel.deleteLore(it) },
                                onAutoGenerateFromChat = { cid -> viewModel.generateLoreFromChat(cid) },
                                onAddLink = { src, tgt, type, note -> viewModel.addLoreLink(src, tgt, type, note) },
                                onDeleteLink = { viewModel.deleteLoreLink(it) }
                            )

                            is HygRoute.LoreEditor -> LoreEditorScreen(
                                existingEntry = route.entryId?.let { lid -> loreEntries.find { it.id == lid } },
                                allEntries = loreEntries,
                                characters = characters,
                                worlds = worlds,
                                rooms = rooms,
                                onSave = { existingId, title, content, type, cat, sub, imp, date, loc, tags, secret, cid, wid, rid, parentId ->
                                    viewModel.saveLore(
                                        existingId, title, content, type, cat, sub, imp,
                                        date, loc, tags, secret, cid, wid, rid, parentId,
                                        onSaved = popBack
                                    )
                                },
                                onBack = popBack
                            )

                            HygRoute.AiRouter -> AiRouterScreen(
                                providers = llmProviders,
                                taskRoutes = llmTaskRoutes,
                                usageLogs = llmUsageLogs,
                                testingConnection = testingConnection,
                                lastTestResult = lastConnectionTestResult,
                                keyVersion = keyVersion,
                                getMaskedKey = { pid -> viewModel.getProviderMaskedKey(pid) },
                                onClearTestResult = { viewModel.clearConnectionTestResult() },
                                onSaveProvider = { id, name, url, key, model, topP, timeout, streaming, inP, outP, isDef, onDone ->
                                    viewModel.saveProvider(id, name, url, key, model, topP, timeout, streaming, inP, outP, isDef, onDone)
                                },
                                onTestAndSaveProvider = { id, name, url, key, model, topP, timeout, streaming, inP, outP, isDef, onDone ->
                                    viewModel.testAndSaveProvider(id, name, url, key, model, topP, timeout, streaming, inP, outP, isDef, onDone)
                                },
                                onTestExistingProvider = { p -> viewModel.testExistingProvider(p) },
                                onSetDefaultProvider = { pid -> viewModel.setDefaultProvider(pid) },
                                onDeleteProvider = { pid -> viewModel.deleteProvider(pid) },
                                onSaveTaskRoute = { taskType, pid, model, topP, timeout, streaming, fPid, fModel ->
                                    viewModel.saveTaskRoute(taskType, pid, model, topP, timeout, streaming, fPid, fModel)
                                },
                                onClearUsageLogs = { viewModel.clearUsageLogs() },
                                imageConfig = imageProviderConfig,
                                imageMaskedKey = remember(imageProviderConfig?.updatedAt, keyVersion) {
                                    viewModel.getImageProviderMaskedKey()
                                },
                                testingImageProvider = testingImageProvider,
                                imageTestResult = imageTestResult,
                                onSaveImageProvider = { mode, pName, url, key, model, size, refs, timeout ->
                                    viewModel.saveImageProviderConfig(mode, pName, url, key, model, size, refs, timeout)
                                },
                                onTestImageProvider = { url, key, model, timeout ->
                                    viewModel.testImageProviderConnection(url, key, model, timeout)
                                },
                                voiceConfig = voiceProviderConfig,
                                voiceMaskedKey = remember(voiceProviderConfig?.updatedAt, keyVersion) {
                                    viewModel.getVoiceProviderMaskedKey()
                                },
                                testingVoiceProvider = testingVoiceProvider,
                                voiceTestResult = voiceTestResult,
                                onSaveVoiceProvider = { pName, url, key, model, defVoice, timeout ->
                                    viewModel.saveVoiceProviderConfig(pName, url, key, model, defVoice, timeout)
                                },
                                onTestVoiceProvider = { url, key, model, voiceId, timeout ->
                                    viewModel.testVoiceProviderConnection(url, key, model, voiceId, timeout)
                                },
                                narrativeSummaryBadge = globalNarrativeSettings.summaryBadge(),
                                onOpenNarrativeSettings = { pushRoute(HygRoute.NarrativeSettings) }
                            )

                            HygRoute.NarrativeSettings -> NarrativeSettingsScreen(
                                settings = globalNarrativeSettings,
                                onUpdateSettings = { viewModel.updateGlobalNarrativeSettings(it) },
                                onResetDefaults = { viewModel.resetGlobalNarrativeSettings() }
                            )

                            HygRoute.LocalModels -> LocalModelsScreen(
                                models = localModels,
                                downloadStates = localDownloadStates,
                                deviceInfo = deviceInfo,
                                preferLocalLlm = preferLocalLlm,
                                loadedLlamaModelId = loadedLlamaModelId,
                                loadedSdModelId = loadedSdModelId,
                                sdProgressText = sdProgressText,
                                testingLocalModelId = testingLocalModelId,
                                localModelTestResult = localModelTestResult,
                                onRefreshDevice = { viewModel.refreshDeviceInfo() },
                                onSetPreferLocalLlm = { viewModel.setPreferLocalLlm(it) },
                                onStartOrResumeDownload = { id -> viewModel.startOrResumeLocalModel(id) },
                                onPauseDownload = { id -> viewModel.pauseLocalModel(id) },
                                onDeleteModel = { id -> viewModel.deleteLocalModel(id) },
                                onImportModelFile = { id, uri -> viewModel.importLocalModelFile(id, uri) },
                                onImportCustomModel = { cat, uri -> viewModel.importCustomLocalModel(cat, uri) },
                                onActivateModel = { id -> viewModel.activateLocalModel(id) },
                                onDeactivateCategory = { cat -> viewModel.deactivateLocalModelCategory(cat) },
                                onTestModel = { id -> viewModel.testLocalModel(id) },
                                onClearTestResult = { viewModel.clearLocalModelTestResult() },
                                onUnloadLlama = { viewModel.unloadLlama() },
                                onUnloadSd = { viewModel.unloadStableDiffusion() }
                            )

                            HygRoute.ArtGallery -> ArtGalleryScreen(
                                arts = artGenerations,
                                characters = characters,
                                onDeleteArt = { id -> viewModel.deleteArt(id) },
                                onExportArt = { art, onSaf -> viewModel.exportArtToGallery(art, onSaf) },
                                onCopyArtToUri = { art, uri -> viewModel.copyArtToUri(art, uri) },
                                onGetShareUri = { path -> viewModel.getArtShareUri(path) }
                            )

                            HygRoute.NetworkSettings -> NetworkSettingsScreen(
                                status = networkStatus,
                                selectedMode = networkMode,
                                providers = llmProviders,
                                providerHealthMap = providerHealthMap,
                                providerHealthKey = { p -> viewModel.providerHealthKey(p) },
                                diagnosticReport = lastDiagnosticReport,
                                isRunningCheck = isRunningNetworkCheck,
                                checkingProviderId = checkingProviderId,
                                pendingRequests = pendingRequests,
                                onSelectMode = { mode -> viewModel.setNetworkMode(mode) },
                                onRunDiagnostics = { viewModel.runNetworkDiagnostics() },
                                onCheckProvider = { p -> viewModel.checkSingleProviderHealth(p) },
                                onSelectActiveProvider = { pid -> viewModel.setDefaultProvider(pid) },
                                onOpenAiRouter = { navigateTopLevel(HygRoute.AiRouter) },
                                onOpenLocalModels = { navigateTopLevel(HygRoute.LocalModels) },
                                onRetryPending = { entry -> viewModel.retryPendingRequest(entry) },
                                onDismissPending = { id -> viewModel.dismissPendingRequest(id) },
                                onClearPending = { viewModel.clearPendingRequests() }
                            )

                            HygRoute.Profile -> ProfileScreen(
                                user = currentUser,
                                nsfwEnabled = nsfwEnabled,
                                isUsingSampleAi = isUsingSampleAi,
                                providersCount = llmProviders.size,
                                appThemeConfig = appThemeConfig,
                                appLanguage = appLanguage,
                                onSetLanguage = { viewModel.setAppLanguage(it) },
                                onOpenOnboarding = { viewModel.openOnboarding() },
                                onOpenGuideBot = {
                                    viewModel.openIf10GuideChat { cid -> pushRoute(HygRoute.CharacterChat(cid)) }
                                },
                                onApplyThemePreset = { viewModel.applyThemePreset(it) },
                                onUpdateAppThemeConfig = { viewModel.updateAppThemeConfig(it) },
                                onResetAppTheme = { viewModel.resetAppThemeConfig() },
                                onOpenAiRouter = { navigateTopLevel(HygRoute.AiRouter) },
                                narrativeSummaryBadge = globalNarrativeSettings.summaryBadge(),
                                onOpenNarrativeSettings = { pushRoute(HygRoute.NarrativeSettings) },
                                onOpenNetworkSettings = { navigateTopLevel(HygRoute.NetworkSettings) },
                                onSetNsfwEnabled = { viewModel.setNsfwEnabled(it) },
                                onPickImageUri = { uri -> viewModel.importLocalImage(uri) },
                                onSaveProfile = { displayName, bio, avatar ->
                                    viewModel.updateProfile(displayName, bio, avatar)
                                },
                                onExportUserData = { uri -> viewModel.exportUserData(uri) },
                                onRestoreUserData = { uri, mode -> viewModel.restoreUserData(uri, mode) },
                                onLogout = { viewModel.logout() },
                                onDeleteAccount = { confirm -> viewModel.deleteAccount(confirm) {} }
                            )
                        }
                    }
                }
            }
        }

        if (isExpandedScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (!isFullScreenChat) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Image(
                            painter = painterResource(id = R.drawable.img_if10_logo),
                            contentDescription = "IF10",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "IF10",
                            style = MaterialTheme.typography.titleMedium.copy(
                                brush = Brush.linearGradient(listOf(EmeraldPrimary, CobaltSecondary))
                            ),
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        TOP_SECTIONS.forEach { section ->
                            val selected = currentRoute::class == section.route::class
                            val labelText = section.localizedTitle(appLanguage)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(section.route) },
                                icon = { Icon(section.icon, contentDescription = labelText) },
                                label = { Text(labelText, maxLines = 1) },
                                modifier = Modifier.testTag(section.tag)
                            )
                        }
                        NavigationRailItem(
                            selected = false,
                            onClick = {
                                viewModel.openIf10GuideChat { cid -> pushRoute(HygRoute.CharacterChat(cid)) }
                            },
                            icon = { Icon(Icons.Default.SupportAgent, contentDescription = tr("Гид IF 10", "IF 10 Guide")) },
                            label = { Text(tr("Гид", "Guide"), maxLines = 1) },
                            modifier = Modifier.testTag("rail_guide_btn")
                        )
                    }
                }
                mainContent(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = !isFullScreenChat,
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.width(290.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_if10_logo),
                                    contentDescription = "IF10.ai",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "IF10",
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            brush = Brush.linearGradient(listOf(EmeraldPrimary, CobaltSecondary))
                                        ),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = currentUser?.displayName ?: currentUser?.username ?: "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                            TOP_SECTIONS.forEach { section ->
                                val selected = currentRoute::class == section.route::class
                                val labelText = section.localizedTitle(appLanguage)
                                NavigationDrawerItem(
                                    label = { Text(labelText) },
                                    selected = selected,
                                    icon = { Icon(section.icon, contentDescription = labelText) },
                                    onClick = {
                                        scope.launch { drawerState.close() }
                                        navigateTopLevel(section.route)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .padding(vertical = 2.dp)
                                        .testTag(section.tag)
                                )
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                            NavigationDrawerItem(
                                label = { Text(tr("Помощник IF 10", "IF 10 Guide")) },
                                selected = false,
                                icon = {
                                    Icon(
                                        Icons.Default.SupportAgent,
                                        contentDescription = tr("Помощник IF 10", "IF 10 Guide"),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    viewModel.openIf10GuideChat { cid -> pushRoute(HygRoute.CharacterChat(cid)) }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .padding(vertical = 2.dp)
                                    .testTag("drawer_guide_btn")
                            )

                            NavigationDrawerItem(
                                label = { Text(tr("Мини-обучение", "Mini Tutorial")) },
                                selected = false,
                                icon = {
                                    Icon(
                                        Icons.Default.School,
                                        contentDescription = tr("Мини-обучение", "Mini Tutorial"),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    viewModel.openOnboarding()
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .padding(vertical = 2.dp)
                                    .testTag("drawer_tutorial_btn")
                            )

                            NavigationDrawerItem(
                                label = { Text(tr("Оформление всех вкладок", "All-Tabs Theme")) },
                                selected = false,
                                icon = {
                                    Icon(
                                        Icons.Default.Palette,
                                        contentDescription = tr("Оформление", "Theme"),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    showGlobalThemeDialog = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .padding(vertical = 2.dp)
                                    .testTag("drawer_theme_btn")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    tr("Язык", "Language"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LanguageQuickSwitchRow(
                                    appLanguage = appLanguage,
                                    onSetLanguage = { viewModel.setAppLanguage(it) }
                                )
                            }

                            NavigationDrawerItem(
                                label = { Text(tr("Выйти", "Log Out")) },
                                selected = false,
                                icon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Logout,
                                        contentDescription = tr("Выйти", "Log Out"),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    viewModel.logout()
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("drawer_logout_btn")
                            )
                        }
                    }
                }
            ) {
                mainContent(Modifier.fillMaxSize())
            }
        }
    }

    if (showGlobalThemeDialog) {
        GlobalThemeCustomizationDialog(
            config = appThemeConfig,
            onApplyPreset = { viewModel.applyThemePreset(it) },
            onUpdateConfig = { viewModel.updateAppThemeConfig(it) },
            onReset = { viewModel.resetAppThemeConfig() },
            onDismiss = { showGlobalThemeDialog = false }
        )
    }

    if (showOnboarding) {
        OnboardingTutorialDialog(
            onDismiss = { viewModel.completeOnboarding() },
            onOpenGuideBot = {
                viewModel.completeOnboarding()
                viewModel.openIf10GuideChat { cid -> pushRoute(HygRoute.CharacterChat(cid)) }
            },
            onOpenAiRouter = {
                viewModel.completeOnboarding()
                navigateTopLevel(HygRoute.AiRouter)
            }
        )
    }
    }
}
}



