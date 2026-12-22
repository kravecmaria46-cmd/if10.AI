package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ai.*
import com.example.data.local.ChatBranchEntity
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DevelopmentTab(val ru: String, val en: String, val tag: String) {
    OVERVIEW("Обзор личности", "Overview", "dev_tab_overview"),
    BELIEFS("Убеждения", "Beliefs", "dev_tab_beliefs"),
    VALUES("Ценности", "Values", "dev_tab_values"),
    HABITS("Привычки", "Habits", "dev_tab_habits"),
    SKILLS("Навыки", "Skills", "dev_tab_skills"),
    CONFLICTS("Конфликты", "Conflicts", "dev_tab_conflicts"),
    HISTORY("История развития", "History", "dev_tab_history");

    fun label(lang: String): String = if (lang == "en") en else ru
}

@Composable
fun CharacterDevelopmentScreen(
    viewModel: CharacterDevelopmentViewModel,
    branches: List<ChatBranchEntity> = emptyList(),
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lang = LocalAppLanguage.current
    var activeTab by remember { mutableStateOf(DevelopmentTab.OVERVIEW) }
    var showAddBelief by remember { mutableStateOf(false) }
    var showAddValue by remember { mutableStateOf(false) }
    var showAddHabit by remember { mutableStateOf(false) }
    var showAddSkill by remember { mutableStateOf(false) }
    var showAddConflict by remember { mutableStateOf(false) }

    val state = uiState.state
    val char = uiState.character

    Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
        // Header with Back button and branch indicator
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("dev_back_btn")) {
                Icon(Icons.Default.ArrowBack, contentDescription = tr("Назад", "Back"))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Развитие личности", "Character Development"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (char != null) {
                    Text(
                        text = char.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (activeTab in setOf(DevelopmentTab.BELIEFS, DevelopmentTab.VALUES, DevelopmentTab.HABITS, DevelopmentTab.SKILLS, DevelopmentTab.CONFLICTS)) {
                IconButton(
                    onClick = {
                        when (activeTab) {
                            DevelopmentTab.BELIEFS -> showAddBelief = true
                            DevelopmentTab.VALUES -> showAddValue = true
                            DevelopmentTab.HABITS -> showAddHabit = true
                            DevelopmentTab.SKILLS -> showAddSkill = true
                            DevelopmentTab.CONFLICTS -> showAddConflict = true
                            else -> Unit
                        }
                    },
                    modifier = Modifier.testTag("dev_add_item_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = tr("Добавить", "Add"))
                }
            }
        }

        // Branch selector when character has alternate branches
        if (branches.isNotEmpty()) {
            ScrollableTabRow(
                selectedTabIndex = (branches.indexOfFirst { it.id == uiState.branchId } + 1).coerceAtLeast(0),
                edgePadding = 16.dp,
                divider = {}
            ) {
                Tab(
                    selected = uiState.branchId == 0L,
                    onClick = { viewModel.selectBranch(0L) },
                    text = { Text(tr("Основная ветка", "Main branch")) }
                )
                branches.forEach { b ->
                    Tab(
                        selected = uiState.branchId == b.id,
                        onClick = { viewModel.selectBranch(b.id) },
                        text = { Text(b.name) }
                    )
                }
            }
        }

        // 7 required tabs
        ScrollableTabRow(
            selectedTabIndex = activeTab.ordinal,
            edgePadding = 12.dp
        ) {
            DevelopmentTab.entries.forEach { tab ->
                Tab(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    text = { Text(tab.label(lang), maxLines = 1) },
                    modifier = Modifier.testTag(tab.tag)
                )
            }
        }

        uiState.statusNotice?.let { notice ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(notice, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { viewModel.clearNotice() }) { Text("OK") }
                }
            }
        }

        if (state == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            when (activeTab) {
                DevelopmentTab.OVERVIEW -> OverviewTabContent(
                    state = state,
                    lang = lang,
                    onUpdateSettings = viewModel::updateSettings,
                    onApproveProposal = viewModel::approveProposal,
                    onRejectProposal = viewModel::rejectProposal
                )
                DevelopmentTab.BELIEFS -> BeliefsTabContent(
                    beliefs = state.beliefs,
                    lang = lang,
                    onToggleLock = viewModel::toggleBeliefLock,
                    onDelete = viewModel::deleteBelief,
                    onAddClick = { showAddBelief = true }
                )
                DevelopmentTab.VALUES -> ValuesTabContent(
                    values = state.values,
                    lang = lang,
                    onToggleLock = viewModel::toggleValueLock,
                    onDelete = viewModel::deleteValue,
                    onAddClick = { showAddValue = true }
                )
                DevelopmentTab.HABITS -> HabitsTabContent(
                    habits = state.habits,
                    lang = lang,
                    onToggleLock = viewModel::toggleHabitLock,
                    onDelete = viewModel::deleteHabit,
                    onAddClick = { showAddHabit = true }
                )
                DevelopmentTab.SKILLS -> SkillsTabContent(
                    skills = state.skills,
                    lang = lang,
                    onToggleLock = viewModel::toggleSkillLock,
                    onDelete = viewModel::deleteSkill,
                    onAddClick = { showAddSkill = true }
                )
                DevelopmentTab.CONFLICTS -> ConflictsTabContent(
                    conflicts = state.conflicts,
                    lang = lang,
                    onToggleResolved = viewModel::toggleConflictResolved,
                    onDelete = viewModel::deleteConflict,
                    onAddClick = { showAddConflict = true }
                )
                DevelopmentTab.HISTORY -> HistoryTabContent(history = state.history, lang = lang)
            }
        }
    }

    if (state != null) {
        if (showAddBelief) {
            AddBeliefDialog(state.userId, state.characterId, state.branchId, { showAddBelief = false }, viewModel::addOrUpdateBelief)
        }
        if (showAddValue) {
            AddValueDialog(state.userId, state.characterId, state.branchId, { showAddValue = false }, viewModel::addOrUpdateValue)
        }
        if (showAddHabit) {
            AddHabitDialog(state.userId, state.characterId, state.branchId, { showAddHabit = false }, viewModel::addOrUpdateHabit)
        }
        if (showAddSkill) {
            AddSkillDialog(state.userId, state.characterId, state.branchId, { showAddSkill = false }, viewModel::addOrUpdateSkill)
        }
        if (showAddConflict) {
            AddConflictDialog(state.userId, state.characterId, state.branchId, { showAddConflict = false }, viewModel::addOrUpdateConflict)
        }
    }
}

@Composable
private fun OverviewTabContent(
    state: CharacterDevelopmentState,
    lang: String,
    onUpdateSettings: (DevelopmentSettings) -> Unit,
    onApproveProposal: (Long) -> Unit,
    onRejectProposal: (Long) -> Unit
) {
    val diffs = remember(state, lang) { CharacterDevelopmentHistory.computeBaselineDiff(state, lang) }
    val pending = remember(state.pendingProposals) { state.pendingProposals.filter { it.status == ProposalStatus.PENDING } }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Protected Core card
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(tr("Личностное ядро (защищено)", "Personality Core (Protected)"), fontWeight = FontWeight.SemiBold)
                    }
                    if (state.core.temperament.isNotBlank()) {
                        Text("${tr("Темперамент", "Temperament")}: ${state.core.temperament}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.core.stableTraits.isNotEmpty()) {
                        Text("${tr("Устойчивые черты", "Stable traits")}: ${state.core.stableTraits.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.core.personalLimits.isNotEmpty()) {
                        Text("${tr("Личные границы", "Personal limits")}: ${state.core.personalLimits.joinToString("; ")}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.core.characterSummary.isNotBlank()) {
                        Text(state.core.characterSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Pending manual approvals
        if (pending.isNotEmpty()) {
            item {
                Text(
                    tr("Ожидают подтверждения (${pending.size})", "Awaiting Confirmation (${pending.size})"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(pending, key = { "prop_${it.id}_${it.eventKey}" }) { p ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().testTag("dev_proposal_${p.id}")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${p.category.label(lang)}: ${p.targetTitle}", fontWeight = FontWeight.SemiBold)
                        Text(p.proposedContent, style = MaterialTheme.typography.bodySmall)
                        Text(p.justification, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onApproveProposal(p.id) }, modifier = Modifier.testTag("dev_approve_${p.id}")) {
                                Text(tr("Подтвердить", "Approve"))
                            }
                            OutlinedButton(onClick = { onRejectProposal(p.id) }, modifier = Modifier.testTag("dev_reject_${p.id}")) {
                                Text(tr("Отклонить", "Reject"))
                            }
                        }
                    }
                }
            }
        }

        // Automation controls
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            tr("Автоматическое развитие", "Auto Development"),
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Switch(
                            checked = state.settings.autoDevelopmentEnabled,
                            onCheckedChange = { onUpdateSettings(state.settings.copy(autoDevelopmentEnabled = it)) },
                            modifier = Modifier.testTag("dev_auto_toggle")
                        )
                    }
                    Text(tr("Режим автоматизации", "Automation mode"), style = MaterialTheme.typography.labelMedium)
                    DevelopmentAutomationMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = state.settings.automationMode == mode,
                                onClick = { onUpdateSettings(state.settings.copy(automationMode = mode)) },
                                modifier = Modifier.testTag("dev_mode_${mode.id}")
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.label(lang), style = MaterialTheme.typography.bodyMedium)
                                Text(mode.desc(lang), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text("${tr("Чувствительность к событиям", "Event sensitivity")}: ${(state.settings.eventSensitivity * 100).toInt()}%")
                    Slider(
                        value = state.settings.eventSensitivity,
                        onValueChange = { onUpdateSettings(state.settings.copy(eventSensitivity = it)) },
                        valueRange = 0.1f..1.0f,
                        modifier = Modifier.testTag("dev_sensitivity_slider")
                    )
                    Text("${tr("Скорость закрепления", "Consolidation speed")}: ${(state.settings.consolidationSpeed * 100).toInt()}%")
                    Slider(
                        value = state.settings.consolidationSpeed,
                        onValueChange = { onUpdateSettings(state.settings.copy(consolidationSpeed = it)) },
                        valueRange = 0.1f..1.0f,
                        modifier = Modifier.testTag("dev_speed_slider")
                    )
                }
            }
        }

        // Diff vs baseline
        item {
            Text(tr("Отличия от исходного профиля", "Changes vs Baseline"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (diffs.isEmpty()) {
            item {
                EmptySectionHint(tr("Личность пока соответствует исходной карточке персонажа.", "Personality still matches the original character card."))
            }
        } else {
            items(diffs) { d ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${d.category.label(lang)} • ${d.label} (${d.deltaNote})", fontWeight = FontWeight.Medium)
                        Text("${tr("Было", "Was")}: ${d.baselineSummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${tr("Стало", "Now")}: ${d.currentSummary}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun BeliefsTabContent(
    beliefs: List<CharacterBelief>,
    lang: String,
    onToggleLock: (CharacterBelief) -> Unit,
    onDelete: (Long) -> Unit,
    onAddClick: () -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (beliefs.isEmpty()) {
            item { EmptySectionHint(tr("Убеждений пока нет. Добавьте вручную или продолжайте диалог.", "No beliefs yet. Add manually or continue the story.")) }
            item { Button(onClick = onAddClick) { Text(tr("Добавить убеждение", "Add belief")) } }
        } else {
            items(beliefs, key = { "belief_${it.id}_${it.topicKey}" }) { b ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${b.domain.label(lang)} • ${b.strength}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onToggleLock(b) }, modifier = Modifier.testTag("dev_belief_lock_${b.id}")) {
                                Icon(if (b.isLocked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = tr("Блокировка", "Lock"))
                            }
                            IconButton(onClick = { onDelete(b.id) }, modifier = Modifier.testTag("dev_belief_del_${b.id}")) {
                                Icon(Icons.Default.Delete, contentDescription = tr("Удалить", "Delete"), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        Text(b.content, fontWeight = FontWeight.Medium)
                        Text(
                            "${b.changeState.label(lang)} • ${b.source.label(lang)}${if (b.isContradictoryActive) " • " + tr("спорное", "contradictory") else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(progress = { (b.strength / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ValuesTabContent(
    values: List<CharacterValue>,
    lang: String,
    onToggleLock: (CharacterValue) -> Unit,
    onDelete: (Long) -> Unit,
    onAddClick: () -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (values.isEmpty()) {
            item { EmptySectionHint(tr("Ценности пока не заданы.", "No values configured yet.")) }
            item { Button(onClick = onAddClick) { Text(tr("Добавить ценность", "Add value")) } }
        } else {
            items(values, key = { "val_${it.id}_${it.topicKey}" }) { v ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${v.category.label(lang)} • ${v.priority}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onToggleLock(v) }) {
                                Icon(if (v.isLocked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = tr("Блокировка", "Lock"))
                            }
                            IconButton(onClick = { onDelete(v.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = tr("Удалить", "Delete"), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        Text(v.title, fontWeight = FontWeight.SemiBold)
                        if (v.description.isNotBlank()) Text(v.description, style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(progress = { (v.priority / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitsTabContent(
    habits: List<CharacterHabit>,
    lang: String,
    onToggleLock: (CharacterHabit) -> Unit,
    onDelete: (Long) -> Unit,
    onAddClick: () -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (habits.isEmpty()) {
            item { EmptySectionHint(tr("Привычек пока нет — они закрепляются через повторяющийся опыт.", "No habits yet — they form through repeated experience.")) }
            item { Button(onClick = onAddClick) { Text(tr("Добавить привычку", "Add habit")) } }
        } else {
            items(habits, key = { "habit_${it.id}_${it.topicKey}" }) { h ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${h.kind.label(lang)} • ${h.status.label(lang)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onToggleLock(h) }) {
                                Icon(if (h.isLocked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = tr("Блокировка", "Lock"))
                            }
                            IconButton(onClick = { onDelete(h.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = tr("Удалить", "Delete"), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        Text(h.description, fontWeight = FontWeight.Medium)
                        Text("${tr("Сила", "Strength")}: ${h.strength}% • ${tr("Повторений", "Reinforced")}: ${h.reinforcementCount}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillsTabContent(
    skills: List<CharacterSkill>,
    lang: String,
    onToggleLock: (CharacterSkill) -> Unit,
    onDelete: (Long) -> Unit,
    onAddClick: () -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (skills.isEmpty()) {
            item { EmptySectionHint(tr("Навыки появляются только после подтверждённого опыта, практики или обучения.", "Skills only appear after confirmed experience, practice, or training.")) }
            item { Button(onClick = onAddClick) { Text(tr("Добавить навык", "Add skill")) } }
        } else {
            items(skills, key = { "skill_${it.id}_${it.topicKey}" }) { s ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${s.domain.label(lang)} • ${s.proficiency}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onToggleLock(s) }) {
                                Icon(if (s.isLocked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = tr("Блокировка", "Lock"))
                            }
                            IconButton(onClick = { onDelete(s.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = tr("Удалить", "Delete"), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        Text(s.name, fontWeight = FontWeight.SemiBold)
                        if (s.acquiredReason.isNotBlank()) Text("${tr("Основание", "Source")}: ${s.acquiredReason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearProgressIndicator(progress = { (s.proficiency / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictsTabContent(
    conflicts: List<CharacterInternalConflict>,
    lang: String,
    onToggleResolved: (CharacterInternalConflict) -> Unit,
    onDelete: (Long) -> Unit,
    onAddClick: () -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (conflicts.isEmpty()) {
            item { EmptySectionHint(tr("Активных внутренних конфликтов нет.", "No active internal conflicts.")) }
            item { Button(onClick = onAddClick) { Text(tr("Добавить конфликт", "Add conflict")) } }
        } else {
            items(conflicts, key = { "conf_${it.id}_${it.topicKey}" }) { c ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${c.kind.label(lang)} • ${c.tension}%", style = MaterialTheme.typography.labelMedium, color = if (c.isResolved) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onToggleResolved(c) }) {
                                Icon(if (c.isResolved) Icons.Default.Replay else Icons.Default.CheckCircle, contentDescription = tr("Статус", "Status"))
                            }
                            IconButton(onClick = { onDelete(c.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = tr("Удалить", "Delete"), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        Text(c.title, fontWeight = FontWeight.SemiBold)
                        Text("A: ${c.sideA}", style = MaterialTheme.typography.bodySmall)
                        Text("B: ${c.sideB}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTabContent(
    history: List<DevelopmentHistoryRecord>,
    lang: String
) {
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (history.isEmpty()) {
            item { EmptySectionHint(tr("История развития пока пуста.", "Development history is empty.")) }
        } else {
            items(history, key = { "hist_${it.id}_${it.timestampMs}_${it.eventKey}" }) { h ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${h.category.label(lang)} • ${h.changeState.label(lang)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            Text(fmt.format(Date(h.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(h.elementLabel, fontWeight = FontWeight.Medium)
                        if (h.beforeSummary.isNotBlank() || h.afterSummary.isNotBlank()) {
                            Text("${h.beforeSummary} → ${h.afterSummary}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(h.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySectionHint(text: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
