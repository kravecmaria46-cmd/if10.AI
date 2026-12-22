package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.ArtGenerationEntity
import com.example.data.local.CharacterEntity
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.DropdownPicker
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ThemedIconBox
import com.example.ui.components.formatTimestamp
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.i18n.trFor
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary
import java.io.File

@Composable
fun ArtGalleryScreen(
    arts: List<ArtGenerationEntity>,
    characters: List<CharacterEntity>,
    onDeleteArt: (Long) -> Unit,
    onExportArt: (ArtGenerationEntity, (ArtGenerationEntity) -> Unit) -> Unit,
    onCopyArtToUri: (ArtGenerationEntity, Uri) -> Unit,
    onGetShareUri: (String) -> Uri?
) {
    val context = LocalContext.current
    var statusFilter by remember { mutableStateOf("all") } // "all", "success", "error"
    var characterFilterId by remember { mutableStateOf<Long?>(null) }
    var newestFirst by remember { mutableStateOf(true) }
    var selectedArt by remember { mutableStateOf<ArtGenerationEntity?>(null) }
    var pendingDeleteArt by remember { mutableStateOf<ArtGenerationEntity?>(null) }
    var pendingSafExportArt by remember { mutableStateOf<ArtGenerationEntity?>(null) }

    val safCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val art = pendingSafExportArt
        pendingSafExportArt = null
        if (uri != null && art != null) {
            onCopyArtToUri(art, uri)
        }
    }

    val filteredArts = remember(arts, statusFilter, characterFilterId, newestFirst) {
        arts.filter { art ->
            val okStatus = when (statusFilter) {
                "success" -> art.status == "success"
                "error" -> art.status != "success"
                else -> true
            }
            val okChar = characterFilterId == null || art.characterId == characterFilterId
            okStatus && okChar
        }.let { list ->
            if (newestFirst) list.sortedByDescending { it.createdAt }
            else list.sortedBy { it.createdAt }
        }
    }

    val lang = LocalAppLanguage.current
    val charOptions = remember(characters, lang) {
        listOf<Pair<Long?, String>>(null to trFor(lang, "Все персонажи", "All characters")) + characters.map { it.id to it.name }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("Галерея артов", "Art Gallery"), style = MaterialTheme.typography.headlineMedium)
                    Text(
                        tr("Создано иллюстраций: ${arts.count { it.status == "success" }}", "Generated artworks: ${arts.count { it.status == "success" }}"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = { newestFirst = !newestFirst },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (newestFirst) tr("Новые", "Newest") else tr("Старые", "Oldest"))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = statusFilter == "all",
                    onClick = { statusFilter = "all" },
                    label = { Text(tr("Все (${arts.size})", "All (${arts.size})")) }
                )
                FilterChip(
                    selected = statusFilter == "success",
                    onClick = { statusFilter = "success" },
                    label = { Text(tr("Готовые (${arts.count { it.status == "success" }})", "Ready (${arts.count { it.status == "success" }})")) }
                )
                FilterChip(
                    selected = statusFilter == "error",
                    onClick = { statusFilter = "error" },
                    label = { Text(tr("Ошибки (${arts.count { it.status != "success" }})", "Errors (${arts.count { it.status != "success" }})")) }
                )
            }

            if (characters.isNotEmpty()) {
                DropdownPicker(
                    label = tr("Персонаж", "Character"),
                    selectedLabel = charOptions.find { it.first == characterFilterId }?.second ?: tr("Все персонажи", "All characters"),
                    options = charOptions,
                    onSelected = { characterFilterId = it }
                )
            }
        }

        if (filteredArts.isEmpty()) {
            Box(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.Default.Palette,
                    title = tr("Артов пока нет", "No artwork yet"),
                    subtitle = tr(
                        "Откройте любой чат или комнату и нажмите «Арт» вручную — генерация запускается только по вашему запросу.",
                        "Open any chat or room and tap \"Art\" manually — generation only runs when you request it."
                    )
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredArts, key = { it.id }) { art ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (art.status == "success") MaterialTheme.colorScheme.outlineVariant
                            else MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedArt = art }
                            .testTag("art_item_${art.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (art.status == "success" && art.imagePath.isNotBlank()) {
                                AsyncImage(
                                    model = File(art.imagePath),
                                    contentDescription = tr("Арт: ${art.characterName}", "Art: ${art.characterName}"),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(100.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        art.errorMessage ?: tr("Ошибка генерации", "Generation error"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        art.characterName.ifBlank { tr("Персонаж", "Character") },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${engineModeLabel(art.engineMode)} • ${art.styleVersion} • ${formatTimestamp(art.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CobaltSecondary
                                    )
                                }
                                IconButton(onClick = { pendingDeleteArt = art }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = tr("Удалить арт", "Delete artwork"),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            if (art.scenePrompt.isNotBlank()) {
                                Text(
                                    art.scenePrompt,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedArt?.let { art ->
        AlertDialog(
            onDismissRequest = { selectedArt = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ThemedIconBox(icon = Icons.Default.Palette, size = 34.dp, iconSize = 18.dp)
                    Text(art.characterName.ifBlank { tr("Арт", "Artwork") }, style = MaterialTheme.typography.titleLarge)
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (art.status == "success" && art.imagePath.isNotBlank()) {
                        AsyncImage(
                            model = File(art.imagePath),
                            contentDescription = tr("Просмотр арта", "Artwork preview"),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 320.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        )
                    }
                    Text(
                        tr("Движок: ", "Engine: ") + "${engineModeLabel(art.engineMode)} (${art.providerName} / ${art.modelName})",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary
                    )
                    Text(
                        tr("Стиль: ", "Style: ") + "${art.styleVersion} • ${formatTimestamp(art.createdAt, "dd.MM.yyyy HH:mm")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CobaltSecondary
                    )
                    if (art.scenePrompt.isNotBlank()) {
                        Text(tr("Сцена:", "Scene:"), style = MaterialTheme.typography.labelMedium)
                        Text(art.scenePrompt, style = MaterialTheme.typography.bodySmall)
                    }
                    if (art.extraPrompt.isNotBlank()) {
                        Text(tr("Пожелания:", "Notes:"), style = MaterialTheme.typography.labelMedium)
                        Text(art.extraPrompt, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!art.errorMessage.isNullOrBlank()) {
                        Text(tr("Ошибка: ${art.errorMessage}", "Error: ${art.errorMessage}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }

                    if (art.status == "success" && art.imagePath.isNotBlank()) {
                        val shareChooserTitle = tr("Поделиться артом", "Share artwork")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    onExportArt(art) { fallbackArt ->
                                        pendingSafExportArt = fallbackArt
                                        safCreateLauncher.launch("IF10_Art_${fallbackArt.id}.png")
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("В галерею", "Save"))
                            }
                            OutlinedButton(
                                onClick = {
                                    val shareUri = onGetShareUri(art.imagePath)
                                    if (shareUri != null) {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "image/png"
                                            putExtra(Intent.EXTRA_STREAM, shareUri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(shareIntent, shareChooserTitle)
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Поделиться", "Share"))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedArt = null }) { Text(tr("Закрыть", "Close")) }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingDeleteArt = art
                    selectedArt = null
                }) {
                    Text(tr("Удалить", "Delete"), color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    pendingDeleteArt?.let { target ->
        ConfirmDeleteDialog(
            title = tr("Удалить арт?", "Delete artwork?"),
            message = tr(
                "Изображение и запись о генерации для «${target.characterName}» будут удалены.",
                "The image and generation record for \"${target.characterName}\" will be deleted."
            ),
            onConfirm = {
                onDeleteArt(target.id)
                pendingDeleteArt = null
            },
            onDismiss = { pendingDeleteArt = null }
        )
    }
}

private fun engineModeLabel(mode: String): String = when (mode) {
    "local_sd", "local_litert", "local_qnn" -> "Local SD.cpp"
    else -> "Cloud"
}
