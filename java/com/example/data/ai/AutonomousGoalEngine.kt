package com.example.data.ai

import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.WorldEntity
import com.example.data.local.WorldMode
import kotlin.math.abs

/**
 * Autonomous Character Goals Engine (IF10.ai Stage 3).
 *
 * Pure-Kotlin domain engine (zero org.json / Context dependency) covering:
 * - Individualized non-stereotyped goal formation (never derived from role/profession/gender/age)
 * - Strict distinction between passive wishes/dreams/fears and active goals
 * - Separation of Goal -> Intention -> Realized Action layers
 * - Multi-factor individualized priority planning with conflict/fear/value modulation
 * - Justified lifecycle state machine (ACTIVE / PAUSED / BLOCKED / COMPLETED / FAILED / ABANDONED)
 * - Scene-bounded group secrecy isolation, cooperation, and competition
 * - MemoryEngine2 bridge (strictly separating prospective intentions from verified facts)
 */
object AutonomousGoalEngine {

    private val passiveWishRegex = Regex(
        "^(?:мечтаю|мечтает|хотелось бы|было бы здорово|было бы хорошо|иногда хочется|надеюсь однажды|боюсь|опасаюсь|желаю,?\\s+чтобы|вот бы|если бы|dream of|wish i could|hope someday|afraid of|fear that)(?![\\p{L}\\p{N}_])",
        RegexOption.IGNORE_CASE
    )

    private val conditionalOrFutureMentionRegex = Regex(
        "(?:если бы|было бы|возможно|наверное|хотел[а]? бы|хочу|планирую|собираюсь|намерен[а]?|попробую|может быть|в будущем|позже|завтра|could|would|might|maybe|plan to|want to|intend to|will try)",
        RegexOption.IGNORE_CASE
    )

    private val negatedVerbPrefixRegex = Regex(
        "(?:не|так и не|ещё не|еще не|пока не|никогда не|не смог|не смогла|не удалось|не получилось|отказал|stopped|never|didn'?t|failed to|not yet)\\s+$"
    )

    private val realizationCueRegex = Regex(
        "(?:наконец\\s+(?:нашёл|нашла|получил|добрал|закончил|завершил|удалось|сделал)|удалось\\s+(?:найти|получить|договориться|решить|убедить|спасти|открыть|вернуть)|выполнил[а]?|завершил[а]?|достиг(?:ла)?|передал[а]?\\s+в\\s+руки|нашёл\\s+и\\s+взял|подписал[а]?\\s+договор|получил[а]?\\s+ответ|закрыл[а]?\\s+вопрос|completed|accomplished|succeeded in|finally found|finally got)",
        RegexOption.IGNORE_CASE
    )

    private val failureCueRegex = Regex(
        "(?:провалил[а]?|провал|необратимо\\s+потерян|шанс\\s+упущен|слишком\\s+поздно|полностью\\s+сорвал|уничтожен[ао]?|прекратил[а]?\\s+попытки|сдал[а]?ся|отказываюсь\\s+от\\s+этого|failed completely|too late|irrevocably lost|gave up on)",
        RegexOption.IGNORE_CASE
    )

    private val obstacleCueRegex = Regex(
        "(?:заперт[ао]?|закрыт[ао]?|нет\\s+ключа|нет\\s+доступа|не\\s+пускает|заблокирован|отказывается\\s+помогать|мешает|преграда|тупик|не\\s+хватает\\s+(?:денег|ресурс|времени|сил|доверия|информации)|опасно\\s+действовать|стража\\s+перекрыла|locked|blocked|no access|no key|refuses to help|insufficient|barrier)",
        RegexOption.IGNORE_CASE
    )

    private val obstacleResolvedCueRegex = Regex(
        "(?:открыл[а]?\\s+дверь|нашёл\\s+ключ|нашла\\s+ключ|доступ\\s+получен|препятствие\\s+снято|путь\\s+свободен|договорились\\s+о\\s+проходе|получил[а]?\\s+пропуск|снял[а]?\\s+замок|устранил[а]?\\s+преграду|unlocked|barrier cleared|got access|obstacle resolved)",
        RegexOption.IGNORE_CASE
    )

    private val abandonmentCueRegex = Regex(
        "(?:отказываюсь\\s+от\\s+цели|больше\\s+не\\s+хочу\\s+этого|бросаю\\s+это\\s+дело|мне\\s+это\\s+больше\\s+не\\s+нужно|abandon this goal|give up my goal)",
        RegexOption.IGNORE_CASE
    )

    private val progressCueRegex = Regex(
        "(?:продвинул|сдвинулся|нашёл\\s+след|нашла\\s+след|узнал[а]?\\s+часть|выяснил[а]?|подготовил[а]?|приблизил|сделал[а]?\\s+шаг|собрал[а]?\\s+сведения|проверил[а]?|проследил[а]?|наметил[а]?|поговорил[а]?\\s+об|found a clue|made progress|prepared|gathered info|step closer)",
        RegexOption.IGNORE_CASE
    )

    private val promiseOrDutyContextRegex = Regex(
        "(?:обеща|клятв|обязан|должен|поручил|договор|обещал[а]?\\s+(?:защитить|помочь|молчать|не\\s+лезть)|swear|promise|duty|obligation)",
        RegexOption.IGNORE_CASE
    )

    // =========================================================================
    // 1. GOAL GENERATOR (ZERO ROLE/GENDER/AGE STEREOTYPING)
    // =========================================================================

    fun isPassiveWishDreamOrFear(statement: String): Boolean {
        val clean = statement.trim()
        if (clean.isEmpty()) return true
        val low = clean.lowercase()
        if (passiveWishRegex.containsMatchIn(low)) return true
        val hasActionCommitment = Regex(
            "(?:найти|вернуть|выяснить|защитить|доказать|остановить|сбежать|раскрыть|собрать|спасти|добиться|передать|убедить|предотвратить|разобраться|find|recover|uncover|protect|prove|stop|escape|save|achieve|deliver|convince)",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(low)
        val isPurelyOptative = Regex(
            "(?:мечт[аеуы]|хотелось\\s+бы|фантази|страх\\s+перед|боится\\s+что|страшно\\s+что|если\\s+бы\\s+можно\\s+было|wish|daydream|fantasy)",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(low)
        return isPurelyOptative && !hasActionCommitment
    }

    /**
     * Synthesizes initial or refreshed individualized goals ONLY from explicit character data,
     * personal backstory, confirmed memories, active relationships, and world context.
     * NEVER infers goals from character.role, profession, gender, age, or generic tropes.
     * Returns empty list legitimately when no grounded motivation exists.
     */
    fun generateInitialGoals(
        userId: Long,
        character: CharacterEntity,
        existingGoals: List<CharacterGoalEntity> = emptyList(),
        memories: List<MemoryEntity> = emptyList(),
        relationships: List<CharacterRelationshipEntity> = emptyList(),
        world: WorldEntity? = null,
        persona: PersonaEntity? = null,
        nowMs: Long = System.currentTimeMillis()
    ): List<CharacterGoalEntity> {
        val core = CharacterCoreBuilder.build(character)
        val created = mutableListOf<CharacterGoalEntity>()
        val existingTitles = existingGoals.map { normalizeText(it.title) }.toMutableSet()

        fun addIfNovel(goal: CharacterGoalEntity) {
            val normTitle = normalizeText(goal.title)
            if (normTitle.length < 4) return
            val duplicate = existingTitles.any { old ->
                old == normTitle || TextSimilarity.similarity(old, normTitle) >= 0.78f
            }
            if (!duplicate) {
                existingTitles += normTitle
                created += goal
            }
        }

        // Source 1: Explicit character.goals field (split into distinct clauses, ignoring passive dreams/wishes)
        val explicitRaw = character.goals.orEmpty().trim()
        if (explicitRaw.isNotBlank() && !explicitRaw.equals("null", ignoreCase = true)) {
            val clauses = explicitRaw
                .split(Regex("[;\n]+|(?<=[.!?])\\s+"))
                .map { it.trim() }
                .filter { it.length >= 5 }
                .take(4)

            clauses.forEachIndexed { idx, clause ->
                if (isPassiveWishDreamOrFear(clause)) return@forEachIndexed
                val horizon = inferHorizon(clause, idx)
                val secrecy = inferSecrecy(clause, core.fearsAndSecrets)
                val importance = inferInitialImportance(clause, core, isExplicit = true)
                val urgency = inferInitialUrgency(clause, horizon)
                val motivation = inferInternalMotivation(clause, core)
                val intention = buildInitialIntention(clause, core)
                val conflicts = GoalConflictResolver.detectInitialConflictsForText(
                    goalText = clause,
                    character = character,
                    core = core,
                    relationships = relationships
                )

                addIfNovel(
                    CharacterGoalEntity(
                        userId = userId,
                        characterId = character.id,
                        title = clause.take(120),
                        description = clause,
                        originReason = "Явно заданная цель персонажа ${character.name}",
                        internalMotivation = motivation,
                        importance = importance,
                        urgency = urgency,
                        timeHorizon = horizon.id,
                        achievementConditions = "Подтверждённое выполнение: $clause",
                        progress = 0,
                        risksJson = GoalCodec.encodeStringList(inferRisks(clause, core)),
                        affectedParticipantsJson = GoalCodec.encodeStringList(
                            inferAffectedParticipants(clause, persona, relationships)
                        ),
                        knownByParticipantsCsv = if (secrecy == GoalSecrecyLevel.PUBLIC) persona?.name.orEmpty() else "",
                        conflictsJson = GoalCodec.encodeConflicts(conflicts),
                        currentIntention = intention,
                        strategyNotes = "Опираться на заданный характер и текущие обстоятельства",
                        secrecyLevel = secrecy.id,
                        status = GoalStatus.ACTIVE.id,
                        epistemicOrigin = GoalEpistemicOrigin.USER_DEFINED.id,
                        reliability = MemoryReliability.EXPLICIT.id,
                        isManualOverride = false,
                        historyJson = GoalCodec.encodeHistory(
                            listOf(
                                GoalHistoryEntry(
                                    timestamp = nowMs,
                                    eventType = "GOAL_FORMED",
                                    previousStatus = "",
                                    newStatus = GoalStatus.ACTIVE.id,
                                    reason = "Сформирована из профиля персонажа",
                                    progressAfter = 0,
                                    layer = GoalLayer.GOAL
                                )
                            )
                        ),
                        createdAt = nowMs,
                        updatedAt = nowMs
                    )
                )
            }
        }

        // Source 2: Confirmed concrete obligations / unresolved promises from character's own memories (NOT role!)
        val scopedMemories = memories.filter {
            it.isEnabled &&
                (it.characterId == null || it.characterId == character.id) &&
                MemoryReliability.fromRaw(it.reliability) != MemoryReliability.UNCERTAIN
        }
        val promiseMemories = scopedMemories.filter { mem ->
            val tags = mem.contextTagsCsv.split(",").map { it.trim() }
            (ContextTag.PROMISE.id in tags || ContextTag.UNFINISHED_EVENT.id in tags) &&
                !isPassiveWishDreamOrFear(mem.content)
        }.take(2)

        for (mem in promiseMemories) {
            val snippet = mem.content.substringAfter(":", mem.content).trim().take(120)
            if (snippet.length < 8) continue
            addIfNovel(
                CharacterGoalEntity(
                    userId = userId,
                    characterId = character.id,
                    title = "Довести до конца: ${snippet.take(80)}",
                    description = mem.content.take(260),
                    originReason = "Из подтверждённой памяти персонажа (${mem.memoryType})",
                    internalMotivation = core.decisionStyle ?: "Выполнить взятое обязательство или незавершённое дело",
                    importance = (5 + (mem.importance * 3f).toInt()).coerceIn(4, 9),
                    urgency = 6,
                    timeHorizon = GoalHorizon.SHORT_TERM.id,
                    achievementConditions = "Завершение или явное разрешение ситуации: ${snippet.take(90)}",
                    progress = 0,
                    affectedParticipantsJson = GoalCodec.encodeStringList(
                        GoalCodec.decodeCsv(mem.participantsCsv).filter { !it.equals(character.name, ignoreCase = true) }
                    ),
                    currentIntention = "Вернуться к вопросу в подходящем моменте диалога",
                    secrecyLevel = if (ContextTag.SECRET.id in mem.contextTagsCsv) GoalSecrecyLevel.SECRET.id else GoalSecrecyLevel.PRIVATE_SHARED.id,
                    status = GoalStatus.ACTIVE.id,
                    epistemicOrigin = GoalEpistemicOrigin.EXPERIENCE.id,
                    reliability = MemoryReliability.CONFIRMED.id,
                    historyJson = GoalCodec.encodeHistory(
                        listOf(
                            GoalHistoryEntry(
                                timestamp = nowMs,
                                eventType = "GOAL_FORMED_FROM_MEMORY",
                                previousStatus = "",
                                newStatus = GoalStatus.ACTIVE.id,
                                reason = "Незавершённое событие или обещание в памяти",
                                progressAfter = 0,
                                layer = GoalLayer.GOAL
                            )
                        )
                    ),
                    createdAt = nowMs,
                    updatedAt = nowMs
                )
            )
        }

        // Source 3: Concrete explicit interpersonal stakes from Character Core backstory / fearsAndSecrets
        // ONLY if there is an explicit actionable drive (e.g., "вынужден скрывать...", "боится разоблачения..."),
        // NEVER invented from profession/role or passive fears alone!
        if (created.isEmpty() && existingGoals.isEmpty()) {
            val backstory = character.backstory.orEmpty().trim()
            val explicitActionDrive = Regex(
                "(?:ищет\\s+[^.!?\n]{4,70}|пытается\\s+(?:найти|вернуть|защитить|доказать|выжить|скрыть)[^.!?\n]{3,70}|вынужден[а]?\\s+(?:скрывать|защищать|искать)[^.!?\n]{3,70})",
                RegexOption.IGNORE_CASE
            ).find(backstory)?.value?.trim()

            if (!explicitActionDrive.isNullOrBlank() && !isPassiveWishDreamOrFear(explicitActionDrive)) {
                val secrecy = if (explicitActionDrive.contains("скрыв", ignoreCase = true)) {
                    GoalSecrecyLevel.SECRET
                } else {
                    GoalSecrecyLevel.PRIVATE_SHARED
                }
                addIfNovel(
                    CharacterGoalEntity(
                        userId = userId,
                        characterId = character.id,
                        title = explicitActionDrive.replaceFirstChar { it.uppercase() }.take(110),
                        description = explicitActionDrive,
                        originReason = "Из фактов личной истории персонажа ${character.name}",
                        internalMotivation = core.fearsAndSecrets?.take(120)
                            ?: "Личная необходимость, вытекающая из прошлого опыта",
                        importance = 7,
                        urgency = 5,
                        timeHorizon = GoalHorizon.LONG_TERM.id,
                        achievementConditions = "Прямое разрешение обстоятельства из биографии",
                        progress = 0,
                        currentIntention = "Наблюдать за ситуацией и искать безопасный шаг",
                        secrecyLevel = secrecy.id,
                        status = GoalStatus.ACTIVE.id,
                        epistemicOrigin = GoalEpistemicOrigin.CHARACTER_CORE.id,
                        reliability = MemoryReliability.CONFIRMED.id,
                        historyJson = GoalCodec.encodeHistory(
                            listOf(
                                GoalHistoryEntry(
                                    timestamp = nowMs,
                                    eventType = "GOAL_FORMED_FROM_BACKSTORY",
                                    previousStatus = "",
                                    newStatus = GoalStatus.ACTIVE.id,
                                    reason = "Сформирована из конкретного факта биографии",
                                    progressAfter = 0,
                                    layer = GoalLayer.GOAL
                                )
                            )
                        ),
                        createdAt = nowMs,
                        updatedAt = nowMs
                    )
                )
            }
        }

        // Source 4: World Scenario premise / active conflict when explicitly naming tension
        if (world != null && WorldMode.fromId(world.worldMode) == WorldMode.SCENARIO) {
            val premise = world.storyPremise.orEmpty().trim()
            if (premise.length >= 16 && created.isEmpty() && existingGoals.isEmpty()) {
                val selfMentionedInPremise = premise.contains(character.name, ignoreCase = true)
                if (selfMentionedInPremise) {
                    addIfNovel(
                        CharacterGoalEntity(
                            userId = userId,
                            characterId = character.id,
                            title = "Определить свою позицию в конфликте мира «${world.name}»",
                            description = premise.take(220),
                            originReason = "Упоминание в завязке сценария «${world.name}»",
                            internalMotivation = core.decisionStyle ?: "Защитить собственные интересы в сценарии",
                            importance = 6,
                            urgency = 5,
                            timeHorizon = GoalHorizon.MEDIUM_TERM.id,
                            achievementConditions = "Устойчивое разрешение узла конфликта",
                            currentIntention = "Оценить расстановку сил в сцене",
                            secrecyLevel = GoalSecrecyLevel.PRIVATE_SHARED.id,
                            status = GoalStatus.ACTIVE.id,
                            epistemicOrigin = GoalEpistemicOrigin.CONFIRMED_EVENT.id,
                            reliability = MemoryReliability.CONFIRMED.id,
                            createdAt = nowMs,
                            updatedAt = nowMs
                        )
                    )
                }
            }
        }

        return created
    }

    /**
     * Dynamically forms a new goal from a confirmed turn event (e.g., broken promise, threat, urgent plea, revealed secret).
     * Ignores passive wishes, hypothetical utterances, or weak speculation.
     */
    fun formGoalFromExperience(
        userId: Long,
        character: CharacterEntity,
        existingGoals: List<CharacterGoalEntity>,
        signal: GoalTurnSignal,
        emotion: CharacterEmotionEntity? = null
    ): CharacterGoalEntity? {
        if (signal.isHypotheticalOrQuoted) return null
        val text = signal.messageText.trim()
        if (text.length < 14) return null
        if (isPassiveWishDreamOrFear(text)) return null
        if (signal.timestampMs < signal.sceneStartedAtMs) return null

        val low = text.lowercase()
        val dedupKey = "form:${signal.eventKey}"
        if (existingGoals.any { dedupKey in GoalCodec.decodeCsv(it.appliedEventKeysCsv) }) return null

        val activeCount = existingGoals.count { GoalStatus.fromId(it.status) == GoalStatus.ACTIVE }
        if (activeCount >= 6) return null

        val core = CharacterCoreBuilder.build(character)
        val isThreatEvent = Regex("(?:угроз|шантаж|подстав|предал|украл|исчез|опасност|ловушк|threat|betray|blackmail|stole)", RegexOption.IGNORE_CASE).containsMatchIn(low)
        val isUrgentRequest = !signal.speakerName.equals(character.name, ignoreCase = true) &&
            Regex("(?:помоги|срочно|нужно\\s+(?:найти|спасти|достать)|обещаю\\s+тебе|договорились\\s+о\\s+том,?\\s+что|help me|urgently|find)", RegexOption.IGNORE_CASE).containsMatchIn(low)
        val isSelfDecision = signal.speakerName.equals(character.name, ignoreCase = true) &&
            Regex("(?:я\\s+обязательно\\s+(?:найду|выясню|проверю|верну|остановлю)|теперь\\s+моя\\s+цель|решено:?\\s+я)", RegexOption.IGNORE_CASE).containsMatchIn(low)

        if (!isThreatEvent && !isUrgentRequest && !isSelfDecision) return null

        val title = when {
            isThreatEvent -> "Разобраться с угрозой после слов ${signal.speakerName}"
            isUrgentRequest -> "Решить, помогать ли ${signal.speakerName}: ${text.take(65)}"
            else -> text.take(90)
        }
        if (existingGoals.any { TextSimilarity.similarity(it.title, title) >= 0.72f }) return null

        val secrecy = if (isThreatEvent || isSelfDecision) GoalSecrecyLevel.SECRET else GoalSecrecyLevel.PRIVATE_SHARED
        val fearHigh = (emotion?.fear ?: 10) >= 45
        val importance = when {
            isThreatEvent -> 8
            isSelfDecision -> 7
            else -> 6
        }
        val urgency = if (isThreatEvent || fearHigh) 8 else 6
        val intention = if (isThreatEvent) {
            "Оценить риск, не раскрывая своих намерений"
        } else {
            "Уточнить детали и проверить условия безопасности"
        }

        return CharacterGoalEntity(
            userId = userId,
            characterId = character.id,
            title = title,
            description = "Реакция на подтверждённое событие (${signal.speakerName}): ${text.take(200)}",
            originReason = "Возникла из события в диалоге (${signal.speakerName})",
            internalMotivation = when {
                isThreatEvent && (core.distrustStyle != null || fearHigh) -> "Защита собственной безопасности и позиций"
                isUrgentRequest -> "Соотнести просьбу со своими интересами и отношениями"
                else -> "Личное принятое решение"
            },
            importance = importance,
            urgency = urgency,
            timeHorizon = GoalHorizon.SHORT_TERM.id,
            achievementConditions = "Подтверждённое разрешение ситуации или осознанный отказ",
            progress = 0,
            affectedParticipantsJson = GoalCodec.encodeStringList(listOf(signal.speakerName)),
            knownByParticipantsCsv = if (secrecy == GoalSecrecyLevel.PRIVATE_SHARED) signal.speakerName else "",
            currentIntention = intention,
            secrecyLevel = secrecy.id,
            status = GoalStatus.ACTIVE.id,
            epistemicOrigin = GoalEpistemicOrigin.CONFIRMED_EVENT.id,
            reliability = MemoryReliability.CONFIRMED.id,
            appliedEventKeysCsv = dedupKey,
            historyJson = GoalCodec.encodeHistory(
                listOf(
                    GoalHistoryEntry(
                        timestamp = signal.timestampMs,
                        eventType = "GOAL_FORMED_DYNAMIC",
                        previousStatus = "",
                        newStatus = GoalStatus.ACTIVE.id,
                        reason = "Сформирована по событию от ${signal.speakerName}",
                        progressAfter = 0,
                        layer = GoalLayer.GOAL
                    )
                )
            ),
            createdAt = signal.timestampMs,
            updatedAt = signal.timestampMs
        )
    }

    private fun inferHorizon(clause: String, index: Int): GoalHorizon {
        val low = clause.lowercase()
        return when {
            Regex("(?:сейчас|сегодня|немедленно|срочно|в этой сцене|today|now|immediately)", RegexOption.IGNORE_CASE).containsMatchIn(low) ->
                GoalHorizon.SHORT_TERM
            Regex("(?:всю жизнь|всегда|годами|восстановить|выжить|стать|построить|уничтожить\\s+систему|долгосроч|legacy|someday)", RegexOption.IGNORE_CASE).containsMatchIn(low) ->
                GoalHorizon.LONG_TERM
            index == 0 -> GoalHorizon.MEDIUM_TERM
            else -> GoalHorizon.MEDIUM_TERM
        }
    }

    private fun inferSecrecy(clause: String, fearsAndSecrets: String?): GoalSecrecyLevel {
        val low = clause.lowercase()
        val secretMarkers = Regex("(?:тайн|секрет|скрыв|никто не|украсть|следить|разоблач|предать|выжить в тени|secret|hide|covert)", RegexOption.IGNORE_CASE)
        if (secretMarkers.containsMatchIn(low)) return GoalSecrecyLevel.SECRET
        if (!fearsAndSecrets.isNullOrBlank() && TextSimilarity.similarity(clause, fearsAndSecrets) >= 0.35f) {
            return GoalSecrecyLevel.SECRET
        }
        return if (Regex("(?:публичн|открыто|вместе с|помочь всем|public|together)", RegexOption.IGNORE_CASE).containsMatchIn(low)) {
            GoalSecrecyLevel.PUBLIC
        } else {
            GoalSecrecyLevel.PRIVATE_SHARED
        }
    }

    private fun inferInitialImportance(clause: String, core: CharacterCoreProfile, isExplicit: Boolean): Int {
        val low = clause.lowercase()
        var score = if (isExplicit) 6 else 5
        if (Regex("(?:жизн|смерт|семья|спасти|выжить|главн|любой ценой|клятв|предател|life|save|survive|oath)", RegexOption.IGNORE_CASE).containsMatchIn(low)) {
            score += 3
        } else if (Regex("(?:важн|необходим|должен|обязан|urgent|must)", RegexOption.IGNORE_CASE).containsMatchIn(low)) {
            score += 1
        }
        if (!core.fearsAndSecrets.isNullOrBlank() && TextSimilarity.similarity(clause, core.fearsAndSecrets) >= 0.35f) {
            score += 1
        }
        return score.coerceIn(1, 10)
    }

    private fun inferInitialUrgency(clause: String, horizon: GoalHorizon): Int = when (horizon) {
        GoalHorizon.SHORT_TERM -> 8
        GoalHorizon.MEDIUM_TERM -> if (clause.contains("сроч", ignoreCase = true)) 8 else 5
        GoalHorizon.LONG_TERM -> 3
    }

    private fun inferInternalMotivation(clause: String, core: CharacterCoreProfile): String {
        val base = when {
            !core.fearsAndSecrets.isNullOrBlank() && TextSimilarity.similarity(clause, core.fearsAndSecrets) >= 0.30f ->
                "Стремление справиться со страхом/уязвимостью: ${core.fearsAndSecrets.take(90)}"
            core.decisionStyle != null ->
                "Соответствует личным принципам (${core.decisionStyle})"
            else ->
                "Личная мотивация ${core.name}: ${clause.take(90)}"
        }
        return base.take(180)
    }

    private fun buildInitialIntention(clause: String, core: CharacterCoreProfile): String {
        val cautious = core.distrustStyle != null || core.thinkingStyle?.contains("осторож", ignoreCase = true) == true
        return if (cautious) {
            "Осторожно собрать сведения и проверить реакцию собеседника по поводу «${clause.take(65)}»"
        } else {
            "Искать естественный повод в сцене для шага к «${clause.take(65)}»"
        }
    }

    private fun inferRisks(clause: String, core: CharacterCoreProfile): List<String> {
        val risks = mutableListOf<String>()
        val low = clause.lowercase()
        if (Regex("(?:тайн|секрет|скрыв|разоблач|взлома|укра)", RegexOption.IGNORE_CASE).containsMatchIn(low)) {
            risks += "Риск разоблачения и потери доверия"
        }
        if (Regex("(?:конфликт|спор|остановить|обвинить|раскрыть|сраж)", RegexOption.IGNORE_CASE).containsMatchIn(low)) {
            risks += "Риск обострения отношений или сопротивления"
        }
        if (core.personalLimits.any { TextSimilarity.similarity(clause, it) >= 0.30f }) {
            risks += "Напряжение с личными принципами персонажа"
        }
        return risks
    }

    private fun inferAffectedParticipants(
        clause: String,
        persona: PersonaEntity?,
        relationships: List<CharacterRelationshipEntity>
    ): List<String> {
        val out = mutableListOf<String>()
        if (persona != null && clause.contains(persona.name, ignoreCase = true)) {
            out += persona.name
        }
        if (relationships.any { it.targetType == RelationshipEngine.TARGET_PERSONA } &&
            Regex("(?:собеседник|игрок|он|она|его|её|тебя|вами)", RegexOption.IGNORE_CASE).containsMatchIn(clause) &&
            persona != null
        ) {
            out += persona.name
        }
        return out.distinct()
    }

    internal fun normalizeText(s: String): String =
        s.lowercase().replace('ё', 'е').replace(Regex("\\s+"), " ").trim()

    // =========================================================================
    // 2. CONFLICT DETECTOR & PRIORITY PLANNER
    // =========================================================================

    object GoalConflictResolver {

        fun detectInitialConflictsForText(
            goalText: String,
            character: CharacterEntity,
            core: CharacterCoreProfile,
            relationships: List<CharacterRelationshipEntity>
        ): List<GoalConflict> {
            val out = mutableListOf<GoalConflict>()
            val goalStems = TextSimilarity.stems(goalText).filter { it.length >= 4 }.toSet()
            for (limit in core.personalLimits) {
                val cleanLim = limit.lowercase().removePrefix("не ").trim()
                val limStems = TextSimilarity.stems(cleanLim).filter { it.length >= 4 }.toSet()
                val stemOverlap = if (limStems.isNotEmpty()) limStems.count { it in goalStems } else 0
                if (cleanLim.length >= 4 && (
                        goalText.lowercase().contains(cleanLim) ||
                            TextSimilarity.similarity(goalText, limit) >= 0.40f ||
                            (limStems.size >= 2 && stemOverlap >= 2)
                        )
                ) {
                    out += GoalConflict(
                        id = "val_${limit.hashCode()}",
                        type = GoalConflictType.VALUE_CONFLICT,
                        description = "Цель затрагивает личную границу персонажа: «$limit»",
                        severity = 7
                    )
                }
            }
            // Obligation tension
            if (promiseOrDutyContextRegex.containsMatchIn(character.backstory.orEmpty()) &&
                Regex("(?:наруш|обойти|скрыть|бросить|уйти|обмануть)", RegexOption.IGNORE_CASE).containsMatchIn(goalText)
            ) {
                out += GoalConflict(
                    id = "obl_${goalText.hashCode()}",
                    type = GoalConflictType.OBLIGATION_CONFLICT,
                    description = "Возможный конфликт с прошлым обязательством персонажа",
                    severity = 6
                )
            }
            // Inter-character relationship tension
            val hostileRel = relationships.firstOrNull { it.trust < 30 || it.resentment >= 50 }
            if (hostileRel != null && Regex("(?:договориться|попросить|доверить)", RegexOption.IGNORE_CASE).containsMatchIn(goalText)) {
                out += GoalConflict(
                    id = "rel_${hostileRel.id}",
                    type = GoalConflictType.INTER_CHARACTER,
                    description = "Опора на участника при низком доверии (${hostileRel.trust}/100)",
                    severity = 6
                )
            }
            return out
        }

        fun detectAllConflicts(
            goals: List<CharacterGoalEntity>,
            character: CharacterEntity,
            relationships: List<CharacterRelationshipEntity> = emptyList()
        ): List<GoalConflict> {
            val core = CharacterCoreBuilder.build(character)
            val activeOrBlocked = goals.filter {
                val st = GoalStatus.fromId(it.status)
                st == GoalStatus.ACTIVE || st == GoalStatus.BLOCKED
            }
            val found = mutableListOf<GoalConflict>()

            for (g in activeOrBlocked) {
                found += GoalCodec.decodeConflicts(g.conflictsJson)
                    .filter { !it.resolved }
                    .map { it.copy(conflictingGoalId = it.conflictingGoalId ?: g.id) }
                found += detectInitialConflictsForText(
                    goalText = "${g.title} ${g.description}",
                    character = character,
                    core = core,
                    relationships = relationships
                ).map { it.copy(conflictingGoalId = it.conflictingGoalId ?: g.id) }
                val unresolvedObstacles = GoalCodec.decodeObstacles(g.obstaclesJson).filter { !it.resolved }
                if (unresolvedObstacles.isNotEmpty()) {
                    found += GoalConflict(
                        id = "circ_${g.id}",
                        type = GoalConflictType.CIRCUMSTANCE_CONFLICT,
                        description = unresolvedObstacles.first().description,
                        conflictingGoalId = g.id,
                        severity = unresolvedObstacles.maxOf { it.severity }
                    )
                }
            }

            // Intra-goal mutual conflict detection (e.g., expose vs hide, leave vs protect/stay, trust vs distance)
            val oppositionPairs = listOf(
                listOf("уехать", "сбежать", "бросить", "разорвать", "leave", "flee") to
                    listOf("остаться", "защитить", "помочь", "сохранить", "stay", "protect"),
                listOf("раскрыть", "признаться", "рассказать", "reveal", "confess") to
                    listOf("скрыть", "утаить", "сохранить тайну", "hide", "keep secret"),
                listOf("уничтожить", "отомстить", "разоблачить", "destroy", "revenge") to
                    listOf("примириться", "пощадить", "спасти", "reconcile", "save")
            )
            for (i in activeOrBlocked.indices) {
                for (j in (i + 1) until activeOrBlocked.size) {
                    val a = activeOrBlocked[i]
                    val b = activeOrBlocked[j]
                    val aLow = "${a.title} ${a.description}".lowercase()
                    val bLow = "${b.title} ${b.description}".lowercase()
                    val opposes = oppositionPairs.any { (left, right) ->
                        (left.any { aLow.contains(it) } && right.any { bLow.contains(it) }) ||
                            (right.any { aLow.contains(it) } && left.any { bLow.contains(it) })
                    }
                    if (opposes) {
                        found += GoalConflict(
                            id = "intra_${a.id}_${b.id}",
                            type = GoalConflictType.INTRA_GOAL,
                            description = "Внутреннее противоречие целей: «${a.title.take(45)}» против «${b.title.take(45)}»",
                            conflictingGoalId = b.id,
                            severity = 7
                        )
                    }
                }
            }

            return found.distinctBy { "${it.id}_${it.conflictingGoalId}" }
        }
    }

    object GoalPriorityPlanner {

        /**
         * Evaluates which goal/intention takes focus right now using multi-factor reasoning:
         * - Importance & urgency & deadline proximity
         * - Emotional modifiers (high fear + high risk can delay direct execution!)
         * - Active value/obligation/intra-goal conflicts
         * - Dependencies (uncompleted prerequisites shift focus or hold dependent goal)
         * - Active obstacles (blocked goals shift intention to resolving obstacle or yield focus)
         * - PAUSED / terminal goals are never chosen for execution.
         */
        fun evaluatePriorities(
            goals: List<CharacterGoalEntity>,
            character: CharacterEntity,
            emotion: CharacterEmotionEntity? = null,
            relationships: List<CharacterRelationshipEntity> = emptyList(),
            nowMs: Long = System.currentTimeMillis()
        ): GoalPriorityEvaluation {
            val core = CharacterCoreBuilder.build(character)
            val byId = goals.associateBy { it.id }
            val conflicts = GoalConflictResolver.detectAllConflicts(goals, character, relationships)

            val candidateGoals = goals.filter { GoalStatus.fromId(it.status) == GoalStatus.ACTIVE }
            val plans = candidateGoals.map { goal ->
                val deps = GoalCodec.decodeLongCsv(goal.dependencyGoalIdsCsv)
                val blockingDep = deps.firstOrNull { depId ->
                    val dep = byId[depId]
                    dep != null && GoalStatus.fromId(dep.status) != GoalStatus.COMPLETED
                }

                val obstacles = GoalCodec.decodeObstacles(goal.obstaclesJson).filter { !it.resolved }
                val risks = GoalCodec.decodeStringList(goal.risksJson)
                val relatedConflicts = conflicts.filter {
                    !it.resolved && (it.conflictingGoalId == goal.id ||
                        (it.type == GoalConflictType.VALUE_CONFLICT &&
                            goal.conflictsJson.contains(it.id)))
                } + GoalCodec.decodeConflicts(goal.conflictsJson).filter { !it.resolved }

                // Base score: importance + urgency
                var score = goal.importance * 1.15f + goal.urgency * 0.95f

                // Manual override priority boost (user explicitly tuned priority)
                if (goal.isManualOverride) {
                    score += 1.5f
                }

                // Deadline proximity pressure
                val deadline = goal.deadlineAt
                if (deadline != null && deadline > nowMs) {
                    val remainingHours = (deadline - nowMs) / 3_600_000.0
                    score += when {
                        remainingHours <= 2.0 -> 5.0f
                        remainingHours <= 24.0 -> 2.8f
                        else -> 0.8f
                    }
                }

                // Emotion & risk modulation: high fear + risky goal causes hesitation / delay instead of blind action!
                val fear = emotion?.fear ?: 10
                val fatigue = emotion?.fatigue ?: 15
                val irritation = emotion?.irritation ?: 10
                var delayed = false
                val delayReasons = mutableListOf<String>()

                if (blockingDep != null) {
                    score -= 10.0f
                    delayed = true
                    delayReasons += "ожидает выполнения цели-предусловия #$blockingDep"
                }

                val hasHighRisk = risks.isNotEmpty() || goal.secrecyLevel == GoalSecrecyLevel.SECRET.id
                if (fear >= 55 && hasHighRisk) {
                    val penalty = ((fear - 45) / 8f).coerceIn(1.5f, 6.5f)
                    score -= penalty
                    delayed = true
                    delayReasons += "высокая тревога/риск осторожности (${fear}/100)"
                }

                if (fatigue >= 72 && goal.timeHorizon == GoalHorizon.LONG_TERM.id) {
                    score -= 2.2f
                    delayReasons += "сильная усталость откладывает долгосрочный шаг"
                }

                // Value or obligation conflict modulates direct pursuit
                val severeValueConflict = relatedConflicts.firstOrNull {
                    it.type == GoalConflictType.VALUE_CONFLICT || it.type == GoalConflictType.OBLIGATION_CONFLICT
                }
                if (severeValueConflict != null) {
                    score -= severeValueConflict.severity * 0.75f
                    delayed = true
                    delayReasons += severeValueConflict.description
                }

                // Unresolved moderate obstacles reduce immediacy slightly and alter intention
                if (obstacles.isNotEmpty()) {
                    score -= obstacles.maxOf { it.severity } * 0.4f
                }

                // Anger/irritation can temporarily push retaliatory or confrontational short-term goals up
                if (irritation >= 60 && goal.timeHorizon == GoalHorizon.SHORT_TERM.id &&
                    Regex("(?:выяснить|остановить|возразить|отстоять|спор)", RegexOption.IGNORE_CASE).containsMatchIn(goal.title)
                ) {
                    score += 1.6f
                }

                // Cautious temperament prefers lower-risk steps when risk is elevated
                if (core.thinkingStyle?.contains("анализ", ignoreCase = true) == true && severeValueConflict != null) {
                    score -= 1.2f
                }

                val plannedStep = when {
                    blockingDep != null ->
                        "Сначала добиться предусловия («${byId[blockingDep]?.title ?: "#$blockingDep"}»)"
                    delayed && obstacles.isNotEmpty() ->
                        "Обход препятствия: ${obstacles.first().description}"
                    delayed ->
                        "Выждать и не действовать напрямую (${delayReasons.firstOrNull().orEmpty()})"
                    goal.currentIntention.isNotBlank() ->
                        goal.currentIntention
                    else ->
                        "Сделать аккуратный шаг к «${goal.title.take(65)}»"
                }

                val alternativeStrategy = when {
                    obstacles.isNotEmpty() -> "Искать обходной путь вместо прямого столкновения"
                    delayed -> "Сбор информации или компромиссный шаг без лишнего риска"
                    else -> goal.strategyNotes.ifBlank { "Постепенное продвижение через диалог и наблюдения" }
                }

                GoalIntentionPlan(
                    goalId = goal.id,
                    goalTitle = goal.title,
                    layer = GoalLayer.INTENTION,
                    plannedStep = plannedStep,
                    alternativeStrategy = alternativeStrategy,
                    effectiveScore = score,
                    delayedDueToConflictOrRisk = delayed,
                    delayReason = delayReasons.joinToString("; "),
                    waitingOnGoalId = blockingDep
                )
            }.sortedByDescending { it.effectiveScore }

            return GoalPriorityEvaluation(
                selectedFocus = plans.firstOrNull(),
                rankedPlans = plans,
                activeConflicts = conflicts
            )
        }
    }

    // =========================================================================
    // 3. LIFECYCLE EVALUATOR (BOUNDED STATE TRANSITIONS & MANUAL OVERRIDE)
    // =========================================================================

    fun evaluateTurnLifecycle(
        character: CharacterEntity,
        goals: List<CharacterGoalEntity>,
        signal: GoalTurnSignal,
        emotion: CharacterEmotionEntity? = null,
        relationships: List<CharacterRelationshipEntity> = emptyList()
    ): GoalEvaluationResult {
        if (goals.isEmpty()) {
            return GoalEvaluationResult(
                updatedGoals = emptyList(),
                changedGoalIds = emptySet(),
                priorityEvaluation = GoalPriorityEvaluation(null, emptyList(), emptyList()),
                memorySignals = emptyList()
            )
        }

        val updatedList = mutableListOf<CharacterGoalEntity>()
        val changedIds = mutableSetOf<Long>()
        val memSignals = mutableListOf<GoalMemorySignal>()

        val msgLow = signal.messageText.lowercase()
        val isOwnSpeaker = signal.speakerName.equals(character.name, ignoreCase = true)
        val isWitnessConfirmed = signal.confirmedPresentNames == null ||
            signal.confirmedPresentNames.any { it.equals(character.name, ignoreCase = true) }
        val insideSceneBoundary = signal.timestampMs >= signal.sceneStartedAtMs

        for (goal in goals) {
            val currentStatus = GoalStatus.fromId(goal.status)
            // Rule: Terminal states NEVER auto-reopen; PAUSED goals NEVER auto-execute!
            if (currentStatus.isTerminal || currentStatus == GoalStatus.PAUSED) {
                updatedList += goal
                continue
            }

            // Rule: Closed/non-witnessed scene events cannot modify secret or private goals
            if (!isWitnessConfirmed || !insideSceneBoundary) {
                updatedList += goal
                continue
            }

            // Idempotency check
            val appliedKeys = GoalCodec.decodeCsv(goal.appliedEventKeysCsv)
            if (signal.eventKey.isNotBlank() && signal.eventKey in appliedKeys) {
                updatedList += goal
                continue
            }

            // Respect manual override: only allow deadline expiry alert or explicit non-destructive tracking,
            // NEVER overwrite status/priority/progress automatically when user locked/overrode!
            if (goal.isManualOverride) {
                updatedList += goal
                continue
            }

            var nextGoal = goal
            val history = GoalCodec.decodeHistory(goal.historyJson).toMutableList()

            // 1. Deadline check
            val deadline = goal.deadlineAt
            if (deadline != null && signal.timestampMs > deadline && goal.progress < 100) {
                history += GoalHistoryEntry(
                    timestamp = signal.timestampMs,
                    eventType = "DEADLINE_EXPIRED",
                    previousStatus = currentStatus.id,
                    newStatus = GoalStatus.FAILED.id,
                    reason = "Срок выполнения цели истёк до её достижения",
                    progressAfter = goal.progress,
                    layer = GoalLayer.GOAL
                )
                nextGoal = goal.copy(
                    status = GoalStatus.FAILED.id,
                    appliedEventKeysCsv = GoalCodec.encodeCsv(appliedKeys + signal.eventKey),
                    historyJson = GoalCodec.encodeHistory(history),
                    updatedAt = signal.timestampMs
                )
                updatedList += nextGoal
                changedIds += nextGoal.id
                memSignals += GoalMemorySignal(
                    goalId = nextGoal.id,
                    eventType = "GOAL_FAILED",
                    content = "Цель «${goal.title}» не выполнена в срок и перешла в статус проваленной.",
                    memoryType = MemoryType2.EPISODIC,
                    reliability = MemoryReliability.CONFIRMED,
                    contextTags = setOf(ContextTag.IMPORTANT_CONVERSATION),
                    importance = 0.72f,
                    isPermanent = true,
                    layer = GoalLayer.GOAL
                )
                continue
            }

            // Check topical relevance between current turn and this goal
            val goalAnchor = "${goal.title} ${goal.description} ${goal.achievementConditions} ${goal.currentIntention}"
            val relevance = TextSimilarity.similarity(goalAnchor, signal.messageText)
            val goalStems = TextSimilarity.stems(goal.title).filter { it.length >= 4 }.toSet()
            val msgStems = TextSimilarity.stems(signal.messageText)
            val stemOverlap = goalStems.count { it in msgStems }
            val isTopicallyRelevant = relevance >= 0.24f || stemOverlap >= 2

            // Also check epistemic knowledge sharing: if speaker explicitly discusses the goal in present group, update knowledge!
            if (isTopicallyRelevant && !signal.isHypotheticalOrQuoted && isOwnSpeaker &&
                goal.secrecyLevel == GoalSecrecyLevel.SECRET.id &&
                Regex("(?:моя цель|я ищу|я хочу|признаюсь|на самом деле я)", RegexOption.IGNORE_CASE).containsMatchIn(msgLow)
            ) {
                val newlyInformed = (signal.confirmedPresentNames ?: emptySet())
                    .filter { !it.equals(character.name, ignoreCase = true) }
                if (newlyInformed.isNotEmpty()) {
                    val knownNow = (GoalCodec.decodeCsv(goal.knownByParticipantsCsv) + newlyInformed).distinct()
                    nextGoal = nextGoal.copy(
                        knownByParticipantsCsv = GoalCodec.encodeCsv(knownNow),
                        secrecyLevel = GoalSecrecyLevel.PRIVATE_SHARED.id
                    )
                }
            }

            if (!isTopicallyRelevant || signal.isHypotheticalOrQuoted) {
                if (nextGoal != goal) {
                    nextGoal = nextGoal.copy(updatedAt = signal.timestampMs)
                    updatedList += nextGoal
                    changedIds += nextGoal.id
                } else {
                    updatedList += goal
                }
                continue
            }

            // 2. Check obstacle resolution for BLOCKED goals (or obstacles inside ACTIVE goals)
            val obstacles = GoalCodec.decodeObstacles(goal.obstaclesJson).toMutableList()
            if (currentStatus == GoalStatus.BLOCKED && hasUnnegatedMatch(msgLow, obstacleResolvedCueRegex)) {
                val resolvedObstacles = obstacles.map { obs ->
                    if (!obs.resolved) obs.copy(resolved = true, resolvedReason = signal.messageText.take(120)) else obs
                }
                history += GoalHistoryEntry(
                    timestamp = signal.timestampMs,
                    eventType = "GOAL_UNBLOCKED",
                    previousStatus = currentStatus.id,
                    newStatus = GoalStatus.ACTIVE.id,
                    reason = "Препятствие устранено: ${signal.messageText.take(100)}",
                    progressAfter = (goal.progress + 15).coerceAtMost(95),
                    layer = GoalLayer.REALIZED_ACTION
                )
                nextGoal = nextGoal.copy(
                    status = GoalStatus.ACTIVE.id,
                    obstaclesJson = GoalCodec.encodeObstacles(resolvedObstacles),
                    progress = (goal.progress + 15).coerceAtMost(95),
                    currentIntention = "Продолжить движение к «${goal.title.take(65)}» после снятия преграды",
                    appliedEventKeysCsv = GoalCodec.encodeCsv(appliedKeys + signal.eventKey),
                    historyJson = GoalCodec.encodeHistory(history),
                    updatedAt = signal.timestampMs
                )
                updatedList += nextGoal
                changedIds += nextGoal.id
                memSignals += GoalMemorySignal(
                    goalId = nextGoal.id,
                    eventType = "GOAL_UNBLOCKED",
                    content = "Препятствие на пути к цели «${goal.title}» устранено (${signal.speakerName}).",
                    memoryType = MemoryType2.EPISODIC,
                    reliability = MemoryReliability.CONFIRMED,
                    contextTags = setOf(ContextTag.UNFINISHED_EVENT),
                    importance = 0.62f,
                    isPermanent = false,
                    layer = GoalLayer.REALIZED_ACTION
                )
                continue
            }

            // 3. Explicit abandonment (strictly by owner's confirmed decision)
            if (isOwnSpeaker && hasUnnegatedMatch(msgLow, abandonmentCueRegex)) {
                history += GoalHistoryEntry(
                    timestamp = signal.timestampMs,
                    eventType = "GOAL_ABANDONED",
                    previousStatus = currentStatus.id,
                    newStatus = GoalStatus.ABANDONED.id,
                    reason = "Персонаж осознанно отказался от цели: ${signal.messageText.take(100)}",
                    progressAfter = goal.progress,
                    layer = GoalLayer.GOAL
                )
                nextGoal = nextGoal.copy(
                    status = GoalStatus.ABANDONED.id,
                    appliedEventKeysCsv = GoalCodec.encodeCsv(appliedKeys + signal.eventKey),
                    historyJson = GoalCodec.encodeHistory(history),
                    updatedAt = signal.timestampMs
                )
                updatedList += nextGoal
                changedIds += nextGoal.id
                memSignals += GoalMemorySignal(
                    goalId = nextGoal.id,
                    eventType = "GOAL_ABANDONED",
                    content = "${character.name} отказался от цели «${goal.title}».",
                    memoryType = MemoryType2.EPISODIC,
                    reliability = MemoryReliability.CONFIRMED,
                    contextTags = setOf(ContextTag.IMPORTANT_CONVERSATION),
                    importance = 0.66f,
                    isPermanent = false,
                    layer = GoalLayer.GOAL
                )
                continue
            }

            // 4. Explicit failure
            if (hasUnnegatedMatch(msgLow, failureCueRegex)) {
                history += GoalHistoryEntry(
                    timestamp = signal.timestampMs,
                    eventType = "GOAL_FAILED",
                    previousStatus = currentStatus.id,
                    newStatus = GoalStatus.FAILED.id,
                    reason = "Цель сорвана: ${signal.messageText.take(110)}",
                    progressAfter = goal.progress,
                    layer = GoalLayer.REALIZED_ACTION
                )
                nextGoal = nextGoal.copy(
                    status = GoalStatus.FAILED.id,
                    appliedEventKeysCsv = GoalCodec.encodeCsv(appliedKeys + signal.eventKey),
                    historyJson = GoalCodec.encodeHistory(history),
                    updatedAt = signal.timestampMs
                )
                updatedList += nextGoal
                changedIds += nextGoal.id
                memSignals += GoalMemorySignal(
                    goalId = nextGoal.id,
                    eventType = "GOAL_FAILED",
                    content = "Попытка достичь цели «${goal.title}» сорвалась: ${signal.messageText.take(100)}",
                    memoryType = MemoryType2.EPISODIC,
                    reliability = MemoryReliability.CONFIRMED,
                    contextTags = setOf(ContextTag.CONFLICT),
                    importance = 0.76f,
                    isPermanent = true,
                    layer = GoalLayer.REALIZED_ACTION
                )
                continue
            }

            // 5. New blocking obstacle
            if (hasUnnegatedMatch(msgLow, obstacleCueRegex)) {
                val obsDesc = signal.messageText.take(120)
                if (obstacles.none { TextSimilarity.similarity(it.description, obsDesc) >= 0.72f }) {
                    obstacles += GoalObstacle(
                        id = "obs_${signal.timestampMs}_${obstacles.size}",
                        description = obsDesc,
                        severity = 7,
                        resolved = false,
                        createdAt = signal.timestampMs
                    )
                }
                history += GoalHistoryEntry(
                    timestamp = signal.timestampMs,
                    eventType = "GOAL_BLOCKED",
                    previousStatus = currentStatus.id,
                    newStatus = GoalStatus.BLOCKED.id,
                    reason = "Обнаружено препятствие: $obsDesc",
                    progressAfter = goal.progress,
                    layer = GoalLayer.REALIZED_ACTION
                )
                nextGoal = nextGoal.copy(
                    status = GoalStatus.BLOCKED.id,
                    obstaclesJson = GoalCodec.encodeObstacles(obstacles),
                    currentIntention = "Найти способ обойти преграду: ${obsDesc.take(65)}",
                    strategyNotes = "Требуется альтернативный подход или устранение преграды",
                    appliedEventKeysCsv = GoalCodec.encodeCsv(appliedKeys + signal.eventKey),
                    historyJson = GoalCodec.encodeHistory(history),
                    updatedAt = signal.timestampMs
                )
                updatedList += nextGoal
                changedIds += nextGoal.id
                memSignals += GoalMemorySignal(
                    goalId = nextGoal.id,
                    eventType = "GOAL_BLOCKED",
                    content = "На пути к цели «${goal.title}» возникло препятствие: ${obsDesc.take(100)}",
                    memoryType = MemoryType2.EPISODIC,
                    reliability = MemoryReliability.CONFIRMED,
                    contextTags = setOf(ContextTag.UNFINISHED_EVENT),
                    importance = 0.64f,
                    isPermanent = false,
                    layer = GoalLayer.REALIZED_ACTION
                )
                continue
            }

            // 6. Realized completion (STRICT guard: mere mention, future intention, or user unperformed action NEVER completes!)
            val isFutureMentionOnly = conditionalOrFutureMentionRegex.containsMatchIn(msgLow) &&
                !realizationCueRegex.containsMatchIn(msgLow)
            val hasConfirmedRealization = !isFutureMentionOnly &&
                hasUnnegatedMatch(msgLow, realizationCueRegex) &&
                (!signal.actorIsUser || isOwnSpeaker || goal.affectedParticipantsJson.contains(signal.speakerName, ignoreCase = true))

            if (hasConfirmedRealization) {
                history += GoalHistoryEntry(
                    timestamp = signal.timestampMs,
                    eventType = "GOAL_COMPLETED",
                    previousStatus = currentStatus.id,
                    newStatus = GoalStatus.COMPLETED.id,
                    reason = "Подтверждённое достижение цели: ${signal.messageText.take(110)}",
                    progressAfter = 100,
                    layer = GoalLayer.REALIZED_ACTION
                )
                nextGoal = nextGoal.copy(
                    status = GoalStatus.COMPLETED.id,
                    progress = 100,
                    appliedEventKeysCsv = GoalCodec.encodeCsv(appliedKeys + signal.eventKey),
                    historyJson = GoalCodec.encodeHistory(history),
                    updatedAt = signal.timestampMs
                )
                updatedList += nextGoal
                changedIds += nextGoal.id
                memSignals += GoalMemorySignal(
                    goalId = nextGoal.id,
                    eventType = "GOAL_COMPLETED",
                    content = "Цель «${goal.title}» выполнена: ${signal.messageText.take(100)}",
                    memoryType = MemoryType2.EPISODIC,
                    reliability = MemoryReliability.CONFIRMED,
                    contextTags = setOf(ContextTag.SHARED_EXPERIENCE),
                    importance = 0.80f,
                    isPermanent = true,
                    layer = GoalLayer.REALIZED_ACTION
                )
                continue
            }

            // 7. Tangible progress step (explicit action, NOT mere mention!)
            if (hasUnnegatedMatch(msgLow, progressCueRegex) && !isFutureMentionOnly) {
                val nextProgress = (goal.progress + 20).coerceIn(goal.progress, 90)
                if (nextProgress > goal.progress) {
                    history += GoalHistoryEntry(
                        timestamp = signal.timestampMs,
                        eventType = "GOAL_PROGRESS",
                        previousStatus = currentStatus.id,
                        newStatus = currentStatus.id,
                        reason = "Продвижение к цели: ${signal.messageText.take(100)}",
                        progressAfter = nextProgress,
                        layer = GoalLayer.REALIZED_ACTION
                    )
                    nextGoal = nextGoal.copy(
                        progress = nextProgress,
                        appliedEventKeysCsv = GoalCodec.encodeCsv(appliedKeys + signal.eventKey),
                        historyJson = GoalCodec.encodeHistory(history),
                        updatedAt = signal.timestampMs
                    )
                    updatedList += nextGoal
                    changedIds += nextGoal.id
                    continue
                }
            }

            updatedList += nextGoal
        }

        val priorityEval = GoalPriorityPlanner.evaluatePriorities(
            goals = updatedList,
            character = character,
            emotion = emotion,
            relationships = relationships,
            nowMs = signal.timestampMs
        )
        return GoalEvaluationResult(
            updatedGoals = updatedList,
            changedGoalIds = changedIds,
            priorityEvaluation = priorityEval,
            memorySignals = memSignals
        )
    }

    /**
     * Explicit user pause/resume/priority/abandon actions set `isManualOverride = true`
     * so manual edits always prevail over automatic lifecycle tweaks.
     */
    fun applyManualAction(
        goal: CharacterGoalEntity,
        newStatus: GoalStatus? = null,
        newImportance: Int? = null,
        newUrgency: Int? = null,
        manualOverride: Boolean = true,
        reason: String,
        nowMs: Long = System.currentTimeMillis()
    ): CharacterGoalEntity {
        val prevStatus = goal.status
        val targetStatus = newStatus?.id ?: prevStatus
        val history = GoalCodec.decodeHistory(goal.historyJson).toMutableList()
        history += GoalHistoryEntry(
            timestamp = nowMs,
            eventType = "MANUAL_USER_UPDATE",
            previousStatus = prevStatus,
            newStatus = targetStatus,
            reason = reason,
            progressAfter = goal.progress,
            layer = GoalLayer.GOAL
        )
        return goal.copy(
            status = targetStatus,
            importance = (newImportance ?: goal.importance).coerceIn(1, 10),
            urgency = (newUrgency ?: goal.urgency).coerceIn(1, 10),
            isManualOverride = manualOverride,
            historyJson = GoalCodec.encodeHistory(history),
            updatedAt = nowMs
        )
    }

    private fun hasUnnegatedMatch(text: String, pattern: Regex): Boolean =
        pattern.findAll(text).any { m ->
            val prefix = text.substring((m.range.first - 24).coerceAtLeast(0), m.range.first)
            !negatedVerbPrefixRegex.containsMatchIn(prefix)
        }
}

// =============================================================================
// 4. GROUP GOAL COORDINATOR (SECRECY ISOLATION, COOPERATION, COMPETITION)
// =============================================================================

object GroupGoalCoordinator {

    /**
     * Filters goals of `targetCharacter` visible to `observerName`:
     * - SECRET goals are NEVER visible to other characters.
     * - PRIVATE_SHARED goals are visible ONLY if `observerName` is in `knownByParticipantsCsv`.
     * - Suspected goals produce uncertain suspicion hints WITHOUT leaking true `internalMotivation`.
     */
    fun filterVisibleForObserver(
        goalsOfTarget: List<CharacterGoalEntity>,
        targetName: String,
        observerName: String,
        isOwner: Boolean
    ): List<String> {
        if (isOwner) {
            return goalsOfTarget
                .filter {
                    val st = GoalStatus.fromId(it.status)
                    st == GoalStatus.ACTIVE || st == GoalStatus.BLOCKED
                }
                .map { "${it.title} (${GoalStatus.fromId(it.status).labelRu}, важность ${it.importance}/10)" }
        }
        val obsLow = observerName.trim().lowercase()
        val lines = mutableListOf<String>()
        for (goal in goalsOfTarget) {
            val status = GoalStatus.fromId(goal.status)
            if (status == GoalStatus.ABANDONED || status == GoalStatus.PAUSED) continue

            val secrecy = GoalSecrecyLevel.fromId(goal.secrecyLevel)
            val knownBy = GoalCodec.decodeCsv(goal.knownByParticipantsCsv).map { it.lowercase() }
            val suspectedBy = GoalCodec.decodeCsv(goal.suspectedByParticipantsCsv).map { it.lowercase() }

            when {
                secrecy == GoalSecrecyLevel.PUBLIC -> {
                    lines += "$targetName открыто стремится: ${goal.title}"
                }
                secrecy == GoalSecrecyLevel.KNOWN_IN_GROUP && (knownBy.isEmpty() || obsLow in knownBy) -> {
                    lines += "$targetName (известно в группе): ${goal.title}"
                }
                secrecy == GoalSecrecyLevel.PRIVATE_SHARED && obsLow in knownBy -> {
                    lines += "$targetName доверил(а) тебе цель: ${goal.title}"
                }
                obsLow in suspectedBy -> {
                    // Never leak secret internalMotivation — only cautious unconfirmed suspicion!
                    lines += "[подозрение, не подтверждено]: возможно, $targetName как-то связан(а) с «${goal.title.take(55)}»"
                }
                else -> {
                    // STRICT SECRECY: SECRET or unknown goals produce ZERO output!
                }
            }
        }
        return lines
    }

    /**
     * Evaluates cooperation and competition/obstruction between speaker's active goals
     * and visible goals of other participants in a room.
     */
    fun analyzeGroupDynamics(
        speaker: CharacterEntity,
        speakerGoals: List<CharacterGoalEntity>,
        otherParticipantsGoals: Map<CharacterEntity, List<CharacterGoalEntity>>
    ): List<GroupGoalDynamic> {
        val ownActive = speakerGoals.filter { GoalStatus.fromId(it.status) == GoalStatus.ACTIVE }
        if (ownActive.isEmpty() || otherParticipantsGoals.isEmpty()) return emptyList()

        val dynamics = mutableListOf<GroupGoalDynamic>()
        val oppositionPairs = listOf(
            listOf("защитить", "спасти", "сохранить", "укрыть", "protect", "save") to
                listOf("выдать", "разоблачить", "уничтожить", "забрать", "expose", "seize"),
            listOf("открыть", "рассказать", "поделиться", "reveal", "share") to
                listOf("скрыть", "утаить", "замолчать", "hide", "silence"),
            listOf("первым забрать", "завладеть", "опередить", "claim first") to
                listOf("первым забрать", "завладеть", "опередить", "claim first")
        )

        for (own in ownActive) {
            val ownText = "${own.title} ${own.description}".lowercase()
            for ((otherChar, otherList) in otherParticipantsGoals) {
                for (otherGoal in otherList) {
                    if (GoalStatus.fromId(otherGoal.status) != GoalStatus.ACTIVE) continue
                    val secrecy = GoalSecrecyLevel.fromId(otherGoal.secrecyLevel)
                    val knownToSpeaker = secrecy == GoalSecrecyLevel.PUBLIC ||
                        secrecy == GoalSecrecyLevel.KNOWN_IN_GROUP ||
                        GoalCodec.decodeCsv(otherGoal.knownByParticipantsCsv)
                            .any { it.equals(speaker.name, ignoreCase = true) }
                    if (!knownToSpeaker) continue

                    val otherText = "${otherGoal.title} ${otherGoal.description}".lowercase()
                    val isCompeting = oppositionPairs.any { (left, right) ->
                        (left.any { ownText.contains(it) } && right.any { otherText.contains(it) }) ||
                            (right.any { ownText.contains(it) } && left.any { otherText.contains(it) })
                    }
                    if (isCompeting) {
                        dynamics += GroupGoalDynamic(
                            actorName = speaker.name,
                            targetName = otherChar.name,
                            relationType = GroupGoalRelationType.COMPETITION_OR_CONFLICT,
                            actorGoalTitle = own.title,
                            targetGoalTitle = otherGoal.title,
                            note = "Интересы с ${otherChar.name} расходятся по целям «${own.title.take(45)}» и «${otherGoal.title.take(45)}»"
                        )
                        continue
                    }

                    val sim = TextSimilarity.similarity(own.title, otherGoal.title)
                    if (sim >= 0.42f) {
                        val sameMotive = own.internalMotivation.isNotBlank() &&
                            otherGoal.internalMotivation.isNotBlank() &&
                            TextSimilarity.similarity(own.internalMotivation, otherGoal.internalMotivation) >= 0.55f
                        dynamics += GroupGoalDynamic(
                            actorName = speaker.name,
                            targetName = otherChar.name,
                            relationType = if (sameMotive) {
                                GroupGoalRelationType.COOPERATION_SHARED_MOTIVE
                            } else {
                                GroupGoalRelationType.COOPERATION_DIFFERENT_MOTIVES
                            },
                            actorGoalTitle = own.title,
                            targetGoalTitle = otherGoal.title,
                            note = if (sameMotive) {
                                "Общее направление с ${otherChar.name}: «${own.title.take(50)}»"
                            } else {
                                "Временный союз с ${otherChar.name} по общей задаче, но при собственных внутренних мотивах"
                            }
                        )
                    }
                }
            }
        }
        return dynamics.take(5)
    }
}

// =============================================================================
// 5. MEMORY ENGINE 2.0 BRIDGE & PROMPT FORMATTER
// =============================================================================

object GoalMemoryBridge {

    fun toMemoryCandidate(
        signal: GoalMemorySignal,
        character: CharacterEntity,
        personaName: String?,
        timestampMs: Long
    ): ExtractedMemoryCandidate {
        val participants = buildSet {
            add(character.name)
            personaName?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        // Strict epistemic boundary: intentions are PROSPECTIVE & INFERRED/UNCERTAIN, never EXPLICIT facts!
        val effectiveReliability = if (signal.layer == GoalLayer.INTENTION) {
            MemoryReliability.INFERRED
        } else {
            signal.reliability
        }
        val effectiveType = if (signal.layer == GoalLayer.INTENTION) {
            MemoryType2.PROSPECTIVE
        } else {
            signal.memoryType
        }
        return ExtractedMemoryCandidate(
            content = signal.content.take(240),
            memoryType = effectiveType,
            category = if (signal.layer == GoalLayer.INTENTION) "promise" else "event",
            contextTags = signal.contextTags,
            emotionalTags = emptySet(),
            reliability = effectiveReliability,
            perspective = MemoryPerspective(
                perspective = "character",
                sourceType = if (signal.layer == GoalLayer.INTENTION) "inferred" else "character_experience"
            ),
            participants = participants,
            importance = signal.importance.coerceIn(0.45f, 1.0f),
            isPermanent = signal.isPermanent,
            sourceEntryId = null,
            eventDate = timestampMs
        )
    }
}

object GoalPromptFormatter {

    /**
     * Builds compact, relevance-filtered prompt injection for ONLY active/relevant goals,
     * current priority focus, obstacles, conflicts, and strict user-agency boundaries.
     * Never dumps completed/abandoned archive or secret motivations to other characters.
     */
    fun buildPromptBlock(
        character: CharacterEntity,
        goals: List<CharacterGoalEntity>,
        evaluation: GoalPriorityEvaluation,
        groupVisibleOtherGoals: List<String> = emptyList(),
        groupDynamics: List<GroupGoalDynamic> = emptyList(),
        compactForLocal: Boolean = false
    ): String {
        val activeAndBlocked = goals.filter {
            val st = GoalStatus.fromId(it.status)
            st == GoalStatus.ACTIVE || st == GoalStatus.BLOCKED
        }
        if (activeAndBlocked.isEmpty() && groupVisibleOtherGoals.isEmpty()) return ""

        return buildString {
            append("ЛИЧНЫЕ ЦЕЛИ И НАМЕРЕНИЯ (${character.name}):")
            val focus = evaluation.selectedFocus
            if (focus != null) {
                append("\n- Текущий приоритет: «${focus.goalTitle}»")
                append("\n- Ближайшее намерение (план, ЕЩЁ НЕ свершившийся факт): ${focus.plannedStep}")
                if (focus.delayedDueToConflictOrRisk && focus.delayReason.isNotBlank()) {
                    append(" [сдерживающий фактор: ${focus.delayReason}]")
                }
            }

            val topGoals = activeAndBlocked
                .sortedByDescending { it.importance * 2 + it.urgency }
                .take(if (compactForLocal) 2 else 4)
            topGoals.forEach { g ->
                val status = GoalStatus.fromId(g.status)
                val obs = GoalCodec.decodeObstacles(g.obstaclesJson).filter { !it.resolved }
                val obsHint = obs.firstOrNull()?.let { " | преграда: ${it.description.take(70)}" }.orEmpty()
                val secrecyHint = if (g.secrecyLevel == GoalSecrecyLevel.SECRET.id) " [тайно]" else ""
                append("\n- [${status.labelRu} • ${g.progress}%]$secrecyHint ${g.title}$obsHint")
                if (!compactForLocal && g.internalMotivation.isNotBlank()) {
                    append(" (мотив: ${g.internalMotivation.take(90)})")
                }
            }

            if (evaluation.activeConflicts.isNotEmpty() && !compactForLocal) {
                append("\n- Внутреннее напряжение: ${evaluation.activeConflicts.first().description}")
            }

            if (groupVisibleOtherGoals.isNotEmpty()) {
                append("\n- Известные тебе цели других участников: ${groupVisibleOtherGoals.take(4).joinToString("; ")}")
            }
            if (groupDynamics.isNotEmpty()) {
                append("\n- Групповая динамика целей: ${groupDynamics.take(2).joinToString("; ") { it.note }}")
            }

            append("\nПРАВИЛА ЦЕЛЕЙ: Намерение ≠ выполненное действие. Не переходи к слепому выполнению, если мешают страх, конфликт ценностей или препятствия. " +
                "ЗАПРЕЩЕНО приписывать пользователю цели, решения, согласие или закрывать свои цели за счёт несовершённых действий пользователя.")
        }
    }

    fun summarizeForUi(goal: CharacterGoalEntity, lang: String = "ru"): String {
        val status = GoalStatus.fromId(goal.status).label(lang)
        val horizon = GoalHorizon.fromId(goal.timeHorizon).label(lang)
        val secrecy = GoalSecrecyLevel.fromId(goal.secrecyLevel).label(lang)
        return if (lang == "en") {
            "$status • $horizon • $secrecy • P${goal.importance}/U${goal.urgency} • ${goal.progress}%"
        } else {
            "$status • $horizon • $secrecy • Важн. ${goal.importance}/Срочн. ${goal.urgency} • ${goal.progress}%"
        }
    }
}
