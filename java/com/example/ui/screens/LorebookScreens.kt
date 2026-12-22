package com.example.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.components.*
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.i18n.trFor
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.WarmAmberTertiary

val LORE_TYPES = listOf(
    "world" to "Мир",
    "location" to "Локация",
    "character" to "Персонаж",
    "event" to "Событие",
    "item" to "Предмет",
    "faction" to "Фракция",
    "timeline" to "Хронология",
    "history" to "История",
    "magic" to "Магия",
    "religion" to "Религия",
    "secret" to "Секрет",
    "general" to "Общее"
)

val LORE_CATEGORIES = listOf(
    "history" to "История мира",
    "geography" to "География",
    "characters" to "Персонажи",
    "events" to "События",
    "magic" to "Магия и технологии",
    "factions" to "Фракции и организации",
    "religion" to "Религия и верования",
    "culture" to "Культура и обычаи",
    "bestiary" to "Бестиарий",
    "items" to "Артефакты и предметы",
    "timeline" to "Хронология",
    "secrets" to "Тайны и секреты",
    "general" to "Общее"
)

fun localizedLoreTypes(lang: String) = listOf(
    "world" to trFor(lang, "Мир", "World"),
    "location" to trFor(lang, "Локация", "Location"),
    "character" to trFor(lang, "Персонаж", "Character"),
    "event" to trFor(lang, "Событие", "Event"),
    "item" to trFor(lang, "Предмет", "Item"),
    "faction" to trFor(lang, "Фракция", "Faction"),
    "timeline" to trFor(lang, "Хронология", "Timeline"),
    "history" to trFor(lang, "История", "History"),
    "magic" to trFor(lang, "Магия", "Magic"),
    "religion" to trFor(lang, "Религия", "Religion"),
    "secret" to trFor(lang, "Секрет", "Secret"),
    "general" to trFor(lang, "Общее", "General")
)

fun localizedLoreCategories(lang: String) = listOf(
    "history" to trFor(lang, "История мира", "World History"),
    "geography" to trFor(lang, "География", "Geography"),
    "characters" to trFor(lang, "Персонажи", "Characters"),
    "events" to trFor(lang, "События", "Events"),
    "magic" to trFor(lang, "Магия и технологии", "Magic & Tech"),
    "factions" to trFor(lang, "Фракции и организации", "Factions & Orgs"),
    "religion" to trFor(lang, "Религия и верования", "Religion & Beliefs"),
    "culture" to trFor(lang, "Культура и обычаи", "Culture & Customs"),
    "bestiary" to trFor(lang, "Бестиарий", "Bestiary"),
    "items" to trFor(lang, "Артефакты и предметы", "Artifacts & Items"),
    "timeline" to trFor(lang, "Хронология", "Timeline"),
    "secrets" to trFor(lang, "Тайны и секреты", "Secrets & Mysteries"),
    "general" to trFor(lang, "Общее", "General")
)

@Composable
fun LorebookScreen(
    entries: List<LoreEntryEntity>,
    allLinks: List<LoreLinkEntity>,
    characters: List<CharacterEntity>,
    worlds: List<WorldEntity>,
    isGenerating: Boolean,
    onCreate: () -> Unit,
    onEdit: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAutoGenerateFromChat: (Long) -> Unit,
    onAddLink: (sourceId: Long, targetId: Long, linkType: String, note: String) -> Unit,
    onDeleteLink: (Long) -> Unit
) {
    val lang = LocalAppLanguage.current
    var searchQuery by remember { mutableStateOf("") }
    var viewingEntry by remember { mutableStateOf<LoreEntryEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<LoreEntryEntity?>(null) }
    var showAutoLoreDialog by remember { mutableStateOf(false) }

    val charMap = remember(characters) { characters.associateBy { it.id } }
    val worldMap = remember(worlds) { worlds.associateBy { it.id } }
    val entryMap = remember(entries) { entries.associateBy { it.id } }
    val catMap = remember(lang) { localizedLoreCategories(lang).toMap() }

    val orderedEntries = remember(entries, searchQuery) {
        if (searchQuery.isNotBlank()) {
            entries.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.content.contains(searchQuery, ignoreCase = true) ||
                    it.tagsCsv.contains(searchQuery, ignoreCase = true)
            }
        } else {
            val roots = entries.filter { it.parentId == null || entryMap[it.parentId] == null }
            val byParent = entries.groupBy { it.parentId }
            buildList {
                roots.forEach { root ->
                    add(root)
                    byParent[root.id].orEmpty().forEach { child -> add(child) }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tr("Лорбук", "Lorebook"), style = MaterialTheme.typography.headlineMedium)
                Text(tr("Энциклопедия миров (${orderedEntries.size})", "World encyclopedia (${orderedEntries.size})"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (characters.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { showAutoLoreDialog = true },
                        enabled = !isGenerating,
                        modifier = Modifier.testTag("auto_lore_btn")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("Авто", "Auto"))
                    }
                }
                Button(onClick = onCreate, modifier = Modifier.testTag("create_lore_btn")) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("Добавить", "Add"))
                }
            }
        }

        SearchBarField(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            placeholder = tr("Поиск по лорбуку...", "Search lorebook..."),
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (orderedEntries.isEmpty()) {
            Box(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.Default.AutoStories,
                    title = tr("Записей пока нет", "No lore entries yet"),
                    subtitle = tr(
                        "Сохраняйте историю миров, вложенные статьи и связи или сгенерируйте лор из диалога.",
                        "Save world history, nested articles, and links, or generate lore from a chat."
                    ),
                    actionLabel = tr("+ Добавить запись", "+ Add entry"),
                    onAction = onCreate
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(orderedEntries, key = { it.id }) { entry ->
                    val parentTitle = entry.parentId?.let { entryMap[it]?.title }
                    val isChild = parentTitle != null && searchQuery.isBlank()
                    val linkCount = allLinks.count { it.sourceLoreId == entry.id || it.targetLoreId == entry.id }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = if (isChild) 18.dp else 0.dp)
                            .clickable { viewingEntry = entry }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (parentTitle != null) {
                                Text(
                                    tr("↳ Вложено в: $parentTitle", "↳ Nested under: $parentTitle"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CobaltSecondary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    entry.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (entry.isSecret) {
                                    Icon(Icons.Default.Lock, contentDescription = tr("Секретно", "Secret"), tint = WarmAmberTertiary, modifier = Modifier.size(16.dp))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                                    repeat(entry.importance.coerceIn(1, 5)) {
                                        Icon(
                                            Icons.Default.Star,
                                            contentDescription = null,
                                            tint = WarmAmberTertiary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    catMap[entry.category] ?: entry.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (linkCount > 0) {
                                    IconLabelRow(
                                        icon = Icons.Default.Link,
                                        text = "$linkCount",
                                        tint = MaterialTheme.colorScheme.primary,
                                        textColor = MaterialTheme.colorScheme.primary,
                                        textStyle = MaterialTheme.typography.labelSmall,
                                        iconSize = 12.dp,
                                        spacing = 2.dp
                                    )
                                }
                            }
                            Text(
                                entry.content,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            val worldName = entry.worldId?.let { worldMap[it]?.name }
                            val charName = entry.characterId?.let { charMap[it]?.name }
                            val loc = entry.location?.takeIf { it.isNotBlank() }
                            if (worldName != null || charName != null || loc != null) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (worldName != null) {
                                        IconLabelRow(Icons.Default.Public, worldName, textStyle = MaterialTheme.typography.labelSmall, iconSize = 13.dp, spacing = 3.dp)
                                    }
                                    if (charName != null) {
                                        IconLabelRow(Icons.Default.Person, charName, textStyle = MaterialTheme.typography.labelSmall, iconSize = 13.dp, spacing = 3.dp)
                                    }
                                    if (loc != null) {
                                        IconLabelRow(Icons.Default.Place, loc, textStyle = MaterialTheme.typography.labelSmall, iconSize = 13.dp, spacing = 3.dp)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = { onEdit(entry.id) }) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(tr("Изменить", "Edit"))
                                }
                                TextButton(onClick = { pendingDelete = entry }) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(tr("Удалить", "Delete"), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAutoLoreDialog) {
        var selectedCharId by remember { mutableStateOf(characters.firstOrNull()?.id) }
        AlertDialog(
            onDismissRequest = { showAutoLoreDialog = false },
            title = { IconLabelRow(Icons.Default.AutoAwesome, tr("Авто-лор из чата", "Auto-lore from chat"), textStyle = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tr(
                            "ИИ проанализирует последние сообщения с выбранным персонажем и создаст запись в лорбук.",
                            "AI will analyze recent messages with the selected character and create a lore entry."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    DropdownPicker(
                        label = tr("Персонаж", "Character"),
                        selectedLabel = selectedCharId?.let { charMap[it]?.name } ?: "",
                        options = characters.map { it.id to it.name },
                        onSelected = { selectedCharId = it }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedCharId?.let(onAutoGenerateFromChat)
                        showAutoLoreDialog = false
                    },
                    enabled = selectedCharId != null
                ) {
                    Text(tr("Извлечь лор", "Extract lore"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAutoLoreDialog = false }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }

    viewingEntry?.let { entry ->
        val relatedLinks = allLinks.filter { it.sourceLoreId == entry.id || it.targetLoreId == entry.id }
        val otherEntries = entries.filter { it.id != entry.id }
        var showLinkAdder by remember(entry.id) { mutableStateOf(false) }
        var targetLinkId by remember(entry.id) { mutableStateOf(otherEntries.firstOrNull()?.id) }
        var linkType by remember(entry.id) { mutableStateOf("related") }
        var linkNote by remember(entry.id) { mutableStateOf("") }
        val linkTypeOptions = remember(lang) {
            listOf(
                "related" to trFor(lang, "Связано с", "Related to"),
                "cause" to trFor(lang, "Причина / следствие", "Cause / effect"),
                "location" to trFor(lang, "Находится в", "Located in"),
                "conflict" to trFor(lang, "Конфликт", "Conflict")
            )
        }

        AlertDialog(
            onDismissRequest = { viewingEntry = null },
            title = { Text(entry.title, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${catMap[entry.category] ?: entry.category} • " + tr("Важность ${entry.importance}/5", "Importance ${entry.importance}/5"),
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary
                    )
                    entry.parentId?.let { pid ->
                        entryMap[pid]?.let { p ->
                            Text(tr("↳ Родительская запись: ${p.title}", "↳ Parent entry: ${p.title}"), style = MaterialTheme.typography.labelSmall, color = CobaltSecondary)
                        }
                    }
                    if (!entry.timelineDate.isNullOrBlank()) {
                        IconLabelRow(Icons.Default.CalendarToday, entry.timelineDate, textStyle = MaterialTheme.typography.bodySmall, iconSize = 14.dp, spacing = 6.dp)
                    }
                    if (!entry.location.isNullOrBlank()) {
                        IconLabelRow(Icons.Default.Place, entry.location, textStyle = MaterialTheme.typography.bodySmall, iconSize = 14.dp, spacing = 6.dp)
                    }
                    HorizontalDivider()
                    Text(entry.content, style = MaterialTheme.typography.bodyMedium)
                    if (entry.tagsCsv.isNotBlank()) {
                        Text(tr("Теги: ${entry.tagsCsv}", "Tags: ${entry.tagsCsv}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconLabelRow(Icons.Default.Link, tr("Связи (${relatedLinks.size})", "Links (${relatedLinks.size})"), textStyle = MaterialTheme.typography.titleSmall, iconSize = 16.dp, spacing = 6.dp)
                        if (otherEntries.isNotEmpty()) {
                            TextButton(onClick = { showLinkAdder = !showLinkAdder }) {
                                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (showLinkAdder) tr("Скрыть", "Hide") else tr("Связать", "Link"))
                            }
                        }
                    }

                    if (showLinkAdder && otherEntries.isNotEmpty()) {
                        DropdownPicker(
                            label = tr("Связать с записью", "Link with entry"),
                            selectedLabel = targetLinkId?.let { entryMap[it]?.title } ?: "",
                            options = otherEntries.map { it.id to it.title },
                            onSelected = { targetLinkId = it }
                        )
                        DropdownPicker(
                            label = tr("Тип связи", "Link type"),
                            selectedLabel = linkTypeOptions.find { it.first == linkType }?.second ?: linkType,
                            options = linkTypeOptions,
                            onSelected = { linkType = it }
                        )
                        OutlinedTextField(
                            value = linkNote,
                            onValueChange = { linkNote = it },
                            label = { Text(tr("Комментарий", "Comment")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FilledTonalButton(
                            onClick = {
                                targetLinkId?.let { tid ->
                                    onAddLink(entry.id, tid, linkType, linkNote)
                                    linkNote = ""
                                    showLinkAdder = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("Сохранить связь", "Save link"))
                        }
                    }

                    relatedLinks.forEach { link ->
                        val otherId = if (link.sourceLoreId == entry.id) link.targetLoreId else link.sourceLoreId
                        val other = entryMap[otherId]
                        if (other != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).clickable { viewingEntry = other }) {
                                        IconLabelRow(
                                            icon = Icons.Default.Link,
                                            text = other.title,
                                            tint = CobaltSecondary,
                                            textColor = CobaltSecondary,
                                            textStyle = MaterialTheme.typography.labelLarge,
                                            iconSize = 14.dp,
                                            spacing = 4.dp
                                        )
                                        Text(
                                            listOfNotNull(linkTypeOptions.find { it.first == link.linkType }?.second ?: link.linkType, link.note).joinToString(" • "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onDeleteLink(link.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = tr("Удалить связь", "Delete link"), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = entry.id
                    viewingEntry = null
                    onEdit(id)
                }) { Text(tr("Редактировать", "Edit")) }
            },
            dismissButton = { TextButton(onClick = { viewingEntry = null }) { Text(tr("Закрыть", "Close")) } }
        )
    }

    pendingDelete?.let { target ->
        ConfirmDeleteDialog(
            title = tr("Удалить запись?", "Delete entry?"),
            message = tr("Удалить запись «${target.title}»?", "Delete entry \"${target.title}\"?"),
            onConfirm = {
                onDelete(target.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
fun LoreEditorScreen(
    existingEntry: LoreEntryEntity?,
    allEntries: List<LoreEntryEntity>,
    characters: List<CharacterEntity>,
    worlds: List<WorldEntity>,
    rooms: List<RoomEntity>,
    onSave: (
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
        parentId: Long?
    ) -> Unit,
    onBack: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val loreTypes = remember(lang) { localizedLoreTypes(lang) }
    val loreCategories = remember(lang) { localizedLoreCategories(lang) }
    var title by remember(existingEntry?.id) { mutableStateOf(existingEntry?.title ?: "") }
    var loreType by remember(existingEntry?.id) { mutableStateOf(existingEntry?.loreType ?: "general") }
    var subcategory by remember(existingEntry?.id) { mutableStateOf(existingEntry?.subcategory ?: "") }
    var category by remember(existingEntry?.id) { mutableStateOf(existingEntry?.category ?: "general") }
    var importance by remember(existingEntry?.id) { mutableFloatStateOf((existingEntry?.importance ?: 3).toFloat()) }
    var timelineDate by remember(existingEntry?.id) { mutableStateOf(existingEntry?.timelineDate ?: "") }
    var location by remember(existingEntry?.id) { mutableStateOf(existingEntry?.location ?: "") }
    var content by remember(existingEntry?.id) { mutableStateOf(existingEntry?.content ?: "") }
    var tagsCsv by remember(existingEntry?.id) { mutableStateOf(existingEntry?.tagsCsv ?: "") }
    var isSecret by remember(existingEntry?.id) { mutableStateOf(existingEntry?.isSecret ?: false) }
    var characterId by remember(existingEntry?.id) { mutableStateOf(existingEntry?.characterId) }
    var worldId by remember(existingEntry?.id) { mutableStateOf(existingEntry?.worldId) }
    var roomId by remember(existingEntry?.id) { mutableStateOf(existingEntry?.roomId) }
    var parentId by remember(existingEntry?.id) { mutableStateOf(existingEntry?.parentId) }

    val parentOptions = remember(allEntries, existingEntry?.id, lang) {
        listOf<Pair<Long?, String>>(null to trFor(lang, "Корневая запись (без родителя)", "Root entry (no parent)")) +
            allEntries.filter { it.id != existingEntry?.id }.map { it.id to it.title }
    }
    val charOptions = remember(characters, lang) { listOf<Pair<Long?, String>>(null to trFor(lang, "Без персонажа", "No character")) + characters.map { it.id to it.name } }
    val worldOptions = remember(worlds, lang) { listOf<Pair<Long?, String>>(null to trFor(lang, "Без мира", "No world")) + worlds.map { it.id to it.name } }
    val roomOptions = remember(rooms, lang) { listOf<Pair<Long?, String>>(null to trFor(lang, "Без комнаты", "No room")) + rooms.map { it.id to it.name } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (existingEntry == null) tr("Создать запись", "Create Entry") else tr("Редактировать запись", "Edit Entry"), style = MaterialTheme.typography.headlineMedium)
            OutlinedButton(onClick = onBack) { Text(tr("Назад", "Back")) }
        }

        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(tr("Заголовок *", "Title *")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        DropdownPicker(
            label = tr("Вложенность (родительская запись)", "Nesting (parent entry)"),
            selectedLabel = parentOptions.find { it.first == parentId }?.second ?: tr("Корневая запись", "Root entry"),
            options = parentOptions,
            onSelected = { parentId = it }
        )
        DropdownPicker(
            label = tr("Тип записи", "Entry type"),
            selectedLabel = loreTypes.find { it.first == loreType }?.second ?: tr("Общее", "General"),
            options = loreTypes,
            onSelected = { loreType = it }
        )
        OutlinedTextField(value = subcategory, onValueChange = { subcategory = it }, label = { Text(tr("Подкатегория (Города, Войны, Боги...)", "Subcategory (Cities, Wars, Deities...)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        DropdownPicker(
            label = tr("Категория", "Category"),
            selectedLabel = loreCategories.find { it.first == category }?.second ?: tr("Общее", "General"),
            options = loreCategories,
            onSelected = { category = it }
        )
        Text(tr("Важность: ${importance.toInt()}/5", "Importance: ${importance.toInt()}/5"))
        Slider(value = importance, onValueChange = { importance = it }, valueRange = 1f..5f, steps = 3)
        OutlinedTextField(value = timelineDate, onValueChange = { timelineDate = it }, label = { Text(tr("Дата в мире", "In-world date")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text(tr("Место действия", "Location")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text(tr("Содержание *", "Content *")) }, minLines = 4, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = tagsCsv, onValueChange = { tagsCsv = it }, label = { Text(tr("Теги (через запятую)", "Tags (comma separated)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Checkbox(checked = isSecret, onCheckedChange = { isSecret = it })
            IconLabelRow(
                icon = Icons.Default.Lock,
                text = tr("Секретная информация (не попадает в обычный контекст ИИ)", "Secret info (excluded from standard AI context)"),
                textStyle = MaterialTheme.typography.bodySmall,
                iconSize = 16.dp,
                spacing = 6.dp
            )
        }

        DropdownPicker(
            label = tr("Персонаж", "Character"),
            selectedLabel = charOptions.find { it.first == characterId }?.second ?: tr("Без персонажа", "No character"),
            options = charOptions,
            onSelected = { characterId = it }
        )
        DropdownPicker(
            label = tr("Мир", "World"),
            selectedLabel = worldOptions.find { it.first == worldId }?.second ?: tr("Без мира", "No world"),
            options = worldOptions,
            onSelected = { worldId = it }
        )
        DropdownPicker(
            label = tr("Комната", "Room"),
            selectedLabel = roomOptions.find { it.first == roomId }?.second ?: tr("Без комнаты", "No room"),
            options = roomOptions,
            onSelected = { roomId = it }
        )

        Button(
            onClick = {
                onSave(
                    existingEntry?.id ?: 0L,
                    title, content, loreType, category, subcategory,
                    importance.toInt(), timelineDate, location, tagsCsv,
                    isSecret, characterId, worldId, roomId, parentId
                )
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
        ) {
            Text(if (existingEntry == null) tr("Сохранить запись", "Save Entry") else tr("Сохранить изменения", "Save Changes"))
        }
    }
}
