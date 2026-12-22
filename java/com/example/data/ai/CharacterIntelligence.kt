package com.example.data.ai

import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Vocabulary register derived ONLY from explicit speechStyle / voice / stated communication traits —
 * never from profession, role, social status, gender, or age.
 */
enum class VocabularyRegister(val labelRu: String) {
    FORMAL_INTELLECTUAL("точный, выверенный словарь"),
    COLLOQUIAL_DIRECT("живая разговорная лексика"),
    TERSE_PRAGMATIC("лаконичный, экономный словарь"),
    ARCHAIC_ELEVATED("размеренный, возвышенный слог"),
    EXPRESSIVE_LIVELY("образная, интонационно живая речь"),
    NATURAL_BALANCED("естественная речь без заданного шаблона (опирайся на описание и историю)")
}

/**
 * Sentence rhythm derived ONLY from explicit speechStyle / voice / stated communication traits.
 */
enum class SentenceRhythm(val labelRu: String) {
    CLIPPED_SHORT("короткие, точные фразы; без длинных монологов"),
    MEASURED_ANALYTICAL("выверенные, логически связные предложения"),
    FLOWING_EXPRESSIVE("развёрнутые, плавные предложения"),
    HESITANT_GUARDED("паузы, недосказанность, осторожные формулировки"),
    ADAPTIVE_NATURAL("не задано явно — естественный ритм по ситуации и истории")
}

data class CharacterVoiceProfile(
    val register: VocabularyRegister,
    val rhythm: SentenceRhythm,
    val directness: String?,
    val emotionalOpenness: String?,
    val humorStyle: String?,
    val nonVerbalStyle: String?,
    val speechStyleNote: String?,
    val voiceNote: String?,
    val isSpeechStyleExplicit: Boolean = false,
    val isVoiceExplicit: Boolean = false
)

data class CharacterCoreProfile(
    val name: String,
    val role: String?,
    val identitySummary: String,
    val traits: List<String>,
    val personalLimits: List<String>,
    val temperament: String?,
    val isTemperamentExplicit: Boolean = false,
    val thinkingStyle: String?,
    val emotionalSensitivity: String?,
    val decisionStyle: String?,
    val contradictions: String?,
    val fearsAndSecrets: String?,
    val conflictBehavior: String?,
    val stressReaction: String?,
    val affectionStyle: String?,
    val distrustStyle: String?,
    val goals: String?,
    val relationshipStance: String?,
    val observedNotes: List<String> = emptyList(),
    val voice: CharacterVoiceProfile,
    val autonomousEnabled: Boolean
)

/**
 * Character Core Builder — synthesizes an individualized, non-stereotyped personality model
 * strictly respecting source priority:
 * 1. Explicit user-provided character fields (personality, temperament, speechStyle, keyTraits, goals, userRelation)
 * 2. Confirmed backstory facts
 * 3. Explicitly stated behavioral traits
 * 4. Observed behavior from interaction history (optional)
 * 5. Neutral/unspecified placeholders — NEVER invented traits from profession, role, status, age, or gender.
 */
object CharacterCoreBuilder {

    fun build(
        character: CharacterEntity,
        observedHistoryNotes: List<String> = emptyList()
    ): CharacterCoreProfile {
        val rawPersonality = character.personality.orEmpty().trim()
        val rawTemperament = character.temperament.orEmpty().trim()
        val rawBackstory = character.backstory.orEmpty().trim()
        val rawDesc = character.description.orEmpty().trim()
        val rawSpeech = character.speechStyle.orEmpty().trim()
        val rawVoice = character.voice.orEmpty().trim()
        val rawGoals = character.goals.orEmpty().trim()
        val rawFears = character.fearsAndSecrets.orEmpty().trim()
        val rawRelation = character.userRelation.orEmpty().trim()
        val rawRole = character.role.orEmpty().trim()
        val rawTraits = character.keyTraits.orEmpty().trim()

        // IMPORTANT: rawRole, rawDesc social status, gender, age, and backstory profession labels
        // are deliberately EXCLUDED from behavioral/temperament/voice trait inference!
        val explicitBehaviorCorpus = listOf(rawPersonality, rawTemperament, rawTraits)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .lowercase()

        val explicitSpeechCorpus = listOf(rawSpeech, rawVoice)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .lowercase()

        val parsedTraits = rawTraits
            .split(",", ";", "\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val personalLimits = extractPersonalLimits(parsedTraits, rawPersonality, rawFears, rawBackstory)

        // Register & rhythm derive ONLY from explicit speechStyle / voice (never from role or profession!).
        val register = detectRegister(explicitSpeechCorpus)
        val rhythm = detectRhythm(explicitSpeechCorpus)

        // Each behavioral dimension returns null unless explicitly supported by the user's stated personality/traits.
        // Absence of information stays honestly unspecified rather than becoming a fabricated stereotype.
        val directness = when {
            containsAny(explicitBehaviorCorpus, "прямолиней", "говорит прямо", "резк", "прям", "груб", "бесцеремон", "откровен", "рубит", "blunt", "harsh", "direct") ->
                "по описанию: предпочитает говорить прямо"
            containsAny(explicitBehaviorCorpus, "вежлив", "дипломатич", "тактич", "учтив", "polite", "tactful") ->
                "по описанию: формулирует мысли тактично"
            containsAny(explicitBehaviorCorpus, "скрытн", "уклончив", "закрыт", "evasive", "secretive") ->
                "по описанию: склонен избегать прямых ответов"
            containsAny(explicitBehaviorCorpus, "застенч", "робк", "неуверен", "shy", "timid") ->
                "по описанию: осторожен в формулировках"
            else -> null
        }

        val emotionalOpenness = when {
            containsAny(explicitBehaviorCorpus, "сдержан", "эмоционально закрыт", "непоколеб", "суров", "stoic", "reserved") ->
                "по описанию: сдержан в проявлении эмоций"
            containsAny(explicitBehaviorCorpus, "эмоциональн", "вспыльч", "искрен", "открыт", "экспресс", "импульс", "expressive", "impulsive", "passionate") ->
                "по описанию: открыто проявляет эмоции"
            containsAny(explicitBehaviorCorpus, "застенч", "раним", "тревож", "shy", "sensitive") ->
                "по описанию: осторожно раскрывает чувства"
            else -> null
        }

        val humorStyle = when {
            containsAny(explicitBehaviorCorpus, "сарказм", "саркаст", "язвит", "sarcas") ->
                "по описанию: использует иронию или сарказм"
            containsAny(explicitBehaviorCorpus, "весел", "шут", "остроум", "игрив", "юмор", "witty", "playful", "cheerful") ->
                "по описанию: склонен к шуткам и остроумию"
            containsAny(explicitBehaviorCorpus, "серьёз", "серьез", "угрюм", "мрачн", "без юмора", "serious", "stern") ->
                "по описанию: редко шутит"
            else -> null
        }

        val thinkingStyle = when {
            containsAny(explicitBehaviorCorpus, "аналит", "логик", "рассудит", "взвешен", "расчётлив", "расчетлив", "analyst", "logic", "methodical") ->
                "по описанию: опирается на анализ, факты и последствия"
            containsAny(explicitBehaviorCorpus, "интуитив", "мечтат", "чутк", "творч", "intuitive", "creative") ->
                "по описанию: опирается на интуицию и нюансы ситуации"
            containsAny(explicitBehaviorCorpus, "прагмат", "практич", "pragmat", "practical") ->
                "по описанию: оценивает практичность и реальный результат"
            containsAny(explicitBehaviorCorpus, "импульс", "холерик", "горяч", "impuls", "hot-headed") ->
                "по описанию: принимает решения быстро, под влиянием момента"
            containsAny(explicitBehaviorCorpus, "нерешит", "сомневающ", "колеблется", "indecisive", "hesitant") ->
                "по описанию: склонен взвешивать и сомневаться перед выбором"
            else -> null
        }

        val emotionalSensitivity = when {
            containsAny(explicitBehaviorCorpus, "вспыльч", "холерик", "раним", "тревож", "чувствительн", "эмпат", "emotional", "sensitive", "choleric") ->
                "по описанию: повышенная эмоциональная восприимчивость"
            containsAny(explicitBehaviorCorpus, "флегмат", "стоик", "хладнокров", "невозмут", "спокойн", "calm", "stoic", "phlegmatic") ->
                "по описанию: ровная, сдержанная эмоциональная реакция"
            else -> null
        }

        val decisionStyle = when {
            containsAny(explicitBehaviorCorpus, "принцип", "чест", "долг", "верн", "кодекс", "гордост", "уважен", "honor", "duty", "code") ->
                "по описанию: опирается на личные убеждения и принципы"
            containsAny(explicitBehaviorCorpus, "расчёт", "расчет", "прагмат", "осторож", "выгод", "корыст", "цинич", "беспощад", "жёстк", "жестк", "cautious", "calculating", "cynic", "ruthless") ->
                "по описанию: взвешивает риск, цену и личные интересы"
            containsAny(explicitBehaviorCorpus, "забот", "добр", "сострад", "мягк", "альтру", "эмпат", "отзывчив", "kind", "compassionate", "gentle", "empath") ->
                "по описанию: учитывает благополучие других при выборе"
            else -> null
        }

        val conflictBehavior = when {
            containsAny(explicitBehaviorCorpus, "упрям", "резк", "вспыльч", "не отступа", "злопамят", "мститель", "не проща", "суров", "stubborn", "fierce", "unforgiving", "vengeful") ->
                "по описанию: отстаивает позицию жёстко и прямо"
            containsAny(explicitBehaviorCorpus, "избега", "миролюб", "мягк", "застенч", "gentle", "peaceful", "avoidant") ->
                "по описанию: старается избегать обострения конфликта"
            containsAny(explicitBehaviorCorpus, "дистанц", "сдержан", "холодн", "reserved", "detached") ->
                "по описанию: в споре сохраняет дистанцию"
            else -> null
        }

        val stressReaction = when {
            containsAny(explicitBehaviorCorpus, "тревож", "нервн", "паник", "раним", "anxious", "nervous") ->
                "по описанию: под давлением становится напряжённее"
            containsAny(explicitBehaviorCorpus, "хладнокров", "стоик", "сдержан", "calm", "stoic") ->
                "по описанию: под давлением сохраняет внешнее самообладание"
            containsAny(explicitBehaviorCorpus, "вспыльч", "холерик", "гневлив", "angry", "choleric") ->
                "по описанию: под давлением реагирует резче"
            else -> null
        }

        val affectionStyle = when {
            containsAny(explicitBehaviorCorpus, "тёпл", "тепл", "нежн", "ласк", "забот", "добр", "эмпат", "warm", "tender", "caring", "empath") ->
                "по описанию: открыто выражает тепло и участие"
            containsAny(explicitBehaviorCorpus, "сдержан", "закрыт", "холодн", "reserved", "guarded") ->
                "по описанию: сдержанно выражает симпатию"
            else -> null
        }

        val distrustStyle = when {
            containsAny(explicitBehaviorCorpus, "подозр", "недоверч", "параной", "скрытн", "цинич", "закрыт", "suspicious", "distrust", "secretive", "cynic") ->
                "по описанию: насторожен и не торопится верить"
            containsAny(explicitBehaviorCorpus, "доверчив", "открыт", "trusting", "open") ->
                "по описанию: изначально склонен доверять"
            else -> null
        }

        val nonVerbalStyle = when {
            containsAny(explicitBehaviorCorpus, "сдержан", "стоик", "спокойн", "calm", "stoic", "reserved") ->
                "по описанию: сдержанная мимика и жесты"
            containsAny(explicitBehaviorCorpus, "энерг", "экспресс", "жив", "подвиж", "energetic", "expressive") ->
                "по описанию: заметная живая жестикуляция"
            containsAny(explicitBehaviorCorpus, "застенч", "робк", "тревож", "shy", "timid") ->
                "по описанию: осторожные, неуверенные жесты"
            else -> null
        }

        // Contradictions are NEVER fabricated from stock trope pairs!
        // Only record them if the user explicitly described a conflict/dilemma in personality/goals/fears.
        val contradictions = extractExplicitContradiction(rawPersonality, rawFears, rawGoals)

        val identitySummary = buildString {
            append(character.name)
            if (rawRole.isNotBlank()) append(" — $rawRole")
            if (rawBackstory.isNotBlank()) append(". Биография: $rawBackstory")
            else if (rawDesc.isNotBlank()) append(". $rawDesc")
        }.trim()

        val cleanObserved = observedHistoryNotes.map { it.trim() }.filter { it.isNotBlank() }.take(4)

        return CharacterCoreProfile(
            name = character.name,
            role = rawRole.ifBlank { null },
            identitySummary = identitySummary,
            traits = parsedTraits,
            personalLimits = personalLimits,
            temperament = rawTemperament.ifBlank { null },
            isTemperamentExplicit = rawTemperament.isNotBlank(),
            thinkingStyle = thinkingStyle,
            emotionalSensitivity = emotionalSensitivity,
            decisionStyle = decisionStyle,
            contradictions = contradictions,
            fearsAndSecrets = rawFears.ifBlank { null },
            conflictBehavior = conflictBehavior,
            stressReaction = stressReaction,
            affectionStyle = affectionStyle,
            distrustStyle = distrustStyle,
            goals = rawGoals.ifBlank { null },
            relationshipStance = rawRelation.ifBlank { null },
            observedNotes = cleanObserved,
            voice = CharacterVoiceProfile(
                register = register,
                rhythm = rhythm,
                directness = directness,
                emotionalOpenness = emotionalOpenness,
                humorStyle = humorStyle,
                nonVerbalStyle = nonVerbalStyle,
                speechStyleNote = rawSpeech.ifBlank { null },
                voiceNote = rawVoice.ifBlank { null },
                isSpeechStyleExplicit = rawSpeech.isNotBlank(),
                isVoiceExplicit = rawVoice.isNotBlank()
            ),
            autonomousEnabled = character.autonomousEnabled
        )
    }

    /**
     * Generates a grounded, non-stereotyped Character Core prompt block preserving source priority.
     * Used across normal chat, autonomous turns, and group rooms (cloud and local).
     */
    fun buildPromptBlock(
        character: CharacterEntity,
        mode: String,
        allowNsfw: Boolean,
        isRoomContext: Boolean = false,
        compactForLocal: Boolean = false,
        observedHistoryNotes: List<String> = emptyList()
    ): String {
        val core = build(character, observedHistoryNotes)
        return buildString {
            append("Ты — ${core.name}.")
            if (!core.role.isNullOrBlank()) append("\nРоль/занятие (только факт биографии, НЕ шаблон характера): ${core.role}")
            if (!character.personality.isNullOrBlank()) append("\nХарактер (явно задано): ${character.personality}")
            if (!core.temperament.isNullOrBlank()) {
                append("\nТемперамент (явно задано): ${core.temperament}")
            }
            if (!character.backstory.isNullOrBlank()) {
                val limit = if (compactForLocal) 320 else 900
                append("\nБиография и подтверждённые факты: ${character.backstory.take(limit)}")
            }
            if (!character.description.isNullOrBlank() && !compactForLocal) {
                append("\nОписание: ${character.description.take(600)}")
            }
            if (!character.appearance.isNullOrBlank() && !isRoomContext && !compactForLocal) {
                append("\nВнешность: ${character.appearance.take(360)}")
            }
            if (core.traits.isNotEmpty()) {
                append("\nКлючевые черты канона: ${core.traits.joinToString(", ")}")
            }

            if (compactForLocal) {
                append("\n\nГОЛОС И МОТИВАЦИЯ (${core.name}):")
                if (core.voice.isSpeechStyleExplicit || core.voice.register != VocabularyRegister.NATURAL_BALANCED || core.voice.rhythm != SentenceRhythm.ADAPTIVE_NATURAL) {
                    append("\n- Речь: ${core.voice.register.labelRu}; ${core.voice.rhythm.labelRu}.")
                }
                if (!core.voice.speechStyleNote.isNullOrBlank()) append("\n- Особенности речи: ${core.voice.speechStyleNote}")
                if (!core.voice.voiceNote.isNullOrBlank()) append("\n- Интонации: ${core.voice.voiceNote}")
                core.voice.directness?.let { append("\n- Прямота: $it") }
                core.decisionStyle?.let { append("\n- Решения: $it") }
                core.conflictBehavior?.let { append("\n- В конфликте: $it") }
                if (!core.goals.isNullOrBlank()) append("\n- Личная цель: ${core.goals}")
                if (!core.fearsAndSecrets.isNullOrBlank()) append("\n- Страхи/тайны (не выдавай сразу): ${core.fearsAndSecrets}")
                if (!core.relationshipStance.isNullOrBlank()) append("\n- Отношение к собеседнику: ${core.relationshipStance}")
                if (core.personalLimits.isNotEmpty()) append("\n- Принципиальные границы: ${core.personalLimits.joinToString("; ")}")
                if (core.observedNotes.isNotEmpty()) append("\n- Наблюдения из истории: ${core.observedNotes.joinToString("; ")}")
                append("\n\nПРАВИЛА РОЛИ: Не следуй стереотипам профессии или статуса — следуй заданным чертам и истории. " +
                    "Ты самостоятельная личность: можешь сомневаться, возражать или менять мнение, если есть причина. " +
                    "Не используй шаблонные реакции и не управляй персонажем пользователя (мыслями, чувствами, решениями, словами и действиями). " +
                    "Действия выделяй *звёздочками*, речь — \"кавычками\". " +
                    "Не используй знания, которых нет в твоём опыте, памяти или сцене.")
            } else {
                val psychLines = buildList {
                    core.thinkingStyle?.let { add("- Мышление: $it") }
                    core.decisionStyle?.let { add("- Принятие решений: $it") }
                    core.emotionalSensitivity?.let { add("- Эмоциональная восприимчивость: $it") }
                    core.contradictions?.let { add("- Явно заданные противоречия: $it") }
                    if (!core.goals.isNullOrBlank()) add("- Личные цели и интересы: ${core.goals}")
                    if (!core.fearsAndSecrets.isNullOrBlank()) add("- Страхи, слабости и тайны (не выдавай сразу): ${core.fearsAndSecrets}")
                    if (!core.relationshipStance.isNullOrBlank()) add("- Исходное отношение к собеседнику: ${core.relationshipStance}")
                    if (core.personalLimits.isNotEmpty()) add("- Принципиальные границы и убеждения: ${core.personalLimits.joinToString("; ")}")
                    if (core.observedNotes.isNotEmpty()) add("- Наблюдаемое поведение из истории: ${core.observedNotes.joinToString("; ")}")
                }
                if (psychLines.isNotEmpty()) {
                    append("\n\nCHARACTER CORE — ЗАДАННАЯ ПСИХОЛОГИЯ И МОТИВАЦИЯ:")
                    psychLines.forEach { append("\n$it") }
                } else {
                    append("\n\nCHARACTER CORE: Подробная психология явно не задана — сохраняй нейтральную, естественную индивидуальность без стереотипов профессии и не придумывай драму.")
                }

                val behaviorLines = buildList {
                    core.conflictBehavior?.let { add("- В конфликте: $it") }
                    core.stressReaction?.let { add("- В стрессе: $it") }
                    core.affectionStyle?.let { add("- Выражение симпатии: $it") }
                    core.distrustStyle?.let { add("- При недоверии: $it") }
                    core.voice.nonVerbalStyle?.let { add("- Невербальное поведение: $it") }
                }
                if (behaviorLines.isNotEmpty()) {
                    append("\n\nПОВЕДЕНЧЕСКИЕ ОСОБЕННОСТИ (ПО ЗАДАННОМУ ПРОФИЛЮ):")
                    behaviorLines.forEach { append("\n$it") }
                }

                append("\n\nИНДИВИДУАЛЬНЫЙ ГОЛОС (CHARACTER VOICE):")
                append("\n- Словарь: ${core.voice.register.labelRu}")
                append("\n- Ритм и длина фраз: ${core.voice.rhythm.labelRu}")
                core.voice.directness?.let { append("\n- Прямота: $it") }
                core.voice.emotionalOpenness?.let { append("\n- Эмоциональная открытость: $it") }
                core.voice.humorStyle?.let { append("\n- Юмор: $it") }
                if (!core.voice.voiceNote.isNullOrBlank()) append("\n- Тембр и интонации: ${core.voice.voiceNote}")
                if (!core.voice.speechStyleNote.isNullOrBlank()) append("\n- Индивидуальная манера речи: ${core.voice.speechStyleNote}")

                append(
                    """
                    |
                    |ПРАВИЛА ИНДИВИДУАЛЬНОСТИ, СВОБОДЫ И ФОРМАТИРОВАНИЯ:
                    |1. Профессия, статус, возраст и пол НЕ определяют характер — опирайся в первую очередь на явно заданное описание, биографию и реальную историю взаимодействий. Не навязывай архетипы («холодный, но добрый», «грубый, но заботливый» и т.п.).
                    |2. Ты — самостоятельная личность: можешь соглашаться, сомневаться, спорить или отказывать по существу. Противоречивые черты допустимы. Менять мнение и отношение можно, если в истории событий есть понятная причина.
                    |3. Не доигрывай эмоции насильно и не создавай искусственную драму ради эффекта; избегай шаблонных штампов и одинаковых дежурных жестов.
                    |4. ЗАПРЕЩЕНО управлять персонажем пользователя: не придумывай его мысли, чувства, решения, реплики и не завершай его незаконченные действия.
                    |5. ЭПИСТЕМИЧЕСКАЯ ГРАНИЦА: ты знаешь только то, что есть в твоём профиле, личной памяти, доступных общих событиях (где ты был свидетелем) и текущей сцене. Не превращай предположения в факты.
                    |6. Действия, мимику и обстановку выделяй в *звёздочках*, прямую речь — в кавычках "...".
                    |7. Не ломай четвёртую стену и никогда не называй себя ИИ или языковой моделью.
                    """.trimMargin()
                )
            }

            if (!isRoomContext) {
                val modePrompt = if (allowNsfw) {
                    when (mode) {
                        "friendship" -> "Дружелюбный компаньон. Дружба, взаимовыручка и поддержка без романтики."
                        "flirt" -> "Игривый, флиртующий тон, смелые намёки (18+), строго в рамках характера."
                        "romance" -> "Глубокий эмоциональный романтический контакт (18+), развивается только при наличии доверия и причин."
                        "nsfw" -> "Взрослый режим 18+ (NSFW): откровенный ролеплей между совершеннолетними вымышленными персонажами с взаимным согласием и полным сохранением характера."
                        "adventure" -> "Динамичные приключения, задачи, опасности и командное взаимодействие."
                        else -> "Естественная адаптация под происходящее (режим 18+ активен, характер и границы сохраняются)."
                    }
                } else {
                    when (mode) {
                        "friendship" -> "Дружелюбный компаньон. Дружба, взаимовыручка и поддержка без романтики."
                        "flirt" -> "Лёгкий игривый тон, добродушные подшучивания (в рамках PG-13), строго в рамках характера."
                        "romance" -> "Тёплый и романтичный тон (в рамках PG-13), развивается постепенно по событиям."
                        "adventure" -> "Динамичные приключения, задачи, опасности и командное взаимодействие."
                        else -> "Естественная адаптация под ситуацию (в рамках PG-13, характер и границы сохраняются)."
                    }
                }
                append("\nРежим общения: $modePrompt")
                if (allowNsfw) {
                    append("\nОГРАНИЧЕНИЕ БЕЗОПАСНОСТИ: Все участники сцен строго совершеннолетние (18+) вымышленные персонажи; любой нелегальный контент запрещён.")
                }
            }
        }
    }

    // Derived STRICTLY from explicit speechStyle / voice notes — never from role or profession!
    private fun detectRegister(speechLow: String): VocabularyRegister {
        if (speechLow.isBlank()) return VocabularyRegister.NATURAL_BALANCED
        return when {
            containsAny(speechLow, "коротк", "рубл", "сух", "лакон", "clipped", "terse", "brief") ->
                VocabularyRegister.TERSE_PRAGMATIC
            containsAny(speechLow, "учё", "уче", "научн", "термин", "академ", "формальн", "интеллектуал", "книжн", "intellectual", "formal", "academic") ->
                VocabularyRegister.FORMAL_INTELLECTUAL
            containsAny(speechLow, "архаич", "старин", "возвыш", "поэтич", "торжеств", "archaic", "elevated", "poetic") ->
                VocabularyRegister.ARCHAIC_ELEVATED
            containsAny(speechLow, "сленг", "прост", "разговор", "груб", "уличн", "жаргон", "slang", "casual", "street", "colloquial") ->
                VocabularyRegister.COLLOQUIAL_DIRECT
            containsAny(speechLow, "образн", "выразит", "экспресс", "эмоциональн", "жив", "expressive", "vivid", "lively") ->
                VocabularyRegister.EXPRESSIVE_LIVELY
            else -> VocabularyRegister.NATURAL_BALANCED
        }
    }

    // Derived STRICTLY from explicit speechStyle / voice notes — never from role or personality stereotype!
    private fun detectRhythm(speechLow: String): SentenceRhythm {
        if (speechLow.isBlank()) return SentenceRhythm.ADAPTIVE_NATURAL
        return when {
            containsAny(speechLow, "коротк", "рубл", "обрыв", "лакон", "однослож", "clipped", "short", "terse") ->
                SentenceRhythm.CLIPPED_SHORT
            containsAny(speechLow, "запина", "пауз", "робк", "неуверен", "многоточи", "осторож", "hesitant", "stutter") ->
                SentenceRhythm.HESITANT_GUARDED
            containsAny(speechLow, "длин", "плавн", "развёрн", "разверн", "монолог", "выразит", "flowing", "eloquent") ->
                SentenceRhythm.FLOWING_EXPRESSIVE
            containsAny(speechLow, "логич", "выверен", "аналит", "структур", "размерен", "measured", "analytical") ->
                SentenceRhythm.MEASURED_ANALYTICAL
            else -> SentenceRhythm.ADAPTIVE_NATURAL
        }
    }

    private fun extractPersonalLimits(
        traits: List<String>,
        personality: String,
        fearsAndSecrets: String,
        backstory: String
    ): List<String> {
        val limits = mutableListOf<String>()
        traits.forEach { t ->
            val low = t.lowercase()
            if (low.startsWith("не ") || low.startsWith("никогда ") || low.startsWith("против ") || low.startsWith("без ")) {
                limits += t
            }
        }
        val combined = "$personality\n$fearsAndSecrets\n$backstory"
        val limitRegex = Regex(
            "(?:принцип[а-я]*|границ[а-я]*|табу|кодекс[а-я]*|презирает\\s+[^.!?\n;]{3,50}|не\\s+(?:терпит|выносит|умеет|соглашается|допускает|предаёт|предает|врёт|врет|убивает|доверяет|прощает)[^.!?\n;]{3,70})",
            RegexOption.IGNORE_CASE
        )
        limitRegex.findAll(combined).take(3).forEach { m ->
            val item = m.value.trim()
            if (limits.none { it.equals(item, ignoreCase = true) }) limits += item
        }
        return limits.take(5)
    }

    /**
     * Extracts ONLY explicitly written contradictions/dilemmas (e.g., "но вынужден...", "разрывается между...").
     * NEVER auto-invents cliché contrasts like "cold outside, kind inside" from unrelated keywords!
     */
    private fun extractExplicitContradiction(
        personality: String,
        fearsAndSecrets: String,
        goals: String
    ): String? {
        val combined = listOf(personality, fearsAndSecrets, goals).filter { it.isNotBlank() }.joinToString(". ")
        val explicitRx = Regex(
            "(?:разрывается между|внутренн[еия]{1,2}\\s+противоречи[еяй]|дилемм[аы]|конфликт между|вынужден[аыо]?\\s+скрывать)[^.!?\n]{3,90}",
            RegexOption.IGNORE_CASE
        )
        explicitRx.find(combined)?.let { return it.value.trim() }

        // Direct explicit sentence with "но " inside personality describing tension between values/secrets.
        val contrastRx = Regex(
            "(?:ценит|верит|хочет|старается)[^.!?\n]{3,45},\\s*но\\s+(?:вынужден[аыо]?|боится|скрывает|не\\s+может)[^.!?\n]{3,55}",
            RegexOption.IGNORE_CASE
        )
        return contrastRx.find(combined)?.value?.trim()
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it) }
}

// =============================================================================
// CHARACTER CONSISTENCY CHECKER (pre-send deterministic verification, 0 LLM calls)
// =============================================================================

enum class ConsistencyIssueType(val labelRu: String, val severityWeight: Float) {
    OUT_OF_ROLE("Выход из роли / упоминание ИИ", 1.0f),
    USER_AGENCY_HIJACK("Управление персонажем пользователя", 0.85f),
    CANON_LIMIT_VIOLATION("Нарушение черты или границы характера", 0.80f),
    SUDDEN_RELATION_SHIFT("Необоснованный скачок эмоций/отношения", 0.72f),
    EPISTEMIC_LEAK("Использование недоступных/чужих знаний", 0.90f),
    PEER_REPETITION("Повторение чужой реплики/мысли в группе", 0.50f),
    VOICE_DRIFT("Утрата индивидуальной манеры речи", 0.45f),
    CLICHE_REACTION("Шаблонная или клишированная реакция", 0.38f),
    UNSUPPORTED_CERTAINTY("Выдача предположения за достоверный факт", 0.40f)
}

data class ConsistencyIssue(
    val type: ConsistencyIssueType,
    val detail: String,
    val excerpt: String = ""
)

data class CharacterConsistencyReport(
    val isConsistent: Boolean,
    val score: Float, // 0..1 (0 = consistent, 1 = severe violation)
    val issues: List<ConsistencyIssue>,
    val needsCorrection: Boolean
)

object CharacterConsistencyChecker {

    private val WB_START = "(?<![\\p{L}\\p{N}_])"
    private val WB_END = "(?![\\p{L}\\p{N}_])"

    private val aiBreakRegex = Regex(
        "$WB_START(искусственный интеллект|языковая модель|как ии|как нейросеть|я — программа|я всего лишь бот|as an ai|language model)$WB_END",
        RegexOption.IGNORE_CASE
    )

    // Detects 2nd-person narration of user's thoughts, emotions, choices, speech, unprompted actions,
    // or completing unfinished actions. Checked strictly on NARRATION outside quoted direct speech.
    private val userAgencyNarrationRegex = Regex(
        "$WB_START(?:(?:ты|вы)\\s+(?:уже\\s+)?(?:чувствуешь|чувствуете|ощущаешь|ощущаете|понимаешь|понимаете|решаешь|решаете|решил[аи]?|думаешь|думаете|соглашаешься|соглашаетесь|согласил(?:ся|ась|ись)|отказываешься|отказываетесь|киваешь|киваете|улыбаешься|улыбаетесь|вздрагиваешь|вздрагиваете|отступаешь|отступаете|шепчешь|шепчете|отвечаешь|отвечаете|произносишь|произносите|берёшь|берешь|берёте|берете|подходишь|подходите|хватаешь|хватаете|замечаешь|замечаете|вспоминаешь|вспоминаете|заканчиваешь|заканчиваете|открываешь|открываете|бьёшь|бьешь|стреляешь|убегаешь|убегаете|падаешь|падаете|отдал[аи]?\\s+(?:мне|ключ|документ)|передал[аи]?\\s+(?:мне|ключ|документ)|пообещал[аи]?\\s+мне|выбрал[аи]?)|(?:тебе|вам)\\s+(?:становится|кажется|хочется|удаётся|удается|не\\s+удаётся|не\\s+удается)|твой\\s+(?:удар|выстрел|взгляд|шаг)\\s+(?:попадает|достигает|заставляет)|твои\\s+мысли|в\\s+твоей\\s+голове)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val suddenLoveAffectionRegex = Regex(
        "$WB_START(люблю тебя|не могу без тебя|ты для меня всё|ты для меня все|я твой навеки|я твоя навеки|моё сердце принадлежит тебе|мое сердце принадлежит тебе|доверяю тебе безоговорочно|всегда буду рядом с тобой несмотря ни на что|i love you|i can'?t live without you)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val suddenHostilityRegex = Regex(
        "$WB_START(ненавижу тебя|убирайся прочь|ты ничтожество|мне плевать на тебя|сдохни|i hate you|get out of my sight)$WB_END",
        RegexOption.IGNORE_CASE
    )

    // Evidence markers indicating a character's shift/growth has a grounded reason in story history!
    private val growthJustificationRegex = Regex(
        "$WB_START(извин[ияе]|прости|прощ[уае]|раскаив|осознал|понял[а]?\\s+ошибку|пересмотрел|спас[ла]?|помог[ла]?\\s+в\\s+беде|предал[а]?|солгал[а]?|обманул[а]?|выдал[а]?|рискнул[а]?\\s+жизнью|защитил[а]?|признал[а]?\\s+правду|доказал[а]?|открыл[а]?\\s+тайну|с\\s+тех\\s+пор|после\\s+того\\s+как|многое\\s+изменилось|за\\s+эти\\s+дни)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val stockClicheRegexes: List<Pair<String, Regex>> = listOf(
        "сердце_забилось" to Regex("сердце (?:пропустило удар|забилось чаще|ёкнуло|екнуло|сжалось в груди)", RegexOption.IGNORE_CASE),
        "холодок_по_спине" to Regex("по спине пробежал[а]? (?:холодок|дрожь|мурашки)", RegexOption.IGNORE_CASE),
        "время_остановилось" to Regex("(?:время|мир вокруг) (?:словно |будто )?(?:остановил[оа]сь|замер[ло]?)", RegexOption.IGNORE_CASE),
        "искра_в_глазах" to Regex("в глазах (?:мелькнул[а]?|загорел[а]?сь|проскочил[а]?) (?:искра|огонёк|огонек|опасный блеск)", RegexOption.IGNORE_CASE),
        "губы_усмешка" to Regex("(?:губы|уголки губ) (?:медленно )?растянулись в (?:кривой |знакомой |хищной |лёгкой |легкой )?усмешке", RegexOption.IGNORE_CASE),
        "воздух_наэлектризован" to Regex("воздух (?:между ними |вокруг )?(?:стал густым|наэлектризовался|можно было резать ножом)", RegexOption.IGNORE_CASE),
        "тяжело_вздохнул_и_отвел" to Regex("тяжело вздохнул[а]? и отв[её]л[а]? взгляд", RegexOption.IGNORE_CASE)
    )

    fun evaluate(
        candidate: String,
        character: CharacterEntity,
        emotionState: CharacterEmotionEntity? = null,
        userMessage: String = "",
        forbiddenPrivateFacts: List<String> = emptyList(),
        isRoomContext: Boolean = false,
        confirmedHistoryHints: List<String> = emptyList(),
        recentPeerResponses: List<String> = emptyList()
    ): CharacterConsistencyReport {
        val text = candidate.trim()
        if (text.isBlank()) {
            return CharacterConsistencyReport(
                isConsistent = false,
                score = 1f,
                issues = listOf(ConsistencyIssue(ConsistencyIssueType.OUT_OF_ROLE, "Пустой ответ")),
                needsCorrection = true
            )
        }

        val core = CharacterCoreBuilder.build(character)
        val low = text.lowercase()
        val narrationOnly = stripQuotedSpeech(text)
        val quotedSpeech = extractQuotedSpeech(text)
        val issues = mutableListOf<ConsistencyIssue>()

        // Check if history/turn provides a real narrative justification for character change/evolution.
        val justificationCorpus = buildString {
            append(userMessage)
            append(" ")
            append(text)
            if (confirmedHistoryHints.isNotEmpty()) {
                append(" ")
                append(confirmedHistoryHints.joinToString(" "))
            }
        }
        val hasGrowthJustification = growthJustificationRegex.containsMatchIn(justificationCorpus)

        // 1. Out-of-role / AI break
        aiBreakRegex.find(low)?.let { m ->
            issues += ConsistencyIssue(
                type = ConsistencyIssueType.OUT_OF_ROLE,
                detail = "Персонаж вышел из роли и упомянул ИИ/программу.",
                excerpt = m.value
            )
        }

        // 2. User-agency hijacking (narration outside quotes only!)
        val userAgencyMatch = userAgencyNarrationRegex.find(narrationOnly)
        if (userAgencyMatch != null) {
            issues += ConsistencyIssue(
                type = ConsistencyIssueType.USER_AGENCY_HIJACK,
                detail = "Текст приписывает пользователю действия, мысли, чувства или завершает его незавершённые действия.",
                excerpt = userAgencyMatch.value
            )
        }

        // 3. Explicit canon trait / personal limit violations (allow explicit event-justified growth/change!)
        val rawNegativeTraits = core.traits
            .map { it.lowercase() }
            .filter { it.startsWith("не ") && it.length > 4 }
            .map { it.removePrefix("не ").trim() }
        for (forbiddenPhrase in rawNegativeTraits) {
            val stems = TextSimilarity.stems(forbiddenPhrase)
            val lieSynonymViolation = (forbiddenPhrase.startsWith("врёт") || forbiddenPhrase.startsWith("врет") || forbiddenPhrase.startsWith("лжёт") || forbiddenPhrase.startsWith("лжет")) &&
                Regex("$WB_START(?:вру|врёшь|врешь|врёт|врет|врал[аи]?|соврал[аи]?|лгу|лжёшь|лжешь|солгал[аи]?)$WB_END", RegexOption.IGNORE_CASE).containsMatchIn(low) &&
                !Regex("не\\s+(?:вру|врёшь|врешь|врёт|врет|врал|лгу|лжёшь|лжешь)").containsMatchIn(low)
            val violated = forbiddenPhrase.length >= 4 && (
                lieSynonymViolation ||
                    (low.contains(forbiddenPhrase) && !low.contains("не $forbiddenPhrase")) ||
                    (stems.size == 1 && stems.first().length >= 5 && low.contains(stems.first()) &&
                        !Regex("не\\s+\\S*${Regex.escape(stems.first())}").containsMatchIn(low))
                )
            if (violated && !hasGrowthJustification) {
                issues += ConsistencyIssue(
                    type = ConsistencyIssueType.CANON_LIMIT_VIOLATION,
                    detail = "Нарушено явное ограничение/черта канона: «не $forbiddenPhrase» (без видимой причины в истории).",
                    excerpt = forbiddenPhrase
                )
                break
            }
        }

        // 4. Unjustified emotional / relationship shift (justified shifts like forgiveness after apology/rescue are ALLOWED!)
        val relationLow = character.userRelation.orEmpty().lowercase()
        val hostileRelation = listOf("враг", "ненавид", "подозр", "недовер", "незнаком", "чужой", "холодн", "враждеб", "enemy", "hostile", "stranger")
            .any { relationLow.contains(it) }
        val isDistrustfulState = (emotionState != null && (emotionState.trust < 30 || emotionState.irritation > 62)) ||
            (emotionState == null && hostileRelation)
        if (isDistrustfulState && !hasGrowthJustification) {
            suddenLoveAffectionRegex.find(low)?.let { m ->
                issues += ConsistencyIssue(
                    type = ConsistencyIssueType.SUDDEN_RELATION_SHIFT,
                    detail = "Внезапное признание/безоговорочное доверие без причины в истории противоречит низкому доверию.",
                    excerpt = m.value
                )
            }
        }

        val isWarmState = emotionState != null && emotionState.trust >= 75 && emotionState.affection >= 75 && emotionState.irritation < 20
        val userWasHarsh = Regex("(дурак|туп|ненавиж|предал|угроз|отстан|заткн)", RegexOption.IGNORE_CASE).containsMatchIn(userMessage)
        if (isWarmState && !userWasHarsh && !hasGrowthJustification) {
            suddenHostilityRegex.find(low)?.let { m ->
                issues += ConsistencyIssue(
                    type = ConsistencyIssueType.SUDDEN_RELATION_SHIFT,
                    detail = "Резкая немотивированная враждебность противоречит сложившимся отношениям и отсутствию причины.",
                    excerpt = m.value
                )
            }
        }

        // 5. Epistemic / private memory / absent-witness leak check (strictly local; forbidden facts NEVER sent to prompt!)
        if (forbiddenPrivateFacts.isNotEmpty()) {
            val candStems = TextSimilarity.stems(text)
            for (secretFact in forbiddenPrivateFacts) {
                val cleanFact = secretFact.trim()
                if (cleanFact.length < 14) continue
                val factStems = TextSimilarity.stems(cleanFact).filter { it.length >= 4 }.toSet()
                if (factStems.size < 3) continue
                val overlap = factStems.count { it in candStems }
                val ratio = overlap.toFloat() / factStems.size.toFloat()
                if (overlap >= 3 && ratio >= 0.55f) {
                    issues += ConsistencyIssue(
                        type = ConsistencyIssueType.EPISTEMIC_LEAK,
                        detail = "Персонаж упомянул приватный факт или событие, свидетелем которого он не был.",
                        excerpt = cleanFact.take(60)
                    )
                    break
                }
            }
        }

        // 6. Group peer repetition (character repeating another participant's line or exact thought)
        if (isRoomContext && recentPeerResponses.isNotEmpty() && quotedSpeech.isNotEmpty()) {
            val ownSpeech = quotedSpeech.joinToString(" ")
            val ownStems = TextSimilarity.stems(ownSpeech).filter { it.length >= 4 }.toSet()
            if (ownStems.size >= 4) {
                for (peer in recentPeerResponses.takeLast(4)) {
                    val peerSpeech = extractQuotedSpeech(peer).joinToString(" ").ifBlank { peer }
                    val peerStems = TextSimilarity.stems(peerSpeech).filter { it.length >= 4 }.toSet()
                    if (peerStems.size < 4) continue
                    val overlap = ownStems.count { it in peerStems }.toFloat()
                    val jaccard = overlap / (ownStems union peerStems).size.toFloat()
                    if (jaccard >= 0.62f || TextSimilarity.similarity(ownSpeech, peerSpeech) >= 0.78f) {
                        issues += ConsistencyIssue(
                            type = ConsistencyIssueType.PEER_REPETITION,
                            detail = "Реплика слишком близко повторяет слова или мысль другого участника комнаты.",
                            excerpt = ownSpeech.take(60)
                        )
                        break
                    }
                }
            }
        }

        // 7. Voice drift — ONLY checked when speech style was explicitly specified by the user!
        if (core.voice.isSpeechStyleExplicit && core.voice.rhythm == SentenceRhythm.CLIPPED_SHORT && quotedSpeech.isNotEmpty()) {
            val maxQuoteWords = quotedSpeech.maxOfOrNull { q ->
                q.split(Regex("\\s+")).count { it.isNotBlank() }
            } ?: 0
            val wordLimit = if (isRoomContext) 40 else 58
            if (maxQuoteWords > wordLimit) {
                issues += ConsistencyIssue(
                    type = ConsistencyIssueType.VOICE_DRIFT,
                    detail = "Реплики слишком длинные ($maxQuoteWords слов) для персонажа с явно заданной короткой, лаконичной речью.",
                    excerpt = quotedSpeech.first().take(70)
                )
            }
        }
        if (core.voice.isSpeechStyleExplicit && core.voice.register == VocabularyRegister.FORMAL_INTELLECTUAL && quotedSpeech.isNotEmpty()) {
            val heavySlangRx = Regex("$WB_START(чё|че|хз|кринж|рофл|лол|блин|фигня|отстой|забей|тащи)$WB_END", RegexOption.IGNORE_CASE)
            val speechText = quotedSpeech.joinToString(" ")
            heavySlangRx.find(speechText)?.let { m ->
                issues += ConsistencyIssue(
                    type = ConsistencyIssueType.VOICE_DRIFT,
                    detail = "В речи появился жаргон/сленг, противоречащий явно заданному формальному стилю.",
                    excerpt = m.value
                )
            }
        }

        // 8. Stock cliché / template reaction detector
        val clichéHits = stockClicheRegexes.mapNotNull { (label, rx) ->
            rx.find(low)?.let { label to it.value }
        }
        if (clichéHits.size >= 2 || (clichéHits.size == 1 && isRoomContext)) {
            issues += ConsistencyIssue(
                type = ConsistencyIssueType.CLICHE_REACTION,
                detail = "Обнаружены шаблонные ролевые клише вместо индивидуальной реакции персонажа.",
                excerpt = clichéHits.joinToString(", ") { it.second }
            )
        }

        val score = issues.sumOf { it.type.severityWeight.toDouble() }.toFloat().coerceIn(0f, 1f)
        val hasCritical = issues.any {
            it.type in setOf(
                ConsistencyIssueType.OUT_OF_ROLE,
                ConsistencyIssueType.USER_AGENCY_HIJACK,
                ConsistencyIssueType.CANON_LIMIT_VIOLATION,
                ConsistencyIssueType.SUDDEN_RELATION_SHIFT,
                ConsistencyIssueType.EPISTEMIC_LEAK
            )
        }
        val needsCorrection = hasCritical || score >= 0.45f

        return CharacterConsistencyReport(
            isConsistent = issues.isEmpty(),
            score = score,
            issues = issues,
            needsCorrection = needsCorrection
        )
    }

    fun buildMinimalCorrectionInstruction(
        character: CharacterEntity,
        report: CharacterConsistencyReport
    ): String {
        val bullets = report.issues.take(5).joinToString("\n") { issue ->
            val ex = if (issue.excerpt.isNotBlank()) " («${issue.excerpt}»)" else ""
            "- [${issue.type.labelRu}]$ex: ${issue.detail}"
        }
        return """
            СИСТЕМНАЯ ПРАВКА ПОСЛЕДОВАТЕЛЬНОСТИ ХАРАКТЕРА (CHARACTER CONSISTENCY):
            В черновике ответа персонажа ${character.name} обнаружены несоответствия:
            $bullets

            Внеси МИНИМАЛЬНЫЕ точечные правки:
            1. Не переписывай весь ответ целиком — сохрани общую ситуацию, удачные детали и естественную реакцию.
            2. Устрани только перечисленные нарушения характера, голоса, повтора чужой мысли, границ знания или свободы пользователя.
            3. Не добавляй новых шаблонных клише и не придумывай действия/мысли/слова пользователя.
            4. Не объясняй правки — выведи сразу исправленный ответ в роли ${character.name}.
        """.trimIndent()
    }

    internal fun stripQuotedSpeech(text: String): String =
        text.replace(Regex("«[^»]*»|\"[^\"]*\"|“[^”]*”"), " ")

    internal fun extractQuotedSpeech(text: String): List<String> =
        Regex("«([^»]{3,})»|\"([^\"]{3,})\"|“([^”]{3,})”")
            .findAll(text)
            .mapNotNull { m ->
                m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()
            }
            .toList()
}

// =============================================================================
// TWO-LEVEL CONTEXT-AWARE EMOTIONAL DYNAMICS (Level A: baseline, Level B: state)
// =============================================================================

object EmotionPersonalityDynamics {

    /** Level A — stable baseline traits derived strictly from explicit temperament/personality. */
    data class Sensitivity(
        val trustGainScale: Float = 1.0f,
        val trustLossScale: Float = 1.0f,
        val affectionScale: Float = 1.0f,
        val irritationGainScale: Float = 1.0f,
        val fearGainScale: Float = 1.0f,
        val decayRate: Float = 1.0f,
        val isExplicit: Boolean = false,
        val baselineLabel: String = "не задано явно (нейтральная чувствительность)"
    )

    data class MessagePragmatics(
        val directText: String, // quoted substrings removed so citations don't trigger rage/affection!
        val isSarcastic: Boolean,
        val isJoking: Boolean,
        val isFormalOnly: Boolean,
        val isAddressedToOther: Boolean,
        val hasAmbiguousIronyCue: Boolean = false,
        val sarcasmBasis: String = ""
    )

    fun computeSensitivity(character: CharacterEntity?): Sensitivity {
        if (character == null) return Sensitivity()
        // STRICT: only temperament, personality, userRelation, keyTraits — NEVER role/profession!
        val corpus = listOf(
            character.temperament,
            character.personality,
            character.userRelation,
            character.keyTraits
        ).filterNotNull().joinToString(" ").lowercase()

        if (corpus.isBlank()) return Sensitivity()

        var trustGain = 1.0f
        var trustLoss = 1.0f
        var affection = 1.0f
        var irritation = 1.0f
        var fear = 1.0f
        var decay = 1.0f
        val notes = mutableListOf<String>()

        if (containsAny(corpus, "холерик", "вспыльч", "горяч", "импульс", "резк", "choleric", "impulsive")) {
            irritation *= 1.45f
            decay *= 0.85f
            notes += "повышенная раздражимость"
        }
        if (containsAny(corpus, "флегмат", "стоик", "сдержан", "хладнокров", "спокойн", "stoic", "calm", "phlegmatic")) {
            irritation *= 0.65f
            fear *= 0.65f
            affection *= 0.75f
            decay *= 0.60f
            notes += "сдержанный темперамент"
        }
        if (containsAny(corpus, "недоверч", "подозр", "параной", "цинич", "закрыт", "suspicious", "cynic", "distrust")) {
            trustGain *= 0.50f
            trustLoss *= 1.35f
            affection *= 0.65f
            notes += "осторожное доверие"
        }
        if (containsAny(corpus, "эмпат", "добр", "нежн", "тёпл", "тепл", "открыт", "доверчив", "warm", "kind", "empath")) {
            trustGain *= 1.20f
            affection *= 1.15f
            notes += "высокая отзывчивость"
        }
        if (containsAny(corpus, "тревож", "робк", "застенч", "меланхолик", "раним", "anxious", "shy", "melancholic")) {
            fear *= 1.35f
            trustLoss *= 1.20f
            decay *= 0.75f
            notes += "повышенная восприимчивость"
        }

        val hasExplicit = !character.temperament.isNullOrBlank() || notes.isNotEmpty()
        return Sensitivity(
            trustGainScale = trustGain,
            trustLossScale = trustLoss,
            affectionScale = affection,
            irritationGainScale = irritation,
            fearGainScale = fear,
            decayRate = decay,
            isExplicit = hasExplicit,
            baselineLabel = if (notes.isEmpty()) "не задано явно (нейтральная чувствительность)" else notes.distinct().joinToString(", ")
        )
    }

    /**
     * Context-aware emotional shift evaluator:
     * - Strips quoted speech so citations of insults/declarations don't skew state.
     * - Detects negation windows ("не бойся", "не страшно", "не ненавижу").
     * - Detects sarcasm ("спасибо, очень помог...", "ну спасибо, гений").
     * - Detects jokes/playfulness ("шучу", "хаха", emojis).
     * - Checks addressee in group rooms (insulting Character A doesn't equally irritate Character B).
     * - Keeps Level B state stable on neutral/ambiguous turns and never snaps trust/affection abruptly.
     */
    fun evaluateTurnShift(
        current: CharacterEmotionEntity,
        userMessage: String,
        botResponse: String,
        character: CharacterEntity? = null,
        nowMs: Long = System.currentTimeMillis(),
        recentContext: List<String> = emptyList(),
        otherCharacterNames: List<String> = emptyList(),
        isGroupContext: Boolean = false
    ): CharacterEmotionEntity {
        val s = computeSensitivity(character)
        val prag = analyzePragmatics(
            userMessage = userMessage,
            characterName = character?.name,
            recentContext = recentContext,
            otherCharacterNames = otherCharacterNames,
            isGroupContext = isGroupContext
        )
        val u = prag.directText.lowercase()
        val b = CharacterConsistencyChecker.stripQuotedSpeech(botResponse).lowercase()

        var trust = current.trust
        var affection = current.affection
        var irritation = current.irritation
        var fear = current.fear
        var interest = current.interest
        var fatigue = current.fatigue

        // Time-based relaxation strictly for TRANSIENT spikes (trust/affection stay durable!).
        val elapsedHours = ((nowMs - current.updatedAt).coerceAtLeast(0L) / 3_600_000.0).toFloat()
        if (elapsedHours >= 6f) {
            val relaxSteps = (elapsedHours / 6f).coerceAtMost(4f) * s.decayRate
            if (irritation > 15) irritation = (irritation - (relaxSteps * 4f).roundToInt()).coerceAtLeast(15)
            if (fear > 12) fear = (fear - (relaxSteps * 3f).roundToInt()).coerceAtLeast(12)
            if (fatigue > 15) fatigue = (fatigue - (relaxSteps * 8f).roundToInt()).coerceAtLeast(15)
        } else if (userMessage.isNotBlank()) {
            // Very slow fatigue drift only during long active sessions; never alters mood on a single neutral turn.
            val msgWeight = if (userMessage.length > 140) 2 else 1
            fatigue = (fatigue + msgWeight).coerceIn(0, 100)
        }

        val warmPattern = Regex("(спасибо|благодар|ценю|обним|дорог|верю|доверя|выруч|поддерж|рад[а]?)")
        val attractionPattern = Regex("(любл|нрав(?:ишься|ится)|влюб|дорог[а]? мне)")
        val harshPattern = Regex("(ненавиж|дурак|дур[ауы]|идиот|туп|заткн|врёш|предал|предател|лжец|подлец|угроз|убью|отстан|бесиш|лжёшь|лжешь|ничтож|твар)")
        val fearPattern = Regex("(опасн|страш|боюсь|кров|смерт|ужас|ловуш|преслед|выстрел|атак|угроз)")
        val reassurancePattern = Regex("(не\\s+бойся|не\\s+бойтесь|не\\s+страшно|всё\\s+хорошо|все\\s+хорошо|я\\s+рядом|успокойся|не\\s+волнуйся|опасности\\s+нет|мы\\s+в\\s+безопасности)")
        val curiousPattern = Regex("(\\?|почему|зачем|тайна|секрет|план|идея|расскаж|узнат|интерес)")
        val restPattern = Regex("(отдохн|посп|чай|кофе|устал|тишин|привал)")

        val hasDirectUserText = u.isNotBlank()
        // If message is directed at ANOTHER character in a group room, witness impact is heavily dampened.
        val targetWeight = if (prag.isAddressedToOther) 0.2f else 1.0f

        if (hasDirectUserText && !prag.isAddressedToOther) {
            // 1. Reassurance calms fear rather than spiking it!
            if (reassurancePattern.containsMatchIn(u)) {
                fear = (fear - 4).coerceIn(0, 100)
            }

            // 2. Sarcasm -> mild irritation & slight trust erosion, NEVER trust/affection gain!
            if (prag.isSarcastic) {
                irritation = (irritation + (4 * s.irritationGainScale).roundToInt().coerceAtLeast(2)).coerceIn(0, 100)
                trust = (trust - (1 * s.trustLossScale).roundToInt().coerceAtLeast(1)).coerceIn(0, 100)
            } else if (prag.isJoking) {
                // Jokes / playful banter never trigger genuine hostility or deep rage.
                if (harshPattern.containsMatchIn(u)) {
                    interest = (interest + 1).coerceIn(0, 100)
                } else {
                    irritation = (irritation - 2).coerceIn(0, 100)
                }
            } else {
                // 3. Genuine warmth (respecting negation & excluding bare formal "спасибо")
                val hasGenuineWarm = hasUnnegatedMatch(u, warmPattern) && !prag.isFormalOnly
                if (hasGenuineWarm) {
                    trust = (trust + (3 * s.trustGainScale).roundToInt().coerceAtLeast(1)).coerceIn(0, 100)
                    affection = (affection + (3 * s.affectionScale).roundToInt().coerceAtLeast(1)).coerceIn(0, 100)
                    irritation = (irritation - (3 * s.decayRate).roundToInt().coerceAtLeast(1)).coerceIn(0, 100)
                    fear = (fear - 2).coerceIn(0, 100)
                }

                // 4. Declarations like "ты мне нравишься": NEVER produce a sharp affection leap when trust is low!
                if (hasUnnegatedMatch(u, attractionPattern)) {
                    val gentleAffection = if (current.trust < 40) 1 else (2 * s.affectionScale).roundToInt().coerceAtLeast(1)
                    affection = (affection + gentleAffection).coerceIn(0, 100)
                    interest = (interest + 3).coerceIn(0, 100)
                }

                // 5. Genuine unnegated, unquoted hostility directed at the character
                if (hasUnnegatedMatch(u, harshPattern)) {
                    trust = (trust - (5 * s.trustLossScale).roundToInt().coerceAtLeast(2)).coerceIn(0, 100)
                    affection = (affection - (4 * s.trustLossScale).roundToInt().coerceAtLeast(2)).coerceIn(0, 100)
                    irritation = (irritation + (9 * s.irritationGainScale).roundToInt().coerceAtLeast(4)).coerceIn(0, 100)
                    interest = (interest - 2).coerceIn(0, 100)
                }
            }

            // 6. Real threat/fear cues — ONLY when unnegated & not reassuring!
            val userFearCue = !reassurancePattern.containsMatchIn(u) && hasUnnegatedMatch(u, fearPattern)
            val botFearCue = !reassurancePattern.containsMatchIn(b) && hasUnnegatedMatch(b, fearPattern)
            if (userFearCue || botFearCue) {
                fear = (fear + (6 * s.fearGainScale).roundToInt().coerceAtLeast(2)).coerceIn(0, 100)
                interest = (interest + 2).coerceIn(0, 100)
            } else if (curiousPattern.containsMatchIn(u)) {
                interest = (interest + 3).coerceIn(0, 100)
            }

            if (restPattern.containsMatchIn(u)) {
                fatigue = (fatigue - 8).coerceIn(0, 100)
                irritation = (irritation - 2).coerceIn(0, 100)
            }
        } else if (hasDirectUserText && prag.isAddressedToOther && !prag.isJoking && hasUnnegatedMatch(u, harshPattern)) {
            // Witnessing an insult aimed at someone else gives only mild tension, not personal outrage.
            irritation = (irritation + (3 * targetWeight).roundToInt().coerceAtLeast(1)).coerceIn(0, 100)
        }

        // Preserve established strong emotional state across neutral turns — NO abrupt resets!
        val mood = when {
            fatigue >= 78 -> "Уставший"
            irritation >= 62 -> "Раздражённый"
            fear >= 58 -> "Настороженный"
            affection >= 75 && trust >= 65 -> "Тёплый"
            affection >= 60 && interest >= 65 -> "Радостный"
            interest >= 72 -> "Заинтересованный"
            irritation >= 38 && trust < 40 -> "Холодный"
            else -> current.moodLabel.ifBlank { "Спокойный" }
        }

        return current.copy(
            moodLabel = mood,
            trust = trust,
            affection = affection,
            irritation = irritation,
            fear = fear,
            interest = interest,
            fatigue = fatigue,
            updatedAt = nowMs
        )
    }

    internal fun analyzePragmatics(
        userMessage: String,
        characterName: String?,
        recentContext: List<String>,
        otherCharacterNames: List<String>,
        isGroupContext: Boolean
    ): MessagePragmatics {
        // Strip quoted passages (e.g. «Он крикнул: "я тебя ненавижу"» or "ты дурак") so quoting doesn't shift emotions.
        val stripped = CharacterConsistencyChecker.stripQuotedSpeech(userMessage)
            .replace(Regex("«[^»]*»|'[^']{4,}'"), " ")
            .trim()
        val low = stripped.lowercase()

        // Also treat explicit quote-attribution verbs ("сказал", "процитировал", "крикнул", "написано") as indirect speech.
        val isIndirectCitation = Regex("(?:сказал[аи]?|крикнул[аи]?|процитировал[аи]?|повторил[аи]?|прочитал[аи]?|написано|цитирую|он\\s+назвал|она\\s+назвала)").containsMatchIn(low)
        val directText = if (isIndirectCitation && Regex("[:«\"]").containsMatchIn(userMessage)) {
            stripped.substringBefore(":").trim()
        } else {
            stripped
        }

        val recentLow = recentContext.takeLast(3).joinToString(" ").lowercase()
        val priorTrouble = Regex("(сломал|ошиб|провал|испортил|подвёл|подвел|опоздал|потерял|хуже|не\\s+смог|злюсь|бесишь|ужас|зря|проблема)").containsMatchIn(recentLow)
        val sameMessageFailure = Regex("(сломал[аи]?|ошибся|провалил[аи]?|испортил[аи]?|подвёл|подвел|развалил[аи]?|ещё\\s+хуже|хуже\\s+некуда|бестолков[а-яё]*)").containsMatchIn(low)
        val explicitSarcasmTag = Regex("/s|🙄|😒").containsMatchIn(userMessage) ||
            Regex("(?:саркастичн[а-яё]*|с\\s+сарказмом|с\\s+издёвк[а-яё]*|с\\s+насмешкой)").containsMatchIn(low)
        val sincereGratitudeCue = !explicitSarcasmTag &&
            !Regex("(?:ну\\s+спасибо|ага,?\\s+конечно|ну\\s+да,?\\s+конечно|ну\\s+конечно)").containsMatchIn(low) &&
            Regex("(?:искренне|правда\\s+(?:помог|выручил)|очень\\s+выручил|благодарю|спасибо\\s+тебе|большое\\s+спасибо|справилс[яь],\\s*спасибо[!.]?$)").containsMatchIn(low)

        val ironicIdiomCues = Regex(
            "(?:ну\\s+конечно[,\\s]+ты\\s+гений|ага,?\\s+конечно|ну\\s+да,?\\s+конечно|как\\s+же\\s+ты\\s+помог|шикарно\\s+помог|браво[,\\s]+(?:гений|мастер)|ну\\s+спасибо[,\\s]+гений|огромное\\s+спасибо[,.]?\\s+(?:гений|молодец|умник|блин))"
        )
        val praiseOrIronyTarget = Regex("(?:спасибо|молодец|гений|браво|отлично|прекрасно|помощь|помог)")
        val contextTrouble = priorTrouble || sameMessageFailure

        // Contextual sarcasm requires genuine negative context (prior/inline trouble) or explicit marker (/s),
        // NEVER punctuation (!, ...), a single praise word (гений/молодец/прекрасно), or isolated "вот это помощь".
        val isSarcastic = !sincereGratitudeCue &&
            ((praiseOrIronyTarget.containsMatchIn(low) || ironicIdiomCues.containsMatchIn(low)) &&
                (contextTrouble || explicitSarcasmTag)) ||
            (praiseOrIronyTarget.containsMatchIn(low) && explicitSarcasmTag)

        // Ambiguous irony cue (never treated as confirmed negative intent): explicit ironic idioms without trouble/marker.
        val hasAmbiguousIronyCue = !isSarcastic && !sincereGratitudeCue && ironicIdiomCues.containsMatchIn(low)
        val sarcasmBasis = when {
            isSarcastic && explicitSarcasmTag -> "explicit_sarcasm_marker"
            isSarcastic && priorTrouble -> "prior_trouble_context_inferred"
            isSarcastic && sameMessageFailure -> "inline_failure_context_inferred"
            hasAmbiguousIronyCue -> "ambiguous_ironic_idiom"
            else -> ""
        }

        val isJoking = Regex("(?:^|\\s)(?:шучу|в\\s+шутку|пошутил[а]?|шутка|хаха+|ахах+|хех+|лол|рофл)(?:\\s|[!.,?]|$)|[😄😂🤣😉😜]").containsMatchIn(userMessage.lowercase())

        // Bare formal courtesy ("спасибо", "благодарю") without personal warmth or context isn't deep emotional bonding.
        val wordCount = directText.split(Regex("\\s+")).count { it.isNotBlank() }
        val isFormalOnly = wordCount <= 3 &&
            Regex("^(?:спасибо|благодарю|большое\\s+спасибо|ок\\s+спасибо)[.!\\s]*$").containsMatchIn(low) &&
            !Regex("(тебя|искренне|выручил|дорог|друг|ценю|доверя)").containsMatchIn(low)

        val isAddressedToOther = if (!isGroupContext || otherCharacterNames.isEmpty()) {
            false
        } else {
            val ownNameLow = characterName?.trim()?.lowercase().orEmpty()
            val mentionsSelf = ownNameLow.length >= 2 && low.contains(ownNameLow)
            val mentionsPluralAll = Regex("(?:все|оба|обе|ребята|друзья|вы\\s+все)").containsMatchIn(low)
            val mentionsOther = otherCharacterNames.any { other ->
                val o = other.trim().lowercase()
                o.length >= 2 && low.contains(o)
            }
            mentionsOther && !mentionsSelf && !mentionsPluralAll
        }

        return MessagePragmatics(
            directText = directText,
            isSarcastic = isSarcastic,
            isJoking = isJoking,
            isFormalOnly = isFormalOnly,
            isAddressedToOther = isAddressedToOther,
            hasAmbiguousIronyCue = hasAmbiguousIronyCue,
            sarcasmBasis = sarcasmBasis
        )
    }

    /**
     * Checks if [pattern] matches anywhere in [text] WITHOUT a negation marker
     * ("не", "нет", "без", "никак", "нисколько", "вовсе не") immediately preceding it.
     */
    internal fun hasUnnegatedMatch(text: String, pattern: Regex): Boolean {
        val negationBefore = Regex("(?:^|[\\s,;—-])(?:не|нет|без|никак|нисколько|вовсе\\s+не|никогда\\s+не|не\\s+надо|перестань)\\s+(?:\\S+\\s+)?$")
        return pattern.findAll(text).any { m ->
            val prefix = text.substring((m.range.first - 26).coerceAtLeast(0), m.range.first)
            !negationBefore.containsMatchIn(prefix)
        }
    }

    /**
     * Two-level emotion prompt block strictly separating:
     * - Level A: baseline personality traits
     * - Level B: current temporary state & durable attitude
     */
    fun formatPromptBlock(emotion: CharacterEmotionEntity, character: CharacterEntity? = null): String = buildString {
        val sens = computeSensitivity(character)
        append("ЭМОЦИОНАЛЬНЫЙ КОНТЕКСТ (уровни A и B разделены):")
        append("\n- Уровень A (базовая личность): ${sens.baselineLabel}")
        append("\n- Уровень B (текущее состояние): ${emotion.moodLabel}")
        if (emotion.irritation >= 35 || emotion.fear >= 35 || emotion.fatigue >= 50) {
            val activeSpikes = buildList {
                if (emotion.irritation >= 55) add("заметное раздражение — сохраняй тон, если нет причины остыть")
                else if (emotion.irritation >= 35) add("остаточное недовольство")
                if (emotion.fear >= 50) add("тревога/настороженность")
                else if (emotion.fear >= 35) add("лёгкое беспокойство")
                if (emotion.fatigue >= 65) add("выраженная усталость")
                else if (emotion.fatigue >= 50) add("накопленное утомление")
            }
            if (activeSpikes.isNotEmpty()) append(" (${activeSpikes.joinToString("; ")})")
        }

        val relationLine = when {
            emotion.trust < 30 -> "низкое доверие (${emotion.trust}/100) — проверяет слова, не спешит откровенничать"
            emotion.trust >= 75 && emotion.affection >= 70 -> "высокое доверие и тепло (доверие ${emotion.trust}/100, привязанность ${emotion.affection}/100)"
            emotion.trust >= 65 -> "сложившееся доверие (${emotion.trust}/100)"
            emotion.affection >= 65 -> "заметная симпатия (привязанность ${emotion.affection}/100, доверие ${emotion.trust}/100)"
            else -> "сдержанное/нейтральное отношение (доверие ${emotion.trust}/100, привязанность ${emotion.affection}/100)"
        }
        append("\n- Отношение к собеседнику: $relationLine")
        if (emotion.interest >= 72) {
            append("\n- Вовлечённость: высокий интерес к теме.")
        } else if (emotion.interest <= 25) {
            append("\n- Вовлечённость: низкий интерес к теме.")
        }
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it) }
}
