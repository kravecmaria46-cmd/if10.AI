package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.NarrativeEngine
import com.example.data.ai.NarrativeIntensity
import com.example.data.ai.NarrativeModule
import com.example.data.ai.NarrativeSettings
import com.example.data.ai.NarrativeStyle
import com.example.ui.components.ThemedIconBox
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NarrativeSettingsScreen(
    settings: NarrativeSettings,
    onUpdateSettings: (NarrativeSettings) -> Unit,
    onResetDefaults: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var showPreview by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val previewText = remember(settings) {
        NarrativeEngine.buildInstructions(settings = settings, compactForLocal = false)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                tr("Стиль повествования", "Narrative Style"),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                tr(
                    "Независимый модуль Narrative Engine. Усиливает художественное качество ответов без изменения промпта персонажа, ключей API и сетевого транспорта.",
                    "Independent Narrative Engine module. Enhances prose quality without modifying character prompts, API keys, or network transport."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Master Enable Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (settings.enabled) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            border = BorderStroke(
                1.dp,
                if (settings.enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onUpdateSettings(settings.copy(enabled = !settings.enabled)) }
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ThemedIconBox(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    size = 44.dp,
                    iconSize = 22.dp,
                    contentDescription = tr("Narrative Engine", "Narrative Engine")
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            tr("Narrative Engine", "Narrative Engine"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (settings.enabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = settings.summaryBadge(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (settings.enabled) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        if (settings.enabled) {
                            tr(
                                "v${NarrativeEngine.VERSION} • Character Voice активен • ${settings.enabledModulesCount()} из ${NarrativeModule.entries.size} модулей",
                                "v${NarrativeEngine.VERSION} • Character Voice active • ${settings.enabledModulesCount()} of ${NarrativeModule.entries.size} modules"
                            )
                        } else {
                            tr(
                                "Выключено — инструкции повествования не добавляются в запрос",
                                "Disabled — narrative instructions are not injected into prompts"
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { onUpdateSettings(settings.copy(enabled = it)) },
                    modifier = Modifier.testTag("narrative_master_switch")
                )
            }
        }

        // Mandatory Character Voice Info Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        tr("Character Voice • CHARACTER (обязательный приоритет)", "Character Voice • CHARACTER (mandatory priority)"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        tr(
                            "Речь персонажа всегда определяется его характером, словарём и манерой общения — независимо от выбранного стиля прозы.",
                            "Dialogue always follows the character's personality, vocabulary, and speech habits regardless of narrative style."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Style Selector
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    tr("Режим повествования", "Narrative Style"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    tr(
                        "Выберите основную художественную подачу. Насыщенность регулируется отдельно.",
                        "Choose the primary prose mode. Intensity is configured independently."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val activeStyle = settings.styleEnum()
                NarrativeStyle.entries.forEach { style ->
                    val selected = activeStyle == style
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(enabled = settings.enabled) {
                                onUpdateSettings(settings.copy(style = style.id))
                            }
                            .testTag("narrative_style_${style.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        style.localizedTitle(lang),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (settings.enabled) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        style.id,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    style.localizedDesc(lang),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = tr("Выбрано", "Selected"),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Intensity Selector
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    tr("Насыщенность текста", "Text Intensity"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                val activeIntensity = settings.intensityEnum()
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NarrativeIntensity.entries.forEach { intensity ->
                        FilterChip(
                            selected = activeIntensity == intensity,
                            enabled = settings.enabled,
                            onClick = { onUpdateSettings(settings.copy(intensity = intensity.id)) },
                            label = { Text("${intensity.localizedTitle(lang)} (${intensity.id})") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("narrative_intensity_${intensity.id}")
                        )
                    }
                }
                Text(
                    activeIntensity.localizedDesc(lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Optional Modules
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    tr("Модули описания", "Description Modules"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    tr(
                        "Отключённые модули полностью исключаются из системного промпта.",
                        "Disabled modules are completely omitted from the system prompt."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                NarrativeModule.entries.forEachIndexed { index, module ->
                    val checked = settings.isModuleEnabled(module)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(enabled = settings.enabled) {
                                onUpdateSettings(settings.withModuleEnabled(module, !checked))
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                module.localizedTitle(lang),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = if (settings.enabled) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                module.localizedDesc(lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = checked,
                            enabled = settings.enabled,
                            onCheckedChange = { onUpdateSettings(settings.withModuleEnabled(module, it)) },
                            modifier = Modifier.testTag("narrative_module_${module.id}")
                        )
                    }
                    if (index < NarrativeModule.entries.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }

        // Live Prompt Preview
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showPreview = !showPreview },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                tr("Предпросмотр промпта Narrative Engine", "Narrative Engine Prompt Preview"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                tr(
                                    "${previewText.length} симв. (добавляется после контекста персонажа)",
                                    "${previewText.length} chars (appended after character context)"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        if (showPreview) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (showPreview) tr("Скрыть", "Collapse") else tr("Показать", "Expand")
                    )
                }

                AnimatedVisibility(visible = showPreview) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = previewText.ifBlank {
                                tr(
                                    "Narrative Engine выключен — блок не добавляется.",
                                    "Narrative Engine is disabled — no block is appended."
                                )
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Reset Button
        OutlinedButton(
            onClick = { showResetConfirm = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("narrative_reset_btn")
        ) {
            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(tr("Сбросить настройки", "Reset to Defaults"))
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(tr("Сбросить стиль повествования?", "Reset narrative settings?")) },
            text = {
                Text(
                    tr(
                        "Будут восстановлены значения по умолчанию: ADAPTIVE, MAXIMUM, CHARACTER_VOICE = CHARACTER, все ${NarrativeModule.entries.size} модулей активны.",
                        "Defaults will be restored: ADAPTIVE, MAXIMUM, CHARACTER_VOICE = CHARACTER, all ${NarrativeModule.entries.size} modules active."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetDefaults()
                        showResetConfirm = false
                    },
                    modifier = Modifier.testTag("narrative_reset_confirm_btn")
                ) {
                    Text(tr("Сбросить", "Reset"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

/**
 * Quick switcher dialog opened directly inside an active character chat.
 * Applies immediately to the current chat override without restarting the app
 * or altering existing dialogue messages / character prompt.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NarrativeQuickSheetDialog(
    globalSettings: NarrativeSettings,
    chatOverride: NarrativeSettings?,
    onUpdateOverride: (NarrativeSettings) -> Unit,
    onResetToGlobal: () -> Unit,
    onOpenFullSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val effective = (chatOverride ?: globalSettings).normalized()
    var showModules by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("Стиль повествования", "Narrative Style"),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (chatOverride != null) {
                            tr("Только для этого чата • ${effective.summaryBadge()}", "This chat only • ${effective.summaryBadge()}")
                        } else {
                            tr("Общие настройки • ${effective.summaryBadge()}", "Global settings • ${effective.summaryBadge()}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (chatOverride != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Master ON/OFF
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onUpdateOverride(effective.copy(enabled = !effective.enabled)) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        tr("Narrative Engine включён", "Narrative Engine Enabled"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Switch(
                        checked = effective.enabled,
                        onCheckedChange = { onUpdateOverride(effective.copy(enabled = it)) },
                        modifier = Modifier.testTag("chat_narrative_switch")
                    )
                }

                // Style chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        tr("Стиль", "Style"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NarrativeStyle.entries.forEach { style ->
                            FilterChip(
                                selected = effective.styleEnum() == style,
                                enabled = effective.enabled,
                                onClick = { onUpdateOverride(effective.copy(style = style.id)) },
                                label = { Text(style.localizedTitle(lang), maxLines = 1) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("chat_narrative_style_${style.id}")
                            )
                        }
                    }
                    Text(
                        effective.styleEnum().localizedDesc(lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Intensity row
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        tr("Насыщенность", "Intensity"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NarrativeIntensity.entries.forEach { intensity ->
                            FilterChip(
                                selected = effective.intensityEnum() == intensity,
                                enabled = effective.enabled,
                                onClick = { onUpdateOverride(effective.copy(intensity = intensity.id)) },
                                label = { Text(intensity.localizedTitle(lang), maxLines = 1) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("chat_narrative_intensity_${intensity.id}")
                            )
                        }
                    }
                }

                // Expandable modules
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { showModules = !showModules },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    tr(
                                        "Модули (${effective.enabledModulesCount()}/${NarrativeModule.entries.size})",
                                        "Modules (${effective.enabledModulesCount()}/${NarrativeModule.entries.size})"
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Icon(
                                if (showModules) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null
                            )
                        }
                        AnimatedVisibility(visible = showModules) {
                            Column {
                                NarrativeModule.entries.forEach { module ->
                                    val checked = effective.isModuleEnabled(module)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clickable(enabled = effective.enabled) {
                                                onUpdateOverride(effective.withModuleEnabled(module, !checked))
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            module.localizedTitle(lang),
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Switch(
                                            checked = checked,
                                            enabled = effective.enabled,
                                            onCheckedChange = {
                                                onUpdateOverride(effective.withModuleEnabled(module, it))
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (chatOverride != null) {
                    TextButton(
                        onClick = onResetToGlobal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("chat_narrative_reset_global_btn")
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Сбросить к общим (${globalSettings.summaryBadge()})", "Use Global (${globalSettings.summaryBadge()})"))
                    }
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenFullSettings()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("chat_narrative_open_full_btn")
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Все настройки повествования →", "All Narrative Settings →"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_narrative_done_btn")
            ) {
                Text(tr("Готово", "Done"))
            }
        }
    )
}
