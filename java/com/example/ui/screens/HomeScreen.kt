package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ai.If10AssistantGuide
import com.example.data.local.CharacterEntity
import com.example.data.local.HomeCustomizationEntity
import com.example.ui.ChatSessionSummary
import com.example.ui.components.*
import com.example.ui.i18n.tr
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary
import java.io.File

@Composable
fun HomeScreen(
    username: String,
    characters: List<CharacterEntity>,
    recentSessions: List<ChatSessionSummary>,
    worldsCount: Int,
    roomsCount: Int,
    loreCount: Int,
    isUsingSampleAi: Boolean,
    customization: HomeCustomizationEntity?,
    onPickImageUri: suspend (Uri) -> String?,
    onSaveCustomization: (HomeCustomizationEntity) -> Unit,
    onResetCustomization: () -> Unit,
    onOpenCharacterChat: (Long) -> Unit,
    onCreateCharacter: () -> Unit,
    onNavigateTo: (String) -> Unit
) {
    val activeCustom = customization ?: HomeCustomizationEntity(userId = 0L)
    var showCustomizeDialog by remember { mutableStateOf(false) }

    val orderedCharacters = remember(characters) {
        val guides = characters.filter { If10AssistantGuide.isSystemIf10Guide(it) }
        val others = characters.filterNot { If10AssistantGuide.isSystemIf10Guide(it) }
        guides + others
    }

    val pageBgColor = parseHexColorOrNull(activeCustom.pageBgHex) ?: MaterialTheme.colorScheme.background
    val accentColor = parseHexColorOrNull(activeCustom.accentHex) ?: EmeraldPrimary
    val customTextColor = parseHexColorOrNull(activeCustom.textHex) ?: MaterialTheme.colorScheme.onSurface
    val customSecondaryTextColor = parseHexColorOrNull(activeCustom.textHex)?.copy(alpha = 0.72f)
        ?: MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBgColor)
    ) {
        if (!activeCustom.pageBgImage.isNullOrBlank()) {
            val bgModel: Any = if (activeCustom.pageBgImage.startsWith("http")) {
                activeCustom.pageBgImage
            } else {
                File(activeCustom.pageBgImage)
            }
            AsyncImage(
                model = bgModel,
                contentDescription = tr("Фон главной страницы", "Home page background"),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = activeCustom.pageOverlayAlpha))
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(204.dp)
                        .clip(RoundedCornerShape(24.dp))
                ) {
                    if (!activeCustom.heroBannerImage.isNullOrBlank()) {
                        val bannerModel: Any = if (activeCustom.heroBannerImage.startsWith("http")) {
                            activeCustom.heroBannerImage
                        } else {
                            File(activeCustom.heroBannerImage)
                        }
                        AsyncImage(
                            model = bannerModel,
                            contentDescription = "IF10 Hero Banner",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Black.copy(alpha = 0.25f),
                                            Color(0xFF050908).copy(alpha = 0.88f)
                                        )
                                    )
                                )
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(0xFF081612),
                                            accentColor.copy(alpha = 0.32f),
                                            CobaltSecondary.copy(alpha = 0.28f),
                                            Color(0xFF0B1018)
                                        )
                                    )
                                )
                                .border(
                                    1.dp,
                                    accentColor.copy(alpha = 0.30f),
                                    RoundedCornerShape(24.dp)
                                )
                        )
                    }

                    FilledTonalButton(
                        onClick = { showCustomizeDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .heightIn(min = 36.dp)
                            .testTag("customize_home_btn")
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Настроить", "Customize"), style = MaterialTheme.typography.labelMedium)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (activeCustom.showLogoInHero) {
                            Image(
                                painter = painterResource(id = R.drawable.img_if10_logo),
                                contentDescription = "IF10.ai",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, accentColor.copy(alpha = 0.6f), CircleShape)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            val titleStyle = MaterialTheme.typography.headlineLarge
                            val subtitleText = if (activeCustom.heroSubtitle == "Твоя персональная ролевая студия") {
                                tr("Твоя персональная ролевая студия", "Your personal roleplay studio")
                            } else {
                                activeCustom.heroSubtitle
                            }
                            Text(
                                text = activeCustom.heroTitle.ifBlank { "IF10" },
                                style = titleStyle.copy(
                                    fontSize = titleStyle.fontSize * activeCustom.fontScale,
                                    brush = Brush.linearGradient(listOf(accentColor, CobaltSecondary))
                                ),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$username • $subtitleText",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = MaterialTheme.typography.titleSmall.fontSize * activeCustom.fontScale
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr("Локальная база данных активна", "Local database active"),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = MaterialTheme.typography.bodySmall.fontSize * activeCustom.fontScale
                                ),
                                fontStyle = FontStyle.Italic,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }
                }
            }

            if (activeCustom.showStats) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatChipCard(tr("Персонажи", "Characters"), orderedCharacters.size.toString(), accentColor, customSecondaryTextColor, Modifier.weight(1f)) {
                            onNavigateTo("characters")
                        }
                        StatChipCard(tr("Миры", "Worlds"), worldsCount.toString(), accentColor, customSecondaryTextColor, Modifier.weight(1f)) {
                            onNavigateTo("worlds")
                        }
                        StatChipCard(tr("Комнаты", "Rooms"), roomsCount.toString(), accentColor, customSecondaryTextColor, Modifier.weight(1f)) {
                            onNavigateTo("rooms")
                        }
                        StatChipCard(tr("Лор", "Lore"), loreCount.toString(), accentColor, customSecondaryTextColor, Modifier.weight(1f)) {
                            onNavigateTo("lore")
                        }
                    }
                }
            }

            if (activeCustom.showQuickActions) {
                item {
                    Text(
                        text = tr("Быстрые разделы", "Quick Actions"),
                        style = MaterialTheme.typography.titleLarge,
                        color = customTextColor
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickActionTile(tr("Чаты", "Chats"), Icons.AutoMirrored.Filled.Chat, accentColor, customTextColor, Modifier.weight(1f)) {
                                onNavigateTo("chats")
                            }
                            QuickActionTile(tr("Персоны", "Personas"), Icons.Default.Face, accentColor, customTextColor, Modifier.weight(1f)) {
                                onNavigateTo("personas")
                            }
                            QuickActionTile(tr("Память", "Memory"), Icons.Default.Psychology, accentColor, customTextColor, Modifier.weight(1f)) {
                                onNavigateTo("memory")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickActionTile(tr("Миры", "Worlds"), Icons.Default.Public, accentColor, customTextColor, Modifier.weight(1f)) {
                                onNavigateTo("worlds")
                            }
                            QuickActionTile(tr("Лорбук", "Lorebook"), Icons.Default.AutoStories, accentColor, customTextColor, Modifier.weight(1f)) {
                                onNavigateTo("lore")
                            }
                            QuickActionTile(tr("ИИ-Роутер", "AI Router"), Icons.Default.Hub, accentColor, customTextColor, Modifier.weight(1f)) {
                                onNavigateTo("ai_router")
                            }
                        }
                    }
                }
            }

            if (activeCustom.showRecentChats && recentSessions.isNotEmpty()) {
                item {
                    Text(
                        text = tr("Недавние чаты", "Recent Chats"),
                        style = MaterialTheme.typography.titleLarge,
                        color = customTextColor
                    )
                }
                items(recentSessions.take(3), key = { "recent_${it.character.id}" }) { session ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenCharacterChat(session.character.id) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PortalAvatar(
                                session.character.avatar,
                                if (If10AssistantGuide.isSystemIf10Guide(session.character)) "⌘" else "✦",
                                size = 44.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(session.character.name, style = MaterialTheme.typography.titleMedium, color = customTextColor)
                                Text(
                                    "«${session.lastMessage}»",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = customSecondaryTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                "${session.messageCount}",
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor
                            )
                        }
                    }
                }
            }

            if (activeCustom.showCharacters) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr("Твои герои", "Your Characters"), style = MaterialTheme.typography.titleLarge, color = customTextColor)
                        TextButton(onClick = onCreateCharacter, modifier = Modifier.testTag("home_create_character_btn")) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = accentColor)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("Создать", "Create"), color = accentColor)
                        }
                    }
                }

                if (orderedCharacters.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.Face,
                            title = tr("Пока нет персонажей", "No characters yet"),
                            subtitle = tr(
                                "Создай первого героя вручную или сгенерируй заготовку в один клик.",
                                "Create your first character manually or generate a draft in one tap."
                            ),
                            actionLabel = tr("Создать персонажа", "Create Character"),
                            onAction = onCreateCharacter
                        )
                    }
                } else if (activeCustom.charactersLayout == "list") {
                    items(orderedCharacters.take(8), key = { "home_list_${it.id}" }) { char ->
                        val isGuide = If10AssistantGuide.isSystemIf10Guide(char)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenCharacterChat(char.id) }
                                .testTag("home_character_card_${char.id}"),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isGuide) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (isGuide && char.avatar.isNullOrBlank()) {
                                    ThemedIconBox(
                                        icon = Icons.Default.SupportAgent,
                                        size = 48.dp,
                                        iconSize = 24.dp,
                                        contentDescription = char.name
                                    )
                                } else {
                                    PortalAvatar(char.avatar, "✦", size = 48.dp)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            char.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = customTextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isGuide) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                            ) {
                                                Text(
                                                    tr("Гид", "Guide"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        char.role ?: tr("Без роли", "No role"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = customSecondaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = tr("Открыть чат", "Open chat"), tint = accentColor)
                            }
                        }
                    }
                } else {
                    val rows = orderedCharacters.take(6).chunked(2)
                    items(rows.size) { rowIdx ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rows[rowIdx].forEach { char ->
                                val isGuide = If10AssistantGuide.isSystemIf10Guide(char)
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onOpenCharacterChat(char.id) }
                                        .testTag("home_character_card_${char.id}"),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (isGuide) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (isGuide && char.avatar.isNullOrBlank()) {
                                            ThemedIconBox(
                                                icon = Icons.Default.SupportAgent,
                                                size = 56.dp,
                                                iconSize = 28.dp,
                                                contentDescription = char.name
                                            )
                                        } else {
                                            PortalAvatar(char.avatar, "✦", size = 56.dp)
                                        }
                                        Text(
                                            text = char.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = customTextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isGuide) tr("Системный гид IF 10", "IF 10 System Guide") else (char.role ?: tr("Без роли", "No role")),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isGuide) MaterialTheme.colorScheme.primary else customSecondaryTextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (rows[rowIdx].size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomizeDialog) {
        HomeCustomizationDialog(
            current = activeCustom,
            onPickImageUri = onPickImageUri,
            onSave = onSaveCustomization,
            onReset = onResetCustomization,
            onDismiss = { showCustomizeDialog = false }
        )
    }
}

@Composable
private fun StatChipCard(
    label: String,
    value: String,
    accentColor: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 78.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            ThemedIconBox(
                icon = icon,
                size = 38.dp,
                iconSize = 20.dp,
                tintOverride = accentColor,
                contentDescription = title
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = textColor, maxLines = 1)
        }
    }
}

