package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.ContextInspectionReport
import com.example.ui.i18n.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class InspectorTab { OVERVIEW, SELECTED, EXCLUDED, CONFLICTS }

/**
 * Developer diagnostic overlay for Context Manager 2.0.
 * Displays actual assembled message composition, token budgets, tokenizer mode,
 * cache metrics, optimization steps, epistemic/security exclusions (redacted),
 * ownership, visibility, timestamps, and 7-type conflict records with history.
 */
@Composable
fun ContextInspectorDialog(
    report: ContextInspectionReport?,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf(InspectorTab.OVERVIEW) }
    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("context_inspector_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.Analytics,
                contentDescription = tr("Инспектор контекста", "Context Inspector"),
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tr("Инспектор контекста 2.0", "Context Inspector 2.0"),
                    style = MaterialTheme.typography.titleLarge
                )
                if (report != null) {
                    val timeLabel = remember(report.generatedAtMs) {
                        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(report.generatedAtMs))
                    }
                    Text(
                        text = "${report.speakerName} • ${report.scopeLabel} • $timeLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            if (report == null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Analytics,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = tr(
                                "Контекст ещё не собирался. Отправьте сообщение, чтобы увидеть отчёт о бюджете, источниках и изоляции знаний.",
                                "No context has been assembled yet. Send a message to inspect token budgets, sources, and isolation rules."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        InspectorTabChip(
                            label = tr("Сводка", "Summary"),
                            selected = activeTab == InspectorTab.OVERVIEW,
                            onClick = { activeTab = InspectorTab.OVERVIEW },
                            testTag = "inspector_tab_overview",
                            modifier = Modifier.weight(1f)
                        )
                        InspectorTabChip(
                            label = tr("Взято (${report.selectedItems.size})", "Used (${report.selectedItems.size})"),
                            selected = activeTab == InspectorTab.SELECTED,
                            onClick = { activeTab = InspectorTab.SELECTED },
                            testTag = "inspector_tab_selected",
                            modifier = Modifier.weight(1f)
                        )
                        InspectorTabChip(
                            label = tr("Отсеяно (${report.excludedItems.size})", "Drop (${report.excludedItems.size})"),
                            selected = activeTab == InspectorTab.EXCLUDED,
                            onClick = { activeTab = InspectorTab.EXCLUDED },
                            testTag = "inspector_tab_excluded",
                            modifier = Modifier.weight(1f)
                        )
                        InspectorTabChip(
                            label = tr("Конфл. (${report.detectedConflicts.size})", "Warn (${report.detectedConflicts.size})"),
                            selected = activeTab == InspectorTab.CONFLICTS,
                            onClick = { activeTab = InspectorTab.CONFLICTS },
                            testTag = "inspector_tab_conflicts",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (activeTab) {
                            InspectorTab.OVERVIEW -> OverviewSection(report)
                            InspectorTab.SELECTED -> SelectedItemsSection(report)
                            InspectorTab.EXCLUDED -> ExcludedItemsSection(report)
                            InspectorTab.CONFLICTS -> ConflictsSection(report)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("close_context_inspector_button")
            ) {
                Text(tr("Закрыть", "Close"))
            }
        }
    )
}

@Composable
private fun InspectorTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OverviewSection(report: ContextInspectionReport) {
    val b = report.budget
    val usageRatio = if (b.maxInputTokens > 0) {
        (b.estimatedInputTokens.toFloat() / b.maxInputTokens.toFloat()).coerceIn(0f, 1f)
    } else 0f

    // Final validation status banner
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (report.finalValidationPassed) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (report.finalValidationPassed) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (report.finalValidationPassed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (report.finalValidationPassed) {
                    tr("Валидация пройдена", "Validation passed")
                } else {
                    tr("Обнаружены критические ошибки бюджета/безопасности", "Critical budget/security validation failure")
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (report.finalValidationPassed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }

    // Token budget card
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = b.providerOrModelLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (b.isLocalModel) tr("Локальная", "Local") else tr("Облачная", "Cloud"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            LinearProgressIndicator(
                progress = { usageRatio },
                modifier = Modifier.fillMaxWidth(),
                color = if (usageRatio > 0.92f || !report.finalValidationPassed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surface
            )
            Text(
                text = tr(
                    "Вход: ~${b.estimatedInputTokens} / ${b.maxInputTokens} ток. (окно ${b.totalModelContextTokens}, резерв ${b.generationReserveTokens})",
                    "Input: ~${b.estimatedInputTokens} / ${b.maxInputTokens} tok (window ${b.totalModelContextTokens}, reserve ${b.generationReserveTokens})"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = tr("Токенизация: ${b.tokenizerMode}", "Tokenizer: ${b.tokenizerMode}"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            BudgetRow(tr("Ядро и правила", "Core & safety"), b.safetyAndCoreTokens)
            BudgetRow(tr("Диалог", "Dialogue history"), b.dialogueHistoryTokens)
            BudgetRow(tr("Сцена", "Scene state"), b.sceneTokens)
            BudgetRow(tr("Память и обещания", "Memory & promises"), b.memoryAndPromiseTokens)
            BudgetRow(tr("Отношения", "Relationships"), b.relationshipTokens)
            BudgetRow(tr("Цели и намерения", "Goals & intentions"), b.goalTokens)
            BudgetRow(tr("Мир и лор", "World & lore"), b.worldAndLoreTokens)
        }
    }

    // Cache & security summary
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (report.cacheHit) tr("Кэш ядра: HIT", "Core cache: HIT") else tr("Кэш ядра: MISS", "Core cache: MISS"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = tr("Инвалидаций: ${report.cacheInvalidationsSeen}", "Invalidations: ${report.cacheInvalidationsSeen}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            if (!report.cacheBypassReason.isNullOrBlank()) {
                Text(
                    text = tr("Причина обхода кэша: ${report.cacheBypassReason}", "Cache bypass: ${report.cacheBypassReason}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Text(
                text = tr(
                    "Отсеяно по безопасности: ${report.securityExcludedCount}",
                    "Security-isolated items: ${report.securityExcludedCount}"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }

    // Optimization steps
    if (report.optimizationStepsApplied.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tr("Шаги оптимизации бюджета:", "Budget optimization steps:"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                report.optimizationStepsApplied.forEach { step ->
                    Text("• $step", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    // Sources used
    if (report.sourcesUsed.isNotEmpty()) {
        Text(
            text = tr("Источники:", "Sources:"),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = report.sourcesUsed.joinToString(" • "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // Actual messages composition
    if (report.actualMessagesSummary.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tr("Фактический состав запроса (${report.actualMessagesSummary.size}):", "Actual messages (${report.actualMessagesSummary.size}):"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                report.actualMessagesSummary.forEach { line ->
                    Text(line, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    // Epistemic isolation rules
    if (report.isolationRestrictionsApplied.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = tr("Эпистемическая изоляция", "Epistemic isolation"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                report.isolationRestrictionsApplied.forEach { rule ->
                    Text(
                        text = "• $rule",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }
    }

    // Tokenizer / validation warnings
    if (!report.tokenizerWarning.isNullOrBlank() || report.validationWarnings.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = tr("Предупреждения валидации", "Validation warnings"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                report.tokenizerWarning?.let { tw ->
                    Text("• $tw", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
                report.validationWarnings.forEach { warn ->
                    Text(
                        text = "• $warn",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetRow(label: String, tokens: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("~$tokens", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SelectedItemsSection(report: ContextInspectionReport) {
    if (report.selectedItems.isEmpty()) {
        Text(
            text = tr("Нет выбранных элементов.", "No selected context items."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    report.selectedItems.forEach { item ->
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.category.labelRu} • ${item.priorityLevel.labelRu}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = String.format(Locale.US, "%.2f • ~%dt", item.score, item.estimatedTokens),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = item.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val ownerPart = item.ownerName?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
                Text(
                    text = "${item.source} • ${item.epistemicLabel} • ${item.visibility.labelRu}$ownerPart • ${item.inclusionReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ExcludedItemsSection(report: ContextInspectionReport) {
    if (report.excludedItems.isEmpty()) {
        Text(
            text = tr("Ни один элемент не был отсеян.", "No context items were excluded."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    val securityItems = report.excludedItems.filter { it.isSecurityRestriction }
    val otherItems = report.excludedItems.filterNot { it.isSecurityRestriction }
    if (securityItems.isNotEmpty()) {
        Text(
            text = tr("Исключено ограничениями безопасности (${securityItems.size}):", "Excluded by security/isolation (${securityItems.size}):"),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.error
        )
        securityItems.forEach { item -> ExcludedRowCard(item, isSecurity = true) }
    }
    if (otherItems.isNotEmpty()) {
        Text(
            text = tr("Отсеяно оптимизацией/бюджетом (${otherItems.size}):", "Pruned by budget/dedup (${otherItems.size}):"),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        otherItems.forEach { item -> ExcludedRowCard(item, isSecurity = false) }
    }
}

@Composable
private fun ExcludedRowCard(item: com.example.data.ai.ContextExclusionRecord, isSecurity: Boolean) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isSecurity) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isSecurity) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = item.category.labelRu,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = item.reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSecurity) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.error
                )
            }
            Text(
                text = item.preview,
                style = MaterialTheme.typography.bodySmall,
                color = if (isSecurity) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ConflictsSection(report: ContextInspectionReport) {
    if (report.detectedConflicts.isEmpty() && report.validationWarnings.isEmpty()) {
        Text(
            text = tr("Конфликтов и предупреждений нет.", "No conflicts or validation warnings."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    report.detectedConflicts.forEach { c ->
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "${c.conflictType.labelRu} • ${c.status.labelRu}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = c.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "${c.topic} | ${c.sourceA} ↔ ${c.sourceB} | hist:${c.history.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
    report.validationWarnings.forEach { w ->
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "⚠ $w",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}
