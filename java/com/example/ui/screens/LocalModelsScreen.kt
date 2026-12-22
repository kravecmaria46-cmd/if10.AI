package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.IconLabelRow
import com.example.ui.components.ThemedIconBox
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary

@Composable
fun LocalModelsScreen(
    models: List<LocalModelEntity>,
    downloadStates: Map<String, DownloadProgressState>,
    deviceInfo: DeviceHardwareInfo,
    preferLocalLlm: Boolean,
    loadedLlamaModelId: String?,
    loadedSdModelId: String?,
    sdProgressText: String?,
    testingLocalModelId: String?,
    localModelTestResult: String?,
    onRefreshDevice: () -> Unit,
    onSetPreferLocalLlm: (Boolean) -> Unit,
    onStartOrResumeDownload: (String) -> Unit,
    onPauseDownload: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onImportModelFile: (String, Uri) -> Unit,
    onImportCustomModel: (String, Uri) -> Unit,
    onActivateModel: (String) -> Unit,
    onDeactivateCategory: (String) -> Unit,
    onTestModel: (String) -> Unit,
    onClearTestResult: () -> Unit,
    onUnloadLlama: () -> Unit,
    onUnloadSd: () -> Unit
) {
    var pendingDelete by remember { mutableStateOf<LocalModelEntity?>(null) }
    var importTargetId by remember { mutableStateOf<String?>(null) }
    var customImportCategory by remember { mutableStateOf<String?>(null) }
    var showCustomCategoryDialog by remember { mutableStateOf(false) }
    var filterTab by remember { mutableStateOf("all") } // "all", "text", "art", "installed"
    var searchQuery by remember { mutableStateOf("") }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetId = importTargetId
        importTargetId = null
        if (uri != null && targetId != null) {
            onImportModelFile(targetId, uri)
        }
    }

    val customFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val category = customImportCategory
        customImportCategory = null
        if (uri != null && category != null) {
            onImportCustomModel(category, uri)
        }
    }

    val filteredModels = remember(models, filterTab, searchQuery) {
        val q = searchQuery.trim().lowercase()
        models.filter { m ->
            val okTab = when (filterTab) {
                "text" -> m.category == "text"
                "art" -> m.category == "art"
                "installed" -> m.status == "installed"
                else -> true
            }
            val okSearch = q.isEmpty() ||
                m.name.lowercase().contains(q) ||
                m.repoId.lowercase().contains(q) ||
                m.tagsCsv.lowercase().contains(q) ||
                m.description.lowercase().contains(q)
            okTab && okSearch
        }
    }

    val lang = LocalAppLanguage.current
    val textModels = remember(filteredModels) { filteredModels.filter { it.category == "text" } }
    val artModels = remember(filteredModels) { filteredModels.filter { it.category == "art" } }
    val installedCount = remember(models) { models.count { it.status == "installed" } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("Библиотека моделей", "Model Library"), style = MaterialTheme.typography.headlineMedium)
                Text(
                    tr(
                        "Автономный встроенный каталог Hugging Face (GGUF): загрузка с докачкой Range, проверка SHA-256 и запуск локально через llama.cpp и stable-diffusion.cpp без собственного сервера.",
                        "Built-in Hugging Face catalog (GGUF): resumable Range downloads, SHA-256 verification, and offline inference via llama.cpp & stable-diffusion.cpp."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Hardware + Native Engine Control Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, CobaltSecondary.copy(alpha = 0.45f)),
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
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ThemedIconBox(
                                icon = Icons.Default.Memory,
                                size = 40.dp,
                                iconSize = 20.dp,
                                tintOverride = CobaltSecondary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    tr("Устройство и локальные движки", "Device & Local Engines"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CobaltSecondary
                                )
                                Text(
                                    "${deviceInfo.manufacturer} ${deviceInfo.model} • ${deviceInfo.primaryAbi} • " +
                                        tr("Установлено: $installedCount", "Installed: $installedCount"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = onRefreshDevice,
                            modifier = Modifier.testTag("refresh_device_info_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = tr("Обновить данные устройства", "Refresh device info"))
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            tr(
                                "ОЗУ: ${"%.1f".format(deviceInfo.availRamGb)} / ${"%.1f".format(deviceInfo.totalRamGb)} ГБ",
                                "RAM: ${"%.1f".format(deviceInfo.availRamGb)} / ${"%.1f".format(deviceInfo.totalRamGb)} GB"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldPrimary
                        )
                        Text(
                            tr(
                                "Свободно: ${"%.1f".format(deviceInfo.freeStorageGb)} ГБ",
                                "Free: ${"%.1f".format(deviceInfo.freeStorageGb)} GB"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldPrimary
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("Приоритет локальной LLM (llama.cpp)", "Prioritize Local LLM (llama.cpp)"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                tr(
                                    "Если активна локальная GGUF-модель, диалоги идут локально даже при наличии облачного API.",
                                    "When a local GGUF model is active, chats run offline even if a cloud API is configured."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = preferLocalLlm,
                            onCheckedChange = onSetPreferLocalLlm,
                            modifier = Modifier.testTag("prefer_local_llm_switch")
                        )
                    }

                    if (loadedLlamaModelId != null || loadedSdModelId != null || !sdProgressText.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                loadedLlamaModelId?.let { lid ->
                                    val name = models.find { it.id == lid }?.name ?: lid
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconLabelRow(
                                            icon = Icons.Default.Memory,
                                            text = tr("В ОЗУ (llama.cpp): $name", "In RAM (llama.cpp): $name"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            textColor = MaterialTheme.colorScheme.primary,
                                            textStyle = MaterialTheme.typography.labelSmall,
                                            iconSize = 14.dp,
                                            spacing = 6.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = onUnloadLlama) {
                                            Text(tr("Выгрузить", "Unload"))
                                        }
                                    }
                                }
                                loadedSdModelId?.let { sid ->
                                    val name = models.find { it.id == sid }?.name ?: sid
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconLabelRow(
                                            icon = Icons.Default.Palette,
                                            text = tr("В ОЗУ (SD.cpp): $name", "In RAM (SD.cpp): $name"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            textColor = MaterialTheme.colorScheme.primary,
                                            textStyle = MaterialTheme.typography.labelSmall,
                                            iconSize = 14.dp,
                                            spacing = 6.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = onUnloadSd) {
                                            Text(tr("Выгрузить", "Unload"))
                                        }
                                    }
                                }
                                sdProgressText?.takeIf { it.isNotBlank() }?.let { prog ->
                                    Text(
                                        "SD.cpp: $prog",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CobaltSecondary
                                    )
                                }
                            }
                        }
                    }

                    if (!localModelTestResult.isNullOrBlank()) {
                        val isOkTest = localModelTestResult.startsWith("OK:", ignoreCase = true)
                        val cleanMessage = localModelTestResult
                            .removePrefix("OK:")
                            .removePrefix("ERROR:")
                            .trim()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isOkTest) {
                                EmeraldPrimary.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isOkTest) Icons.Default.CheckCircleOutline else Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (isOkTest) EmeraldPrimary else MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    cleanMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isOkTest) {
                                        EmeraldPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = onClearTestResult, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = tr("Скрыть", "Dismiss"), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Search + Filter Chips + Custom GGUF Import
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(tr("Поиск по каталогу (Qwen, Llama, SD 1.5...)", "Search catalog (Qwen, Llama, SD 1.5...)")) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = tr("Очистить", "Clear"))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("model_catalog_search_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        Triple("all", tr("Все (${models.size})", "All (${models.size})"), null),
                        Triple("text", tr("Текст (llama.cpp)", "Text (llama.cpp)"), Icons.Default.Memory),
                        Triple("art", tr("Фото (SD.cpp)", "Art (SD.cpp)"), Icons.Default.Palette),
                        Triple("installed", tr("Установлено ($installedCount)", "Installed ($installedCount)"), Icons.Default.CheckCircleOutline)
                    ).forEach { (key, label, icon) ->
                        FilterChip(
                            selected = filterTab == key,
                            onClick = { filterTab = key },
                            leadingIcon = icon?.let {
                                { Icon(it, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            },
                            label = { Text(label) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showCustomCategoryDialog = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import_custom_gguf_btn")
                ) {
                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Добавить свой файл GGUF / Safetensors с устройства", "Import GGUF / Safetensors file from device"))
                }
            }
        }

        if (textModels.isNotEmpty()) {
            item {
                IconLabelRow(
                    icon = Icons.Default.Memory,
                    text = tr("Текстовые LLM модели (llama.cpp / GGUF)", "Text LLM Models (llama.cpp / GGUF)"),
                    textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(textModels, key = { it.id }) { model ->
                LocalModelCard(
                    model = model,
                    downloadState = downloadStates[model.id],
                    deviceInfo = deviceInfo,
                    isTesting = testingLocalModelId == model.id,
                    isLoadedInRam = loadedLlamaModelId == model.id,
                    onDownloadOrResume = { onStartOrResumeDownload(model.id) },
                    onPause = { onPauseDownload(model.id) },
                    onImportFile = {
                        importTargetId = model.id
                        filePickerLauncher.launch(arrayOf("*/*"))
                    },
                    onActivate = { onActivateModel(model.id) },
                    onDeactivate = { onDeactivateCategory(model.category) },
                    onTest = { onTestModel(model.id) },
                    onDelete = { pendingDelete = model }
                )
            }
        }

        if (artModels.isNotEmpty()) {
            item {
                IconLabelRow(
                    icon = Icons.Default.Palette,
                    text = tr("Локальная генерация изображений (stable-diffusion.cpp / GGUF)", "Local Image Generation (stable-diffusion.cpp / GGUF)"),
                    textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            items(artModels, key = { it.id }) { model ->
                LocalModelCard(
                    model = model,
                    downloadState = downloadStates[model.id],
                    deviceInfo = deviceInfo,
                    isTesting = testingLocalModelId == model.id,
                    isLoadedInRam = loadedSdModelId == model.id,
                    onDownloadOrResume = { onStartOrResumeDownload(model.id) },
                    onPause = { onPauseDownload(model.id) },
                    onImportFile = {
                        importTargetId = model.id
                        filePickerLauncher.launch(arrayOf("*/*"))
                    },
                    onActivate = { onActivateModel(model.id) },
                    onDeactivate = { onDeactivateCategory(model.category) },
                    onTest = { onTestModel(model.id) },
                    onDelete = { pendingDelete = model }
                )
            }
        }

        if (textModels.isEmpty() && artModels.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        tr("Модели по выбранному фильтру не найдены.", "No models match this filter."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    if (showCustomCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showCustomCategoryDialog = false },
            title = { Text(tr("Добавить локальный файл модели", "Import Local Model File")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr(
                            "Выберите назначение файла (.gguf или .safetensors). При импорте автоматически рассчитывается SHA-256.",
                            "Select file purpose (.gguf or .safetensors). SHA-256 is verified automatically on import."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = {
                            showCustomCategoryDialog = false
                            customImportCategory = "text"
                            customFilePickerLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Текстовая LLM (llama.cpp)", "Text LLM (llama.cpp)"))
                    }
                    FilledTonalButton(
                        onClick = {
                            showCustomCategoryDialog = false
                            customImportCategory = "art"
                            customFilePickerLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Генерация фото (stable-diffusion.cpp)", "Image Generation (stable-diffusion.cpp)"))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showCustomCategoryDialog = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }

    pendingDelete?.let { target ->
        ConfirmDeleteDialog(
            title = tr("Удалить файлы модели?", "Delete model files?"),
            message = tr(
                "Удалить «${target.name}» с устройства? Вы сможете скачать её из каталога Hugging Face или импортировать заново в любой момент.",
                "Delete \"${target.name}\" from device? You can re-download from Hugging Face or re-import anytime."
            ),
            onConfirm = {
                onDeleteModel(target.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
private fun LocalModelCard(
    model: LocalModelEntity,
    downloadState: DownloadProgressState?,
    deviceInfo: DeviceHardwareInfo,
    isTesting: Boolean,
    isLoadedInRam: Boolean,
    onDownloadOrResume: () -> Unit,
    onPause: () -> Unit,
    onImportFile: () -> Unit,
    onActivate: () -> Unit,
    onDeactivate: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val compat = remember(model.id, model.status, deviceInfo) {
        DeviceCompatibilityManager.evaluate(model, deviceInfo)
    }
    val isDownloading = downloadState?.isDownloading == true || model.status == "downloading"
    val downloadedBytes = downloadState?.downloadedBytes ?: model.downloadedBytes
    val totalBytes = (downloadState?.totalBytes ?: model.sizeBytes).coerceAtLeast(1L)

    val statusText = when {
        isLoadedInRam -> tr("В ОЗУ • Активна", "In RAM • Active")
        model.isActive && model.status == "installed" -> tr("Активна", "Active")
        model.status == "installed" -> tr("Установлена", "Installed")
        isDownloading -> tr("Загрузка...", "Downloading...")
        model.status == "paused" -> tr("На паузе", "Paused")
        model.status == "error" -> tr("Ошибка", "Error")
        else -> tr("В каталоге", "Catalog")
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            if (model.isActive) 1.5.dp else 1.dp,
            if (model.isActive) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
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
                    Text(
                        model.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${formatModelSize(model.sizeBytes, lang)} • " +
                            tr("от ${"%.1f".format(model.minRamGb)} ГБ ОЗУ", "min ${"%.1f".format(model.minRamGb)} GB RAM") +
                            " • ${model.quantization} • ${model.format.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CobaltSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (model.isActive) EmeraldPrimary.copy(alpha = 0.2f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (model.isActive) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (model.repoId.isNotBlank()) {
                IconLabelRow(
                    icon = Icons.Default.CloudDownload,
                    text = model.repoId,
                    tint = MaterialTheme.colorScheme.primary,
                    textColor = MaterialTheme.colorScheme.primary,
                    textStyle = MaterialTheme.typography.labelSmall,
                    iconSize = 13.dp,
                    spacing = 4.dp
                )
            }

            Text(
                model.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val tags = remember(model.tagsCsv) {
                model.tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            }
            if (tags.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    tags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            val compatColor = when (compat.level) {
                "ok" -> EmeraldPrimary
                "warn" -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.error
            }
            Text(
                compat.reason,
                style = MaterialTheme.typography.labelSmall,
                color = compatColor
            )

            if (isDownloading || model.status == "paused") {
                val fraction = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                    val speedStr = (downloadState?.speedBytesPerSec ?: 0L).let {
                        if (it > 0L) " • ${formatModelSize(it, lang)}${tr("/с", "/s")}" else ""
                    }
                    Text(
                        "${formatModelSize(downloadedBytes, lang)} / ${formatModelSize(totalBytes, lang)} (${(fraction * 100).toInt()}%)$speedStr",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (model.status == "installed" && model.actualSha256.isNotBlank()) {
                Text(
                    tr("SHA-256: ${model.actualSha256.take(16)}… (проверено)", "SHA-256: ${model.actualSha256.take(16)}… (verified)"),
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldPrimary
                )
            } else if (model.expectedSha256.isNotBlank()) {
                Text(
                    tr("SHA-256 (каталог): ${model.expectedSha256.take(16)}…", "SHA-256 (catalog): ${model.expectedSha256.take(16)}…"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            model.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isDownloading -> {
                        OutlinedButton(
                            onClick = onPause,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("Пауза", "Pause"))
                        }
                    }

                    model.status == "installed" -> {
                        if (model.isActive) {
                            OutlinedButton(
                                onClick = onDeactivate,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text(tr("Отключить", "Deactivate"))
                            }
                        } else {
                            Button(
                                onClick = onActivate,
                                enabled = compat.canRun,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    .testTag("activate_model_${model.id}")
                            ) {
                                Text(tr("Активировать", "Activate"))
                            }
                        }
                        FilledTonalButton(
                            onClick = onTest,
                            enabled = !isTesting && compat.canRun,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                .testTag("test_model_${model.id}")
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text(tr("Проверить", "Test"))
                            }
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = tr("Удалить модель", "Delete model"), tint = MaterialTheme.colorScheme.error)
                        }
                    }

                    else -> {
                        Button(
                            onClick = onDownloadOrResume,
                            enabled = compat.canDownload,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                .testTag("download_model_${model.id}")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (model.status == "paused") tr("Продолжить", "Resume") else tr("Скачать", "Download"))
                        }
                        OutlinedButton(
                            onClick = onImportFile,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                .testTag("import_model_${model.id}")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("Файл", "File"))
                        }
                        if (model.downloadedBytes > 0L) {
                            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = tr("Удалить часть", "Delete partial"), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatModelSize(bytes: Long, lang: String = "ru"): String {
    if (bytes <= 0L) return if (lang == "en") "0 B" else "0 Б"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        "${"%.2f".format(mb / 1024.0)} ${if (lang == "en") "GB" else "ГБ"}"
    } else {
        "${mb.toInt().coerceAtLeast(1)} ${if (lang == "en") "MB" else "МБ"}"
    }
}
