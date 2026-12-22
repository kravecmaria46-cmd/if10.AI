package com.example.data.ai

import kotlin.math.abs

/**
 * Deterministic experience & significance analyzer for Character Development (0 extra LLM calls).
 *
 * Prevents personality drift from trivial messages or repeated mentions of the same event,
 * keeps temporary mood distinct from durable personality shifts, and models incomplete info,
 * misunderstanding, refusal to change, and delayed opinion shifts.
 */
object CharacterDevelopmentAnalyzer {

    private val majorEventRegex = Regex(
        "(предал|предательств|спас|рискнул\\s+жизнью|погиб|умер|потерял\\s+близкого|убил|сломал|разрушил|бросил\\s+в\\s+беде|пожертвовал|разорил|признал\\s+правду|открыл\\s+тайну|betray|saved\\s+my\\s+life|died|killed|sacrifice|abandoned)",
        RegexOption.IGNORE_CASE
    )
    private val meaningfulEventRegex = Regex(
        "(солгал|обманул|помог|поддержал|защитил|подставил|простил|извинил|доверил|обещал|нарушил\\s+обещание|доказал|отказал|выбрал|пересмотрел|узнал\\s+правду|признался|сорвал|поссорил|примирил|lied|helped|protected|forgave|promised|broke\\s+promise|confessed|trusted)",
        RegexOption.IGNORE_CASE
    )
    private val trivialCueRegex = Regex(
        "^(привет|здравствуй|пока|до\\s+свидания|хорошо|ладно|окей|ок|ага|угу|спасибо|пожалуйста|как\\s+дела|что\\s+делаешь|погода|чай|кофе|hi|hello|bye|ok|okay|thanks|good\\s+morning)\\W*$",
        RegexOption.IGNORE_CASE
    )
    private val hearsayCueRegex = Regex(
        "(говорят|ходит\\s+слух|по\\s+слухам|мне\\s+сказали|передали|кто-то\\s+говорил|наверное|возможно|кажется|вроде\\s+бы|rumor|heard\\s+that|apparently)",
        RegexOption.IGNORE_CASE
    )
    private val refusalCueRegex = Regex(
        "(не\\s+верю|не\\s+изменю|всё\\s+равно\\s+не|никогда\\s+не\\s+поверю|не\\s+хочу\\s+слышать|отказываюсь\\s+принять|мне\\s+плевать|refuse\\s+to\\s+believe|never\\s+change)",
        RegexOption.IGNORE_CASE
    )
    private val misunderstandingCueRegex = Regex(
        "(не\\s+так\\s+понял|ошибся\\s+в\\s+смысле|показалось|перепутал|недопонял|misunderstood|got\\s+the\\s+wrong\\s+idea)",
        RegexOption.IGNORE_CASE
    )
    private val delayedCueRegex = Regex(
        "(спустя\\s+время|теперь\\s+дошло|только\\s+сейчас\\s+понял|передумал\\s+позже|оглядываясь\\s+назад|после\\s+раздумий|looking\\s+back|finally\\s+realized)",
        RegexOption.IGNORE_CASE
    )
    private val habitCueRegex = Regex(
        "(привык|стал[а]?\\s+чаще|каждый\\s+раз|всякий\\s+раз|по\\s+привычке|автоматически|машинально|перестал[а]?|избавился\\s+от\\s+привычки|всегда\\s+теперь|got\\s+used\\s+to|habit|every\\s+time\\s+now)",
        RegexOption.IGNORE_CASE
    )
    private val skillPracticeRegex = Regex(
        "(тренировал|практиковал|научил(?:ся|ась)|изучил|освоил|обучил|опыт\\s+в|успешно\\s+(?:взломал|починил|перевязал|договорился|убедил|выстрелил|приготовил|сыграл)|practiced|trained|learned|mastered|studied)",
        RegexOption.IGNORE_CASE
    )
    private val negativeTrustRegex = Regex(
        "(нельзя\\s+довер|не\\s+стоит\\s+довер|не\\s+довер|предал|предательств|солгал|обманул|подставил|украл|оскорбил|угрожал|бросил|ложь|недовер|враг|ненавиж|betray|lied|deceived|stole|threatened)",
        RegexOption.IGNORE_CASE
    )
    private val positiveTrustRegex = Regex(
        "(спас|помог|защитил|поддержал|простил|извинил|честн|искренн|вернул|верный|верность|союзник|признал\\s+правду|справедлив|saved|helped|protected|trusted|forgave|honest)",
        RegexOption.IGNORE_CASE
    )
    private val positiveStandaloneTrustRegex = Regex(
        "(?<!не\\s)(?<!нельзя\\s)(?<!стоит\\s)(доверил|доверять|доверяю|доверие)",
        RegexOption.IGNORE_CASE
    )

    fun analyze(
        event: DevelopmentEventInput,
        state: CharacterDevelopmentState,
        settings: DevelopmentSettings = state.settings
    ): AnalyzedExperience {
        val cleanContent = event.content.trim()
        val combinedText = listOf(event.content, event.userMessage, event.botResponse, event.memorySummary, event.relationshipSummary, event.goalShiftSummary)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        val low = combinedText.lowercase()

        val isDuplicate = event.eventKey.isNotBlank() && event.eventKey in state.appliedEventKeys
        if (isDuplicate) {
            return AnalyzedExperience(
                eventKey = event.eventKey,
                content = cleanContent,
                sourceType = event.sourceType,
                reliability = event.reliability.coerceIn(0f, 1f),
                emotionalSignificance = 0f,
                personalSignificance = 0f,
                repetitionFactor = 0f,
                consequenceWeight = 0f,
                compositeScore = 0f,
                significance = ExperienceSignificance.TRIVIAL,
                isDuplicate = true,
                reasoningRu = "Событие «${event.eventKey}» уже учитывалось ранее — повторная обработка отклонена."
            )
        }

        // Check if text is trivial greeting/filler with no relationship/goal/practice consequence
        val isPlainTrivial = (cleanContent.isBlank() || trivialCueRegex.matches(cleanContent) || (event.userMessage.isNotBlank() && trivialCueRegex.matches(event.userMessage.trim()))) &&
            event.relationshipDeltaAbs < 5 &&
            event.goalShiftSummary.isBlank() &&
            !event.hasExplicitTrainingOrPractice &&
            !majorEventRegex.containsMatchIn(low) &&
            !meaningfulEventRegex.containsMatchIn(low)

        val isHearsay = event.sourceType == EventSourceType.HEARSAY || hearsayCueRegex.containsMatchIn(low)
        val isIncomplete = event.isIncompleteOrAmbiguous || isHearsay
        val isMisunderstood = event.isMisunderstood || misunderstandingCueRegex.containsMatchIn(low)
        val refusal = event.refusalToChangeCue || refusalCueRegex.containsMatchIn(low)
        val delayed = event.isDelayedTrigger || delayedCueRegex.containsMatchIn(low)

        val effectiveReliability = (event.reliability * if (isHearsay) 0.55f else 1f) *
            if (event.sourceType == EventSourceType.LLM_PROPOSAL) 0.72f else 1f

        val emotionalSig = event.emotionalIntensity.coerceIn(0f, 1f) * 0.45f // temporary mood never alone equals personality shift

        val lexicalMajor = majorEventRegex.containsMatchIn(low)
        val lexicalMeaningful = meaningfulEventRegex.containsMatchIn(low)

        val consequenceWeight = when {
            event.relationshipDeltaAbs >= 25 || lexicalMajor -> 0.90f
            event.relationshipDeltaAbs >= 12 || event.goalShiftSummary.isNotBlank() -> 0.62f
            lexicalMeaningful || event.memorySummary.isNotBlank() -> 0.46f
            event.hasExplicitTrainingOrPractice -> 0.48f
            else -> 0.10f
        }

        val personalSig = buildPersonalSignificance(low, state.core, event, consequenceWeight)

        // Dampen repeated mentions of the exact same phrasing (prevent spam inflation)
        val similarPastCount = state.history.count { h ->
            h.eventKey != event.eventKey &&
                tokenOverlap(h.reason + " " + h.afterSummary, cleanContent) >= 0.72f
        }
        val repetitionDamp = when {
            similarPastCount >= 3 -> 0.25f
            similarPastCount == 2 -> 0.50f
            similarPastCount == 1 -> 0.72f
            else -> 1.0f
        }

        val sensitivityScale = 0.65f + (settings.eventSensitivity.coerceIn(0.1f, 1.0f) * 0.7f)
        val rawScore = if (isPlainTrivial) {
            0.08f
        } else {
            val base = (consequenceWeight * 0.46f) +
                (personalSig * 0.30f) +
                (emotionalSig * 0.14f) +
                (effectiveReliability * 0.10f)
            (base * sensitivityScale * repetitionDamp * if (isIncomplete) 0.75f else 1f).coerceIn(0f, 1f)
        }

        val significance = ExperienceSignificance.fromScore(rawScore)
        val linkedBeliefs = state.beliefs
            .filter { b -> tokenOverlap(b.content + " " + b.topicKey, combinedText) >= 0.22f || domainMatches(b.domain, low) }
            .map { it.id }

        val linkedEvents = state.history
            .filter { h -> h.eventKey.isNotBlank() && tokenOverlap(h.elementLabel + " " + h.reason, combinedText) >= 0.28f }
            .map { it.eventKey }
            .distinct()
            .take(5)

        val polarity = detectPolarity(low)
        val beliefDomain = detectBeliefDomain(low)
        val habitKind = if (habitCueRegex.containsMatchIn(low)) detectHabitKind(low) else null
        val hasSkillEvidence = event.hasExplicitTrainingOrPractice || skillPracticeRegex.containsMatchIn(low)
        val skillInfo = if (hasSkillEvidence) extractSkillCandidate(combinedText, low) else null

        val reason = buildString {
            append("Значимость ${significance.level}/5 (${significance.labelRu}), балл=%.2f".format(rawScore))
            append(", источник=${event.sourceType.labelRu} (дост.=%.2f)".format(effectiveReliability))
            if (isIncomplete) append("; неполные/косвенные сведения")
            if (isMisunderstood) append("; возможное недопонимание")
            if (refusal) append("; персонаж сопротивляется пересмотру")
            if (delayed) append("; отложенное осмысление")
            if (repetitionDamp < 1f) append("; повторное упоминание снизило вес (x%.2f)".format(repetitionDamp))
            if (hasSkillEvidence && skillInfo != null) append("; подтверждённая практика навыка «${skillInfo.second}»")
        }

        return AnalyzedExperience(
            eventKey = event.eventKey,
            content = cleanContent,
            sourceType = event.sourceType,
            reliability = effectiveReliability.coerceIn(0f, 1f),
            emotionalSignificance = emotionalSig.coerceIn(0f, 1f),
            personalSignificance = personalSig.coerceIn(0f, 1f),
            repetitionFactor = repetitionDamp,
            consequenceWeight = consequenceWeight.coerceIn(0f, 1f),
            compositeScore = rawScore,
            significance = significance,
            linkedBeliefIds = linkedBeliefs,
            linkedEventKeys = linkedEvents,
            isDuplicate = false,
            isMisunderstood = isMisunderstood,
            isIncompleteInfo = isIncomplete,
            refusalToChange = refusal,
            isDelayedOpinionShift = delayed,
            reasoningRu = reason,
            suggestedBeliefDomain = beliefDomain,
            suggestedHabitKind = habitKind,
            suggestedSkillDomain = skillInfo?.first,
            suggestedSkillName = skillInfo?.second,
            hasSkillEvidence = hasSkillEvidence && skillInfo != null,
            polarity = polarity
        )
    }

    private fun buildPersonalSignificance(
        low: String,
        core: CorePersonalitySnapshot,
        event: DevelopmentEventInput,
        consequenceWeight: Float
    ): Float {
        var score = consequenceWeight * 0.65f
        val coreCorpus = (core.stableTraits + core.personalLimits + listOf(core.characterSummary, core.worldviewLens))
            .joinToString(" ")
        if (coreCorpus.isNotBlank() && tokenOverlap(coreCorpus, low) >= 0.15f) {
            score += 0.25f
        }
        if (event.relationshipDeltaAbs >= 10) score += 0.18f
        if (event.goalShiftSummary.isNotBlank()) score += 0.14f
        if (event.hasExplicitTrainingOrPractice) score += 0.16f
        return score.coerceIn(0f, 1f)
    }

    internal fun detectPolarity(low: String): Int {
        val negMatches = negativeTrustRegex.findAll(low).count()
        val posMatches = positiveTrustRegex.findAll(low).count() +
            (if (negMatches == 0 && positiveStandaloneTrustRegex.containsMatchIn(low)) 1 else 0)
        return when {
            negMatches > 0 && posMatches == 0 -> -1
            posMatches > 0 && negMatches == 0 -> 1
            negMatches > posMatches -> -1
            posMatches > negMatches -> 1
            negMatches > 0 && Regex("(предал|предательств|солгал|обманул|нельзя\\s+довер|не\\s+довер|betray|lied)").containsMatchIn(low) -> -1
            else -> 0
        }
    }

    private fun detectBeliefDomain(low: String): BeliefDomain? = when {
        Regex("(довери|предал|солгал|люд|друг|враг|люди|человек|союзник|напарник|товарищ|trust|betray|people|ally|partner|friend)").containsMatchIn(low) -> BeliefDomain.PEOPLE
        Regex("(справедлив|чест|долг|ответствен|закон|виноват|justice|duty|guilt)").containsMatchIn(low) -> BeliefDomain.JUSTICE
        Regex("(правит|власть|политик|обществ|государств|фракц|law|politic|society)").containsMatchIn(low) -> BeliefDomain.POLITICS_SOCIAL
        Regex("(сам\\s+себя|я\\s+не\\s+смог|я\\s+слаб|я\\s+достоин|уверен\\s+в\\s+себе|виню\\s+себя|myself|worthy)").containsMatchIn(low) -> BeliefDomain.SELF
        Regex("(добро|зло|грех|совесть|мораль|правильн|неправильн|moral|conscience)").containsMatchIn(low) -> BeliefDomain.MORALITY
        Regex("(мир\\s+|жизнь|судьб|опасен|безопас|world|life|fate)").containsMatchIn(low) -> BeliefDomain.WORLD
        else -> null
    }

    private fun domainMatches(domain: BeliefDomain, low: String): Boolean =
        detectBeliefDomain(low) == domain

    private fun detectHabitKind(low: String): HabitKind = when {
        Regex("(говор|фраз|интонац|слов|повторя[ею]\\s+фраз|speech|phrase|tone)").containsMatchIn(low) -> HabitKind.SPEECH
        Regex("(эмоц|раздраж|пуга|замира|замыка|срыва|anger|freeze)").containsMatchIn(low) -> HabitKind.EMOTIONAL
        Regex("(каждое\\s+утро|каждый\\s+вечер|перед\\s+сном|чай|кофе|ежеднев|daily|morning|evening)").containsMatchIn(low) -> HabitKind.DAILY
        Regex("(научил|приобрел|усвоил|learned)").containsMatchIn(low) -> HabitKind.LEARNED
        else -> HabitKind.BEHAVIORAL
    }

    private fun extractSkillCandidate(raw: String, low: String): Pair<SkillDomain, String>? {
        val patterns = listOf(
            SkillDomain.SOCIAL to Regex("(переговор|убежд|дипломат|эмпат|блеф|общен|negotiation|persuasion|diplomacy)", RegexOption.IGNORE_CASE),
            SkillDomain.INTELLECTUAL to Regex("(анализ|логик|шифр|исследован|тактик|стратег|памят|математ|analysis|strategy|cipher|research)", RegexOption.IGNORE_CASE),
            SkillDomain.PROFESSIONAL to Regex("(медицин|лечени|перевяз|ремонт|инженер|программ|кулинар|стрельб|фехт|взлом|medicine|repair|cooking|fencing|lockpick)", RegexOption.IGNORE_CASE),
            SkillDomain.PRACTICAL to Regex("(ориентир|выжив|костр|готовк|вождени|слежк|маскиров|навигац|survival|driving|stealth|navigation)", RegexOption.IGNORE_CASE)
        )
        for ((domain, regex) in patterns) {
            val match = regex.find(low) ?: continue
            val stem = match.value
            val label = when {
                stem.startsWith("переговор") || stem.startsWith("negotiat") -> "Переговоры"
                stem.startsWith("убежд") || stem.startsWith("persuas") -> "Убеждение"
                stem.startsWith("дипломат") || stem.startsWith("diplom") -> "Дипломатия"
                stem.startsWith("анализ") || stem.startsWith("analys") -> "Анализ"
                stem.startsWith("тактик") || stem.startsWith("стратег") || stem.startsWith("strateg") -> "Тактика"
                stem.startsWith("медиц") || stem.startsWith("лечен") || stem.startsWith("перевяз") || stem.startsWith("medic") -> "Первая помощь"
                stem.startsWith("ремонт") || stem.startsWith("инженер") || stem.startsWith("repair") -> "Ремонт и инженерия"
                stem.startsWith("стрельб") -> "Стрельба"
                stem.startsWith("фехт") || stem.startsWith("fenc") -> "Фехтование"
                stem.startsWith("взлом") || stem.startsWith("lockpick") -> "Взлом"
                stem.startsWith("выжив") || stem.startsWith("surviv") -> "Выживание"
                stem.startsWith("вожден") || stem.startsWith("driv") -> "Вождение"
                stem.startsWith("готовк") || stem.startsWith("кулинар") || stem.startsWith("cook") -> "Кулинария"
                stem.startsWith("слежк") || stem.startsWith("маскиров") || stem.startsWith("stealth") -> "Скрытность"
                else -> stem.replaceFirstChar { it.titlecase() }
            }
            return domain to label
        }
        // Fallback: if caller explicitly marked hasExplicitTrainingOrPractice=true, extract short quoted or after-verb noun phrase
        val explicitPhrase = Regex("(?:научил(?:ся|ась)|освоил[а]?|изучил[а]?|практиковал[а]?|тренировал[а]?)\\s+([\\p{L}\\s-]{3,28})", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.getOrNull(1)?.trim()
        if (!explicitPhrase.isNullOrBlank()) {
            return SkillDomain.EXPERIENTIAL to explicitPhrase.replaceFirstChar { it.titlecase() }
        }
        return null
    }

    internal fun tokenOverlap(a: String, b: String): Float {
        val ta = tokenize(a)
        val tb = tokenize(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0f
        val shared = ta.intersect(tb).size
        return shared.toFloat() / minOf(ta.size, tb.size).coerceAtLeast(1)
    }

    private fun tokenize(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 4 }
            .map { it.take(5) }
            .toSet()

    fun canonicalTopicKey(category: DevelopmentCategory, text: String): String {
        val tokens = tokenize(text).toList().sorted().take(3)
        val body = if (tokens.isEmpty()) "general" else tokens.joinToString("_")
        return "${category.id}:$body"
    }

    fun isSameBranchAndOwner(
        state: CharacterDevelopmentState,
        userId: Long,
        characterId: Long,
        branchId: Long
    ): Boolean = state.userId == userId && state.characterId == characterId && state.branchId == branchId

    fun significanceDeltaCap(significance: ExperienceSignificance, consolidationSpeed: Float): Int {
        val speed = 0.6f + (consolidationSpeed.coerceIn(0.1f, 1.0f) * 0.8f)
        val raw = when (significance) {
            ExperienceSignificance.TRIVIAL -> 0
            ExperienceSignificance.ORDINARY -> 4
            ExperienceSignificance.MEANINGFUL -> 10
            ExperienceSignificance.MAJOR -> 18
            ExperienceSignificance.TURNING_POINT -> 26
        }
        return (raw * speed).toInt().coerceIn(0, 32)
    }

    fun safeDelta(current: Int, target: Int, maxStep: Int): Int {
        val diff = target - current
        val limited = when {
            abs(diff) <= maxStep -> diff
            diff > 0 -> maxStep
            else -> -maxStep
        }
        return (current + limited).coerceIn(0, 100)
    }
}
