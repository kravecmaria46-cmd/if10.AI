package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.*
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr

@Composable
internal fun AddBeliefDialog(
    userId: Long,
    characterId: Long,
    branchId: Long,
    onDismiss: () -> Unit,
    onSave: (CharacterBelief) -> Unit
) {
    val lang = LocalAppLanguage.current
    var content by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf(BeliefDomain.PEOPLE) }
    var strength by remember { mutableFloatStateOf(55f) }
    var locked by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Новое убеждение", "New Belief")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text(tr("Формулировка убеждения", "Belief statement")) },
                    modifier = Modifier.fillMaxWidth().testTag("dev_belief_input")
                )
                Text(tr("Сфера", "Domain"), style = MaterialTheme.typography.labelMedium)
                BeliefDomain.entries.chunked(2).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowItems.forEach { d ->
                            FilterChip(
                                selected = domain == d,
                                onClick = { domain = d },
                                label = { Text(d.label(lang), maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Text("${tr("Сила", "Strength")}: ${strength.toInt()}%")
                Slider(value = strength, onValueChange = { strength = it }, valueRange = 5f..100f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = locked, onCheckedChange = { locked = it })
                    Text(tr("Запретить автоизменение", "Lock against auto-change"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (content.isNotBlank()) {
                        onSave(
                            CharacterBelief(
                                userId = userId,
                                characterId = characterId,
                                branchId = branchId,
                                domain = domain,
                                topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.BELIEF, content),
                                content = content.trim(),
                                strength = strength.toInt(),
                                confidence = 0.85f,
                                source = EventSourceType.MANUAL_USER,
                                changeState = DevelopmentChangeState.CONSOLIDATION,
                                isLocked = locked
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = content.isNotBlank(),
                modifier = Modifier.testTag("dev_belief_save_btn")
            ) { Text(tr("Сохранить", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } }
    )
}

@Composable
internal fun AddValueDialog(
    userId: Long,
    characterId: Long,
    branchId: Long,
    onDismiss: () -> Unit,
    onSave: (CharacterValue) -> Unit
) {
    val lang = LocalAppLanguage.current
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ValueCategory.MORAL_PRINCIPLE) }
    var priority by remember { mutableFloatStateOf(70f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Новая ценность", "New Value")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(tr("Название ценности", "Value title")) },
                    modifier = Modifier.fillMaxWidth().testTag("dev_value_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(tr("Пояснение", "Description")) },
                    modifier = Modifier.fillMaxWidth()
                )
                ValueCategory.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.label(lang), maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Text("${tr("Приоритет", "Priority")}: ${priority.toInt()}%")
                Slider(value = priority, onValueChange = { priority = it }, valueRange = 5f..100f)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            CharacterValue(
                                userId = userId,
                                characterId = characterId,
                                branchId = branchId,
                                category = category,
                                topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.VALUE, title),
                                title = title.trim(),
                                description = description.trim(),
                                priority = priority.toInt(),
                                baselinePriority = priority.toInt()
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("dev_value_save_btn")
            ) { Text(tr("Сохранить", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } }
    )
}

@Composable
internal fun AddHabitDialog(
    userId: Long,
    characterId: Long,
    branchId: Long,
    onDismiss: () -> Unit,
    onSave: (CharacterHabit) -> Unit
) {
    val lang = LocalAppLanguage.current
    var desc by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(HabitKind.BEHAVIORAL) }
    var strength by remember { mutableFloatStateOf(40f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Новая привычка", "New Habit")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text(tr("Описание привычки", "Habit description")) },
                    modifier = Modifier.fillMaxWidth().testTag("dev_habit_input")
                )
                HabitKind.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { k ->
                            FilterChip(
                                selected = kind == k,
                                onClick = { kind = k },
                                label = { Text(k.label(lang), maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Text("${tr("Закреплённость", "Strength")}: ${strength.toInt()}%")
                Slider(value = strength, onValueChange = { strength = it }, valueRange = 5f..100f)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (desc.isNotBlank()) {
                        onSave(
                            CharacterHabit(
                                userId = userId,
                                characterId = characterId,
                                branchId = branchId,
                                kind = kind,
                                topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.HABIT, desc),
                                description = desc.trim(),
                                strength = strength.toInt(),
                                status = if (strength >= 60f) HabitStatus.ACTIVE else HabitStatus.FORMING
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = desc.isNotBlank(),
                modifier = Modifier.testTag("dev_habit_save_btn")
            ) { Text(tr("Сохранить", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } }
    )
}

@Composable
internal fun AddSkillDialog(
    userId: Long,
    characterId: Long,
    branchId: Long,
    onDismiss: () -> Unit,
    onSave: (CharacterSkill) -> Unit
) {
    val lang = LocalAppLanguage.current
    var name by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf(SkillDomain.PRACTICAL) }
    var proficiency by remember { mutableFloatStateOf(30f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Новый навык", "New Skill")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Название навыка", "Skill name")) },
                    modifier = Modifier.fillMaxWidth().testTag("dev_skill_input")
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(tr("Опыт / обучение (обязательно)", "Experience / training (required)")) },
                    modifier = Modifier.fillMaxWidth().testTag("dev_skill_reason_input")
                )
                SkillDomain.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { d ->
                            FilterChip(
                                selected = domain == d,
                                onClick = { domain = d },
                                label = { Text(d.label(lang), maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Text("${tr("Владение", "Proficiency")}: ${proficiency.toInt()}%")
                Slider(value = proficiency, onValueChange = { proficiency = it }, valueRange = 5f..100f)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && reason.isNotBlank()) {
                        onSave(
                            CharacterSkill(
                                userId = userId,
                                characterId = characterId,
                                branchId = branchId,
                                domain = domain,
                                topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.SKILL, name),
                                name = name.trim(),
                                description = reason.trim(),
                                proficiency = proficiency.toInt(),
                                acquiredReason = reason.trim()
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank() && reason.isNotBlank(),
                modifier = Modifier.testTag("dev_skill_save_btn")
            ) { Text(tr("Сохранить", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } }
    )
}

@Composable
internal fun AddConflictDialog(
    userId: Long,
    characterId: Long,
    branchId: Long,
    onDismiss: () -> Unit,
    onSave: (CharacterInternalConflict) -> Unit
) {
    val lang = LocalAppLanguage.current
    var title by remember { mutableStateOf("") }
    var sideA by remember { mutableStateOf("") }
    var sideB by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ConflictKind.BELIEF_VS_BELIEF) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Новый внутренний конфликт", "New Internal Conflict")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(tr("Заголовок", "Title")) },
                    modifier = Modifier.fillMaxWidth().testTag("dev_conflict_title_input")
                )
                OutlinedTextField(
                    value = sideA,
                    onValueChange = { sideA = it },
                    label = { Text(tr("Сторона А", "Side A")) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sideB,
                    onValueChange = { sideB = it },
                    label = { Text(tr("Сторона Б", "Side B")) },
                    modifier = Modifier.fillMaxWidth()
                )
                ConflictKind.entries.forEach { k ->
                    FilterChip(
                        selected = kind == k,
                        onClick = { kind = k },
                        label = { Text(k.label(lang)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank() && sideA.isNotBlank() && sideB.isNotBlank()) {
                        onSave(
                            CharacterInternalConflict(
                                userId = userId,
                                characterId = characterId,
                                branchId = branchId,
                                kind = kind,
                                topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.CONFLICT, title),
                                title = title.trim(),
                                sideA = sideA.trim(),
                                sideB = sideB.trim(),
                                tension = 58
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = title.isNotBlank() && sideA.isNotBlank() && sideB.isNotBlank(),
                modifier = Modifier.testTag("dev_conflict_save_btn")
            ) { Text(tr("Сохранить", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } }
    )
}
