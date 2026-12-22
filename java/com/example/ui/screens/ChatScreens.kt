package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.ai.AnalyzedArtContext
import com.example.data.ai.ArtPromptBuilder
import com.example.data.ai.ContextInspectionReport
import com.example.data.ai.If10AssistantGuide
import com.example.data.ai.MemoryReliability
import com.example.data.ai.MemoryScorer
import com.example.data.ai.MemoryType2
import com.example.data.ai.MemoryUpdater
import com.example.data.ai.NarrativeSettings
import com.example.data.ai.VoiceEngine
import com.example.data.ai.sanitizeLlmOutputText
import com.example.data.local.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.ui.ChatLengthMode
import com.example.ui.ChatSessionSummary
import com.example.ui.components.*
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedBadge
import com.example.ui.i18n.localizedChatModes
import com.example.ui.i18n.localizedDescription
import com.example.ui.i18n.localizedLabel
import com.example.ui.i18n.localizedMoodLabel
import com.example.ui.i18n.tr
import com.example.ui.i18n.trFor
import com.example.ui.theme.CobaltContainer
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

val CHAT_MODES = listOf(
    "friendship" to "Дружба",
    "flirt" to "Игривый тон",
    "romance" to "Романтика",
    "adventure" to "Приключения",
    "all" to "Всё и сразу"
)

val NSFW_CHAT_MODE = "nsfw" to "18+ / NSFW"

@Composable
fun ChatsListScreen(
    sessions: List<ChatSessionSummary>,
    characters: List<CharacterEntity>,
    onOpenChat: (Long) -> Unit,
    onDeleteChat: (Long) -> Unit,
    onGoCharacters: () -> Unit
) {
    var pendingDelete by remember { mutableStateOf<ChatSessionSummary?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(tr("Чаты", "Chats"), style = MaterialTheme.typography.headlineMedium)
            Text(
                tr("Все твои диалоги с персонажами", "All your character conversations"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (sessions.isEmpty()) {
            Box(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Filled.Chat,
                    title = tr("Диалогов пока нет", "No conversations yet"),
                    subtitle = if (characters.isEmpty()) {
                        tr("Сначала создай персонажа, чтобы начать общение.", "Create a character first to start chatting.")
                    } else {
                        tr("Открой любого персонажа и начни историю!", "Open any character and start a story!")
                    },
                    actionLabel = tr("Перейти к персонажам", "Go to Characters"),
                    onAction = onGoCharacters
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(sessions, key = { it.character.id }) { session ->
                    val isGuide = If10AssistantGuide.isSystemIf10Guide(session.character)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isGuide) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChat(session.character.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (isGuide && session.character.avatar.isNullOrBlank()) {
                                ThemedIconBox(
                                    icon = Icons.Default.SupportAgent,
                                    size = 54.dp,
                                    iconSize = 26.dp,
                                    contentDescription = session.character.name
                                )
                            } else {
                                PortalAvatar(session.character.avatar, "✦", size = 54.dp)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        session.character.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        formatTimestamp(session.lastTimestamp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    "«${session.lastMessage}»",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconLabelRow(
                                    icon = Icons.AutoMirrored.Filled.Chat,
                                    text = tr("${session.messageCount} сообщений", "${session.messageCount} messages"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    textColor = MaterialTheme.colorScheme.primary,
                                    textStyle = MaterialTheme.typography.labelSmall,
                                    iconSize = 14.dp,
                                    spacing = 4.dp
                                )
                            }
                            IconButton(onClick = { pendingDelete = session }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = tr("Очистить чат", "Clear chat"),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        ConfirmDeleteDialog(
            title = tr("Удалить чат?", "Clear chat?"),
            message = tr(
                "Все сообщения с «${target.character.name}» будут удалены безвозвратно.",
                "All messages with \"${target.character.name}\" will be deleted."
            ),
            onConfirm = {
                onDeleteChat(target.character.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
fun CharacterChatScreen(
    character: CharacterEntity?,
    characterWorld: WorldEntity? = null,
    userAvatar: String?,
    userId: Long = 0L,
    voiceEngine: VoiceEngine? = null,
    characterArts: List<ArtGenerationEntity> = emptyList(),
    imageEngineMode: String = "cloud",
    isGeneratingArt: Boolean = false,
    sdProgressText: String? = null,
    lastGeneratedArt: ArtGenerationEntity? = null,
    artError: String? = null,
    onAnalyzeArtContext: suspend () -> AnalyzedArtContext? = { null },
    onGenerateArt: (scenePrompt: String, extraPrompt: String, engineMode: String) -> Unit = { _, _, _ -> },
    onClearArtDialogState: () -> Unit = {},
    onOpenArtGallery: () -> Unit = {},
    personas: List<PersonaEntity>,
    activePersonaId: Long?,
    history: List<ChatHistoryEntity>,
    branches: List<ChatBranchEntity>,
    activeBranchId: Long,
    archives: List<SavedChatArchiveEntity>,
    triggers: List<ChatTriggerEntity>,
    chatTheme: ChatThemeEntity?,
    temperature: Float,
    mode: String,
    lengthMode: ChatLengthMode,
    isSending: Boolean,
    isUsingSampleAi: Boolean,
    nsfwEnabled: Boolean,
    characterMemoriesCount: Int,
    lastRecalledMemories: List<MemoryEntity>,
    contextInspection: ContextInspectionReport? = null,
    autoMemoryEnabled: Boolean,
    memoryContextLimit: Int,
    isExtractingMemory: Boolean,
    activeEmotion: CharacterEmotionEntity? = null,
    emotionEngineEnabled: Boolean = true,
    streamingText: String? = null,
    onSetNsfwEnabled: (Boolean) -> Unit,
    onToggleEmotionEngine: (Boolean) -> Unit = {},
    onUpdateEmotion: (CharacterEmotionEntity) -> Unit = {},
    onResetEmotion: () -> Unit = {},
    onTriggerAutonomousTurn: () -> Unit = {},
    onSummarizeChatHistory: () -> Unit = {},
    onToggleAutoMemory: (Boolean) -> Unit,
    onMemoryContextLimitChange: (Int) -> Unit,
    onPinMessageToMemory: (text: String, isBot: Boolean) -> Unit,
    onExtractMemoriesFromChat: () -> Unit,
    onToggleWorldMilestone: (Long, Int) -> Unit = { _, _ -> },
    onOpenWorldDetail: (Long) -> Unit = {},
    onBack: () -> Unit,
    onSelectPersona: (Long?) -> Unit,
    onSelectBranch: (Long) -> Unit,
    onForkBranch: (String, Long?) -> Unit,
    onDeleteBranch: (Long) -> Unit,
    onRewindToEntry: (Long) -> Unit,
    onAddTrigger: (String, String, String, Long?) -> Unit,
    onDeleteTrigger: (Long) -> Unit,
    onGenerateLoreFromChat: () -> Unit,
    onTemperatureChange: (Float) -> Unit,
    onModeChange: (String) -> Unit,
    onLengthChange: (ChatLengthMode) -> Unit,
    onSendMessage: (String, () -> Unit) -> Unit,
    onCancelGeneration: () -> Unit = {},
    onEditMessage: (Long, Boolean, String) -> Unit,
    onDeleteMessage: (Long, Boolean) -> Unit = { _, _ -> },
    onRegenerateEntry: (Long) -> Unit,
    onClearChat: () -> Unit,
    onSaveArchive: () -> Unit,
    onRestoreArchive: (SavedChatArchiveEntity) -> Unit,
    onDeleteArchive: (Long) -> Unit,
    onDeleteAllArchives: () -> Unit,
    onPickImageUri: suspend (Uri) -> String?,
    onSaveChatTheme: (ChatThemeEntity) -> Unit,
    onResetChatTheme: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenLore: () -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenAiRouter: () -> Unit = {},
    onOpenLocalModels: () -> Unit = {},
    narrativeGlobalSettings: NarrativeSettings = NarrativeSettings.DEFAULT,
    narrativeChatOverride: NarrativeSettings? = null,
    onUpdateChatNarrativeOverride: (NarrativeSettings) -> Unit = {},
    onResetChatNarrativeToGlobal: () -> Unit = {},
    onOpenNarrativeSettings: () -> Unit = {},
    responseVersionsByEntry: Map<Long, List<ResponseVersionEntity>> = emptyMap(),
    onSwitchResponseVersion: (entryId: Long, versionId: Long, onHasSubsequent: (Long) -> Unit) -> Unit = { _, _, _ -> },
    onDeleteResponseVersion: (entryId: Long, versionId: Long) -> Unit = { _, _ -> },
    onEditMemory: (MemoryEntity, String) -> Unit = { _, _ -> }
) {
    val lang = LocalAppLanguage.current
    if (character == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(tr("Персонаж не найден", "Character not found"))
        }
        return
    }
    val isGuide = remember(character.id, character.keyTraits) {
        If10AssistantGuide.isSystemIf10Guide(character)
    }

    var inputText by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showCustomizeDialog by remember { mutableStateOf(false) }
    var showPersonaModal by remember { mutableStateOf(false) }
    var showArchiveModal by remember { mutableStateOf(false) }
    var showTriggersModal by remember { mutableStateOf(false) }
    var showMemoryInspectorDialog by remember { mutableStateOf(false) }
    var showContextInspectorDialog by remember { mutableStateOf(false) }
    var showEmotionDialog by remember { mutableStateOf(false) }
    var showWorldContextDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showNsfwConfirmDialog by remember { mutableStateOf(false) }
    var showArtDialog by remember { mutableStateOf(false) }
    var showNarrativeDialog by remember { mutableStateOf(false) }
    var autoTts by remember { mutableStateOf(false) }
    var forkTargetEntryId by remember { mutableStateOf<Long?>(null) }
    var showForkDialog by remember { mutableStateOf(false) }
    var pendingRewindEntry by remember { mutableStateOf<ChatHistoryEntity?>(null) }
    var pendingDeleteMessage by remember { mutableStateOf<Triple<Long, Boolean, String>?>(null) }
    var editingTarget by remember { mutableStateOf<Triple<Long, Boolean, String>?>(null) }
    var pendingVersionDelete by remember { mutableStateOf<Pair<Long, ResponseVersionEntity>?>(null) }
    var versionSwitchConflictEntryId by remember { mutableStateOf<Long?>(null) }
    var editingInspectorMemory by remember { mutableStateOf<MemoryEntity?>(null) }

    val tts = rememberTtsController(voiceEngine)
    DisposableEffect(character.id) {
        onDispose { tts.stop() }
    }

    val activePersona = remember(personas, activePersonaId) {
        personas.find { it.id == activePersonaId } ?: personas.firstOrNull { it.isActive }
    }
    val listState = rememberLazyListState()

    val chatBgColor = parseHexColorOrNull(chatTheme?.chatBgHex) ?: MaterialTheme.colorScheme.background
    val botBubbleColor = parseHexColorOrNull(chatTheme?.botBubbleBgHex) ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val botTextColor = parseHexColorOrNull(chatTheme?.botTextHex) ?: MaterialTheme.colorScheme.onSurface
    val userBubbleColor = parseHexColorOrNull(chatTheme?.userBubbleBgHex) ?: CobaltContainer
    val userTextColor = parseHexColorOrNull(chatTheme?.userTextHex) ?: MaterialTheme.colorScheme.onSurface
    val messageFontSp = (chatTheme?.fontSizeSp ?: 15f).sp

    LaunchedEffect(
        history.size,
        history.lastOrNull()?.id,
        history.lastOrNull()?.userMessage,
        history.lastOrNull()?.botResponse,
        isSending,
        streamingText
    ) {
        val extra = if (isSending) 1 else 0
        val total = history.size + extra
        if (total > 0) {
            listState.animateScrollToItem((total - 1).coerceAtLeast(0))
        }
    }

    var lastSpokenId by remember(character.id, activeBranchId) { mutableStateOf(history.lastOrNull()?.id) }
    LaunchedEffect(history.lastOrNull()?.id, history.lastOrNull()?.botResponse, autoTts) {
        val latest = history.lastOrNull()
        if (autoTts && latest != null && latest.id != lastSpokenId && latest.botResponse.isNotBlank()) {
            lastSpokenId = latest.id
            tts.speak(
                id = "bot_${latest.id}",
                rawText = latest.botResponse,
                character = character,
                emotion = activeEmotion,
                userId = userId
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Назад", "Back"))
                }
                if (isGuide && character.avatar.isNullOrBlank()) {
                    ThemedIconBox(
                        icon = Icons.Default.SupportAgent,
                        size = 38.dp,
                        iconSize = 20.dp,
                        contentDescription = character.name
                    )
                } else {
                    PortalAvatar(character.avatar, "✦", size = 38.dp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        character.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (isGuide) {
                            tr("Официальная справка по приложению", "Built-in app specialist")
                        } else {
                            val roleLabel = character.role?.takeIf { it.isNotBlank() && it.trim() != "null" }
                                ?: tr("Персонаж", "Character")
                            "$roleLabel • ${tr("Вы", "You")}: ${activePersona?.name ?: tr("Без персоны", "No persona")}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isGuide) {
                    IconButton(
                        onClick = { showMemoryInspectorDialog = true },
                        modifier = Modifier.testTag("chat_memory_btn")
                    ) {
                        Icon(Icons.Default.Psychology, contentDescription = tr("Память бота", "Memory"), tint = CobaltSecondary)
                    }
                }
                IconButton(
                    onClick = { showCustomizeDialog = true },
                    modifier = Modifier.testTag("chat_customize_btn")
                ) {
                    Icon(Icons.Default.Palette, contentDescription = tr("Оформление чата", "Chat Theme"), tint = EmeraldPrimary)
                }
                if (!isGuide) {
                    IconButton(onClick = { showPersonaModal = true }) {
                        Icon(Icons.Default.Face, contentDescription = tr("Выбрать персону", "Select Persona"))
                    }
                }
                IconButton(onClick = { showSettings = !showSettings }, modifier = Modifier.testTag("chat_settings_btn")) {
                    Icon(
                        if (showSettings) Icons.Default.Close else Icons.Default.Tune,
                        contentDescription = tr("Настройки чата", "Chat Settings")
                    )
                }
            }
        }

        // Story Branching & Memory Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isGuide) {
                AssistChip(
                    onClick = onOpenAiRouter,
                    leadingIcon = { Icon(Icons.Default.SupportAgent, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                    label = { Text(tr("Только помощь по IF 10", "IF 10 Help Only"), maxLines = 1) },
                    modifier = Modifier.testTag("chat_guide_badge")
                )
                AssistChip(
                    onClick = onOpenAiRouter,
                    leadingIcon = { Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                    label = { Text(tr("ИИ-Роутер", "AI Router"), maxLines = 1) }
                )
                AssistChip(
                    onClick = onOpenLocalModels,
                    leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                    label = { Text(tr("Модели", "Models"), maxLines = 1) }
                )
            } else {
                if (characterWorld != null) {
                    val wMode = WorldMode.fromId(characterWorld.worldMode)
                    AssistChip(
                        onClick = { showWorldContextDialog = true },
                        leadingIcon = { Icon(wMode.vectorIcon(), contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                        label = { Text("${wMode.shortTitle}: ${characterWorld.name}", maxLines = 1) },
                        modifier = Modifier.testTag("chat_world_chip")
                    )
                }
                if (emotionEngineEnabled) {
                    val moodTxt = localizedMoodLabel(activeEmotion?.moodLabel ?: "Спокойный", lang)
                    AssistChip(
                        onClick = { showEmotionDialog = true },
                        leadingIcon = { Icon(Icons.Default.Mood, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                        label = { Text(moodTxt, maxLines = 1) },
                        modifier = Modifier.testTag("chat_emotion_chip")
                    )
                }
                val activeNarrative = (narrativeChatOverride ?: narrativeGlobalSettings).normalized()
                AssistChip(
                    onClick = { showNarrativeDialog = true },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (activeNarrative.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                    label = {
                        Text(
                            if (narrativeChatOverride != null) "${activeNarrative.summaryBadge()} *"
                            else activeNarrative.summaryBadge(),
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.testTag("chat_narrative_chip")
                )
                if (character.autonomousEnabled) {
                    AssistChip(
                        onClick = onTriggerAutonomousTurn,
                        enabled = !isSending,
                        leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                        label = { Text(tr("Инициатива", "Initiative"), maxLines = 1) },
                        modifier = Modifier.testTag("chat_autonomous_btn")
                    )
                }
                AssistChip(
                    onClick = {
                        onClearArtDialogState()
                        showArtDialog = true
                    },
                    leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                    label = { Text(tr("Арт", "Art")) },
                    modifier = Modifier.testTag("chat_create_art_btn")
                )
                val readyArtsCount = remember(characterArts) {
                    characterArts.count { it.status == "success" && it.imagePath.isNotBlank() }
                }
                if (readyArtsCount > 0) {
                    AssistChip(
                        onClick = onOpenArtGallery,
                        leadingIcon = { Icon(Icons.Default.Collections, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                        label = { Text(tr("Арты ($readyArtsCount)", "Art ($readyArtsCount)")) },
                        modifier = Modifier.testTag("chat_open_gallery_chip")
                    )
                }
                AssistChip(
                    onClick = { showMemoryInspectorDialog = true },
                    leadingIcon = { Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) },
                    label = {
                        Text(
                            if (lastRecalledMemories.isNotEmpty()) tr("Вспомнил: ${lastRecalledMemories.size}", "Recalled: ${lastRecalledMemories.size}")
                            else tr("Память: $characterMemoriesCount", "Memory: $characterMemoriesCount")
                        )
                    },
                    modifier = Modifier.testTag("chat_memory_chip")
                )
            }
            FilterChip(
                selected = activeBranchId == 0L,
                onClick = { onSelectBranch(0L) },
                label = { Text(tr("Основная ветка", "Main Branch")) }
            )
            branches.forEach { branch ->
                InputChip(
                    selected = activeBranchId == branch.id,
                    onClick = { onSelectBranch(branch.id) },
                    leadingIcon = { Icon(Icons.Default.CallSplit, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary) },
                    label = { Text(branch.name) },
                    trailingIcon = {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = tr("Удалить ветку", "Delete branch"),
                            modifier = Modifier
                                .size(15.dp)
                                .clickable { onDeleteBranch(branch.id) }
                        )
                    }
                )
            }
            AssistChip(
                onClick = {
                    forkTargetEntryId = history.lastOrNull()?.id
                    showForkDialog = true
                },
                label = { Text(tr("+ Ветка", "+ Branch")) }
            )
        }

        AnimatedVisibility(visible = showSettings) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isGuide) {
                        Text(tr("Температура: ${"%.1f".format(temperature)}", "Temperature: ${"%.1f".format(temperature)}"), style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = temperature,
                            onValueChange = onTemperatureChange,
                            valueRange = 0f..1.5f
                        )
                        Text(tr("Длина ответов", "Reply Length"), style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChatLengthMode.entries.forEach { len ->
                                FilterChip(
                                    selected = lengthMode == len,
                                    onClick = { onLengthChange(len) },
                                    label = { Text(len.localizedLabel(lang)) }
                                )
                            }
                        }
                        val baseModes = localizedChatModes(lang)
                        val availableModes = remember(nsfwEnabled, baseModes) {
                            if (nsfwEnabled) baseModes + NSFW_CHAT_MODE else baseModes
                        }
                        DropdownPicker(
                            label = tr("Режим общения", "Chat Mode"),
                            selectedLabel = availableModes.find { it.first == mode }?.second ?: tr("Всё и сразу", "Balanced"),
                            options = availableModes,
                            onSelected = onModeChange
                        )
                        val panelNarrative = (narrativeChatOverride ?: narrativeGlobalSettings).normalized()
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (panelNarrative.enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable { showNarrativeDialog = true }
                                .testTag("chat_settings_narrative_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = tr("Стиль повествования", "Narrative Style"),
                                    tint = if (panelNarrative.enabled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        tr("Стиль повествования", "Narrative Style"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (narrativeChatOverride != null) {
                                            tr(
                                                "${panelNarrative.summaryBadge()} • только для этого чата",
                                                "${panelNarrative.summaryBadge()} • this chat only"
                                            )
                                        } else {
                                            tr(
                                                "${panelNarrative.summaryBadge()} • общие настройки",
                                                "${panelNarrative.summaryBadge()} • global"
                                            )
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (panelNarrative.enabled) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = tr("Открыть", "Open"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    if (nsfwEnabled) onSetNsfwEnabled(false) else showNsfwConfirmDialog = true
                                },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconLabelRow(
                                icon = Icons.Default.Shield,
                                text = if (nsfwEnabled) tr("Режим 18+ (NSFW) активен", "18+ (NSFW) Mode Active") else tr("Включить режим 18+ (NSFW)", "Enable 18+ (NSFW) Mode"),
                                textStyle = MaterialTheme.typography.bodyMedium,
                                tint = if (nsfwEnabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                            )
                            Switch(
                                checked = nsfwEnabled,
                                onCheckedChange = { checked ->
                                    if (checked) showNsfwConfirmDialog = true else onSetNsfwEnabled(false)
                                },
                                modifier = Modifier.testTag("chat_nsfw_switch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(onClick = onOpenLore, modifier = Modifier.weight(1f)) {
                                Text(tr("Лорбук", "Lorebook"), maxLines = 1)
                            }
                            OutlinedButton(onClick = onOpenMemory, modifier = Modifier.weight(1f)) {
                                Text(tr("Память", "Memory"), maxLines = 1)
                            }
                            OutlinedButton(onClick = { onOpenEditor(character.id) }, modifier = Modifier.weight(1f)) {
                                Text(tr("Редактор", "Editor"), maxLines = 1)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(onClick = onSaveArchive, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("В архив", "Archive"), maxLines = 1)
                        }
                        FilledTonalButton(onClick = { showArchiveModal = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("Архив", "Saved"), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(tr("Заново", "Reset"), maxLines = 1)
                        }
                    }
                    if (!isGuide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(onClick = { showTriggersModal = true }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Триггеры", "Triggers"), maxLines = 1)
                            }
                            OutlinedButton(onClick = onGenerateLoreFromChat, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Авто-лор", "Auto-Lore"), maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onSummarizeChatHistory,
                                enabled = history.isNotEmpty(),
                                modifier = Modifier.weight(1f).testTag("chat_summarize_btn")
                            ) {
                                Icon(Icons.Default.Compress, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Сжать", "Summarize"), maxLines = 1)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onToggleEmotionEngine(!emotionEngineEnabled) },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconLabelRow(
                                icon = Icons.Default.Mood,
                                text = tr("Эмоциональный движок", "Emotion Engine"),
                                textStyle = MaterialTheme.typography.bodyMedium
                            )
                            Switch(checked = emotionEngineEnabled, onCheckedChange = onToggleEmotionEngine)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { autoTts = !autoTts },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconLabelRow(
                            icon = Icons.Default.VolumeUp,
                            text = tr("Авто-озвучка ответов (TTS)", "Auto-Speak Replies (TTS)"),
                            textStyle = MaterialTheme.typography.bodyMedium
                        )
                        Switch(checked = autoTts, onCheckedChange = { autoTts = it })
                    }
                }
            }
        }



        // Chat Message List with custom per-chat background
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(chatBgColor)
        ) {
            val bgImg = chatTheme?.chatBgImage
            if (!bgImg.isNullOrBlank()) {
                val model: Any = if (bgImg.startsWith("http")) bgImg else File(bgImg)
                AsyncImage(
                    model = model,
                    contentDescription = "Фон чата",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = chatTheme.bgOverlayAlpha))
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (history.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                            ) {
                                Text(
                                    if (isGuide) {
                                        tr(
                                            "Спросите что угодно про функции IF 10 — ключи, локальные модели, миры, комнаты или перенос с C.ai",
                                            "Ask anything about IF 10 features — API keys, local models, worlds, rooms, or C.ai import"
                                        )
                                    } else {
                                        tr(
                                            "Начни диалог с ${character.name}",
                                            "Start chatting with ${character.name}"
                                        )
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                items(history, key = { it.id }) { entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (entry.userMessage.isNotBlank()) {
                            ChatBubble(
                                text = entry.userMessage,
                                isBot = false,
                                avatarPath = activePersona?.avatar ?: userAvatar,
                                timestamp = entry.timestamp,
                                bubbleColor = userBubbleColor,
                                textColor = userTextColor,
                                fontSizeSp = messageFontSp,
                                isSpeaking = false,
                                onSpeakClick = null,
                                onAvatarClick = { if (!isGuide) showPersonaModal = true },
                                onEditClick = { editingTarget = Triple(entry.id, false, entry.userMessage) },
                                onRegenerateClick = if (!isSending && entry.botResponse.isBlank()) {
                                    { onRegenerateEntry(entry.id) }
                                } else null,
                                onRewindClick = null,
                                onForkClick = null,
                                onPinMemoryClick = if (isGuide) null else ({ onPinMessageToMemory(entry.userMessage, false) }),
                                onDeleteClick = { pendingDeleteMessage = Triple(entry.id, false, entry.userMessage) }
                            )
                        }
                        if (sanitizeLlmOutputText(entry.botResponse).isNotBlank()) {
                            val entryVersions = responseVersionsByEntry[entry.id].orEmpty()
                            ChatBubble(
                                text = entry.botResponse,
                                isBot = true,
                                avatarPath = character.avatar,
                                timestamp = entry.timestamp,
                                bubbleColor = botBubbleColor,
                                textColor = botTextColor,
                                fontSizeSp = messageFontSp,
                                isSpeaking = tts.speakingId == "bot_${entry.id}",
                                onSpeakClick = {
                                    tts.toggleSpeak(
                                        id = "bot_${entry.id}",
                                        rawText = entry.botResponse,
                                        character = character,
                                        emotion = activeEmotion,
                                        userId = userId
                                    )
                                },
                                onAvatarClick = null,
                                onEditClick = { editingTarget = Triple(entry.id, true, entry.botResponse) },
                                onRegenerateClick = if (entry.userMessage.isNotBlank()) {
                                    { onRegenerateEntry(entry.id) }
                                } else null,
                                onRewindClick = { pendingRewindEntry = entry },
                                onForkClick = {
                                    forkTargetEntryId = entry.id
                                    showForkDialog = true
                                },
                                onPinMemoryClick = { onPinMessageToMemory(entry.botResponse, true) },
                                onDeleteClick = { pendingDeleteMessage = Triple(entry.id, true, entry.botResponse) },
                                versions = entryVersions,
                                onSelectVersion = { versionId ->
                                    onSwitchResponseVersion(entry.id, versionId) { conflictEntryId ->
                                        versionSwitchConflictEntryId = conflictEntryId
                                    }
                                },
                                onRequestDeleteVersion = { ver ->
                                    pendingVersionDelete = entry.id to ver
                                }
                            )
                        }
                    }
                }

                if (isSending) {
                    item(key = "streaming_indicator") {
                        val live = streamingText
                        if (!live.isNullOrBlank()) {
                            ChatBubble(
                                text = live,
                                isBot = true,
                                avatarPath = character.avatar,
                                timestamp = System.currentTimeMillis(),
                                bubbleColor = botBubbleColor,
                                textColor = botTextColor,
                                fontSizeSp = messageFontSp,
                                isSpeaking = false,
                                onSpeakClick = null,
                                onAvatarClick = null,
                                onEditClick = null,
                                onRegenerateClick = null,
                                onRewindClick = null,
                                onForkClick = null,
                                onPinMemoryClick = null
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    tr("${character.name} печатает...", "${character.name} is typing..."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isUsingSampleAi) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        if (isGuide) {
                            tr(
                                "Встроенная справка IF 10 активна офлайн. Для свободных вопросов подключите ИИ",
                                "Offline IF 10 Guide active. Connect AI for custom answers"
                            )
                        } else {
                            tr("Подключите ИИ для диалога", "Connect AI to chat")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onOpenAiRouter,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(tr("ИИ-Роутер", "AI Router"))
                    }
                    TextButton(
                        onClick = onOpenLocalModels,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(tr("Модели", "Models"))
                    }
                }
            }
        }

        // Input Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            if (isGuide) {
                                tr("Спроси про IF 10...", "Ask about IF 10...")
                            } else {
                                tr("Напиши сообщение...", "Write a message...")
                            }
                        )
                    },
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )
                if (isSending) {
                    FilledTonalIconButton(
                        onClick = onCancelGeneration,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_cancel_btn")
                    ) {
                        Icon(
                            Icons.Default.Stop,
                            contentDescription = tr("Остановить генерацию", "Stop generation")
                        )
                    }
                } else {
                    FilledIconButton(
                        onClick = {
                            val txt = inputText
                            if (txt.isNotBlank()) {
                                onSendMessage(txt) {
                                    if (inputText == txt) inputText = ""
                                }
                            }
                        },
                        enabled = inputText.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_send_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = tr("Отправить", "Send"))
                    }
                }
            }
        }
    }

    // Persona Picker Modal
    if (showPersonaModal) {
        AlertDialog(
            onDismissRequest = { showPersonaModal = false },
            title = { Text(tr("Выбери персону", "Select Persona")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("Кем ты будешь в этом диалоге?", "Who will you play in this conversation?"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (activePersonaId == null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectPersona(null)
                                showPersonaModal = false
                            }
                    ) {
                        Text(tr("Без персоны", "No persona"), modifier = Modifier.padding(12.dp))
                    }
                    personas.forEach { p ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (activePersona?.id == p.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectPersona(p.id)
                                    showPersonaModal = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PortalAvatar(p.avatar, "◌", size = 34.dp)
                                Text(
                                    text = p.name + if (p.isActive) " ●" else "",
                                    modifier = Modifier.weight(1f),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPersonaModal = false }) { Text(tr("Закрыть", "Close")) }
            }
        )
    }

    // Archive Modal
    if (showArchiveModal) {
        AlertDialog(
            onDismissRequest = { showArchiveModal = false },
            title = { IconLabelRow(Icons.Default.History, tr("История чата (архив)", "Chat History (Archive)"), textStyle = MaterialTheme.typography.titleLarge) },
            text = {
                if (archives.isEmpty()) {
                    Text(tr("Нет сохранённых снимков чата. Нажмите «В архив» в настройках чата.", "No saved snapshots. Tap Archive inside chat settings."))
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(archives, key = { it.id }) { arch ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(formatTimestamp(arch.createdAt), style = MaterialTheme.typography.labelSmall)
                                    IconLabelRow(
                                        icon = Icons.AutoMirrored.Filled.Chat,
                                        text = tr("${arch.messageCount} сообщений", "${arch.messageCount} messages"),
                                        textStyle = MaterialTheme.typography.bodySmall,
                                        textColor = MaterialTheme.colorScheme.primary,
                                        iconSize = 14.dp,
                                        spacing = 4.dp
                                    )
                                    Text("«${arch.preview}...»", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = {
                                            onRestoreArchive(arch)
                                            showArchiveModal = false
                                        }) {
                                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(tr("Загрузить", "Restore"))
                                        }
                                        TextButton(onClick = { onDeleteArchive(arch.id) }) {
                                            Text(tr("Удалить", "Delete"), color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (archives.isNotEmpty()) {
                    TextButton(onClick = onDeleteAllArchives) {
                        Text(tr("Очистить архив", "Clear Archive"), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showArchiveModal = false }) { Text(tr("Закрыть", "Close")) }
            }
        )
    }

    // Edit Message Dialog
    editingTarget?.let { (entryId, isBot, original) ->
        var editedText by remember(entryId, isBot) { mutableStateOf(original) }
        AlertDialog(
            onDismissRequest = { editingTarget = null },
            title = { Text(if (isBot) tr("Редактировать ответ", "Edit Reply") else tr("Редактировать сообщение", "Edit Message")) },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onEditMessage(entryId, isBot, editedText)
                    editingTarget = null
                }) {
                    Text(tr("Сохранить", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTarget = null }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }

    if (showClearConfirm) {
        ConfirmDeleteDialog(
            title = tr("Начать чат заново?", "Restart chat?"),
            message = tr(
                "Текущий диалог с ${character.name} будет очищен (сохраните его в архив перед очисткой, если хотите вернуть позже).",
                "The current conversation with ${character.name} will be cleared (archive it first if you want to restore it later)."
            ),
            confirmLabel = tr("Очистить", "Clear"),
            onConfirm = {
                onClearChat()
                showClearConfirm = false
            },
            onDismiss = { showClearConfirm = false }
        )
    }

    if (showCustomizeDialog) {
        ChatThemeCustomizationDialog(
            chatTitle = character.name,
            initialTheme = chatTheme,
            onPickImageUri = onPickImageUri,
            onSave = onSaveChatTheme,
            onReset = onResetChatTheme,
            onDismiss = { showCustomizeDialog = false }
        )
    }

    if (showNarrativeDialog) {
        NarrativeQuickSheetDialog(
            globalSettings = narrativeGlobalSettings,
            chatOverride = narrativeChatOverride,
            onUpdateOverride = onUpdateChatNarrativeOverride,
            onResetToGlobal = onResetChatNarrativeToGlobal,
            onOpenFullSettings = onOpenNarrativeSettings,
            onDismiss = { showNarrativeDialog = false }
        )
    }

    if (showForkDialog) {
        val defaultBranchName = tr("Альтернатива #${branches.size + 1}", "Branch #${branches.size + 1}")
        var branchName by remember(defaultBranchName) { mutableStateOf(defaultBranchName) }
        AlertDialog(
            onDismissRequest = { showForkDialog = false },
            title = { IconLabelRow(Icons.Default.CallSplit, tr("Новое ветвление сюжета", "New Story Branch"), textStyle = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr(
                            "Создаст параллельную ветку диалога с этого места. Основная история сохранится без изменений.",
                            "Creates a parallel branch from this point. The main timeline remains untouched."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = branchName,
                        onValueChange = { branchName = it },
                        label = { Text(tr("Название ветки", "Branch Name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onForkBranch(branchName, forkTargetEntryId)
                    showForkDialog = false
                }) { Text(tr("Создать ветку", "Create Branch")) }
            },
            dismissButton = { TextButton(onClick = { showForkDialog = false }) { Text(tr("Отмена", "Cancel")) } }
        )
    }

    pendingRewindEntry?.let { entry ->
        ConfirmDeleteDialog(
            title = tr("Перемотать диалог?", "Rewind chat?"),
            message = tr(
                "Все сообщения ПОСЛЕ этого ответа ${character.name} будут удалены в текущей ветке.",
                "All messages AFTER this reply from ${character.name} will be deleted in this branch."
            ),
            confirmLabel = tr("Откатить", "Rewind"),
            onConfirm = {
                onRewindToEntry(entry.id)
                pendingRewindEntry = null
            },
            onDismiss = { pendingRewindEntry = null }
        )
    }

    pendingDeleteMessage?.let { (entryId, isBot, preview) ->
        ConfirmDeleteDialog(
            title = tr("Удалить сообщение?", "Delete message?"),
            message = tr(
                "«${preview.take(90)}${if (preview.length > 90) "..." else ""}» будет удалено из диалога.",
                "\"${preview.take(90)}${if (preview.length > 90) "..." else ""}\" will be removed from chat."
            ),
            onConfirm = {
                onDeleteMessage(entryId, isBot)
                pendingDeleteMessage = null
            },
            onDismiss = { pendingDeleteMessage = null }
        )
    }

    if (showTriggersModal) {
        var newWord by remember { mutableStateOf("") }
        var actionType by remember { mutableStateOf("block") }
        var replacement by remember { mutableStateOf("***") }
        var onlyThisChar by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showTriggersModal = false },
            title = { IconLabelRow(Icons.Default.Block, tr("Триггеры и запрещённые слова", "Triggers & Blocked Words"), textStyle = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newWord,
                        onValueChange = { newWord = it },
                        label = { Text(tr("Слово / фраза", "Word / Phrase")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = actionType == "block", onClick = { actionType = "block" }, label = { Text(tr("Блок", "Block")) })
                        FilterChip(selected = actionType == "warn", onClick = { actionType = "warn" }, label = { Text(tr("Предупр.", "Warn")) })
                        FilterChip(selected = actionType == "replace", onClick = { actionType = "replace" }, label = { Text(tr("Замена", "Replace")) })
                    }
                    if (actionType == "replace") {
                        OutlinedTextField(
                            value = replacement,
                            onValueChange = { replacement = it },
                            label = { Text(tr("На что заменить", "Replace With")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = onlyThisChar, onCheckedChange = { onlyThisChar = it })
                        Text(tr("Только для ${character.name}", "Only for ${character.name}"), style = MaterialTheme.typography.bodySmall)
                    }
                    FilledTonalButton(
                        onClick = {
                            onAddTrigger(newWord, actionType, replacement, if (onlyThisChar) character.id else null)
                            newWord = ""
                        },
                        enabled = newWord.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(tr("+ Добавить правило", "+ Add Rule")) }

                    val relevant = triggers.filter { it.characterId == null || it.characterId == character.id }
                    if (relevant.isNotEmpty()) {
                        HorizontalDivider()
                        LazyColumn(modifier = Modifier.heightIn(max = 170.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(relevant, key = { it.id }) { t ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "«${t.word}» (${t.action})",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onDeleteTrigger(t.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = tr("Удалить", "Delete"), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTriggersModal = false }) { Text(tr("Готово", "Done")) } }
        )
    }

    if (showMemoryInspectorDialog) {
        AlertDialog(
            onDismissRequest = { showMemoryInspectorDialog = false },
            title = { IconLabelRow(Icons.Default.Psychology, tr("Память: ${character.name}", "Memory: ${character.name}"), textStyle = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        tr("Активных воспоминаний в базе: $characterMemoriesCount", "Active memories stored: $characterMemoriesCount"),
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onToggleAutoMemory(!autoMemoryEnabled) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr("Авто-запоминание фактов", "Auto-remember facts"), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = autoMemoryEnabled, onCheckedChange = onToggleAutoMemory)
                    }

                    Column {
                        Text(
                            tr("Глубина контекста: $memoryContextLimit фактов", "Context depth: $memoryContextLimit facts"),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = memoryContextLimit.toFloat(),
                            onValueChange = { onMemoryContextLimitChange(it.roundToInt()) },
                            valueRange = 4f..16f,
                            steps = 11
                        )
                    }

                    HorizontalDivider()

                    Text(
                        tr("Что бот вспомнил для последнего ответа:", "What the bot recalled for the last reply:"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (lastRecalledMemories.isEmpty()) {
                        Text(
                            tr(
                                "Пока нет сработавших воспоминаний в этой сессии. Напишите сообщение или закрепите любую реплику кнопкой «Запомнить».",
                                "No memories recalled in this session yet. Send a message or pin any reply with \"Remember\"."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val dateFmt = remember { SimpleDateFormat("dd.MM.yy HH:mm", Locale.getDefault()) }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            lastRecalledMemories.forEach { mem ->
                                val memType = MemoryType2.fromRaw(mem.memoryType)
                                val rel = MemoryReliability.fromRaw(mem.reliability)
                                val isContradicted = rel == MemoryReliability.CONTRADICTED || !mem.contradictionNote.isNullOrBlank()
                                val normImp = MemoryScorer.normalizeLegacyImportance(mem.importance)
                                val tags = mem.contextTagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3)
                                val revCount = MemoryUpdater.decodeRevisions(mem.revisionHistoryJson).size
                                val perspLabel = when (mem.perspective) {
                                    "character" -> tr("личный опыт", "personal")
                                    "observed" -> tr("наблюдал", "observed")
                                    "user_told" -> tr("со слов игрока", "from user")
                                    else -> tr("общее", "shared")
                                }
                                val eventDateStr = if (mem.eventDate > 0L) dateFmt.format(Date(mem.eventDate)) else ""
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        when {
                                            isContradicted -> MaterialTheme.colorScheme.error
                                            mem.isPinned -> EmeraldPrimary
                                            else -> MaterialTheme.colorScheme.outlineVariant
                                        }
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                if (mem.isPinned) {
                                                    Icon(
                                                        Icons.Default.PushPin,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(12.dp),
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                Text(
                                                    "${memType.label(lang)} • ${rel.label(lang)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = when {
                                                        isContradicted -> MaterialTheme.colorScheme.error
                                                        mem.isPinned -> MaterialTheme.colorScheme.primary
                                                        else -> CobaltSecondary
                                                    }
                                                )
                                            }
                                            IconButton(
                                                onClick = { editingInspectorMemory = mem },
                                                modifier = Modifier.testTag("inspector_edit_mem_${mem.id}")
                                            ) {
                                                Icon(
                                                    Icons.Default.Edit,
                                                    contentDescription = tr("Изменить память", "Edit memory"),
                                                    modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Text(mem.content, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            buildString {
                                                append("${tr("важность", "imp")} ${"%.2f".format(normImp)} • $perspLabel")
                                                if (eventDateStr.isNotEmpty()) append(" • $eventDateStr")
                                                if (revCount > 0) append(" • ${tr("правок", "edits")}: $revCount")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (tags.isNotEmpty()) {
                                            Text(
                                                tags.joinToString(" • ") { "#$it" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (!mem.contradictionNote.isNullOrBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.errorContainer
                                            ) {
                                                Text(
                                                    "⚠ ${mem.contradictionNote}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            onExtractMemoriesFromChat()
                            showMemoryInspectorDialog = false
                        },
                        enabled = !isExtractingMemory && history.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isExtractingMemory) tr("Анализ диалога...", "Analyzing chat...") else tr("Выжимка фактов из чата", "Extract Facts from Chat"))
                    }
                    OutlinedButton(
                        onClick = {
                            showMemoryInspectorDialog = false
                            showContextInspectorDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_context_inspector_button")
                    ) {
                        Icon(Icons.Default.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Инспектор контекста 2.0 (Dev)", "Context Inspector 2.0 (Dev)"))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showMemoryInspectorDialog = false
                    onOpenMemory()
                }) {
                    Text(tr("Вся память", "All Memory"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMemoryInspectorDialog = false }) { Text(tr("Закрыть", "Close")) }
            }
        )
    }

    if (showContextInspectorDialog) {
        ContextInspectorDialog(
            report = contextInspection,
            onDismiss = { showContextInspectorDialog = false }
        )
    }

    editingInspectorMemory?.let { targetMem ->
        var draftContent by remember(targetMem.id) { mutableStateOf(targetMem.content) }
        AlertDialog(
            onDismissRequest = { editingInspectorMemory = null },
            title = { Text(tr("Редактировать воспоминание", "Edit memory")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftContent,
                        onValueChange = { draftContent = it },
                        label = { Text(tr("Текст факта", "Fact text")) },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("inspector_mem_edit_input")
                    )
                    Text(
                        tr("Прежняя версия сохранится в истории правок.", "Previous text is kept in revision history."),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditMemory(targetMem, draftContent.trim())
                        editingInspectorMemory = null
                    },
                    enabled = draftContent.isNotBlank()
                ) {
                    Text(tr("Сохранить", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingInspectorMemory = null }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }

    pendingVersionDelete?.let { (entryId, version) ->
        AlertDialog(
            onDismissRequest = { pendingVersionDelete = null },
            title = { Text(tr("Удалить вариант #${version.versionNumber}?", "Delete variant #${version.versionNumber}?")) },
            text = {
                Text(
                    tr(
                        "Другие версии этого ответа останутся нетронутыми. Выбранный вариант будет удалён без возможности восстановления.",
                        "Other versions of this reply will remain intact. This variant will be permanently deleted."
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteResponseVersion(entryId, version.id)
                        pendingVersionDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_version_btn")
                ) {
                    Text(tr("Удалить", "Delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingVersionDelete = null }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }

    versionSwitchConflictEntryId?.let { conflictEntryId ->
        AlertDialog(
            onDismissRequest = { versionSwitchConflictEntryId = null },
            title = { Text(tr("Есть последующие реплики", "Subsequent messages exist")) },
            text = {
                Text(
                    tr(
                        "Версия ответа переключена. После этого сообщения уже есть продолжение диалога — хотите оставить текущую ветку или создать новую ветку от этой точки?",
                        "The reply version has been switched. Follow-up turns already exist after this message — keep the current branch or fork a new branch from here?"
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val stamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                        val branchTitle = if (lang == "en") "Branch ($stamp)" else "Ветвь ($stamp)"
                        onForkBranch(branchTitle, conflictEntryId)
                        versionSwitchConflictEntryId = null
                    },
                    modifier = Modifier.testTag("version_conflict_fork_btn")
                ) {
                    Text(tr("Новая ветка", "New Branch"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { versionSwitchConflictEntryId = null },
                    modifier = Modifier.testTag("version_conflict_keep_btn")
                ) {
                    Text(tr("Оставить как есть", "Keep as is"))
                }
            }
        )
    }

    if (showNsfwConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showNsfwConfirmDialog = false },
            title = { Text(tr("Подтверждение 18+ (NSFW)", "18+ (NSFW) Confirmation")) },
            text = {
                Text(
                    tr(
                        "Режим 18+ снимает ограничения PG-13 для диалогов и комнат с совершеннолетними вымышленными персонажами и добавляет режим общения «18+ / NSFW». Включить?",
                        "18+ mode lifts PG-13 restrictions for conversations with adult fictional characters and unlocks \"18+ / NSFW\" chat mode. Enable it?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSetNsfwEnabled(true)
                        onModeChange("nsfw")
                        showNsfwConfirmDialog = false
                    },
                    modifier = Modifier.testTag("chat_confirm_nsfw_btn")
                ) {
                    Text(tr("Мне есть 18+, включить", "I am 18+, Enable"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNsfwConfirmDialog = false }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }

    if (showWorldContextDialog && characterWorld != null) {
        val wMode = WorldMode.fromId(characterWorld.worldMode)
        val milestones = remember(characterWorld.milestonesJson) {
            WorldMilestoneCodec.decode(characterWorld.milestonesJson)
        }
        AlertDialog(
            onDismissRequest = { showWorldContextDialog = false },
            title = { IconLabelRow(wMode.vectorIcon(), "${wMode.localizedBadge(lang)}: ${characterWorld.name}", textStyle = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        wMode.localizedDescription(lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!characterWorld.rules.isNullOrBlank()) {
                        Text(tr("Правила мира:", "World Rules:"), style = MaterialTheme.typography.labelMedium, color = EmeraldPrimary)
                        Text(characterWorld.rules, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!characterWorld.storyPremise.isNullOrBlank()) {
                        Text(
                            if (wMode == WorldMode.SCENARIO) tr("Конфликт сценария:", "Scenario Conflict:") else tr("Завязка:", "Premise:"),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldPrimary
                        )
                        Text(characterWorld.storyPremise, style = MaterialTheme.typography.bodySmall)
                    }
                    if (wMode == WorldMode.STORY && milestones.isNotEmpty()) {
                        HorizontalDivider()
                        IconLabelRow(
                            icon = Icons.Default.Flag,
                            text = tr("Вехи сюжета:", "Story Milestones:"),
                            tint = CobaltSecondary,
                            textColor = CobaltSecondary,
                            textStyle = MaterialTheme.typography.labelMedium,
                            iconSize = 15.dp,
                            spacing = 6.dp
                        )
                        milestones.forEachIndexed { idx, m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleWorldMilestone(characterWorld.id, idx) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = m.isCompleted,
                                    onCheckedChange = { onToggleWorldMilestone(characterWorld.id, idx) }
                                )
                                Text("${idx + 1}. ${m.title}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showWorldContextDialog = false
                    onOpenWorldDetail(characterWorld.id)
                }) { Text(tr("Открыть мир", "Open World")) }
            },
            dismissButton = {
                TextButton(onClick = { showWorldContextDialog = false }) { Text(tr("Закрыть", "Close")) }
            }
        )
    }

    if (showEmotionDialog) {
        val current = activeEmotion ?: CharacterEmotionEntity(userId = 0L, characterId = character.id)
        var mood by remember(current) { mutableStateOf(current.moodLabel) }
        var trust by remember(current) { mutableFloatStateOf(current.trust.toFloat()) }
        var affection by remember(current) { mutableFloatStateOf(current.affection.toFloat()) }
        var interest by remember(current) { mutableFloatStateOf(current.interest.toFloat()) }
        var irritation by remember(current) { mutableFloatStateOf(current.irritation.toFloat()) }
        var fear by remember(current) { mutableFloatStateOf(current.fear.toFloat()) }
        var fatigue by remember(current) { mutableFloatStateOf(current.fatigue.toFloat()) }

        AlertDialog(
            onDismissRequest = { showEmotionDialog = false },
            title = { IconLabelRow(Icons.Default.Mood, tr("Эмоции: ${character.name}", "Emotions: ${character.name}"), textStyle = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleEmotionEngine(!emotionEngineEnabled) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr("Влияние эмоций на ответы", "Emotions affect replies"), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = emotionEngineEnabled, onCheckedChange = onToggleEmotionEngine)
                    }
                    HorizontalDivider()
                    Text(tr("Настроение: ${localizedMoodLabel(mood, lang)}", "Mood: ${localizedMoodLabel(mood, lang)}"), style = MaterialTheme.typography.labelLarge, color = EmeraldPrimary)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EmotionAnalyzer.MOOD_OPTIONS.forEach { opt ->
                            FilterChip(
                                selected = mood == opt,
                                onClick = { mood = opt },
                                label = { Text(localizedMoodLabel(opt, lang)) }
                            )
                        }
                    }
                    EmotionSliderRow(tr("Доверие", "Trust"), trust) { trust = it }
                    EmotionSliderRow(tr("Привязанность", "Affection"), affection) { affection = it }
                    EmotionSliderRow(tr("Интерес", "Interest"), interest) { interest = it }
                    EmotionSliderRow(tr("Раздражение", "Irritation"), irritation) { irritation = it }
                    EmotionSliderRow(tr("Страх", "Fear"), fear) { fear = it }
                    EmotionSliderRow(tr("Усталость", "Fatigue"), fatigue) { fatigue = it }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateEmotion(
                        current.copy(
                            moodLabel = mood,
                            trust = trust.roundToInt(),
                            affection = affection.roundToInt(),
                            interest = interest.roundToInt(),
                            irritation = irritation.roundToInt(),
                            fear = fear.roundToInt(),
                            fatigue = fatigue.roundToInt(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    showEmotionDialog = false
                }) { Text(tr("Применить", "Apply")) }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        onResetEmotion()
                        showEmotionDialog = false
                    }) { Text(tr("Сбросить", "Reset")) }
                    TextButton(onClick = { showEmotionDialog = false }) { Text(tr("Закрыть", "Close")) }
                }
            }
        )
    }

    if (showArtDialog) {
        ManualArtGeneratorDialog(
            character = character,
            defaultEngineMode = imageEngineMode,
            isGenerating = isGeneratingArt,
            sdProgressText = sdProgressText,
            lastGeneratedArt = lastGeneratedArt,
            artError = artError,
            onAnalyzeContext = onAnalyzeArtContext,
            onGenerate = { scenePrompt, extraPrompt, engine ->
                onGenerateArt(scenePrompt, extraPrompt, engine)
            },
            onOpenGallery = {
                showArtDialog = false
                onOpenArtGallery()
            },
            onDismiss = {
                showArtDialog = false
                onClearArtDialogState()
            }
        )
    }
}

@Composable
fun ManualArtGeneratorDialog(
    character: CharacterEntity,
    defaultEngineMode: String,
    isGenerating: Boolean,
    sdProgressText: String? = null,
    lastGeneratedArt: ArtGenerationEntity?,
    artError: String?,
    onAnalyzeContext: suspend () -> AnalyzedArtContext?,
    onGenerate: (scenePrompt: String, extraPrompt: String, engineMode: String) -> Unit,
    onOpenGallery: () -> Unit,
    onDismiss: () -> Unit
) {
    var scenePrompt by remember(character.id) { mutableStateOf("") }
    var extraPrompt by remember(character.id) { mutableStateOf("") }
    var engineMode by remember(defaultEngineMode) {
        mutableStateOf(
            if (defaultEngineMode == "local_litert" || defaultEngineMode == "local_qnn") "local_sd" else defaultEngineMode
        )
    }
    var contextSummary by remember(character.id) { mutableStateOf<AnalyzedArtContext?>(null) }
    var isAnalyzing by remember(character.id) { mutableStateOf(true) }
    val references = remember(character.referenceImagesJson) {
        ArtPromptBuilder.decodeReferences(character.referenceImagesJson)
    }

    LaunchedEffect(character.id) {
        isAnalyzing = true
        val analyzed = onAnalyzeContext()
        contextSummary = analyzed
        if (analyzed != null && scenePrompt.isBlank()) {
            scenePrompt = analyzed.scenePrompt
        }
        isAnalyzing = false
    }

    AlertDialog(
        onDismissRequest = { if (!isGenerating) onDismiss() },
        title = { IconLabelRow(Icons.Default.Palette, tr("Создать арт: ${character.name}", "Generate Art: ${character.name}"), textStyle = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            tr("Стиль: ${ArtPromptBuilder.STYLE_VERSION} (фикс.) • Референсов: ${references.size}", "Style: ${ArtPromptBuilder.STYLE_VERSION} (fixed) • Refs: ${references.size}"),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldPrimary
                        )
                        val visualHint = listOfNotNull(
                            character.faceHairEyes?.takeIf { it.isNotBlank() },
                            character.baseOutfit?.takeIf { it.isNotBlank() },
                            character.distinguishingFeatures?.takeIf { it.isNotBlank() }
                        ).joinToString(" • ").ifBlank {
                            character.appearance ?: tr("Базовый профиль персонажа (можно уточнить в редакторе)", "Base character profile (editable in character editor)")
                        }
                        Text(
                            visualHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val summary = contextSummary
                if (isAnalyzing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(tr("Анализ последних реплик сцены...", "Analyzing recent scene lines..."), style = MaterialTheme.typography.bodySmall)
                    }
                } else if (summary != null) {
                    Text(
                        tr("Настроение: ${summary.emotionAndAtmosphere}", "Mood: ${summary.emotionAndAtmosphere}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = CobaltSecondary
                    )
                }

                OutlinedTextField(
                    value = scenePrompt,
                    onValueChange = { scenePrompt = it },
                    label = { Text(tr("Промпт сцены (из контекста чата)", "Scene Prompt (from chat context)")) },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("art_scene_prompt_input")
                )

                OutlinedTextField(
                    value = extraPrompt,
                    onValueChange = { extraPrompt = it },
                    label = { Text(tr("Пожелания к кадру (необязательно)", "Frame Details (optional)")) },
                    placeholder = { Text(tr("Ракурс, свет, эмоции, детали фона...", "Angle, lighting, emotions, background details...")) },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("art_extra_prompt_input")
                )

                Text(tr("Движок генерации", "Generation Engine"), style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = engineMode == "cloud",
                        onClick = { engineMode = "cloud" },
                        leadingIcon = { Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Cloud API") }
                    )
                    FilterChip(
                        selected = engineMode == "local_sd",
                        onClick = { engineMode = "local_sd" },
                        leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Local SD.cpp (GGUF)") }
                    )
                }

                if (isGenerating) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            if (engineMode == "local_sd" && !sdProgressText.isNullOrBlank()) sdProgressText
                            else tr("Генерация арта...", "Generating art..."),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                if (!artError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            artError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (lastGeneratedArt != null && lastGeneratedArt.status == "success" && lastGeneratedArt.imagePath.isNotBlank()) {
                    AsyncImage(
                        model = File(lastGeneratedArt.imagePath),
                        contentDescription = tr("Сгенерированный арт", "Generated art"),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp))
                    )
                    OutlinedButton(
                        onClick = onOpenGallery,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(tr("Открыть в галерее артов", "Open in Art Gallery"))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onGenerate(scenePrompt, extraPrompt, engineMode) },
                enabled = !isGenerating && scenePrompt.isNotBlank(),
                modifier = Modifier.testTag("confirm_generate_art_btn")
            ) {
                Text(if (isGenerating) tr("Создание...", "Creating...") else tr("Создать арт", "Generate Art"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isGenerating) {
                Text(tr("Закрыть", "Close"))
            }
        }
    )
}

@Composable
private fun EmotionSliderRow(label: String, value: Float, onValueChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text("${value.roundToInt()}/100", style = MaterialTheme.typography.labelMedium, color = CobaltSecondary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..100f
        )
    }
}

@Composable
private fun ChatBubble(
    text: String,
    isBot: Boolean,
    avatarPath: String?,
    timestamp: Long,
    bubbleColor: Color,
    textColor: Color,
    fontSizeSp: TextUnit,
    isSpeaking: Boolean,
    onSpeakClick: (() -> Unit)?,
    onAvatarClick: (() -> Unit)?,
    onEditClick: (() -> Unit)?,
    onRegenerateClick: (() -> Unit)?,
    onRewindClick: (() -> Unit)?,
    onForkClick: (() -> Unit)?,
    onPinMemoryClick: (() -> Unit)?,
    onDeleteClick: (() -> Unit)? = null,
    versions: List<ResponseVersionEntity> = emptyList(),
    onSelectVersion: ((Long) -> Unit)? = null,
    onRequestDeleteVersion: ((ResponseVersionEntity) -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isBot) Arrangement.Start else Arrangement.End,
        verticalAlignment = Alignment.Bottom
    ) {
        if (isBot) {
            PortalAvatar(
                avatarPathOrUrl = avatarPath,
                fallbackGlyph = "✦",
                size = 32.dp,
                modifier = Modifier.padding(end = 6.dp)
            )
        }

        Column(
            horizontalAlignment = if (isBot) Alignment.Start else Alignment.End,
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isBot) 4.dp else 18.dp,
                    bottomEnd = if (isBot) 18.dp else 4.dp
                ),
                color = bubbleColor,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (isBot) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                )
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    val formattedText = remember(text, textColor, isBot) {
                        formatRoleplayMarkdown(
                            rawText = sanitizeLlmOutputText(text),
                            baseTextColor = textColor,
                            actionColor = if (isBot) EmeraldPrimary.copy(alpha = 0.92f) else textColor.copy(alpha = 0.78f)
                        )
                    }
                    Text(
                        text = formattedText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = fontSizeSp,
                            lineHeight = fontSizeSp * 1.35f
                        ),
                        color = textColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatTimestamp(timestamp, "HH:mm"),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.68f),
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }

            if (isBot && versions.size > 1 && onSelectVersion != null) {
                val activeIdx = versions.indexOfFirst { it.isActive }.takeIf { it >= 0 } ?: (versions.size - 1)
                val activeVer = versions[activeIdx]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    IconButton(
                        onClick = { onSelectVersion(versions[activeIdx - 1].id) },
                        enabled = activeIdx > 0,
                        modifier = Modifier.testTag("msg_version_prev")
                    ) {
                        Icon(
                            Icons.Default.ChevronLeft,
                            contentDescription = tr("Предыдущий вариант", "Previous version"),
                            modifier = Modifier.size(18.dp),
                            tint = if (activeIdx > 0) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            }
                        )
                    }
                    Text(
                        text = "${activeIdx + 1} / ${versions.size}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("msg_version_counter")
                    )
                    IconButton(
                        onClick = { onSelectVersion(versions[activeIdx + 1].id) },
                        enabled = activeIdx < versions.size - 1,
                        modifier = Modifier.testTag("msg_version_next")
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = tr("Следующий вариант", "Next version"),
                            modifier = Modifier.size(18.dp),
                            tint = if (activeIdx < versions.size - 1) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            }
                        )
                    }
                    if (onRequestDeleteVersion != null) {
                        IconButton(
                            onClick = { onRequestDeleteVersion(activeVer) },
                            modifier = Modifier.testTag("msg_version_delete")
                        ) {
                            Icon(
                                Icons.Default.DeleteSweep,
                                contentDescription = tr("Удалить этот вариант", "Delete this version"),
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            if (onEditClick != null || onRegenerateClick != null || onSpeakClick != null || onRewindClick != null || onForkClick != null || onPinMemoryClick != null || onDeleteClick != null) {
                Row(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onPinMemoryClick != null) {
                        MessageActionChip(
                            icon = Icons.Default.Psychology,
                            label = tr("Запомнить", "Remember"),
                            contentDescription = tr("Запомнить в память", "Pin to memory"),
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("msg_remember_btn"),
                            onClick = onPinMemoryClick
                        )
                    }
                    if (onSpeakClick != null) {
                        MessageActionChip(
                            icon = if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                            label = if (isSpeaking) tr("Стоп", "Stop") else null,
                            contentDescription = if (isSpeaking) tr("Остановить озвучку", "Stop speaking") else tr("Озвучить сообщение", "Speak message"),
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("msg_speak_btn"),
                            onClick = onSpeakClick
                        )
                    }
                    if (onEditClick != null) {
                        MessageActionChip(
                            icon = Icons.Default.Edit,
                            contentDescription = tr("Редактировать сообщение", "Edit message"),
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("msg_edit_btn"),
                            onClick = onEditClick
                        )
                    }
                    if (onRegenerateClick != null) {
                        MessageActionChip(
                            icon = Icons.Default.Refresh,
                            label = tr("Повтор", "Retry"),
                            contentDescription = tr("Перегенерировать ответ", "Regenerate reply"),
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("msg_regen_btn"),
                            onClick = onRegenerateClick
                        )
                    }
                    if (onForkClick != null) {
                        MessageActionChip(
                            icon = Icons.Default.CallSplit,
                            label = tr("Ветвь", "Fork"),
                            contentDescription = tr("Создать ветвь от этого сообщения", "Fork branch from here"),
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("msg_fork_btn"),
                            onClick = onForkClick
                        )
                    }
                    if (onRewindClick != null) {
                        MessageActionChip(
                            icon = Icons.Default.History,
                            label = tr("Откат", "Rewind"),
                            contentDescription = tr("Откатить диалог до этого сообщения", "Rewind chat to this message"),
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("msg_rewind_btn"),
                            onClick = onRewindClick
                        )
                    }
                    if (onDeleteClick != null) {
                        MessageActionChip(
                            icon = Icons.Default.DeleteOutline,
                            contentDescription = tr("Удалить сообщение", "Delete message"),
                            accentColor = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("msg_delete_btn"),
                            onClick = onDeleteClick
                        )
                    }
                }
            }
        }

        if (!isBot) {
            Box(
                modifier = Modifier
                    .padding(start = 6.dp)
                    .let { if (onAvatarClick != null) it.clickable(onClick = onAvatarClick) else it }
            ) {
                PortalAvatar(
                    avatarPathOrUrl = avatarPath,
                    fallbackGlyph = "◌",
                    size = 32.dp
                )
            }
        }
    }
}
