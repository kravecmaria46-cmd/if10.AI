package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.ChatThemeEntity
import com.example.data.local.HomeCustomizationEntity
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

fun parseHexColorOrNull(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    val cleaned = hex.trim().removePrefix("#")
    return runCatching {
        when (cleaned.length) {
            6 -> Color(("FF$cleaned").toLong(16))
            8 -> Color(cleaned.toLong(16))
            else -> null
        }
    }.getOrNull()
}

private val BG_PRESETS = listOf(
    "#0B1016" to "Ночь",
    "#0F1112" to "Графит",
    "#0A1A14" to "Изумруд",
    "#180F24" to "Слива",
    "#1C1410" to "Эспрессо",
    "#111B2B" to "Кобальт",
    "#231118" to "Бордо",
    "#F3EFE6" to "Пергамент",
    "#EAF0F4" to "Лёд",
    "#FAF0F4" to "Сакура"
)

private val BUBBLE_PRESETS = listOf(
    "#173D2E" to "Изумруд",
    "#1D3557" to "Кобальт",
    "#332042" to "Аметист",
    "#23272A" to "Графит",
    "#3E2A12" to "Янтарь",
    "#421E2A" to "Вишня",
    "#EFE9DA" to "Крем",
    "#DCE8F2" to "Облако",
    "#FFFFFF" to "Белый"
)

private val TEXT_PRESETS = listOf(
    "#FFFFFF" to "Белый",
    "#DCEBE3" to "Мята",
    "#3FD196" to "Неон",
    "#7CB9FF" to "Небо",
    "#FFD27D" to "Золото",
    "#FF9EC7" to "Розовый",
    "#FF8A80" to "Коралл",
    "#1A1D1F" to "Уголь",
    "#102027" to "Чернила"
)

private val ACCENT_PRESETS = listOf(
    "#3FD196" to "Изумруд",
    "#4C8DFF" to "Кобальт",
    "#FFB74D" to "Янтарь",
    "#F06292" to "Роза",
    "#BA68C8" to "Фиалка",
    "#4DD0E1" to "Циан",
    "#FF7043" to "Закат",
    "#F5C451" to "Золото",
    "#AEEA00" to "Лайм"
)

@Composable
fun ColorSwatchPicker(
    title: String,
    selectedHex: String?,
    presets: List<Pair<String, String>>,
    onSelectHex: (String?) -> Unit
) {
    var showHexField by remember { mutableStateOf(false) }
    var hexInput by remember(selectedHex) { mutableStateOf(selectedHex ?: "") }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selectedHex != null) {
                    Text(
                        selectedHex,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = { showHexField = !showHexField },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(if (showHexField) tr("Скрыть HEX", "Hide HEX") else "#HEX", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(
                        width = if (selectedHex == null) 2.5.dp else 1.dp,
                        color = if (selectedHex == null) EmeraldPrimary else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
                    .clickable { onSelectHex(null) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = tr("По умолчанию", "Default"),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            presets.forEach { (hex, label) ->
                val color = parseHexColorOrNull(hex) ?: Color.Gray
                val isSelected = selectedHex.equals(hex, ignoreCase = true)
                val checkTint = if (color.luminance() > 0.5f) Color.Black else Color.White
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                        .clickable { onSelectHex(hex) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = label,
                            tint = checkTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (showHexField) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { hexInput = it },
                    placeholder = { Text("#RRGGBB") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = {
                        val parsed = parseHexColorOrNull(hexInput)
                        if (parsed != null) {
                            val normalized = "#" + hexInput.trim().removePrefix("#").uppercase()
                            onSelectHex(normalized)
                        }
                    }
                ) {
                    Text(tr("Ок", "OK"))
                }
            }
        }
    }
}

@Composable
fun ChatThemeCustomizationDialog(
    chatTitle: String,
    initialTheme: ChatThemeEntity?,
    onPickImageUri: suspend (Uri) -> String?,
    onSave: (ChatThemeEntity) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var chatBgHex by remember(initialTheme) { mutableStateOf(initialTheme?.chatBgHex) }
    var chatBgImage by remember(initialTheme) { mutableStateOf(initialTheme?.chatBgImage) }
    var overlayAlpha by remember(initialTheme) { mutableFloatStateOf(initialTheme?.bgOverlayAlpha ?: 0.45f) }
    var botBubbleHex by remember(initialTheme) { mutableStateOf(initialTheme?.botBubbleBgHex) }
    var botTextHex by remember(initialTheme) { mutableStateOf(initialTheme?.botTextHex) }
    var userBubbleHex by remember(initialTheme) { mutableStateOf(initialTheme?.userBubbleBgHex) }
    var userTextHex by remember(initialTheme) { mutableStateOf(initialTheme?.userTextHex) }
    var fontSizeSp by remember(initialTheme) { mutableFloatStateOf(initialTheme?.fontSizeSp ?: 15f) }

    val scope = rememberCoroutineScope()
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val path = onPickImageUri(uri)
                if (path != null) chatBgImage = path
            }
        }
    }

    val previewBg = parseHexColorOrNull(chatBgHex) ?: MaterialTheme.colorScheme.background
    val previewBotBg = parseHexColorOrNull(botBubbleHex) ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val previewBotText = parseHexColorOrNull(botTextHex) ?: MaterialTheme.colorScheme.onSurface
    val previewUserBg = parseHexColorOrNull(userBubbleHex) ?: CobaltContainer
    val previewUserText = parseHexColorOrNull(userTextHex) ?: MaterialTheme.colorScheme.onSurface

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Palette, contentDescription = null, tint = EmeraldPrimary)
                Text("${tr("Оформление", "Style")}: $chatTitle", maxLines = 1)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(116.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(previewBg)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    if (!chatBgImage.isNullOrBlank()) {
                        val model: Any = if (chatBgImage!!.startsWith("http")) chatBgImage!! else File(chatBgImage!!)
                        AsyncImage(
                            model = model,
                            contentDescription = tr("Фон чата", "Chat background"),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = overlayAlpha))
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = previewBotBg,
                            modifier = Modifier.align(Alignment.Start)
                        ) {
                            Text(
                                tr("Привет! Как твои дела?", "Hey! How are you doing?"),
                                color = previewBotText,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = previewUserBg,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                tr("Отлично, настраиваю стиль!", "Great, customizing my chat style!"),
                                color = previewUserText,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                ColorSwatchPicker(
                    title = tr("Фон этого чата (цвет)", "Chat background (color)"),
                    selectedHex = chatBgHex,
                    presets = BG_PRESETS,
                    onSelectHex = { chatBgHex = it }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_bg_pick_image_btn")
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (chatBgImage.isNullOrBlank()) tr("Картинка фона", "Wallpaper") else tr("Сменить фон", "Change wallpaper"))
                    }
                    if (!chatBgImage.isNullOrBlank()) {
                        OutlinedButton(onClick = { chatBgImage = null }) {
                            Icon(Icons.Default.Close, contentDescription = tr("Убрать картинку", "Remove image"), modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (!chatBgImage.isNullOrBlank()) {
                    Column {
                        Text(
                            tr("Затемнение фоновой картинки: ${(overlayAlpha * 100).toInt()}%", "Wallpaper dim: ${(overlayAlpha * 100).toInt()}%"),
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = overlayAlpha,
                            onValueChange = { overlayAlpha = it },
                            valueRange = 0f..0.85f
                        )
                    }
                }

                HorizontalDivider()

                ColorSwatchPicker(
                    title = tr("Фон сообщений собеседника", "Bot bubble background"),
                    selectedHex = botBubbleHex,
                    presets = BUBBLE_PRESETS,
                    onSelectHex = { botBubbleHex = it }
                )
                ColorSwatchPicker(
                    title = tr("Цвет букв собеседника", "Bot text color"),
                    selectedHex = botTextHex,
                    presets = TEXT_PRESETS,
                    onSelectHex = { botTextHex = it }
                )

                HorizontalDivider()

                ColorSwatchPicker(
                    title = tr("Фон ваших сообщений", "Your bubble background"),
                    selectedHex = userBubbleHex,
                    presets = BUBBLE_PRESETS,
                    onSelectHex = { userBubbleHex = it }
                )
                ColorSwatchPicker(
                    title = tr("Цвет ваших букв", "Your text color"),
                    selectedHex = userTextHex,
                    presets = TEXT_PRESETS,
                    onSelectHex = { userTextHex = it }
                )

                HorizontalDivider()

                Column {
                    Text(
                        tr("Размер текста в чате: ${fontSizeSp.toInt()} sp", "Chat text size: ${fontSizeSp.toInt()} sp"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Slider(
                        value = fontSizeSp,
                        onValueChange = { fontSizeSp = it },
                        valueRange = 12f..22f,
                        steps = 9
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ChatThemeEntity(
                            userId = initialTheme?.userId ?: 0L,
                            targetType = initialTheme?.targetType ?: "character",
                            targetId = initialTheme?.targetId ?: 0L,
                            chatBgHex = chatBgHex,
                            chatBgImage = chatBgImage,
                            bgOverlayAlpha = overlayAlpha,
                            botBubbleBgHex = botBubbleHex,
                            botTextHex = botTextHex,
                            userBubbleBgHex = userBubbleHex,
                            userTextHex = userTextHex,
                            fontSizeSp = fontSizeSp
                        )
                    )
                    onDismiss()
                },
                modifier = Modifier.testTag("save_chat_theme_btn")
            ) {
                Text(tr("Сохранить", "Save"))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    onReset()
                    onDismiss()
                }) {
                    Text(tr("Сбросить", "Reset"), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        }
    )
}

@Composable
fun HomeCustomizationDialog(
    current: HomeCustomizationEntity,
    onPickImageUri: suspend (Uri) -> String?,
    onSave: (HomeCustomizationEntity) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var heroTitle by remember(current) { mutableStateOf(current.heroTitle) }
    var heroSubtitle by remember(current) { mutableStateOf(current.heroSubtitle) }
    var heroBannerImage by remember(current) { mutableStateOf(current.heroBannerImage) }
    var pageBgHex by remember(current) { mutableStateOf(current.pageBgHex) }
    var pageBgImage by remember(current) { mutableStateOf(current.pageBgImage) }
    var pageOverlayAlpha by remember(current) { mutableFloatStateOf(current.pageOverlayAlpha) }
    var accentHex by remember(current) { mutableStateOf(current.accentHex) }
    var textHex by remember(current) { mutableStateOf(current.textHex) }
    var showLogo by remember(current) { mutableStateOf(current.showLogoInHero) }
    var showStats by remember(current) { mutableStateOf(current.showStats) }
    var showQuickActions by remember(current) { mutableStateOf(current.showQuickActions) }
    var showCharacters by remember(current) { mutableStateOf(current.showCharacters) }
    var showRecentChats by remember(current) { mutableStateOf(current.showRecentChats) }
    var charactersLayout by remember(current) { mutableStateOf(current.charactersLayout) }
    var fontScale by remember(current) { mutableFloatStateOf(current.fontScale) }

    val scope = rememberCoroutineScope()
    val bannerPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val path = onPickImageUri(uri)
                if (path != null) heroBannerImage = path
            }
        }
    }
    val pageBgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val path = onPickImageUri(uri)
                if (path != null) pageBgImage = path
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Palette, contentDescription = null, tint = EmeraldPrimary)
                Text(tr("Кастомизация главной", "Home Customization"))
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = heroTitle,
                    onValueChange = { heroTitle = it },
                    label = { Text(tr("Заголовок баннера", "Banner title")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("home_custom_title_input")
                )
                OutlinedTextField(
                    value = heroSubtitle,
                    onValueChange = { heroSubtitle = it },
                    label = { Text(tr("Подзаголовок", "Subtitle")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            bannerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (heroBannerImage.isNullOrBlank()) tr("Картинка баннера", "Banner image") else tr("Сменить баннер", "Change banner"))
                    }
                    if (!heroBannerImage.isNullOrBlank()) {
                        OutlinedButton(onClick = { heroBannerImage = null }) {
                            Icon(Icons.Default.Close, contentDescription = tr("Сбросить баннер", "Reset banner"), modifier = Modifier.size(16.dp))
                        }
                    }
                }

                HorizontalDivider()

                ColorSwatchPicker(
                    title = tr("Фон главной страницы (цвет)", "Home page background (color)"),
                    selectedHex = pageBgHex,
                    presets = BG_PRESETS,
                    onSelectHex = { pageBgHex = it }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pageBgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (pageBgImage.isNullOrBlank()) tr("Обои главной", "Home wallpaper") else tr("Сменить обои", "Change wallpaper"))
                    }
                    if (!pageBgImage.isNullOrBlank()) {
                        OutlinedButton(onClick = { pageBgImage = null }) {
                            Icon(Icons.Default.Close, contentDescription = tr("Убрать обои", "Remove wallpaper"), modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (!pageBgImage.isNullOrBlank()) {
                    Column {
                        Text(tr("Затемнение обоев: ${(pageOverlayAlpha * 100).toInt()}%", "Wallpaper dim: ${(pageOverlayAlpha * 100).toInt()}%"), style = MaterialTheme.typography.labelSmall)
                        Slider(value = pageOverlayAlpha, onValueChange = { pageOverlayAlpha = it }, valueRange = 0f..0.85f)
                    }
                }

                ColorSwatchPicker(
                    title = tr("Акцентный цвет", "Accent color"),
                    selectedHex = accentHex,
                    presets = ACCENT_PRESETS,
                    onSelectHex = { accentHex = it }
                )

                ColorSwatchPicker(
                    title = tr("Цвет букв на главной", "Home text color"),
                    selectedHex = textHex,
                    presets = TEXT_PRESETS,
                    onSelectHex = { textHex = it }
                )

                HorizontalDivider()

                Text(tr("Вид списка героев", "Characters layout"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = charactersLayout == "grid",
                        onClick = { charactersLayout = "grid" },
                        label = { Text(tr("Сетка 2×2", "2×2 Grid")) }
                    )
                    FilterChip(
                        selected = charactersLayout == "list",
                        onClick = { charactersLayout = "list" },
                        label = { Text(tr("Список", "List")) }
                    )
                }

                Text(tr("Блоки на главной", "Home sections"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                ToggleRow(tr("Показывать логотип IF10 в шапке", "Show IF10 logo in header"), showLogo) { showLogo = it }
                ToggleRow(tr("Счётчики статистики", "Stats counters"), showStats) { showStats = it }
                ToggleRow(tr("Быстрые разделы", "Quick sections"), showQuickActions) { showQuickActions = it }
                ToggleRow(tr("Твои герои", "Your characters"), showCharacters) { showCharacters = it }
                ToggleRow(tr("Недавние чаты", "Recent chats"), showRecentChats) { showRecentChats = it }

                HorizontalDivider()

                Column {
                    Text(
                        tr("Масштаб текста на главной: ${(fontScale * 100).toInt()}%", "Home text scale: ${(fontScale * 100).toInt()}%"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Slider(
                        value = fontScale,
                        onValueChange = { fontScale = it },
                        valueRange = 0.85f..1.35f
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        current.copy(
                            heroTitle = heroTitle.trim().ifBlank { "IF10" },
                            heroSubtitle = heroSubtitle.trim().ifBlank { "IF10.ai" },
                            heroBannerImage = heroBannerImage,
                            pageBgHex = pageBgHex,
                            pageBgImage = pageBgImage,
                            pageOverlayAlpha = pageOverlayAlpha,
                            accentHex = accentHex,
                            textHex = textHex,
                            showLogoInHero = showLogo,
                            showStats = showStats,
                            showQuickActions = showQuickActions,
                            showCharacters = showCharacters,
                            showRecentChats = showRecentChats,
                            charactersLayout = charactersLayout,
                            fontScale = fontScale
                        )
                    )
                    onDismiss()
                },
                modifier = Modifier.testTag("save_home_custom_btn")
            ) {
                Text(tr("Сохранить", "Save"))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    onReset()
                    onDismiss()
                }) {
                    Text(tr("Сбросить", "Reset"), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        }
    )
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun GlobalThemeCustomizationDialog(
    config: AppThemeConfig,
    onApplyPreset: (String) -> Unit,
    onUpdateConfig: (AppThemeConfig) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var showCustomHex by remember { mutableStateOf(false) }
    var primaryHexInput by remember(config.primaryColorHex) { mutableStateOf(config.primaryColorHex) }
    var secondaryHexInput by remember(config.secondaryColorHex) { mutableStateOf(config.secondaryColorHex) }
    var bgHexInput by remember(config.backgroundColorHex) { mutableStateOf(config.backgroundColorHex) }

    val iconStyles = listOf(
        "tinted" to tr("Подложка", "Tinted"),
        "solid" to tr("Заливка", "Solid"),
        "gradient" to tr("Градиент", "Gradient"),
        "outline" to tr("Контур", "Outline"),
        "none" to tr("Без фона", "None")
    )

    val iconShapes = listOf(
        "rounded" to tr("Скруглённый", "Rounded"),
        "circle" to tr("Круг", "Circle"),
        "squircle" to tr("Сквиркл", "Squircle")
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            IconLabelRow(
                icon = Icons.Default.Palette,
                text = tr("Оформление всех вкладок", "All-Tabs Theme & Icons"),
                textStyle = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    tr(
                        "Выбранная палитра и стиль иконок применяются сразу во всех вкладках приложения.",
                        "Selected palette and icon background style apply across every tab in the app."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    tr("Готовые темы (${THEME_PRESETS.size}):", "Theme presets (${THEME_PRESETS.size}):"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                THEME_PRESETS.chunked(2).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            val isSelected = config.presetId == preset.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    if (isSelected) 2.dp else 1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onApplyPreset(preset.id) }
                                    .testTag("theme_preset_${preset.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            Icons.Default.Palette,
                                            contentDescription = null,
                                            tint = parseHexColorOrNull(preset.primaryHex) ?: MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        if (isSelected) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = tr("Выбрано", "Selected"),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        preset.localizedTitle(lang),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        val pCol = parseHexColorOrNull(preset.primaryHex) ?: EmeraldPrimary
                                        val sCol = parseHexColorOrNull(preset.secondaryHex) ?: CobaltSecondary
                                        val bCol = parseHexColorOrNull(preset.bgHex) ?: Color.Black
                                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(pCol))
                                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(sCol))
                                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(bCol).border(0.5.dp, Color.Gray, CircleShape))
                                    }
                                }
                            }
                        }
                        if (rowPresets.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Icon Background & Style Editor
                Text(
                    tr("Фон и стиль иконок", "Icon Background & Style"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ThemedIconBox(icon = Icons.Default.AutoAwesome, size = 44.dp)
                        ThemedIconBox(icon = Icons.Default.Hub, size = 44.dp)
                        ThemedIconBox(icon = Icons.Default.Palette, size = 44.dp)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    iconStyles.forEach { (styleId, label) ->
                        FilterChip(
                            selected = config.iconBgStyle == styleId,
                            onClick = { onUpdateConfig(config.copy(iconBgStyle = styleId)) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("icon_style_$styleId")
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    iconShapes.forEach { (shapeId, label) ->
                        FilterChip(
                            selected = config.iconCornerShape == shapeId,
                            onClick = { onUpdateConfig(config.copy(iconCornerShape = shapeId)) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("icon_shape_$shapeId")
                        )
                    }
                }

                ColorSwatchPicker(
                    title = tr("Цвет фона иконок", "Icon background color"),
                    selectedHex = config.iconBgColorHex.takeIf { it.isNotBlank() },
                    presets = ACCENT_PRESETS,
                    onSelectHex = { hex ->
                        onUpdateConfig(config.copy(iconBgColorHex = hex.orEmpty()))
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCustomHex = !showCustomHex }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(tr("Своя палитра (HEX-коды)", "Custom Palette (HEX)"), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                        }
                        Text(if (showCustomHex) "▲" else "▼", style = MaterialTheme.typography.labelSmall)
                    }
                }

                if (showCustomHex) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val primParsed = parseHexColorOrNull(primaryHexInput) ?: MaterialTheme.colorScheme.primary
                            Box(modifier = Modifier.size(24.dp).clip(CircleShape).background(primParsed).border(1.dp, Color.Gray, CircleShape))
                            OutlinedTextField(
                                value = primaryHexInput,
                                onValueChange = { primaryHexInput = it },
                                label = { Text(tr("Основной цвет (Primary)", "Primary Color")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val secParsed = parseHexColorOrNull(secondaryHexInput) ?: MaterialTheme.colorScheme.secondary
                            Box(modifier = Modifier.size(24.dp).clip(CircleShape).background(secParsed).border(1.dp, Color.Gray, CircleShape))
                            OutlinedTextField(
                                value = secondaryHexInput,
                                onValueChange = { secondaryHexInput = it },
                                label = { Text(tr("Вторичный цвет (Secondary)", "Secondary Color")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val bgParsed = parseHexColorOrNull(bgHexInput) ?: MaterialTheme.colorScheme.background
                            Box(modifier = Modifier.size(24.dp).clip(CircleShape).background(bgParsed).border(1.dp, Color.Gray, CircleShape))
                            OutlinedTextField(
                                value = bgHexInput,
                                onValueChange = { bgHexInput = it },
                                label = { Text(tr("Фон всех вкладок (Background)", "Background Color")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Button(
                            onClick = {
                                val newCfg = config.copy(
                                    presetId = "custom",
                                    primaryColorHex = primaryHexInput.trim().let { if (!it.startsWith("#")) "#$it" else it },
                                    secondaryColorHex = secondaryHexInput.trim().let { if (!it.startsWith("#")) "#$it" else it },
                                    backgroundColorHex = bgHexInput.trim().let { if (!it.startsWith("#")) "#$it" else it }
                                )
                                onUpdateConfig(newCfg)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("Применить свои цвета", "Apply Custom Colors"))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(tr("Готово", "Done"))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onReset()
            }) {
                Text(tr("Сбросить", "Reset"), color = MaterialTheme.colorScheme.error)
            }
        }
    )
}
