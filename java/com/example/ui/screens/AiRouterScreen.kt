package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.ProviderTestResult
import com.example.data.ai.VoiceEngine
import com.example.data.local.*
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.DropdownPicker
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IconLabelRow
import com.example.ui.components.ThemedIconBox
import com.example.ui.components.formatTimestamp
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedSubtitle
import com.example.ui.i18n.localizedTitle
import com.example.ui.i18n.tr
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary
import kotlin.math.roundToInt

private data class ProviderPreset(
    val label: String,
    val name: String,
    val url: String,
    val model: String,
    val inPrice: Double,
    val outPrice: Double
)

private val PROVIDER_PRESETS = listOf(
    ProviderPreset("Polza.ai", "Polza.ai", "https://polza.ai/api/v1/chat/completions", "deepseek/deepseek-chat", 0.27, 1.10),
    ProviderPreset("OpenRouter", "OpenRouter", "https://openrouter.ai/api/v1/chat/completions", "deepseek/deepseek-chat", 0.25, 0.90),
    ProviderPreset("OpenAI", "OpenAI", "https://api.openai.com/v1/chat/completions", "gpt-4o-mini", 0.15, 0.60),
    ProviderPreset("DeepSeek", "DeepSeek", "https://api.deepseek.com/v1/chat/completions", "deepseek-chat", 0.27, 1.10),
    ProviderPreset("Gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-2.5-flash", 0.15, 0.60),
    ProviderPreset("Groq", "Groq", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile", 0.59, 0.79),
    ProviderPreset("Ollama", "Local Ollama", "http://10.0.2.2:11434/v1/chat/completions", "llama3.1", 0.0, 0.0)
)

@Composable
fun AiRouterScreen(
    providers: List<LlmProviderEntity>,
    taskRoutes: List<LlmTaskRouteEntity>,
    usageLogs: List<LlmUsageLogEntity>,
    testingConnection: Boolean,
    lastTestResult: ProviderTestResult?,
    keyVersion: Long = 0L,
    getMaskedKey: (Long) -> String,
    onClearTestResult: () -> Unit,
    onSaveProvider: (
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
        onSaved: () -> Unit
    ) -> Unit,
    onTestAndSaveProvider: (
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
        onSaved: () -> Unit
    ) -> Unit,
    onTestExistingProvider: (LlmProviderEntity) -> Unit,
    onSetDefaultProvider: (Long) -> Unit,
    onDeleteProvider: (Long) -> Unit,
    onSaveTaskRoute: (
        taskType: String,
        providerId: Long?,
        modelName: String,
        topP: Float,
        timeoutSec: Int,
        streamingEnabled: Boolean,
        fallbackProviderId: Long?,
        fallbackModel: String
    ) -> Unit,
    onClearUsageLogs: () -> Unit,
    imageConfig: ImageProviderConfigEntity? = null,
    imageMaskedKey: String = "Не задан",
    testingImageProvider: Boolean = false,
    imageTestResult: ProviderTestResult? = null,
    onSaveImageProvider: (String, String, String, String, String, String, Boolean, Int) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onTestImageProvider: (String, String, String, Int) -> Unit = { _, _, _, _ -> },
    voiceConfig: VoiceProviderConfigEntity? = null,
    voiceMaskedKey: String = "Не задан",
    testingVoiceProvider: Boolean = false,
    voiceTestResult: ProviderTestResult? = null,
    onSaveVoiceProvider: (String, String, String, String, String, Int) -> Unit = { _, _, _, _, _, _ -> },
    onTestVoiceProvider: (String, String, String, String, Int) -> Unit = { _, _, _, _, _ -> },
    narrativeSummaryBadge: String = "ADAPTIVE • MAXIMUM",
    onOpenNarrativeSettings: () -> Unit = {}
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingProvider by remember { mutableStateOf<LlmProviderEntity?>(null) }
    var showProviderDialog by remember { mutableStateOf(false) }
    var pendingDeleteProvider by remember { mutableStateOf<LlmProviderEntity?>(null) }
    var showClearLogsConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(tr("Провайдеры", "Providers"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("ai_tab_providers")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(tr("Задачи", "Tasks"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("ai_tab_models")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text(tr("Арт/Голос", "Art/Voice"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("ai_tab_art_voice")
            )
            Tab(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                text = { Text(tr("Расходы", "Costs"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("ai_tab_costs")
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .heightIn(min = 52.dp)
                .clickable(onClick = onOpenNarrativeSettings)
                .testTag("ai_router_narrative_banner")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("Стиль повествования (Narrative Engine)", "Narrative Style (Narrative Engine)"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        narrativeSummaryBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = tr("Открыть", "Open"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when (selectedTab) {
            0 -> ProvidersTabContent(
                providers = providers,
                testingConnection = testingConnection,
                lastTestResult = lastTestResult,
                keyVersion = keyVersion,
                getMaskedKey = getMaskedKey,
                onClearTestResult = onClearTestResult,
                onAddProvider = {
                    editingProvider = null
                    onClearTestResult()
                    showProviderDialog = true
                },
                onEditProvider = {
                    editingProvider = it
                    onClearTestResult()
                    showProviderDialog = true
                },
                onTestProvider = onTestExistingProvider,
                onSetDefault = onSetDefaultProvider,
                onDeleteProvider = { pendingDeleteProvider = it }
            )

            1 -> TaskRoutesTabContent(
                providers = providers,
                taskRoutes = taskRoutes,
                onSaveTaskRoute = onSaveTaskRoute
            )

            2 -> ArtAndVoiceTabContent(
                imageConfig = imageConfig,
                imageMaskedKey = imageMaskedKey,
                testingImageProvider = testingImageProvider,
                imageTestResult = imageTestResult,
                onSaveImageProvider = onSaveImageProvider,
                onTestImageProvider = onTestImageProvider,
                voiceConfig = voiceConfig,
                voiceMaskedKey = voiceMaskedKey,
                testingVoiceProvider = testingVoiceProvider,
                voiceTestResult = voiceTestResult,
                onSaveVoiceProvider = onSaveVoiceProvider,
                onTestVoiceProvider = onTestVoiceProvider
            )

            3 -> CostTrackingTabContent(
                usageLogs = usageLogs,
                onRequestClear = { showClearLogsConfirm = true }
            )
        }
    }

    if (showProviderDialog) {
        val dialogMaskedKey = remember(editingProvider?.id, editingProvider?.updatedAt, keyVersion) {
            editingProvider?.let { getMaskedKey(it.id) } ?: ""
        }
        ProviderEditorDialog(
            existing = editingProvider,
            testingConnection = testingConnection,
            lastTestResult = lastTestResult,
            existingMaskedKey = dialogMaskedKey,
            isFirstProvider = providers.isEmpty(),
            onClearTestResult = onClearTestResult,
            onDismiss = {
                showProviderDialog = false
                editingProvider = null
            },
            onSaveOnly = { id, name, url, key, model, topP, timeout, streaming, inP, outP, isDef ->
                onSaveProvider(id, name, url, key, model, topP, timeout, streaming, inP, outP, isDef) {
                    showProviderDialog = false
                    editingProvider = null
                }
            },
            onTestAndSave = { id, name, url, key, model, topP, timeout, streaming, inP, outP, isDef ->
                onTestAndSaveProvider(id, name, url, key, model, topP, timeout, streaming, inP, outP, isDef) {
                    showProviderDialog = false
                    editingProvider = null
                }
            }
        )
    }

    pendingDeleteProvider?.let { target ->
        ConfirmDeleteDialog(
            title = tr("Удалить провайдера?", "Delete provider?"),
            message = tr(
                "Провайдер «${target.name}» и его зашифрованный ключ будут удалены.",
                "Provider \"${target.name}\" and its encrypted key will be deleted."
            ),
            onConfirm = {
                onDeleteProvider(target.id)
                pendingDeleteProvider = null
            },
            onDismiss = { pendingDeleteProvider = null }
        )
    }

    if (showClearLogsConfirm) {
        ConfirmDeleteDialog(
            title = tr("Очистить статистику расходов?", "Clear cost logs?"),
            message = tr("Все записи о токенах и стоимости запросов будут удалены.", "All token and cost records will be deleted."),
            confirmLabel = tr("Сбросить", "Reset"),
            onConfirm = {
                onClearUsageLogs()
                showClearLogsConfirm = false
            },
            onDismiss = { showClearLogsConfirm = false }
        )
    }
}

@Composable
private fun ProvidersTabContent(
    providers: List<LlmProviderEntity>,
    testingConnection: Boolean,
    lastTestResult: ProviderTestResult?,
    keyVersion: Long,
    getMaskedKey: (Long) -> String,
    onClearTestResult: () -> Unit,
    onAddProvider: () -> Unit,
    onEditProvider: (LlmProviderEntity) -> Unit,
    onTestProvider: (LlmProviderEntity) -> Unit,
    onSetDefault: (Long) -> Unit,
    onDeleteProvider: (LlmProviderEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "providers_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("Провайдеры LLM", "LLM Providers"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        tr("Ключи шифруются в Android Keystore (AES-GCM)", "Keys encrypted in Android Keystore (AES-GCM)"),
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldPrimary
                    )
                }
                Button(
                    onClick = onAddProvider,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("add_provider_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Добавить", "Add"))
                }
            }
        }

        if (lastTestResult != null) {
            item(key = "test_banner") {
                ConnectionTestResultBanner(result = lastTestResult, onClose = onClearTestResult)
            }
        }

        if (providers.isEmpty()) {
            item(key = "providers_empty") {
                EmptyStateCard(
                    icon = Icons.Default.Hub,
                    title = tr("Провайдеры не подключены", "No providers connected"),
                    subtitle = tr(
                        "Подключите Polza.ai, OpenAI, OpenRouter, DeepSeek или локальный сервер и проверьте соединение одной кнопкой.",
                        "Connect Polza.ai, OpenAI, OpenRouter, DeepSeek, or a local server and test connection in one tap."
                    ),
                    actionLabel = tr("+ Добавить провайдера", "+ Add provider"),
                    onAction = onAddProvider
                )
            }
        } else {
            items(providers, key = { it.id }) { p ->
                val maskedKey = remember(p.id, p.updatedAt, keyVersion) { getMaskedKey(p.id) }
                val isKeylessLocal = remember(p.apiUrl) { com.example.data.ai.LlmRouter.isLocalKeylessUrl(p.apiUrl) }
                val isMissingRequiredKey = !isKeylessLocal && (maskedKey == "Не задан" || maskedKey == "Not set")
                val displayedKey = if (maskedKey == "Не задан") tr("Не задан", "Not set") else maskedKey
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        width = if (p.isDefault) 1.5.dp else 1.dp,
                        color = when {
                            isMissingRequiredKey -> MaterialTheme.colorScheme.error
                            p.isDefault -> EmeraldPrimary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    if (p.isDefault) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = EmeraldPrimary.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                tr("Основной", "Default"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = EmeraldPrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    p.defaultModel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CobaltSecondary
                                )
                            }
                            Row {
                                IconButton(onClick = { onEditProvider(p) }) {
                                    Icon(Icons.Default.Edit, contentDescription = tr("Изменить провайдера", "Edit provider"))
                                }
                                IconButton(onClick = { onDeleteProvider(p) }) {
                                    Icon(Icons.Default.Delete, contentDescription = tr("Удалить провайдера", "Delete provider"), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }

                        Text(
                            p.apiUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconLabelRow(
                            icon = Icons.Default.VpnKey,
                            text = tr(
                                "Ключ: $displayedKey • Top P ${"%.2f".format(p.topP)} • Таймаут ${p.timeoutSec}с • ${if (p.streamingEnabled) "SSE" else "Обычный"}",
                                "Key: $displayedKey • Top P ${"%.2f".format(p.topP)} • Timeout ${p.timeoutSec}s • ${if (p.streamingEnabled) "SSE" else "Standard"}"
                            ),
                            tint = if (isMissingRequiredKey) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            textColor = if (isMissingRequiredKey) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            textStyle = MaterialTheme.typography.labelSmall,
                            iconSize = 13.dp,
                            spacing = 4.dp
                        )
                        if (isMissingRequiredKey) {
                            Text(
                                tr("API ключ не задан — нажмите ✏️ чтобы добавить ключ", "API key not set — tap ✏️ to add your key"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (!p.lastTestStatus.isNullOrBlank()) {
                            Text(
                                tr("Последний тест: ${p.lastTestStatus}", "Last test: ${p.lastTestStatus}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (p.lastTestStatus.startsWith("OK")) EmeraldPrimary else MaterialTheme.colorScheme.error
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onTestProvider(p) },
                                enabled = !testingConnection,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("test_provider_${p.id}")
                            ) {
                                if (testingConnection) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(tr("Проверить", "Test"))
                                }
                            }
                            if (!p.isDefault) {
                                FilledTonalButton(
                                    onClick = { onSetDefault(p.id) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text(tr("Сделать основным", "Set Default"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionTestResultBanner(result: ProviderTestResult, onClose: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (result.success) EmeraldPrimary.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        border = BorderStroke(
            1.dp,
            if (result.success) EmeraldPrimary else MaterialTheme.colorScheme.error
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                if (result.success) Icons.Default.CheckCircle else Icons.Default.Error,
                contentDescription = null,
                tint = if (result.success) EmeraldPrimary else MaterialTheme.colorScheme.error
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (result.success) tr("Подключение успешно (${result.latencyMs} мс)", "Connection OK (${result.latencyMs} ms)")
                    else tr("Ошибка подключения", "Connection Error"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (result.success) result.preview else (result.error ?: tr("Неизвестная ошибка", "Unknown error")),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = tr("Закрыть", "Close"))
            }
        }
    }
}

@Composable
private fun ProviderEditorDialog(
    existing: LlmProviderEntity?,
    testingConnection: Boolean,
    lastTestResult: ProviderTestResult?,
    existingMaskedKey: String,
    isFirstProvider: Boolean,
    onClearTestResult: () -> Unit,
    onDismiss: () -> Unit,
    onSaveOnly: (Long, String, String, String, String, Float, Int, Boolean, Double, Double, Boolean) -> Unit,
    onTestAndSave: (Long, String, String, String, String, Float, Int, Boolean, Double, Double, Boolean) -> Unit
) {
    val pKey = existing?.id ?: -1L
    val def = remember(pKey) {
        existing ?: LlmProviderEntity(
            userId = 0L,
            name = "Polza.ai",
            apiUrl = "https://polza.ai/api/v1/chat/completions",
            defaultModel = "deepseek/deepseek-chat",
            isDefault = isFirstProvider
        )
    }
    var name by remember(pKey) { mutableStateOf(def.name) }
    var apiUrl by remember(pKey) { mutableStateOf(def.apiUrl) }
    var apiKey by remember(pKey) { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var model by remember(pKey) { mutableStateOf(def.defaultModel) }
    var topP by remember(pKey) { mutableFloatStateOf(def.topP) }
    var timeoutSec by remember(pKey) { mutableFloatStateOf(def.timeoutSec.toFloat()) }
    var streaming by remember(pKey) { mutableStateOf(def.streamingEnabled) }
    var inPrice by remember(pKey) { mutableStateOf(def.inputPricePer1M.toString()) }
    var outPrice by remember(pKey) { mutableStateOf(def.outputPricePer1M.toString()) }
    var isDefault by remember(pKey) { mutableStateOf(def.isDefault) }

    val displayedExistingKey = if (existingMaskedKey == "Не задан") tr("Не задан", "Not set") else existingMaskedKey

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) tr("Новый LLM-провайдер", "New LLM Provider") else tr("Настройка: ${existing.name}", "Settings: ${existing.name}")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(tr("Быстрый пресет:", "Quick preset:"), style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PROVIDER_PRESETS.forEach { preset ->
                        AssistChip(
                            onClick = {
                                name = preset.name
                                apiUrl = preset.url
                                model = preset.model
                                inPrice = preset.inPrice.toString()
                                outPrice = preset.outPrice.toString()
                            },
                            label = { Text(preset.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Название сервиса *", "Provider name *")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_name_input")
                )
                OutlinedTextField(
                    value = apiUrl,
                    onValueChange = { apiUrl = it },
                    label = { Text("API URL (https://.../chat/completions) *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_url_input")
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(if (existing == null) tr("API Ключ *", "API Key *") else tr("Новый API ключ (необязательно)", "New API key (optional)")) },
                    placeholder = {
                        Text(if (existing != null) tr("Текущий: $displayedExistingKey", "Current: $displayedExistingKey") else "sk-...")
                    },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = tr("Показать/скрыть ключ", "Show/hide key")
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("provider_key_input")
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text(tr("Модель по умолчанию *", "Default model *")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_model_input")
                )

                Column {
                    Text("Top P: ${"%.2f".format(topP)}", style = MaterialTheme.typography.labelMedium)
                    Slider(value = topP, onValueChange = { topP = it }, valueRange = 0.1f..1.0f)
                }
                Column {
                    Text(tr("Таймаут: ${timeoutSec.roundToInt()} сек", "Timeout: ${timeoutSec.roundToInt()} sec"), style = MaterialTheme.typography.labelMedium)
                    Slider(value = timeoutSec, onValueChange = { timeoutSec = it }, valueRange = 10f..180f)
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clickable { streaming = !streaming },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("Потоковая генерация (Streaming SSE)", "Streaming generation (SSE)"), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = streaming, onCheckedChange = { streaming = it })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inPrice,
                        onValueChange = { inPrice = it },
                        label = { Text(tr("$/1M Вход", "$/1M Input")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = outPrice,
                        onValueChange = { outPrice = it },
                        label = { Text(tr("$/1M Выход", "$/1M Output")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clickable { isDefault = !isDefault },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = isDefault, onCheckedChange = { isDefault = it })
                    Text(tr("Использовать по умолчанию", "Use as default"))
                }

                if (lastTestResult != null) {
                    ConnectionTestResultBanner(result = lastTestResult, onClose = onClearTestResult)
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End
            ) {
                Button(
                    onClick = {
                        onTestAndSave(
                            existing?.id ?: 0L,
                            name,
                            apiUrl,
                            apiKey,
                            model,
                            topP,
                            timeoutSec.roundToInt(),
                            streaming,
                            inPrice.toDoubleOrNull() ?: 0.30,
                            outPrice.toDoubleOrNull() ?: 1.00,
                            isDefault
                        )
                    },
                    enabled = !testingConnection && name.isNotBlank() && apiUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("test_and_save_provider_btn")
                ) {
                    if (testingConnection) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(tr("Проверить и сохранить", "Test & Save"))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(tr("Отмена", "Cancel")) }
                    OutlinedButton(
                        onClick = {
                            onSaveOnly(
                                existing?.id ?: 0L,
                                name,
                                apiUrl,
                                apiKey,
                                model,
                                topP,
                                timeoutSec.roundToInt(),
                                streaming,
                                inPrice.toDoubleOrNull() ?: 0.30,
                                outPrice.toDoubleOrNull() ?: 1.00,
                                isDefault
                            )
                        },
                        enabled = !testingConnection && name.isNotBlank() && apiUrl.isNotBlank(),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_provider_without_test_btn")
                    ) {
                        Text(
                            if (lastTestResult?.success == false && apiKey.isNotBlank()) tr("Сохранить ключ", "Save Key")
                            else tr("Сохранить без теста", "Save Without Test"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun TaskRoutesTabContent(
    providers: List<LlmProviderEntity>,
    taskRoutes: List<LlmTaskRouteEntity>,
    onSaveTaskRoute: (
        taskType: String,
        providerId: Long?,
        modelName: String,
        topP: Float,
        timeoutSec: Int,
        streamingEnabled: Boolean,
        fallbackProviderId: Long?,
        fallbackModel: String
    ) -> Unit
) {
    val lang = LocalAppLanguage.current
    val routeMap = remember(taskRoutes) { taskRoutes.associateBy { it.taskType } }
    val providerOptions = remember(providers, lang) {
        listOf<Pair<Long?, String>>(null to if (lang == "en") "Default provider" else "Основной провайдер") + providers.map { it.id to it.name }
    }
    val fallbackOptions = remember(providers, lang) {
        listOf<Pair<Long?, String>>(null to if (lang == "en") "Disabled" else "Отключён") + providers.map { it.id to it.name }
    }
    val primaryTasks = remember { listOf(LlmTaskType.CHAT, LlmTaskType.ROLEPLAY) }
    val advancedTasks = remember { LlmTaskType.entries.filter { it !in primaryTasks } }
    var showAdvancedTasks by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "routes_intro") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("Упрощённая маршрутизация LLM", "Simplified LLM Routing"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        tr(
                            "По умолчанию все задачи работают через 1 основного провайдера. При желании назначьте отдельные модели для «Обычного общения» и «Ролевой игры», а вспомогательные задачи раскройте ниже.",
                            "By default all tasks use 1 default provider. Optionally assign separate models for General Chat and Roleplay, or expand auxiliary tasks below."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(primaryTasks, key = { it.id }) { task ->
            TaskRouteCard(
                task = task,
                saved = routeMap[task.id],
                providerOptions = providerOptions,
                fallbackOptions = fallbackOptions,
                onSaveTaskRoute = onSaveTaskRoute
            )
        }

        item(key = "advanced_toggle") {
            OutlinedButton(
                onClick = { showAdvancedTasks = !showAdvancedTasks },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("toggle_advanced_tasks_btn")
            ) {
                Icon(
                    if (showAdvancedTasks) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    if (showAdvancedTasks) tr("Скрыть дополнительные задачи (${advancedTasks.size})", "Hide auxiliary tasks (${advancedTasks.size})")
                    else tr("Дополнительные задачи: память, лор, генерация (${advancedTasks.size})", "Auxiliary tasks: memory, lore, generation (${advancedTasks.size})")
                )
            }
        }

        if (showAdvancedTasks) {
            items(advancedTasks, key = { it.id }) { task ->
                TaskRouteCard(
                    task = task,
                    saved = routeMap[task.id],
                    providerOptions = providerOptions,
                    fallbackOptions = fallbackOptions,
                    onSaveTaskRoute = onSaveTaskRoute
                )
            }
        }
    }
}

@Composable
private fun TaskRouteCard(
    task: LlmTaskType,
    saved: LlmTaskRouteEntity?,
    providerOptions: List<Pair<Long?, String>>,
    fallbackOptions: List<Pair<Long?, String>>,
    onSaveTaskRoute: (
        taskType: String,
        providerId: Long?,
        modelName: String,
        topP: Float,
        timeoutSec: Int,
        streamingEnabled: Boolean,
        fallbackProviderId: Long?,
        fallbackModel: String
    ) -> Unit
) {
    val lang = LocalAppLanguage.current
    val routeKey = (saved?.id ?: -1L) to task.id
    val routeDef = remember(routeKey) {
        saved ?: LlmTaskRouteEntity(
            userId = 0L,
            taskType = task.id,
            topP = task.defaultTopP,
            timeoutSec = task.defaultTimeoutSec,
            streamingEnabled = task.defaultStreaming
        )
    }
    var providerId by remember(routeKey) { mutableStateOf(routeDef.providerId) }
    var modelName by remember(routeKey) { mutableStateOf(routeDef.modelName) }
    var topP by remember(routeKey) { mutableFloatStateOf(routeDef.topP) }
    var timeoutSec by remember(routeKey) { mutableFloatStateOf(routeDef.timeoutSec.toFloat()) }
    var streaming by remember(routeKey) { mutableStateOf(routeDef.streamingEnabled) }
    var fallbackProviderId by remember(routeKey) { mutableStateOf(routeDef.fallbackProviderId) }
    var fallbackModel by remember(routeKey) { mutableStateOf(routeDef.fallbackModel) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(task.localizedTitle(lang), style = MaterialTheme.typography.titleMedium, color = EmeraldPrimary, fontWeight = FontWeight.SemiBold)
            Text(task.localizedSubtitle(lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            DropdownPicker(
                label = tr("Провайдер", "Provider"),
                selectedLabel = providerOptions.find { it.first == providerId }?.second ?: tr("Основной провайдер", "Default provider"),
                options = providerOptions,
                onSelected = { providerId = it }
            )
            OutlinedTextField(
                value = modelName,
                onValueChange = { modelName = it },
                label = { Text(tr("Модель (пусто = модель провайдера)", "Model (empty = provider default)")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Top P: ${"%.2f".format(topP)}", style = MaterialTheme.typography.labelSmall)
                    Slider(value = topP, onValueChange = { topP = it }, valueRange = 0.1f..1.0f)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("Таймаут: ${timeoutSec.roundToInt()}с", "Timeout: ${timeoutSec.roundToInt()}s"), style = MaterialTheme.typography.labelSmall)
                    Slider(value = timeoutSec, onValueChange = { timeoutSec = it }, valueRange = 10f..180f)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().clickable { streaming = !streaming },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Streaming (SSE)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = streaming, onCheckedChange = { streaming = it })
            }

            HorizontalDivider()
            Text(tr("Резервная модель (Fallback)", "Fallback Model"), style = MaterialTheme.typography.labelMedium, color = CobaltSecondary)
            DropdownPicker(
                label = tr("Резервный провайдер", "Fallback provider"),
                selectedLabel = fallbackOptions.find { it.first == fallbackProviderId }?.second ?: tr("Отключён", "Disabled"),
                options = fallbackOptions,
                onSelected = { fallbackProviderId = it }
            )
            OutlinedTextField(
                value = fallbackModel,
                onValueChange = { fallbackModel = it },
                label = { Text(tr("Резервная модель", "Fallback model")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            FilledTonalButton(
                onClick = {
                    onSaveTaskRoute(
                        task.id,
                        providerId,
                        modelName,
                        topP,
                        timeoutSec.roundToInt(),
                        streaming,
                        fallbackProviderId,
                        fallbackModel
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("save_route_${task.id}")
            ) {
                Text(tr("Сохранить параметры задачи", "Save Task Settings"))
            }
        }
    }
}

@Composable
private fun ArtAndVoiceTabContent(
    imageConfig: ImageProviderConfigEntity?,
    imageMaskedKey: String,
    testingImageProvider: Boolean,
    imageTestResult: ProviderTestResult?,
    onSaveImageProvider: (String, String, String, String, String, String, Boolean, Int) -> Unit,
    onTestImageProvider: (String, String, String, Int) -> Unit,
    voiceConfig: VoiceProviderConfigEntity?,
    voiceMaskedKey: String,
    testingVoiceProvider: Boolean,
    voiceTestResult: ProviderTestResult?,
    onSaveVoiceProvider: (String, String, String, String, String, Int) -> Unit,
    onTestVoiceProvider: (String, String, String, String, Int) -> Unit
) {
    val imgTs = imageConfig?.updatedAt ?: 0L
    val imgDef = remember(imgTs) { imageConfig ?: ImageProviderConfigEntity(userId = 0L) }
    var imgEngineMode by remember(imgTs) {
        mutableStateOf(
            if (imgDef.engineMode == "local_litert" || imgDef.engineMode == "local_qnn") "local_sd" else imgDef.engineMode
        )
    }
    var imgName by remember(imgTs) { mutableStateOf(imgDef.providerName) }
    var imgUrl by remember(imgTs) { mutableStateOf(imgDef.apiUrl) }
    var imgKey by remember { mutableStateOf("") }
    var showImgKey by remember { mutableStateOf(false) }
    var imgModel by remember(imgTs) { mutableStateOf(imgDef.modelName) }
    var imgSize by remember(imgTs) { mutableStateOf(imgDef.imageSize) }
    var imgSupportsRefs by remember(imgTs) { mutableStateOf(imgDef.supportsReferences) }
    var imgTimeout by remember(imgTs) { mutableFloatStateOf(imgDef.timeoutSec.toFloat()) }

    val voiceTs = voiceConfig?.updatedAt ?: 0L
    val voiceDef = remember(voiceTs) { voiceConfig ?: VoiceProviderConfigEntity(userId = 0L) }
    var vName by remember(voiceTs) { mutableStateOf(voiceDef.providerName) }
    var vUrl by remember(voiceTs) { mutableStateOf(voiceDef.apiUrl) }
    var vKey by remember { mutableStateOf("") }
    var showVKey by remember { mutableStateOf(false) }
    var vModel by remember(voiceTs) { mutableStateOf(voiceDef.modelName) }
    var vDefaultVoice by remember(voiceTs) { mutableStateOf(voiceDef.defaultVoiceId) }
    var vTimeout by remember(voiceTs) { mutableFloatStateOf(voiceDef.timeoutSec.toFloat()) }

    val displayedImageKey = if (imageMaskedKey == "Не задан") tr("Не задан", "Not set") else imageMaskedKey
    val displayedVoiceKey = if (voiceMaskedKey == "Не задан") tr("Не задан", "Not set") else voiceMaskedKey

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Image Provider Card
        item(key = "image_provider_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ThemedIconBox(icon = Icons.Default.Palette, size = 36.dp, iconSize = 20.dp)
                        Text(tr("Image Provider (Арт-движок)", "Image Provider (Art Engine)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        tr(
                            "Выберите движок по умолчанию для создания артов: облачный провайдер или локальная Stable Diffusion GGUF из «Библиотеки моделей».",
                            "Select the default engine for generating artwork: a cloud provider or local Stable Diffusion GGUF from the Model Library."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(
                            Triple("cloud", "Cloud API", Icons.Default.Cloud),
                            Triple("local_sd", "Local SD.cpp (GGUF)", Icons.Default.Palette)
                        ).forEach { (id, label, icon) ->
                            FilterChip(
                                selected = imgEngineMode == id,
                                onClick = { imgEngineMode = id },
                                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = imgName,
                        onValueChange = { imgName = it },
                        label = { Text(tr("Название Image Provider", "Image Provider name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = imgUrl,
                        onValueChange = { imgUrl = it },
                        label = { Text("API URL (/v1/images/generations)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = imgKey,
                        onValueChange = { imgKey = it },
                        label = { Text(tr("API Ключ (текущий: $displayedImageKey)", "API Key (current: $displayedImageKey)")) },
                        singleLine = true,
                        visualTransformation = if (showImgKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showImgKey = !showImgKey }) {
                                Icon(if (showImgKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = tr("Показать ключ", "Show key"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("image_provider_key_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = imgModel,
                            onValueChange = { imgModel = it },
                            label = { Text(tr("Модель", "Model")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = imgSize,
                            onValueChange = { imgSize = it },
                            label = { Text(tr("Размер", "Size")) },
                            singleLine = true,
                            modifier = Modifier.weight(0.75f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { imgSupportsRefs = !imgSupportsRefs },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr("Передавать метаданные референсов", "Include reference metadata"), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = imgSupportsRefs, onCheckedChange = { imgSupportsRefs = it })
                    }
                    Text(tr("Таймаут: ${imgTimeout.roundToInt()} сек", "Timeout: ${imgTimeout.roundToInt()} sec"), style = MaterialTheme.typography.labelSmall)
                    Slider(value = imgTimeout, onValueChange = { imgTimeout = it }, valueRange = 15f..180f)

                    if (imageTestResult != null) {
                        ConnectionTestResultBanner(result = imageTestResult, onClose = {})
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onTestImageProvider(imgUrl, imgKey, imgModel, imgTimeout.roundToInt()) },
                            enabled = !testingImageProvider,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("test_image_provider_btn")
                        ) {
                            if (testingImageProvider) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Text(tr("Проверить", "Test"))
                        }
                        Button(
                            onClick = {
                                onSaveImageProvider(imgEngineMode, imgName, imgUrl, imgKey, imgModel, imgSize, imgSupportsRefs, imgTimeout.roundToInt())
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_image_provider_btn")
                        ) {
                            Text(tr("Сохранить", "Save"))
                        }
                    }
                }
            }
        }

        // Voice Provider Card
        item(key = "voice_provider_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ThemedIconBox(icon = Icons.Default.RecordVoiceOver, size = 36.dp, iconSize = 20.dp, tintOverride = CobaltSecondary)
                        Text("Voice Provider (Cloud TTS)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        tr(
                            "Независимый облачный провайдер озвучки (/v1/audio/speech) с кэшированием аудио на устройстве.",
                            "Independent cloud TTS provider (/v1/audio/speech) with local audio caching."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = vName,
                        onValueChange = { vName = it },
                        label = { Text(tr("Название Voice Provider", "Voice Provider name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = vUrl,
                        onValueChange = { vUrl = it },
                        label = { Text("API URL (/v1/audio/speech)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = vKey,
                        onValueChange = { vKey = it },
                        label = { Text(tr("API Ключ (текущий: $displayedVoiceKey)", "API Key (current: $displayedVoiceKey)")) },
                        singleLine = true,
                        visualTransformation = if (showVKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showVKey = !showVKey }) {
                                Icon(if (showVKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = tr("Показать ключ", "Show key"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("voice_provider_key_input")
                    )
                    OutlinedTextField(
                        value = vModel,
                        onValueChange = { vModel = it },
                        label = { Text(tr("TTS Модель (tts-1, tts-1-hd)", "TTS Model (tts-1, tts-1-hd)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    DropdownPicker(
                        label = tr("Голос по умолчанию", "Default voice"),
                        selectedLabel = VoiceEngine.CLOUD_VOICE_PRESETS.find { it.id == vDefaultVoice }?.label ?: vDefaultVoice,
                        options = VoiceEngine.CLOUD_VOICE_PRESETS.map { it.id to it.label },
                        onSelected = { vDefaultVoice = it }
                    )
                    Text(tr("Таймаут: ${vTimeout.roundToInt()} сек", "Timeout: ${vTimeout.roundToInt()} sec"), style = MaterialTheme.typography.labelSmall)
                    Slider(value = vTimeout, onValueChange = { vTimeout = it }, valueRange = 10f..120f)

                    if (voiceTestResult != null) {
                        ConnectionTestResultBanner(result = voiceTestResult, onClose = {})
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onTestVoiceProvider(vUrl, vKey, vModel, vDefaultVoice, vTimeout.roundToInt()) },
                            enabled = !testingVoiceProvider,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("test_voice_provider_btn")
                        ) {
                            if (testingVoiceProvider) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Text(tr("Проверить", "Test"))
                        }
                        Button(
                            onClick = {
                                onSaveVoiceProvider(vName, vUrl, vKey, vModel, vDefaultVoice, vTimeout.roundToInt())
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_voice_provider_btn")
                        ) {
                            Text(tr("Сохранить", "Save"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CostTrackingTabContent(
    usageLogs: List<LlmUsageLogEntity>,
    onRequestClear: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val totalRequests = usageLogs.size
    val successCount = remember(usageLogs) { usageLogs.count { it.isSuccess } }
    val fallbackCount = remember(usageLogs) { usageLogs.count { it.usedFallback } }
    val totalPromptTokens = remember(usageLogs) { usageLogs.sumOf { it.promptTokens } }
    val totalCompletionTokens = remember(usageLogs) { usageLogs.sumOf { it.completionTokens } }
    val totalTokens = totalPromptTokens + totalCompletionTokens
    val totalCostUsd = remember(usageLogs) { usageLogs.sumOf { it.estimatedCostUsd } }

    val modelStats = remember(usageLogs) {
        usageLogs.groupBy { "${it.providerName} • ${it.modelName}" }.map { (key, list) ->
            val tokens = list.sumOf { it.totalTokens }
            val cost = list.sumOf { it.estimatedCostUsd }
            val costPer1K = if (tokens > 0) (cost / tokens) * 1000.0 else 0.0
            Triple(key, list.size to tokens, cost to costPer1K)
        }.sortedByDescending { it.third.first }
    }
    val cheapest = remember(modelStats) {
        modelStats.filter { it.second.second > 0 }.minByOrNull { it.third.second }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "cost_summary") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr("Контроль расходов LLM", "LLM Cost Control"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (usageLogs.isNotEmpty()) {
                            TextButton(onClick = onRequestClear) {
                                Text(tr("Сбросить", "Reset"), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CostMetricBox(tr("Запросы", "Requests"), "$successCount/$totalRequests", "Fallback: $fallbackCount", Modifier.weight(1f))
                        CostMetricBox(tr("Токены", "Tokens"), "$totalTokens", "In $totalPromptTokens / Out $totalCompletionTokens", Modifier.weight(1f))
                        CostMetricBox(tr("Стоимость", "Cost"), "$${"%.4f".format(totalCostUsd)}", tr("Оценка USD", "Est. USD"), Modifier.weight(1f))
                    }

                    if (cheapest != null) {
                        IconLabelRow(
                            icon = Icons.Default.Lightbulb,
                            text = tr(
                                "Самая экономичная модель: ${cheapest.first} ($${"%.5f".format(cheapest.third.second)} / 1K токенов)",
                                "Most economical model: ${cheapest.first} ($${"%.5f".format(cheapest.third.second)} / 1K tokens)"
                            ),
                            tint = MaterialTheme.colorScheme.primary,
                            textColor = MaterialTheme.colorScheme.primary,
                            textStyle = MaterialTheme.typography.bodySmall,
                            iconSize = 15.dp,
                            spacing = 6.dp
                        )
                    }
                }
            }
        }

        if (modelStats.isNotEmpty()) {
            item(key = "breakdown_header") {
                Text(tr("По моделям", "By Model"), style = MaterialTheme.typography.titleMedium)
            }
            items(modelStats, key = { it.first }) { (label, counts, costs) ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                tr("Запросов: ${counts.first} • Токенов: ${counts.second}", "Requests: ${counts.first} • Tokens: ${counts.second}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            "$${"%.4f".format(costs.first)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = EmeraldPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (usageLogs.isEmpty()) {
            item(key = "usage_empty") {
                EmptyStateCard(
                    icon = Icons.Default.BarChart,
                    title = tr("Статистика пока пуста", "No usage stats yet"),
                    subtitle = tr(
                        "После подключения провайдера и отправки сообщений здесь появятся токены, стоимость и выбор самых дешёвых моделей.",
                        "After connecting a provider and sending messages, token counts, costs, and cheapest models will appear here."
                    )
                )
            }
        } else {
            item(key = "logs_header") {
                Text(tr("Журнал вызовов (${usageLogs.size})", "Call Log (${usageLogs.size})"), style = MaterialTheme.typography.titleMedium)
            }
            items(usageLogs.take(40), key = { it.id }) { log ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${log.providerName} • ${log.modelName}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconLabelRow(
                                icon = when {
                                    !log.isSuccess -> Icons.Default.ErrorOutline
                                    log.usedFallback -> Icons.Default.SyncAlt
                                    else -> Icons.Default.CheckCircleOutline
                                },
                                text = when {
                                    !log.isSuccess -> tr("Ошибка", "Error")
                                    log.usedFallback -> "Fallback"
                                    else -> "OK"
                                },
                                tint = if (log.isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                textColor = if (log.isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                textStyle = MaterialTheme.typography.labelSmall,
                                iconSize = 13.dp,
                                spacing = 4.dp
                            )
                        }
                        Text(
                            "${LlmTaskType.fromId(log.taskType).localizedTitle(lang)} • " +
                                tr("${log.totalTokens} ток.", "${log.totalTokens} tok.") +
                                " • $${"%.5f".format(log.estimatedCostUsd)} • " +
                                tr("${log.durationMs} мс", "${log.durationMs} ms") +
                                " • ${formatTimestamp(log.createdAt, "HH:mm")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CostMetricBox(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
