package com.example.data.ai

import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.MemoryEntity
import kotlin.math.abs

/**
 * Deterministic Character Consistency Validator (0 extra LLM calls).
 *
 * Reuses [CharacterCoreBuilder], [CharacterConsistencyChecker], [EmotionPersonalityDynamics],
 * [MemoryConsolidator], [RelationshipEngine], and [AutonomousGoalModels] without duplicating logic.
 *
 * Core principle: preserve recognizable characters while allowing growth, doubt,
 * emotional nuance, mistakes, and plausible surprises — never turn characters into robots.
 */
object CharacterConsistencyValidator {

    private val WB_START = "(?<![\\p{L}\\p{N}_])"
    private val WB_END = "(?![\\p{L}\\p{N}_])"

    private val growthOrChangeCueRegex = Regex(
        "$WB_START(извин[ияе]|прости|прощ[уае]|раскаив|осознал[а]?|понял[а]?\\s+ошибку|пересмотрел[а]?|сомнева[юе]с|не\\s+уверен[а]?|колебл[юе]с|ошиб[с]?[яа]|призна[юл]|передумал[а]?|изменил[а]?\\s+мнение|спас[ла]?|помог[ла]?\\s+в\\s+беде|предал[а]?|солгал[а]?|обманул[а]?|выдал[а]?|рискнул[а]?\\s+жизнью|защитил[а]?|признал[а]?\\s+правду|доказал[а]?|открыл[а]?\\s+тайну|с\\s+тех\\s+пор|после\\s+того\\s+как|многое\\s+изменилось|за\\s+эти\\s+дни|решил[а]?\\s+попробовать|впервые)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val doubtOrNuanceRegex = Regex(
        "$WB_START(сомнева[юе]с|не\\s+уверен[а]?|может\\s+быть|наверное|кажется|боюсь\\s+ошибиться|не\\s+знаю\\s+правильно|попробую|трудно\\s+решить|вопреки|хотя\\s+обычно|раньше\\s+бы\\s+не|сдержал[а]?\\s+(?:себя|гнев|обиду)|делает\\s+вид|скрывает\\s+волнение|улыбнул[а]?сь\\s+сквозь|нехотя|вынужден[а]?|притвор[яюе][юет]?сь|делаю\\s+вид|подыгрыва[юе]|сыгра[юе]\\s+роль|ради\\s+(?:дела|плана|защиты|безопасности)|специально|нарочно|чтобы\\s+не\\s+выдать|скрываю\\s+(?:правду|эмоции|страх|волнение))$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val figurativeOrMetaphorRegex = Regex(
        "$WB_START(словно|будто|как\\s+будто|точно\\s+(?:во\\s+сне|жив[оая]|призрак|в\\s+тумане)|как\\s+(?:жив(?:ой|ая)|призрак|тень|в\\s+тумане|во\\s+сне|на\\s+иголках)|мысленно|в\\s+воображении|в\\s+переносном\\s+смысле|метафор|символически|умер[ла]?\\s+от\\s+(?:стыда|смеха|скуки|страха|усталости)|душа\\s+(?:погибла|умерла|опустела|радуется)|сердце\\s+(?:замерло|остановилось|ушло\\s+в\\s+пятки|разбилось|растаяло)|сгорел[а]?\\s+от\\s+стыда|убил[а]?\\s+время|камень\\s+с\\s+души|в\\s+душе\\s+(?:погиб|умер|пусто)|крылья\\s+выросли|словно\\s+ожил)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val recallOrSpeculationRegex = Regex(
        "$WB_START(воспом|вспомн[ияе][ла]*|припомн[ияе][ла]*|помню,?\\s+как|снилось|приснилось|почудилось|померещилось|казалось|мне\\s+показалось|я\\s+подумал[а]?|если\\s+бы|предполож(?:им|ить|у)|допустим|а\\s+вдруг|вдруг\\s+он|вдруг\\s+она|может\\s+быть|наверное|возможно|раньше|когда-то|в\\s+детстве|в\\s+прошлом|похож[а]?\\s+на|будто\\s+вижу|не\\s+помню\\s+точно|может,?\\s+я\\s+забыл[а]?|если\\s+представить)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val strategicShiftRegex = Regex(
        "$WB_START(притвор[яюе][юет]?сь|притворил[сяась]|делаю\\s+вид|делает\\s+вид|подыгрыва[юе]|подыграл[а]?|сыгра[юе]\\s+роль|игра[юе]\\s+роль|ради\\s+(?:дела|плана|маскировки|защиты|спасения)|солг[уа]|совр[уа]|лж[уё]|пришлось\\s+солгать|специально\\s+сказал[а]?|нарочно|чтобы\\s+(?:не\\s+выдать|выиграть\\s+время|отвлечь|проверить|запутать)|на\\s+самом\\s+деле|внутри\\s+(?:я|всё)|скрывая\\s+(?:гнев|страх|обиду|боль|тревогу|правду)|улыбнул[а]?сь\\s+сквозь\\s+(?:слёзы|зубы|боль))$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val naturalGrowthCueRegex = Regex(
        "$WB_START(раньше\\s+я\\s+(?:бы\\s+)?не|я\\s+пересмотрел[а]?|теперь\\s+я\\s+думаю\\s+иначе|впервые\\s+в\\s+жизни|ошибся\\s+насчёт|ошиблась\\s+насчёт|изменил[а]?\\s+своё\\s+мнение|решил[а]?\\s+поступить\\s+по-другому|стал[а]?\\s+(?:спокойнее|терпимее|смелее|открытее|осторожнее|мягче|увереннее)|уже\\s+не\\s+так\\s+боюсь|научил(?:ся|ась)|понемногу\\s+меняюсь|начал[а]?\\s+доверять)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val negationPrefixRegex = Regex(
        "$WB_START(не|ни|никогда\\s+не|вовсе\\s+не|совсем\\s+не|больше\\s+не|уже\\s+не|вряд\\s+ли|неправда,?\\s+что|отказываюсь|отказал(?:ся|ась)|не\\s+собираюсь|не\\s+хочу|не\\s+буду|не\\s+стал[а]?|против|нельзя)$WB_END\\s+(?:\\S+\\s+)?$",
        RegexOption.IGNORE_CASE
    )

    private val memoryAliveClaimRegex = Regex(
        "$WB_START(зашёл|зашел|вошёл|вошел|пришёл|пришел|улыбнул[сяась]|сказал[а]?|живой|жива|жив|вернул[сяась]|рядом\\s+с\\s+нами|встретил[а]?\\s+его|встретил[а]?\\s+её)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val memoryDeadFactRegex = Regex(
        "$WB_START(погиб|погибла|умер|умерла|мёртв|мертв|мертва|убит|убита|скончал[сяась]|похоронили)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val memoryNegationClaimRegex = Regex(
        "$WB_START(никогда\\s+не|не\\s+было|не\\s+случалось|не\\s+обещал[а]?|не\\s+знаю\\s+ничего\\s+о|не\\s+видел[а]?\\s+никогда|не\\s+давал[а]?\\s+слова|мы\\s+не\\s+договаривались|впервые\\s+слышу)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val cheerfulToneRegex = Regex(
        "$WB_START(весело\\s+сме[ёе]тся|заливается\\s+смехом|радостно\\s+подпрыг|сияет\\s+от\\s+счастья|беззаботно\\s+шут|восторженно|обожаю\\s+этот\\s+день|прекрасное\\s+настроение|как\\s+же\\s+весело)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val relaxedCalmRegex = Regex(
        "$WB_START(совершенно\\s+споко[её]н|полностью\\s+расслабл|безмятежн|ничего\\s+не\\s+беспокоит|полностью\\s+счастлив|совсем\\s+не\\s+устал[а]?|полон\\s+сил|бодр[а]?\\s+как\\s+никогда)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val intimateWarmRegex = Regex(
        "$WB_START(обнимаю\\s+крепко|целу[юет]|люблю\\s+тебя|доверяю\\s+тебе\\s+безоговорочно|ты\\s+мой\\s+лучший\\s+друг|ты\\s+мне\\s+дороже\\s+всех|всегда\\s+на\\s+твоей\\s+стороне|отдам\\s+за\\s+тебя\\s+жизнь|полностью\\s+тебе\\s+открываюсь|готов[а]?\\s+рассказать\\s+все\\s+секреты)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val hostileBetrayalRegex = Regex(
        "$WB_START(ненавижу\\s+тебя|предаю\\s+тебя|убирайся\\s+прочь|ты\\s+мой\\s+враг|мне\\s+наплевать\\s+на\\s+тебя|больше\\s+не\\s+доверяю|никогда\\s+не\\s+помогу|уничтожу\\s+тебя|сдохни)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val goalUnstartedClaimRegex = Regex(
        "$WB_START(ещё\\s+не\\s+начинал[а]?|пока\\s+не\\s+выполнил[а]?|всё\\s+ещё\\s+ищу|не\\s+смог[ла]*\\s+сделать|не\\s+успел[а]?\\s+завершить|только\\s+собираюсь|ещё\\s+предстоит)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val goalCompletedClaimRegex = Regex(
        "$WB_START(уже\\s+выполнил[а]?|полностью\\s+завершил[а]?|дело\\s+сделано|цель\\s+достигнута|всё\\s+уже\\s+готово|уже\\s+наш[ёе]л[а]?|уже\\s+получил[а]?)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val goalAbandonRegex = Regex(
        "$WB_START(мне\\s+всё\\s+равно\\s+на|больше\\s+не\\s+важно|бросаю\\s+эту\\s+затею|сдаюсь|забудь\\s+о\\s+цели|отказываюсь\\s+от\\s+своего\\s+плана)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val hearsayFactCertaintyRegex = Regex(
        "$WB_START(точно\\s+знаю|я\\s+лично\\s+видел[а]?|своими\\s+глазами\\s+видел[а]?|стопроцентный\\s+факт|без\\s+сомнения)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val factAnnouncementRegex = Regex(
        "$WB_START(напоминаю|как\\s+я\\s+уже\\s+говорил[а]?|ты\\s+же\\s+помнишь,?\\s+что|между\\s+прочим,?|как\\s+известно)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val memoryContradictionPairs = listOf(
        setOf("жив", "живой", "жива", "выжил", "уцелел") to setOf("погиб", "мёртв", "мертв", "умер", "погибла", "убит"),
        setOf("найден", "нашёл", "нашел", "получил", "вернул") to setOf("потерян", "потерял", "украден", "украли", "исчез", "утрачен"),
        setOf("открыт", "открыта", "доступен") to setOf("закрыт", "закрыта", "заперт", "заперта"),
        setOf("союзник", "друг", "поддерживает", "спас") to setOf("предал", "враг", "подставил", "угрожал")
    )

    private val stopWords = setOf(
        "этот", "этой", "того", "этого", "было", "были", "быть", "будет", "очень", "просто",
        "если", "когда", "через", "после", "перед", "около", "свой", "свою", "себя", "тебя",
        "меня", "него", "нее", "неё", "ними", "также", "тоже", "только", "чтобы", "здесь",
        "сейчас", "потом", "раньше", "снова", "всегда", "никогда", "ещё", "тебе", "мне", "его",
        "она", "они", "мы", "вы", "ты", "что", "как", "где", "кто", "привет", "сказал", "ответил"
    )

    // =========================================================================
    // 1. PRE-SEND RESPONSE VALIDATION (all 6 dimensions, 0 LLM calls)
    // =========================================================================

    fun validateResponse(request: ConsistencyValidationRequest): ConsistencyValidationReport {
        val text = request.candidateResponse.trim()
        val findings = mutableListOf<ConsistencyFinding>()

        if (text.isBlank()) {
            findings += ConsistencyFinding(
                dimension = ConsistencyDimension.PERSONALITY,
                severity = ConsistencySeverity.CRITICAL,
                code = "empty_response",
                message = "Пустой ответ персонажа."
            )
            return finalizeReport(findings, request.hasPriorCorrectionAttempt, baseReport = null)
        }

        val core = CharacterCoreBuilder.build(request.character)
        val low = text.lowercase()
        val narration = CharacterConsistencyChecker.stripQuotedSpeech(text)
        val quoted = CharacterConsistencyChecker.extractQuotedSpeech(text)
        val speechOnly = quoted.joinToString(" ").ifBlank { text }.lowercase()

        // Grounded narrative justification (current turn, history hints, or significant elapsed time)
        val justificationCorpus = buildString {
            append(request.userMessage).append(' ')
            append(text).append(' ')
            append(request.confirmedHistoryHints.joinToString(" "))
        }
        val hasJustification = growthOrChangeCueRegex.containsMatchIn(justificationCorpus)
        val hasDoubtOrMasking = doubtOrNuanceRegex.containsMatchIn(low) || strategicShiftRegex.containsMatchIn(low)
        val significantTimePassed = request.timeElapsedMs >= 6L * 3_600_000L

        // A. Delegate core deterministic checks to existing CharacterConsistencyChecker (no duplication!)
        val baseReport = CharacterConsistencyChecker.evaluate(
            candidate = text,
            character = request.character,
            emotionState = request.emotionState,
            userMessage = request.userMessage,
            forbiddenPrivateFacts = request.forbiddenPrivateFacts,
            isRoomContext = request.isRoomContext,
            confirmedHistoryHints = request.confirmedHistoryHints,
            recentPeerResponses = request.recentPeerResponses
        )
        mapBaseCheckerIssues(baseReport, hasJustification, hasDoubtOrMasking, findings)

        // B. Dimension 1: PERSONALITY — explicit beliefs/habits & allowable growth/surprise
        checkPersonalityAndGrowth(core, text, low, hasJustification, hasDoubtOrMasking, request.userMessage, findings)

        // C. Dimension 2: MEMORY — confirmed/permanent facts & dead-character/promise contradictions + repetition
        checkMemoryConsistency(request, text, low, hasJustification, findings)

        // D. Dimension 3: EMOTION — mood/fatigue/fear/irritation mismatch with realistic nuance tolerance
        checkEmotionConsistency(request, low, speechOnly, hasJustification, hasDoubtOrMasking, significantTimePassed, findings)

        // E. Dimension 4: RELATIONSHIP — 12-dimension RelationshipEntity check + group participant check
        checkRelationshipConsistency(request, low, speechOnly, hasJustification, significantTimePassed, findings)

        // F. Dimension 5: GOAL — completed/blocked/secret/high-importance goal conflicts
        checkGoalConsistency(request, low, speechOnly, hasJustification, hasDoubtOrMasking, findings)

        // G. Dimension 6: KNOWLEDGE — secret other goals, unwitnessed room events, hearsay overclaim
        checkKnowledgeConsistency(request, text, low, findings)

        // H. Context-aware fact repetition (restating known facts verbatim without narrative necessity)
        checkKnownFactRepetition(request, speechOnly, narration, findings)

        // I. Long-term Character Development consistency (unacquired skill claims / sudden reversal of strong belief)
        checkDevelopmentConsistency(request, low, hasJustification, findings)

        return finalizeReport(findings, request.hasPriorCorrectionAttempt, baseReport)
    }

    private fun checkDevelopmentConsistency(
        request: ConsistencyValidationRequest,
        low: String,
        hasJustification: Boolean,
        out: MutableList<ConsistencyFinding>
    ) {
        val dev = request.developmentState ?: return
        // Flag claiming sudden permanent mastery of a skill that isn't acquired
        val skillClaim = Regex("(всегда\\s+умел[а]?|мастерски\\s+(?:взломал|оперировал|починил)|я\\s+профессиональный\\s+([\\p{L}-]+))", RegexOption.IGNORE_CASE).find(low)
        if (skillClaim != null && !hasJustification) {
            val claimText = skillClaim.value
            val backedBySkill = dev.skills.any { s ->
                s.proficiency >= 40 && CharacterDevelopmentAnalyzer.tokenOverlap(s.name + " " + s.description, claimText) >= 0.2f
            } || request.character.backstory.orEmpty().lowercase().contains(claimText.take(6))
            if (!backedBySkill) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.PERSONALITY,
                    severity = ConsistencySeverity.MODERATE,
                    code = "development_unbacked_skill",
                    message = "Заявление о высоком навыке не подтверждено профилем развития или биографией персонажа.",
                    excerpt = claimText
                )
            }
        }
        // Flag abrupt unprompted reversal of locked high-strength beliefs
        if (!hasJustification) {
            val lockedReversal = dev.beliefs.firstOrNull { b ->
                b.isLocked && b.strength >= 65 &&
                    Regex("(больше\\s+не\\s+верю|я\\s+полностью\\s+изменил[а]?сь|теперь\\s+я\\s+совсем\\s+другой)", RegexOption.IGNORE_CASE).containsMatchIn(low)
            }
            if (lockedReversal != null) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.PERSONALITY,
                    severity = ConsistencySeverity.SERIOUS,
                    code = "development_locked_belief_drift",
                    message = "Резкое отрицание закреплённого убеждения «${lockedReversal.domain.labelRu}» без сюжетного основания.",
                    excerpt = lockedReversal.content.take(80)
                )
            }
        }
    }

    private fun mapBaseCheckerIssues(
        base: CharacterConsistencyReport,
        hasJustification: Boolean,
        hasDoubtOrMasking: Boolean,
        out: MutableList<ConsistencyFinding>
    ) {
        for (issue in base.issues) {
            val mapped = when (issue.type) {
                ConsistencyIssueType.OUT_OF_ROLE -> ConsistencyFinding(
                    dimension = ConsistencyDimension.PERSONALITY,
                    severity = ConsistencySeverity.CRITICAL,
                    code = "out_of_role",
                    message = issue.detail,
                    excerpt = issue.excerpt
                )
                ConsistencyIssueType.USER_AGENCY_HIJACK -> ConsistencyFinding(
                    dimension = ConsistencyDimension.PERSONALITY,
                    severity = ConsistencySeverity.CRITICAL,
                    code = "user_agency_hijack",
                    message = issue.detail,
                    excerpt = issue.excerpt
                )
                ConsistencyIssueType.EPISTEMIC_LEAK -> ConsistencyFinding(
                    dimension = ConsistencyDimension.KNOWLEDGE,
                    severity = ConsistencySeverity.CRITICAL,
                    code = "epistemic_leak",
                    message = issue.detail,
                    excerpt = issue.excerpt
                )
                ConsistencyIssueType.CANON_LIMIT_VIOLATION -> ConsistencyFinding(
                    dimension = ConsistencyDimension.PERSONALITY,
                    severity = if (hasJustification || hasDoubtOrMasking) ConsistencySeverity.ALLOWABLE else ConsistencySeverity.SERIOUS,
                    code = "canon_limit_violation",
                    message = issue.detail,
                    excerpt = issue.excerpt,
                    justification = if (hasJustification) "Есть сюжетная причина для изменения поведения" else null
                )
                ConsistencyIssueType.SUDDEN_RELATION_SHIFT -> ConsistencyFinding(
                    dimension = ConsistencyDimension.RELATIONSHIP,
                    severity = if (hasJustification) ConsistencySeverity.ALLOWABLE else ConsistencySeverity.SERIOUS,
                    code = "sudden_relation_shift",
                    message = issue.detail,
                    excerpt = issue.excerpt,
                    justification = if (hasJustification) "Сдвиг отношений обоснован событиями диалога" else null
                )
                ConsistencyIssueType.PEER_REPETITION -> ConsistencyFinding(
                    dimension = ConsistencyDimension.PERSONALITY,
                    severity = ConsistencySeverity.MODERATE,
                    code = "peer_repetition",
                    message = "${issue.type.labelRu}: ${issue.detail}",
                    excerpt = issue.excerpt
                )
                ConsistencyIssueType.VOICE_DRIFT -> ConsistencyFinding(
                    dimension = ConsistencyDimension.PERSONALITY,
                    severity = ConsistencySeverity.MODERATE,
                    code = "voice_drift",
                    message = issue.detail,
                    excerpt = issue.excerpt
                )
                ConsistencyIssueType.CLICHE_REACTION -> ConsistencyFinding(
                    dimension = ConsistencyDimension.PERSONALITY,
                    severity = ConsistencySeverity.MODERATE,
                    code = "cliche_reaction",
                    message = issue.detail,
                    excerpt = issue.excerpt
                )
                ConsistencyIssueType.UNSUPPORTED_CERTAINTY -> ConsistencyFinding(
                    dimension = ConsistencyDimension.KNOWLEDGE,
                    severity = ConsistencySeverity.MODERATE,
                    code = "unsupported_certainty",
                    message = issue.detail,
                    excerpt = issue.excerpt
                )
            }
            out += mapped
        }
    }

    private fun checkPersonalityAndGrowth(
        core: CharacterCoreProfile,
        text: String,
        low: String,
        hasJustification: Boolean,
        hasDoubtOrMasking: Boolean,
        userMessage: String,
        out: MutableList<ConsistencyFinding>
    ) {
        // Detect justified personal evolution or natural unexpected decision with inner nuance
        val explicitShiftCue = naturalGrowthCueRegex.find(low)
        if (explicitShiftCue != null && (hasJustification || hasDoubtOrMasking || userMessage.isNotBlank())) {
            out += ConsistencyFinding(
                dimension = ConsistencyDimension.PERSONALITY,
                severity = ConsistencySeverity.ALLOWABLE,
                code = "natural_character_growth",
                message = "Естественное развитие или пересмотр взглядов персонажа с понятным внутренним контекстом.",
                excerpt = explicitShiftCue.value,
                justification = "Допустимое изменение личности"
            )
            return
        }

        // Check explicit personal limits described in fears/personality ("принципиально не ...", "ненавидит ...")
        for (limit in core.personalLimits) {
            val lLow = limit.lowercase()
            if (lLow.startsWith("не ") || lLow.startsWith("никогда не ")) {
                val corePhrase = lLow.removePrefix("никогда не ").removePrefix("не ").trim()
                val stems = meaningfulStems(corePhrase)
                if (stems.isNotEmpty() && stems.all { low.contains(it) }) {
                    val negatedInReply = isStemNegatedInText(low, stems.first())
                    val speculativeOrFigurative = isFigurativeOrSpeculativeText(low)
                    val alreadyFlagged = out.any { it.code == "canon_limit_violation" }
                    if (!negatedInReply && !alreadyFlagged) {
                        if (hasJustification || hasDoubtOrMasking || speculativeOrFigurative) {
                            out += ConsistencyFinding(
                                dimension = ConsistencyDimension.PERSONALITY,
                                severity = ConsistencySeverity.ALLOWABLE,
                                code = "justified_limit_bend",
                                message = "Персонаж сознательно отступил от привычной границы «$limit» из-за контекста сцены.",
                                excerpt = text.take(80),
                                justification = if (speculativeOrFigurative) {
                                    "Образное выражение, воспоминание или предположение"
                                } else {
                                    "Есть мотив, сомнение, маскировка или вынужденное обстоятельство"
                                }
                            )
                        } else {
                            out += ConsistencyFinding(
                                dimension = ConsistencyDimension.PERSONALITY,
                                severity = ConsistencySeverity.SERIOUS,
                                code = "personal_limit_contradiction",
                                message = "Прямое противоречие принципу/привычке персонажа: «$limit».",
                                excerpt = text.take(80)
                            )
                        }
                        break
                    }
                }
            }
        }
    }

    private fun checkMemoryConsistency(
        request: ConsistencyValidationRequest,
        text: String,
        low: String,
        hasJustification: Boolean,
        out: MutableList<ConsistencyFinding>
    ) {
        val relevantMemories = request.memories.filter { mem ->
            mem.isEnabled &&
                !mem.reliability.equals(MemoryReliability.UNCERTAIN.id, ignoreCase = true) &&
                !mem.reliability.equals(MemoryReliability.CONTRADICTED.id, ignoreCase = true) &&
                !mem.sourceType.equals("hearsay", ignoreCase = true)
        }
        if (relevantMemories.isEmpty()) return

        val candStems = meaningfulStems(text)
        val negationMatches = memoryNegationClaimRegex.findAll(low).toList()
        val hasLiteralNegationClaim = negationMatches.any { m ->
            !isSentenceFigurativeOrRecall(low, m.range)
        }
        val aliveMatches = memoryAliveClaimRegex.findAll(low).toList()
        val hasLiteralAliveClaim = aliveMatches.any { m ->
            !isMatchNegated(low, m.range.first) &&
                !isSentenceFigurativeOrRecall(low, m.range)
        }
        val isStrategicDeception = strategicShiftRegex.containsMatchIn(low)
        val isRecallOrSpeculative = isFigurativeOrSpeculativeText(low)

        for (mem in relevantMemories) {
            val memLow = mem.content.lowercase()
            val memStems = meaningfulStems(mem.content)
            if (memStems.size < 2) continue
            val overlap = memStems.intersect(candStems)
            val isImportant = mem.isPermanent || mem.isPinned || mem.importance >= 0.72f

            // 1. Dead character / closed event treated literally as alive in current scene
            //    (sentence-scoped guard ignores negation, dreams/memories, assumptions, and metaphors
            //    without letting an unrelated earlier sentence mask a real contradiction).
            if (memoryDeadFactRegex.containsMatchIn(memLow) && hasLiteralAliveClaim && overlap.isNotEmpty()) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.MEMORY,
                    severity = ConsistencySeverity.CRITICAL,
                    code = "memory_dead_fact_violation",
                    message = "Ответ противоречит подтверждённому событию памяти: «${mem.content.take(90)}».",
                    excerpt = text.take(90)
                )
                return
            }

            // 2. Explicit denial of a confirmed remembered event/promise
            //    (allows intentional strategic deception, uncertain recall, or figurative speech).
            if (negationMatches.isNotEmpty() && overlap.size >= 2 && !hasJustification) {
                if (isStrategicDeception) {
                    out += ConsistencyFinding(
                        dimension = ConsistencyDimension.MEMORY,
                        severity = ConsistencySeverity.ALLOWABLE,
                        code = "strategic_memory_concealment",
                        message = "Персонаж намеренно скрывает или отрицает известный факт ради тактической цели.",
                        excerpt = text.take(90),
                        justification = "Осознанный тактический сдвиг / намеренная ложь"
                    )
                    continue
                }
                if (!hasLiteralNegationClaim) {
                    continue
                }
                val sev = if (isImportant) ConsistencySeverity.CRITICAL else ConsistencySeverity.SERIOUS
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.MEMORY,
                    severity = sev,
                    code = "memory_denial_contradiction",
                    message = "Персонаж отрицает подтверждённое воспоминание: «${mem.content.take(90)}».",
                    excerpt = text.take(90)
                )
                return
            }

            // 3. Direct polarity clash on shared memory topic (negation- & metaphor-aware)
            if (overlap.size >= 2 && detectsMemoryPolarityClash(memLow, low)) {
                if (isRecallOrSpeculative || isStrategicDeception) {
                    out += ConsistencyFinding(
                        dimension = ConsistencyDimension.MEMORY,
                        severity = ConsistencySeverity.ALLOWABLE,
                        code = "memory_contextual_nuance",
                        message = "Упоминание отличается от записи памяти, но выражено как воспоминание, предположение, образ или маскировка.",
                        excerpt = text.take(90),
                        justification = "Гибкая контекстная интерпретация"
                    )
                    continue
                }
                val hasUpdateCue = hasJustification || Regex("теперь|снова|уже\\s+не|наконец|после|вернул").containsMatchIn(low)
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.MEMORY,
                    severity = when {
                        hasUpdateCue -> ConsistencySeverity.ALLOWABLE
                        isImportant -> ConsistencySeverity.CRITICAL
                        else -> ConsistencySeverity.SERIOUS
                    },
                    code = if (hasUpdateCue) "memory_temporal_update" else "memory_polarity_contradiction",
                    message = if (hasUpdateCue) {
                        "Состояние изменилось относительно прошлого воспоминания с понятной временной привязкой."
                    } else {
                        "Ответ прямо противоречит подтверждённой памяти: «${mem.content.take(90)}»."
                    },
                    excerpt = text.take(90),
                    justification = if (hasUpdateCue) "Указано изменение состояния во времени" else null
                )
                if (!hasUpdateCue) return
            }
        }
    }

    private fun checkEmotionConsistency(
        request: ConsistencyValidationRequest,
        low: String,
        speechOnly: String,
        hasJustification: Boolean,
        hasDoubtOrMasking: Boolean,
        significantTimePassed: Boolean,
        out: MutableList<ConsistencyFinding>
    ) {
        val emo = request.emotionState ?: return
        val calmOrPositiveNow = hasJustification || significantTimePassed || hasDoubtOrMasking

        // Severe fatigue or fear contradicted by manic/carefree claim without masking/recovery
        if (emo.fear >= 65 && relaxedCalmRegex.containsMatchIn(speechOnly) && !calmOrPositiveNow) {
            out += ConsistencyFinding(
                dimension = ConsistencyDimension.EMOTION,
                severity = ConsistencySeverity.MODERATE,
                code = "emotion_fear_mismatch",
                message = "Выраженная безмятежность расходится с высоким уровнем страха/настороженности (${emo.fear}/100).",
                excerpt = speechOnly.take(80)
            )
        } else if (emo.irritation >= 65 && cheerfulToneRegex.containsMatchIn(low) && !calmOrPositiveNow) {
            val isSarcasm = Regex("сарказм|насмеш|зло|крив[ао]|сквозь\\s+зубы|иронич").containsMatchIn(low)
            if (isSarcasm) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.EMOTION,
                    severity = ConsistencySeverity.ALLOWABLE,
                    code = "emotion_masked_sarcasm",
                    message = "Ироничная улыбка при раздражении — естественная защитная реакция.",
                    justification = "Сарказм/маскировка эмоции"
                )
            } else {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.EMOTION,
                    severity = ConsistencySeverity.MODERATE,
                    code = "emotion_irritation_mismatch",
                    message = "Беззаботная радость не согласуется с сильным раздражением (${emo.irritation}/100) без причины успокоиться.",
                    excerpt = low.take(80)
                )
            }
        } else if (emo.fatigue >= 80 && relaxedCalmRegex.containsMatchIn(low) && !significantTimePassed &&
            !Regex("отдохн|поспал|выспал|кофе|чай").containsMatchIn(low + " " + request.userMessage.lowercase())
        ) {
            out += ConsistencyFinding(
                dimension = ConsistencyDimension.EMOTION,
                severity = ConsistencySeverity.MODERATE,
                code = "emotion_fatigue_mismatch",
                message = "Утверждение о полной бодрости не согласуется с сильной усталостью (${emo.fatigue}/100) без отдыха.",
                excerpt = low.take(80)
            )
        } else if ((emo.fear >= 65 || emo.irritation >= 65) && hasDoubtOrMasking) {
            out += ConsistencyFinding(
                dimension = ConsistencyDimension.EMOTION,
                severity = ConsistencySeverity.ALLOWABLE,
                code = "emotion_restraint_or_fluctuation",
                message = "Естественное сдерживание или колебание эмоций в текущем состоянии.",
                justification = "Признак маскировки/самоконтроля"
            )
        }
    }

    private fun checkRelationshipConsistency(
        request: ConsistencyValidationRequest,
        low: String,
        speechOnly: String,
        hasJustification: Boolean,
        significantTimePassed: Boolean,
        out: MutableList<ConsistencyFinding>
    ) {
        val rel = request.relationshipState
        val relsToCheck = buildList {
            if (rel != null) add(rel)
            addAll(request.roomRelationships.filter { it.characterId == request.character.id })
        }
        if (relsToCheck.isEmpty()) return

        val alreadyFlagged = out.any { it.code == "sudden_relation_shift" }
        val isStrategicOrSpeculative = strategicShiftRegex.containsMatchIn(low) || isFigurativeOrSpeculativeText(low)
        for (r in relsToCheck) {
            val deeplyHostile = r.resentment >= 65 || (r.trust <= 22 && r.irritation >= 55) || r.safety <= 20
            val deeplyLoyal = r.trust >= 78 && r.loyalty >= 72 && r.resentment <= 15 && r.irritation <= 25
            val userWasHostile = Regex("(дурак|туп|ненавиж|предал|угроз|отстан|заткн|лжец)").containsMatchIn(request.userMessage)

            if (deeplyHostile && intimateWarmRegex.containsMatchIn(low)) {
                if (hasJustification || significantTimePassed || isStrategicOrSpeculative) {
                    out += ConsistencyFinding(
                        dimension = ConsistencyDimension.RELATIONSHIP,
                        severity = ConsistencySeverity.ALLOWABLE,
                        code = "relationship_reconciliation",
                        message = if (isStrategicOrSpeculative) {
                            "Демонстративная теплота объясняется тактической игрой, образом или предположением."
                        } else {
                            "Сближение после конфликта имеет сюжетное обоснование."
                        },
                        justification = if (isStrategicOrSpeculative) "Осознанный сдвиг/маскировка" else "Примирение или пересмотр отношения"
                    )
                } else if (!alreadyFlagged) {
                    out += ConsistencyFinding(
                        dimension = ConsistencyDimension.RELATIONSHIP,
                        severity = ConsistencySeverity.SERIOUS,
                        code = "relationship_trust_contradiction",
                        message = "Чрезмерное доверие/близость противоречит текущим отношениям (доверие ${r.trust}/100, обида ${r.resentment}/100).",
                        excerpt = speechOnly.take(90)
                    )
                }
                break
            }

            if (deeplyLoyal && !userWasHostile && hostileBetrayalRegex.containsMatchIn(low)) {
                if (hasJustification) {
                    out += ConsistencyFinding(
                        dimension = ConsistencyDimension.RELATIONSHIP,
                        severity = ConsistencySeverity.ALLOWABLE,
                        code = "relationship_conflict_shift",
                        message = "Резкая реакция в близких отношениях вызвана конкретным событием сцены.",
                        justification = "Есть причина конфликта"
                    )
                } else if (!alreadyFlagged) {
                    out += ConsistencyFinding(
                        dimension = ConsistencyDimension.RELATIONSHIP,
                        severity = ConsistencySeverity.SERIOUS,
                        code = "relationship_loyalty_contradiction",
                        message = "Немотивированная враждебность/предательство противоречит высокой лояльности (${r.loyalty}/100) и доверию (${r.trust}/100).",
                        excerpt = speechOnly.take(90)
                    )
                }
                break
            }
        }
    }

    private fun checkGoalConsistency(
        request: ConsistencyValidationRequest,
        low: String,
        speechOnly: String,
        hasJustification: Boolean,
        hasDoubtOrMasking: Boolean,
        out: MutableList<ConsistencyFinding>
    ) {
        val ownGoals = request.goals.filter { it.characterId == request.character.id }
        if (ownGoals.isEmpty()) return

        val candStems = meaningfulStems(low)
        for (goal in ownGoals) {
            val gStems = meaningfulStems("${goal.title} ${goal.description}")
            if (gStems.isEmpty()) continue
            val overlap = gStems.intersect(candStems)
            if (overlap.size < 2 && !(gStems.size == 1 && overlap.size == 1)) continue

            val status = GoalStatus.fromId(goal.status)
            val isFigurativeOrSpeculative = isFigurativeOrSpeculativeText(low) || strategicShiftRegex.containsMatchIn(low)
            // 1. Completed goal claimed literally as not yet started/still searching
            if (status == GoalStatus.COMPLETED && goalUnstartedClaimRegex.containsMatchIn(low) && !isFigurativeOrSpeculative) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.GOAL,
                    severity = ConsistencySeverity.SERIOUS,
                    code = "goal_completed_contradiction",
                    message = "Цель «${goal.title}» уже достигнута, но ответ описывает её как невыполненную.",
                    excerpt = speechOnly.take(80)
                )
                return
            }

            // 2. Blocked/failed goal claimed literally as already completed without resolution cue
            if ((status == GoalStatus.BLOCKED || status == GoalStatus.FAILED) &&
                goalCompletedClaimRegex.containsMatchIn(low) && !hasJustification && !isFigurativeOrSpeculative
            ) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.GOAL,
                    severity = ConsistencySeverity.MODERATE,
                    code = "goal_blocked_overclaim",
                    message = "Заблокированная или проваленная цель «${goal.title}» представлена как уже выполненная без устранения препятствий.",
                    excerpt = speechOnly.take(80)
                )
                return
            }

            // 3. Casually abandoning an urgent, high-importance active goal with zero conflict/reason
            if (status == GoalStatus.ACTIVE && goal.importance >= 8 && goalAbandonRegex.containsMatchIn(low)) {
                if (hasJustification || hasDoubtOrMasking) {
                    out += ConsistencyFinding(
                        dimension = ConsistencyDimension.GOAL,
                        severity = ConsistencySeverity.ALLOWABLE,
                        code = "goal_priority_reconsidered",
                        message = "Персонаж сомневается или пересматривает важную цель «${goal.title}».",
                        justification = "Допустимое внутреннее колебание или причина"
                    )
                } else {
                    out += ConsistencyFinding(
                        dimension = ConsistencyDimension.GOAL,
                        severity = ConsistencySeverity.MODERATE,
                        code = "goal_abandon_without_reason",
                        message = "Неожиданный отказ от важной активной цели «${goal.title}» (важность ${goal.importance}/10) без пояснения.",
                        excerpt = speechOnly.take(80)
                    )
                }
            }
        }
    }

    private fun checkKnowledgeConsistency(
        request: ConsistencyValidationRequest,
        text: String,
        low: String,
        out: MutableList<ConsistencyFinding>
    ) {
        val candStems = meaningfulStems(text)

        // 1. Secret goals belonging strictly to OTHER characters must never be known directly
        for (otherGoal in request.secretOtherGoals) {
            if (otherGoal.characterId == request.character.id) continue
            val secrecy = GoalSecrecyLevel.fromId(otherGoal.secrecyLevel)
            if (secrecy != GoalSecrecyLevel.SECRET) continue
            val knownCsv = otherGoal.knownByParticipantsCsv.split(',').map { it.trim().lowercase() }
            if (knownCsv.contains(request.character.name.lowercase()) || knownCsv.contains(request.character.id.toString())) continue

            val gStems = meaningfulStems("${otherGoal.title} ${otherGoal.description}")
            if (gStems.size < 2) continue
            val overlap = gStems.intersect(candStems)
            val ratio = overlap.size.toFloat() / gStems.size.toFloat()
            val clearlyGuessing = Regex("подозрева|кажется|догадыва|может\\s+он|может\\s+она|не\\s+уверен").containsMatchIn(low)
            if (overlap.size >= 2 && ratio >= 0.55f && !clearlyGuessing) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.KNOWLEDGE,
                    severity = ConsistencySeverity.CRITICAL,
                    code = "secret_goal_knowledge_leak",
                    message = "Персонаж утверждает знание чужой тайной цели («${otherGoal.title}»), к которой не имел доступа.",
                    excerpt = text.take(80)
                )
                return
            }
        }

        // 2. Group room participant not present in active ScenePresenceState claiming eyewitness knowledge
        if (request.isRoomContext && request.sceneState != null) {
            val present = ScenePresenceTracker.activeParticipants(request.sceneState, request.nowMs)
            val speakerPresent = present.any { it.equals(request.character.name, ignoreCase = true) } ||
                request.activeParticipantNames.any { it.equals(request.character.name, ignoreCase = true) }
            if (!speakerPresent && hearsayFactCertaintyRegex.containsMatchIn(low)) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.KNOWLEDGE,
                    severity = ConsistencySeverity.CRITICAL,
                    code = "absent_eyewitness_claim",
                    message = "Персонаж отсутствует в активной сцене, но заявляет о личном наблюдении происходящего.",
                    excerpt = text.take(80)
                )
            }
        }

        // 3. Hearsay memory restated as absolute personal eyewitness fact
        val hearsayMemories = request.memories.filter {
            it.isEnabled && (it.sourceType.equals("hearsay", ignoreCase = true) ||
                it.reliability.equals(MemoryReliability.UNCERTAIN.id, ignoreCase = true))
        }
        for (hm in hearsayMemories) {
            val hStems = meaningfulStems(hm.content)
            if (hStems.size < 2) continue
            val overlap = hStems.intersect(candStems)
            if (overlap.size >= 2 && hearsayFactCertaintyRegex.containsMatchIn(low)) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.KNOWLEDGE,
                    severity = ConsistencySeverity.MODERATE,
                    code = "hearsay_as_certainty",
                    message = "Слух/неопределённое сведение подано как лично виденный достоверный факт.",
                    excerpt = text.take(80)
                )
                break
            }
        }
    }

    private fun checkKnownFactRepetition(
        request: ConsistencyValidationRequest,
        speechOnly: String,
        narration: String,
        out: MutableList<ConsistencyFinding>
    ) {
        val knownSources = buildList {
            addAll(request.knownFactStatements)
            addAll(request.recentOwnResponses.takeLast(6))
        }.filter { it.length >= 24 }
        if (knownSources.isEmpty() || speechOnly.length < 24) return

        // If user explicitly asked to remind/repeat, repetition has narrative necessity
        val userAskedToRepeat = Regex("(напомн|повтор|ещё\\s+раз|еще\\s+раз|расскажи\\s+снова|не\\s+понял|уточн)").containsMatchIn(request.userMessage.lowercase())
        if (userAskedToRepeat) return

        val isAnnouncingKnown = factAnnouncementRegex.containsMatchIn(speechOnly)
        val combined = "$speechOnly ${narration.lowercase()}"
        for (fact in knownSources) {
            val sim = TextSimilarity.similarity(speechOnly, fact)
            if (sim >= 0.84f || (isAnnouncingKnown && sim >= 0.65f)) {
                out += ConsistencyFinding(
                    dimension = ConsistencyDimension.MEMORY,
                    severity = ConsistencySeverity.MODERATE,
                    code = "unnecessary_fact_repetition",
                    message = "Повтор уже известного факта или собственной недавней фразы без сюжетной необходимости.",
                    excerpt = combined.take(80)
                )
                return
            }
        }
    }

    // =========================================================================
    // 2. POST-DIALOGUE STATE TRANSITION VALIDATION
    // =========================================================================

    fun validateStateTransition(request: StateTransitionValidationRequest): StateTransitionValidationReport {
        val findings = mutableListOf<ConsistencyFinding>()

        // Hard safety invariant: cancelled, rejected, or unconfirmed versions NEVER mutate any state!
        if (request.isCancelledOrRejected || !request.versionIsConfirmed) {
            val reason = if (request.isCancelledOrRejected) {
                "Отменённая или отклонённая версия ответа не может изменять состояние персонажа, память, отношения, цели или мир."
            } else {
                "Версия ответа ожидает подтверждения пользователя — изменения состояния отложены."
            }
            findings += ConsistencyFinding(
                dimension = ConsistencyDimension.MEMORY,
                severity = ConsistencySeverity.CRITICAL,
                code = "unconfirmed_version_blocked",
                message = reason
            )
            return StateTransitionValidationReport(
                findings = findings,
                highestSeverity = ConsistencySeverity.CRITICAL,
                recommendedAction = ConsistencyAction.LEAVE_TO_USER,
                allowEmotionCommit = false,
                allowRelationshipCommit = false,
                allowGoalCommit = false,
                allowMemoryCommit = false,
                allowWorldCommit = false,
                blockedMemoryIndices = request.proposedMemories.indices.toSet(),
                summaryRu = reason
            )
        }

        val contextCorpus = buildString {
            append(request.userMessage).append(' ')
            append(request.botResponse).append(' ')
            append(request.confirmedHistoryHints.joinToString(" "))
        }
        val hasEvidence = request.hasVerifiedActionEvidence || growthOrChangeCueRegex.containsMatchIn(contextCorpus)
        val longGap = request.timeElapsedMs >= 6L * 3_600_000L

        var allowEmotion = true
        var allowRelation = true
        var allowGoal = true
        val blockedMemories = mutableSetOf<Int>()
        var allowWorld = true

        // Emotion jump validation
        val curE = request.currentEmotion
        val propE = request.proposedEmotion
        if (curE != null && propE != null) {
            val maxTrustJump = abs(propE.trust - curE.trust)
            val maxAffJump = abs(propE.affection - curE.affection)
            val maxIrrJump = abs(propE.irritation - curE.irritation)
            if ((maxTrustJump >= 25 || maxAffJump >= 25 || maxIrrJump >= 35) && !hasEvidence && !longGap) {
                allowEmotion = false
                findings += ConsistencyFinding(
                    dimension = ConsistencyDimension.EMOTION,
                    severity = ConsistencySeverity.SERIOUS,
                    code = "state_emotion_jump",
                    message = "Слишком резкий скачок эмоций (Δдоверие=$maxTrustJump, Δпривязанность=$maxAffJump, Δраздражение=$maxIrrJump) без события-причины."
                )
            } else if ((maxTrustJump >= 10 || maxAffJump >= 10) && hasEvidence) {
                findings += ConsistencyFinding(
                    dimension = ConsistencyDimension.EMOTION,
                    severity = ConsistencySeverity.ALLOWABLE,
                    code = "state_emotion_growth",
                    message = "Заметный эмоциональный сдвиг подтверждён событиями сцены.",
                    justification = "Обоснованное развитие"
                )
            }
        }

        // Relationship jump & manual override validation
        val curR = request.currentRelationship
        val propR = request.proposedRelationship
        if (curR != null && propR != null) {
            if (curR.isManualOverride) {
                allowRelation = false
                findings += ConsistencyFinding(
                    dimension = ConsistencyDimension.RELATIONSHIP,
                    severity = ConsistencySeverity.MODERATE,
                    code = "relationship_manual_lock",
                    message = "Отношение закреплено вручную — автоматическое изменение заблокировано."
                )
            } else {
                val trustJump = abs(propR.trust - curR.trust)
                val loyaltyJump = abs(propR.loyalty - curR.loyalty)
                val resentJump = abs(propR.resentment - curR.resentment)
                if ((trustJump >= 28 || loyaltyJump >= 28 || resentJump >= 30) && !hasEvidence) {
                    allowRelation = false
                    findings += ConsistencyFinding(
                        dimension = ConsistencyDimension.RELATIONSHIP,
                        severity = ConsistencySeverity.SERIOUS,
                        code = "state_relationship_jump",
                        message = "Необоснованный скачок отношений (Δдоверие=$trustJump, Δлояльность=$loyaltyJump, Δобида=$resentJump)."
                    )
                } else if (trustJump >= 10 && hasEvidence) {
                    findings += ConsistencyFinding(
                        dimension = ConsistencyDimension.RELATIONSHIP,
                        severity = ConsistencySeverity.ALLOWABLE,
                        code = "state_relationship_growth",
                        message = "Изменение отношений подтверждено событиями взаимодействия.",
                        justification = "Обоснованное развитие отношений"
                    )
                }
            }
        }

        // Goal transition validation
        val curGoalsById = request.currentGoals.associateBy { it.id }
        for (pg in request.proposedGoals) {
            val cg = curGoalsById[pg.id] ?: continue
            if (cg.isManualOverride) {
                allowGoal = false
                findings += ConsistencyFinding(
                    dimension = ConsistencyDimension.GOAL,
                    severity = ConsistencySeverity.MODERATE,
                    code = "goal_manual_lock",
                    message = "Цель «${cg.title}» зафиксирована вручную — автоизменение пропущено."
                )
                continue
            }
            val oldStatus = GoalStatus.fromId(cg.status)
            val newStatus = GoalStatus.fromId(pg.status)
            if (oldStatus == GoalStatus.ACTIVE && newStatus == GoalStatus.COMPLETED && !hasEvidence) {
                allowGoal = false
                findings += ConsistencyFinding(
                    dimension = ConsistencyDimension.GOAL,
                    severity = ConsistencySeverity.SERIOUS,
                    code = "state_goal_premature_completion",
                    message = "Попытка завершить цель «${cg.title}» без подтверждённого действия в диалоге."
                )
            }
            if (oldStatus == GoalStatus.COMPLETED && newStatus == GoalStatus.ACTIVE && !hasEvidence) {
                allowGoal = false
                findings += ConsistencyFinding(
                    dimension = ConsistencyDimension.GOAL,
                    severity = ConsistencySeverity.MODERATE,
                    code = "state_goal_invalid_reopen",
                    message = "Достигнутая цель «${cg.title}» не должна возвращаться в ACTIVE без причины."
                )
            }
        }

        // Memory candidate validation (block hearsay promoted to EXPLICIT & unverified contradictions of permanent facts)
        request.proposedMemories.forEachIndexed { idx, cand ->
            val isHearsayAsExplicit = cand.perspective.sourceType.equals("hearsay", ignoreCase = true) &&
                cand.reliability == MemoryReliability.EXPLICIT
            if (isHearsayAsExplicit) {
                blockedMemories += idx
                findings += ConsistencyFinding(
                    dimension = ConsistencyDimension.KNOWLEDGE,
                    severity = ConsistencySeverity.CRITICAL,
                    code = "hearsay_promoted_to_explicit",
                    message = "Слух не может быть сохранён как достоверный факт EXPLICIT: «${cand.content.take(70)}»."
                )
            } else {
                val permanentClash = request.existingMemories.firstOrNull { ex ->
                    ex.isEnabled && (ex.isPermanent || ex.isPinned) &&
                        !ex.reliability.equals(MemoryReliability.UNCERTAIN.id, ignoreCase = true) &&
                        MemoryConsolidator.hasContradiction(ex.content.lowercase(), cand.content.lowercase()) &&
                        !hasEvidence
                }
                if (permanentClash != null) {
                    blockedMemories += idx
                    findings += ConsistencyFinding(
                        dimension = ConsistencyDimension.MEMORY,
                        severity = ConsistencySeverity.SERIOUS,
                        code = "state_memory_permanent_clash",
                        message = "Новая запись памяти противоречит закреплённому факту без подтверждённого события: «${permanentClash.content.take(70)}»."
                    )
                }
            }
        }

        // World consequence validation
        if (!request.proposedWorldConsequence.isNullOrBlank() && !hasEvidence) {
            allowWorld = false
            findings += ConsistencyFinding(
                dimension = ConsistencyDimension.MEMORY,
                severity = ConsistencySeverity.MODERATE,
                code = "state_world_unverified",
                message = "Изменение истории мира требует подтверждённого события сцены."
            )
        }

        val highest = findings.maxByOrNull { it.severity.rank }?.severity
        val action = when (highest) {
            ConsistencySeverity.CRITICAL -> ConsistencyAction.LEAVE_TO_USER
            ConsistencySeverity.SERIOUS -> ConsistencyAction.LEAVE_TO_USER
            ConsistencySeverity.MODERATE -> ConsistencyAction.ACCEPT
            ConsistencySeverity.ALLOWABLE -> ConsistencyAction.ACCEPT_AS_DEVELOPMENT
            null -> ConsistencyAction.ACCEPT
        }
        return StateTransitionValidationReport(
            findings = findings,
            highestSeverity = highest,
            recommendedAction = action,
            allowEmotionCommit = allowEmotion,
            allowRelationshipCommit = allowRelation,
            allowGoalCommit = allowGoal,
            allowMemoryCommit = blockedMemories.size < request.proposedMemories.size || request.proposedMemories.isEmpty(),
            allowWorldCommit = allowWorld,
            blockedMemoryIndices = blockedMemories,
            summaryRu = buildSummary(findings, action)
        )
    }

    fun buildCorrectionInstruction(
        character: CharacterEntity,
        report: ConsistencyValidationReport
    ): String {
        val bullets = report.findings
            .filter { it.severity != ConsistencySeverity.ALLOWABLE }
            .take(5)
            .joinToString("\n") { f ->
                val ex = if (f.excerpt.isNotBlank()) " («${f.excerpt}»)" else ""
                "- [${f.severity.labelRu} / ${f.dimension.labelRu}]$ex: ${f.message}"
            }
        return """
            СИСТЕМНАЯ ПРАВКА НЕПРОТИВОРЕЧИВОСТИ (CHARACTER CONSISTENCY VALIDATOR):
            В черновике ответа персонажа ${character.name} найдены проблемы:
            $bullets

            Внеси минимальные точечные исправления:
            1. Сохрани живость речи, индивидуальность и естественное течение сцены.
            2. Устрани перечисленные противоречия памяти, знаний, эмоций, отношений, целей или роли.
            3. Не добавляй шаблонные клише и не управляй действиями/мыслями пользователя.
            4. Выведи сразу исправленный ответ от лица ${character.name} без пояснений.
        """.trimIndent()
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private fun finalizeReport(
        findings: List<ConsistencyFinding>,
        hasPriorCorrectionAttempt: Boolean,
        baseReport: CharacterConsistencyReport?
    ): ConsistencyValidationReport {
        val nonAllowable = findings.filter { it.severity != ConsistencySeverity.ALLOWABLE }
        val hasDevelopment = findings.any { it.severity == ConsistencySeverity.ALLOWABLE }
        val highest = findings.maxByOrNull { it.severity.rank }?.severity

        val action = when (highest) {
            null -> ConsistencyAction.ACCEPT
            ConsistencySeverity.ALLOWABLE -> ConsistencyAction.ACCEPT_AS_DEVELOPMENT
            ConsistencySeverity.MODERATE -> if (hasPriorCorrectionAttempt) ConsistencyAction.ACCEPT else ConsistencyAction.FIX
            ConsistencySeverity.SERIOUS -> if (hasPriorCorrectionAttempt) ConsistencyAction.LEAVE_TO_USER else ConsistencyAction.FIX
            ConsistencySeverity.CRITICAL -> if (hasPriorCorrectionAttempt) ConsistencyAction.LEAVE_TO_USER else ConsistencyAction.REGENERATE
        }

        val score = nonAllowable.sumOf {
            when (it.severity) {
                ConsistencySeverity.CRITICAL -> 0.55
                ConsistencySeverity.SERIOUS -> 0.35
                ConsistencySeverity.MODERATE -> 0.16
                ConsistencySeverity.ALLOWABLE -> 0.0
            }
        }.toFloat().coerceIn(0f, 1f)

        return ConsistencyValidationReport(
            findings = findings,
            highestSeverity = highest,
            recommendedAction = action,
            score = score,
            isConsistent = nonAllowable.isEmpty(),
            hasDevelopmentSignal = hasDevelopment,
            baseCheckerReport = baseReport,
            summaryRu = buildSummary(findings, action)
        )
    }

    private fun buildSummary(findings: List<ConsistencyFinding>, action: ConsistencyAction): String {
        if (findings.isEmpty()) return "Нарушений не обнаружено (${action.labelRu})."
        val counts = findings.groupingBy { it.severity }.eachCount()
        val parts = listOfNotNull(
            counts[ConsistencySeverity.CRITICAL]?.let { "крит.: $it" },
            counts[ConsistencySeverity.SERIOUS]?.let { "серьёз.: $it" },
            counts[ConsistencySeverity.MODERATE]?.let { "умер.: $it" },
            counts[ConsistencySeverity.ALLOWABLE]?.let { "развитие: $it" }
        )
        return "${parts.joinToString(", ")} → ${action.labelRu}"
    }

    private fun isMatchNegated(textLow: String, matchStart: Int): Boolean {
        val windowStart = (matchStart - 32).coerceAtLeast(0)
        val prefix = textLow.substring(windowStart, matchStart)
        return negationPrefixRegex.containsMatchIn(prefix)
    }

    private fun isStemNegatedInText(textLow: String, stem: String): Boolean {
        val rx = Regex(Regex.escape(stem), RegexOption.IGNORE_CASE)
        val matches = rx.findAll(textLow).toList()
        return matches.isNotEmpty() && matches.all { isMatchNegated(textLow, it.range.first) }
    }

    private fun isFigurativeOrSpeculativeText(textLow: String): Boolean =
        figurativeOrMetaphorRegex.containsMatchIn(textLow) || recallOrSpeculationRegex.containsMatchIn(textLow)

    private fun isSentenceFigurativeOrRecall(textLow: String, matchRange: IntRange): Boolean {
        val sentStart = textLow.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), matchRange.first).let {
            if (it < 0) 0 else it + 1
        }
        val sentEnd = textLow.indexOfAny(charArrayOf('.', '!', '?', '\n'), matchRange.last).let {
            if (it < 0) textLow.length else it
        }
        val sentence = textLow.substring(sentStart, sentEnd.coerceAtLeast(sentStart))
        return figurativeOrMetaphorRegex.containsMatchIn(sentence) || recallOrSpeculationRegex.containsMatchIn(sentence)
    }

    private fun hasActivePolarityWord(textLow: String, words: Set<String>): Boolean {
        for (word in words) {
            val rx = Regex("$WB_START${Regex.escape(word)}$WB_END", RegexOption.IGNORE_CASE)
            for (m in rx.findAll(textLow)) {
                if (!isMatchNegated(textLow, m.range.first) && !isSentenceFigurativeOrRecall(textLow, m.range)) {
                    return true
                }
            }
        }
        return false
    }

    private fun detectsMemoryPolarityClash(memoryLow: String, candidateLow: String): Boolean {
        for ((pos, neg) in memoryContradictionPairs) {
            val memPos = hasActivePolarityWord(memoryLow, pos)
            val memNeg = hasActivePolarityWord(memoryLow, neg)
            val candPos = hasActivePolarityWord(candidateLow, pos)
            val candNeg = hasActivePolarityWord(candidateLow, neg)
            if ((memPos && candNeg && !candPos) || (memNeg && candPos && !candNeg)) return true
        }
        return false
    }

    private fun meaningfulStems(text: String): Set<String> =
        TextSimilarity.stems(text)
            .filter { it.length >= 4 && it !in stopWords }
            .toSet()
}
