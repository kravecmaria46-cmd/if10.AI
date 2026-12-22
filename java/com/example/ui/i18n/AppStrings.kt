package com.example.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.local.LlmTaskType
import com.example.data.local.WorldMode
import com.example.ui.ChatLengthMode

val LocalAppLanguage = staticCompositionLocalOf { "ru" }

@Composable
fun tr(ru: String, en: String): String {
    return if (LocalAppLanguage.current == "en") en else ru
}

fun trFor(lang: String, ru: String, en: String): String {
    return if (lang == "en") en else ru
}

fun WorldMode.localizedShortTitle(lang: String): String = when (this) {
    WorldMode.SANDBOX -> trFor(lang, "Песочница", "Sandbox")
    WorldMode.STORY -> trFor(lang, "Сюжетная", "Story")
    WorldMode.SCENARIO -> trFor(lang, "Сценарий", "Scenario")
}

fun WorldMode.localizedBadge(lang: String): String = when (this) {
    WorldMode.SANDBOX -> trFor(lang, "Песочница", "Sandbox")
    WorldMode.STORY -> trFor(lang, "Сюжетная история", "Plot Story")
    WorldMode.SCENARIO -> trFor(lang, "Сценарий и конфликты", "Scenario & Conflicts")
}

fun WorldMode.localizedDescription(lang: String): String = if (lang == "en") {
    when (this) {
        WorldMode.SANDBOX -> "Open world without plot rails: live, explore, earn, and improvise freely."
        WorldMode.STORY -> "An authored story with key milestones where AI naturally adapts to your choices."
        WorldMode.SCENARIO -> "Multiple characters bound by a shared lore, rivalries, alliances, and group conflicts."
    }
} else {
    description
}

fun ChatLengthMode.localizedLabel(lang: String): String = when (this) {
    ChatLengthMode.SHORT -> trFor(lang, "Короткие", "Short")
    ChatLengthMode.MEDIUM -> trFor(lang, "Средние", "Medium")
    ChatLengthMode.LONG -> trFor(lang, "Длинные", "Long")
}

fun localizedChatModes(lang: String): List<Pair<String, String>> = listOf(
    "friendship" to trFor(lang, "Дружба", "Friendship"),
    "flirt" to trFor(lang, "Игривый тон", "Playful"),
    "romance" to trFor(lang, "Романтика", "Romance"),
    "adventure" to trFor(lang, "Приключения", "Adventure"),
    "all" to trFor(lang, "Всё и сразу", "Balanced")
)

fun localizedRelationshipTypes(lang: String): List<Pair<String, String>> = listOf(
    "friend" to trFor(lang, "Друг", "Friend"),
    "best_friend" to trFor(lang, "Лучший друг", "Best Friend"),
    "enemy" to trFor(lang, "Враг", "Enemy"),
    "rival" to trFor(lang, "Соперник", "Rival"),
    "family" to trFor(lang, "Семья", "Family"),
    "love" to trFor(lang, "Любовь", "Love"),
    "crush" to trFor(lang, "Влюблённость", "Crush"),
    "mentor" to trFor(lang, "Наставник", "Mentor"),
    "student" to trFor(lang, "Ученик", "Student"),
    "ally" to trFor(lang, "Союзник", "Ally"),
    "neutral" to trFor(lang, "Нейтральный", "Neutral")
)

fun localizedMoodLabel(mood: String, lang: String): String {
    if (lang != "en") return mood
    return when (mood) {
        "Спокойный" -> "Calm"
        "Тёплый" -> "Warm"
        "Взволнованный" -> "Excited"
        "Раздражённый" -> "Irritated"
        "Настороженный" -> "Cautious"
        "Уставший" -> "Tired"
        "Радостный" -> "Joyful"
        "Задумчивый" -> "Thoughtful"
        "Заинтересованный" -> "Interested"
        else -> mood
    }
}

fun LlmTaskType.localizedTitle(lang: String): String = when (this) {
    LlmTaskType.CHAT -> trFor(lang, "Обычное общение", "General Chat")
    LlmTaskType.ROLEPLAY -> trFor(lang, "Ролевая игра", "Roleplay")
    LlmTaskType.CHARACTER_GEN -> trFor(lang, "Создание персонажа", "Character Generation")
    LlmTaskType.MEMORY_ANALYSIS -> trFor(lang, "Анализ памяти", "Memory Analysis")
    LlmTaskType.HISTORY_SUMMARY -> trFor(lang, "Суммаризация истории", "History Summary")
    LlmTaskType.WORLD_GEN -> trFor(lang, "Генерация мира и лора", "World & Lore Generation")
}

fun LlmTaskType.localizedSubtitle(lang: String): String = when (this) {
    LlmTaskType.CHAT -> trFor(lang, "Быстрая и недорогая модель для диалогов", "Fast, cost-effective model for everyday chat")
    LlmTaskType.ROLEPLAY -> trFor(lang, "Модель с глубоким пониманием контекста, лора и эмоций", "Model with deep context, lore, and emotion tracking")
    LlmTaskType.CHARACTER_GEN -> trFor(lang, "Модель с сильными творческими способностями", "Creative model for drafting characters")
    LlmTaskType.MEMORY_ANALYSIS -> trFor(lang, "Аналитическая модель для извлечения фактов и эмоций", "Analytical model for extracting facts and emotions")
    LlmTaskType.HISTORY_SUMMARY -> trFor(lang, "Быстрая экономичная модель для сжатия сцен", "Fast economical model for summarizing scenes")
    LlmTaskType.WORLD_GEN -> trFor(lang, "Модель для построения сеттинга, вех и лорбука", "Model for building settings, milestones, and lorebook")
}

