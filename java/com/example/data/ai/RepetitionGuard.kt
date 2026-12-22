package com.example.data.ai

import kotlin.math.max

/**
 * Repetition Guard 2.0 — provider-independent multi-level repetition detector,
 * scorer, and automatic regeneration controller (max 2 retries).
 *
 * Also supplies mandatory Part V system instructions:
 * - ANTI-REPETITION
 * - MEMORY CONSISTENCY
 * - NARRATIVE CONTINUITY
 */
enum class RepetitionType(val id: String, val labelRu: String) {
    EXACT("EXACT", "Дословное повторение"),
    SEMANTIC("SEMANTIC", "Смысловое повторение"),
    STRUCTURAL("STRUCTURAL", "Повтор конструкции"),
    BEHAVIORAL("BEHAVIORAL", "Повтор действия/жеста"),
    EMOTIONAL("EMOTIONAL", "Повтор эмоциональной реакции"),
    NARRATIVE("NARRATIVE", "Повтор сюжетного оборота"),
    DIALOGUE("DIALOGUE", "Повтор мысли в диалоге"),
    FILLER("FILLER", "Повтор вводной фразы")
}

data class RepetitionConfig(
    val enabled: Boolean = true,
    val exactDepth: Int = 20,
    val sentenceDepth: Int = 15,
    val structuralDepth: Int = 10,
    val actionDepth: Int = 12,
    val retryThreshold: Float = 0.42f,
    val maxAutoRetries: Int = 2
)

data class RepetitionMatch(
    val type: RepetitionType,
    val phrase: String,
    val previousExample: String,
    val severity: Float // 0..1
)

data class RepetitionReport(
    val score: Float, // 0..1 (0 = fresh, 1 = heavily repetitive)
    val shouldRegenerate: Boolean,
    val matches: List<RepetitionMatch>
) {
    val isClean: Boolean get() = !shouldRegenerate
}

data class ExtractedResponseFeatures(
    val sentences: List<String>,
    val actions: List<String>,
    val emotions: List<String>,
    val openings: List<String>
)

object RepetitionGuard {

    val DEFAULT_CONFIG = RepetitionConfig()

    // Part V mandatory rules added centrally to character prompts
    val ANTI_REPETITION_RULES: String = """
        ANTI-REPETITION:
        - Не повторяй дословно ранее использованные фразы без сюжетной необходимости.
        - Не используй одни и те же описания действий в последовательных ответах.
        - Избегай шаблонных эмоциональных реакций.
        - Не повторяй содержание предыдущего ответа другими словами.
        - Каждый ответ должен вносить новый вклад в развитие сцены.
        - Не используй механически повторяющиеся вступления и завершения.
        - Сохраняй индивидуальность персонажа.
        - Не жертвуй логикой повествования ради искусственного разнообразия.
    """.trimIndent()

    val MEMORY_CONSISTENCY_RULES: String = """
        MEMORY CONSISTENCY:
        - Учитывай подтверждённые воспоминания персонажа.
        - Соблюдай хронологию событий.
        - Не забывай значимые обещания и конфликты.
        - Не приписывай персонажу знания, которыми он не обладает.
        - Не смешивай воспоминания разных персонажей.
        - Не превращай предположения в факты.
        - Сохраняй естественное развитие отношений.
    """.trimIndent()

    val NARRATIVE_CONTINUITY_RULES: String = """
        NARRATIVE CONTINUITY:
        - Сохраняй причинно-следственные связи.
        - Учитывай физическое расположение участников сцены.
        - Не возвращай персонажей к уже завершённым действиям без причины.
        - Не воспроизводи уже состоявшиеся события.
        - Учитывай последствия предыдущих действий.
        - Не повторяй одну и ту же реакцию на разные события.
    """.trimIndent()

    const val COMPACT_CORE_RULES: String =
        "ПРАВИЛА КАЧЕСТВА: Не повторяй дословно или по смыслу прошлые фразы, жесты, вступления и реакции; каждый ответ двигает сцену вперёд. " +
            "Соблюдай память и перспективу персонажа (не выдумывай чужие знания и не превращай догадки в факты). " +
            "Сохраняй пространственную и причинную непрерывность."

    private val behavioralPatterns = mapOf(
        "улыбка" to Regex("(легк|лёгк|едва заметн|тихо|мягк|тепл|тёпл|чуть|немного)?\\s*(улыбнул|улыбк|усмехнул|усмешк|ухмыл|уголк[иа] губ|smile|smirk|grin)", RegexOption.IGNORE_CASE),
        "вздох" to Regex("(тяжел|тяжёл|тих|глубок|коротк|едва слышн)?\\s*(вздохнул|выдохнул|вздох|sigh)", RegexOption.IGNORE_CASE),
        "взгляд" to Regex("(отвел|отвёл|опустил|перевел|перевёл|поднял|задержал)\\s*(взгляд|глаза)|смотреть\\s+в\\s+сторону|look(?:ed)?\\s+away|avert(?:ed)?\\s+gaze", RegexOption.IGNORE_CASE),
        "хмурится" to Regex("(нахмурил|свел брови|свёл брови|сдвинул брови|frown|scowl)", RegexOption.IGNORE_CASE),
        "кивок" to Regex("(кивнул|медленно кивнул|коротко кивнул|nodded)", RegexOption.IGNORE_CASE),
        "пожатие_плеч" to Regex("(пожал[а]? плечами|shrugged)", RegexOption.IGNORE_CASE),
        "скрестил_руки" to Regex("(скрестил[а]? руки|сжал[а]? кулаки|стиснул[а]? зубы|crossed arms|clenched)", RegexOption.IGNORE_CASE),
        "прикрыл_глаза" to Regex("(прикрыл[а]? глаза|закрыл[а]? глаза|потёр|потер переносиц|closed eyes)", RegexOption.IGNORE_CASE),
        "тишина" to Regex("(повисла пауза|воцарилась тишина|помолчал[а]?|на мгновение замол|silence fell|brief pause)", RegexOption.IGNORE_CASE),
        "покачал_головой" to Regex("(покачал[а]? головой|shook head)", RegexOption.IGNORE_CASE)
    )

    private val emotionalPatterns = mapOf(
        "тепло_в_голосе" to Regex("(тепло|мягко|нежно|ласково)\\s+(произнес|сказал|ответил|прошептал)", RegexOption.IGNORE_CASE),
        "холодный_тон" to Regex("(холодно|сухо|отрезв|резко|напряженно|напряжённо)\\s+(произнес|сказал|ответил|бросил)", RegexOption.IGNORE_CASE),
        "замешательство" to Regex("(замялся|замялась|растерялся|растерялась|покраснел|смутился|blushed|hesitated)", RegexOption.IGNORE_CASE),
        "тихий_голос" to Regex("(тихо|едва слышно|шёпотом|шепотом|вполголоса)\\s+(сказал|произнес|добавил|проговорил|whispered)", RegexOption.IGNORE_CASE),
        "удивление" to Regex("(широко раскрыл глаза|приподнял[а]? бровь|удивился|удивилась|raised an eyebrow)", RegexOption.IGNORE_CASE),
        "нервозность" to Regex("(нервно|напряженно|напряжённо|с тревогой|дрогнул голос)", RegexOption.IGNORE_CASE)
    )

    private val fillerOpenings = listOf(
        "хм", "знаешь", "ну что ж", "послушай", "честно говоря", "если честно",
        "по правде говоря", "как бы то ни было", "впрочем", "в каком-то смысле",
        "я понимаю", "ты знаешь", "видишь ли", "так вот"
    )

    fun extractFeatures(text: String): ExtractedResponseFeatures {
        val sentences = splitSentences(text)
        val actions = behavioralPatterns.filterValues { it.containsMatchIn(text) }.keys.toList()
        val emotions = emotionalPatterns.filterValues { it.containsMatchIn(text) }.keys.toList()
        val openings = buildList {
            sentences.firstOrNull()?.let { first ->
                val norm = TextSimilarity.normalize(first)
                val firstWords = norm.split(' ').take(4).joinToString(" ")
                if (firstWords.length >= 4) add(firstWords)
            }
            val lowText = text.trim().lowercase().replace('ё', 'е')
            fillerOpenings.forEach { f ->
                if (lowText.startsWith(f)) add(f)
            }
        }.distinct()
        return ExtractedResponseFeatures(sentences, actions, emotions, openings)
    }

    /**
     * Multi-level repetition evaluation across recent character responses.
     * Protected names prevent false positives when character/user names naturally repeat.
     */
    fun analyze(
        candidate: String,
        recentResponses: List<String>,
        protectedNames: Set<String> = emptySet(),
        config: RepetitionConfig = DEFAULT_CONFIG
    ): RepetitionReport {
        if (!config.enabled || candidate.isBlank() || recentResponses.isEmpty()) {
            return RepetitionReport(score = 0f, shouldRegenerate = false, matches = emptyList())
        }

        val ignoreSet = protectedNames
            .flatMap { TextSimilarity.normalize(it).split(' ') }
            .filter { it.length >= 2 }
            .toSet()

        val matches = mutableListOf<RepetitionMatch>()
        val candNorm = TextSimilarity.normalize(candidate)
        val candSentences = splitSentences(candidate)
        val candFeatures = extractFeatures(candidate)

        val exactWindow = recentResponses.take(config.exactDepth)
        val sentenceWindow = recentResponses.take(config.sentenceDepth)
        val structuralWindow = recentResponses.take(config.structuralDepth)
        val actionWindow = recentResponses.take(config.actionDepth)

        var maxExactScore = 0f
        var maxSemanticScore = 0f
        var structuralScore = 0f
        var behavioralScore = 0f
        var emotionalScore = 0f
        var fillerScore = 0f

        // LEVEL 1: Full exact / near-exact response & sentence repetition
        exactWindow.forEach { prev ->
            val prevNorm = TextSimilarity.normalize(prev)
            if (prevNorm.length >= 16 && candNorm == prevNorm) {
                maxExactScore = 1.0f
                matches += RepetitionMatch(RepetitionType.EXACT, candidate.take(100), prev.take(100), 1.0f)
            }
        }

        val prevSentences = sentenceWindow.flatMap { splitSentences(it) }.filter { it.length >= 18 }
        val exactSentHits = mutableSetOf<String>()
        for (cs in candSentences.filter { it.length >= 18 }) {
            val csNorm = TextSimilarity.normalize(cs)
            for (ps in prevSentences) {
                val psNorm = TextSimilarity.normalize(ps)
                if (csNorm == psNorm && exactSentHits.add(csNorm)) {
                    maxExactScore = max(maxExactScore, 0.85f)
                    matches += RepetitionMatch(RepetitionType.EXACT, cs.take(90), ps.take(90), 0.85f)
                } else {
                    val sim = TextSimilarity.similarity(cs, ps, ignoreSet)
                    if (sim >= 0.72f) {
                        maxSemanticScore = max(maxSemanticScore, sim)
                        matches += RepetitionMatch(RepetitionType.SEMANTIC, cs.take(90), ps.take(90), sim)
                        break
                    }
                }
            }
        }

        // Whole-response semantic similarity against last few replies (Dialogue / Narrative Repetition)
        sentenceWindow.take(8).forEach { prev ->
            val sim = TextSimilarity.similarity(candidate, prev, ignoreSet)
            if (sim >= 0.62f) {
                maxSemanticScore = max(maxSemanticScore, sim)
                val rType = if (sim >= 0.76f) RepetitionType.DIALOGUE else RepetitionType.NARRATIVE
                matches += RepetitionMatch(rType, candidate.take(80), prev.take(80), sim)
            }
        }

        // LEVEL 2: Structural & Opening / Filler repetition (n-grams + sentence openings)
        val candOpening = candFeatures.openings.firstOrNull()
        if (!candOpening.isNullOrBlank()) {
            val openingRepeats = structuralWindow.count { prev ->
                val pOpen = extractFeatures(prev).openings
                pOpen.any { it == candOpening }
            }
            if (openingRepeats >= 2) {
                structuralScore = (0.35f + (openingRepeats - 2) * 0.15f).coerceAtMost(0.85f)
                val rType = if (fillerOpenings.any { candOpening.startsWith(it) }) RepetitionType.FILLER else RepetitionType.STRUCTURAL
                matches += RepetitionMatch(rType, candOpening, "$openingRepeats раз в последних ${structuralWindow.size} ответах", structuralScore)
            }
        }

        val candBigrams = extractWordNgrams(candNorm, 4, ignoreSet)
        if (candBigrams.isNotEmpty()) {
            val repeatedGrams = structuralWindow.flatMap { extractWordNgrams(TextSimilarity.normalize(it), 4, ignoreSet) }
                .groupingBy { it }
                .eachCount()
            val hits = candBigrams.filter { (repeatedGrams[it] ?: 0) >= 2 }
            if (hits.size >= 2) {
                val nGramPenalty = (hits.size * 0.16f).coerceAtMost(0.75f)
                structuralScore = max(structuralScore, nGramPenalty)
                matches += RepetitionMatch(
                    RepetitionType.STRUCTURAL,
                    hits.take(2).joinToString(" | "),
                    "повторяющиеся 4-словные конструкции",
                    nGramPenalty
                )
            }
        }

        // LEVEL 3 & 4: Behavioral (gestures/actions) & Emotional reaction repetition
        val recentActions = actionWindow.take(4).flatMap { extractFeatures(it).actions }
            .groupingBy { it }.eachCount()
        val repeatedActions = candFeatures.actions.filter { (recentActions[it] ?: 0) >= 2 }
        if (repeatedActions.isNotEmpty()) {
            behavioralScore = (0.28f + repeatedActions.size * 0.16f).coerceAtMost(0.82f)
            matches += RepetitionMatch(
                RepetitionType.BEHAVIORAL,
                repeatedActions.joinToString(", "),
                "повторялось в последних 4 ответах",
                behavioralScore
            )
        }

        val recentEmotions = actionWindow.take(8).flatMap { extractFeatures(it).emotions }
            .groupingBy { it }.eachCount()
        val repeatedEmotions = candFeatures.emotions.filter { (recentEmotions[it] ?: 0) >= 2 }
        if (repeatedEmotions.isNotEmpty()) {
            emotionalScore = (0.24f + repeatedEmotions.size * 0.14f).coerceAtMost(0.70f)
            matches += RepetitionMatch(
                RepetitionType.EMOTIONAL,
                repeatedEmotions.joinToString(", "),
                "повторялось в последних 8 ответах",
                emotionalScore
            )
        }

        // Check filler phrase repetition
        val lowCand = candidate.trim().lowercase().replace('ё', 'е')
        val fillerHit = fillerOpenings.firstOrNull { f ->
            lowCand.startsWith(f) && structuralWindow.count { prev ->
                prev.trim().lowercase().replace('ё', 'е').startsWith(f)
            } >= 2
        }
        if (fillerHit != null) {
            fillerScore = 0.35f
            matches += RepetitionMatch(RepetitionType.FILLER, fillerHit, "повторяющееся вводное слово", 0.35f)
        }

        val rawScore = (
            maxExactScore * 0.55f +
                maxSemanticScore * 0.42f +
                structuralScore * 0.32f +
                behavioralScore * 0.28f +
                emotionalScore * 0.22f +
                fillerScore * 0.18f
            ).coerceIn(0f, 1f)

        // Prioritize severe exact/semantic or combined multi-category repeats
        val shouldRetry = rawScore >= config.retryThreshold ||
            maxExactScore >= 0.85f ||
            maxSemanticScore >= 0.78f

        return RepetitionReport(
            score = rawScore,
            shouldRegenerate = shouldRetry,
            matches = matches.distinctBy { "${it.type.id}:${it.phrase}" }.sortedByDescending { it.severity }.take(8)
        )
    }

    fun buildRetryInstruction(report: RepetitionReport, characterName: String): String {
        val bullets = report.matches.take(5).joinToString("\n") { m ->
            "- [${m.type.labelRu}] «${m.phrase}» (${m.previousExample})"
        }
        return """
            СИСТЕМНОЕ ТРЕБОВАНИЕ ПО ПОВТОРНОЙ ГЕНЕРАЦИИ (REPETITION GUARD 2.0):
            Предыдущий черновик ответа персонажа $characterName содержит нежелательные повторы:
            $bullets

            Сгенерируй СОДЕРЖАТЕЛЬНО НОВЫЙ ответ:
            1. Не переписывай старый черновик простой заменой синонимов.
            2. Не используй перечисленные повторяющиеся жесты, вступления, конструкции и формулировки.
            3. Продвинь сцену вперёд новым действием, деталью окружения или поворотом мысли.
            4. Строго сохрани характер, голос (Character Voice) и логику происходящего.
        """.trimIndent()
    }

    /**
     * Runs initial candidate check and up to [config.maxAutoRetries] automatic regenerations,
     * always returning the lowest-repetition non-blank candidate.
     */
    suspend fun evaluateWithAutoRegen(
        initialCandidate: String,
        recentResponses: List<String>,
        protectedNames: Set<String> = emptySet(),
        config: RepetitionConfig = DEFAULT_CONFIG,
        regenerate: suspend (attempt: Int, retryInstruction: String) -> String?
    ): Pair<String, RepetitionReport> {
        var bestText = initialCandidate
        var bestReport = analyze(initialCandidate, recentResponses, protectedNames, config)
        if (!bestReport.shouldRegenerate || recentResponses.isEmpty()) {
            return bestText to bestReport
        }

        for (attempt in 1..config.maxAutoRetries.coerceIn(0, 2)) {
            val instruction = buildRetryInstruction(bestReport, protectedNames.firstOrNull() ?: "персонаж")
            val retried = regenerate(attempt, instruction)?.trim()
            if (retried.isNullOrBlank()) continue
            val retryReport = analyze(retried, recentResponses, protectedNames, config)
            if (retryReport.score < bestReport.score) {
                bestText = retried
                bestReport = retryReport
            }
            if (!retryReport.shouldRegenerate) break
        }
        return bestText to bestReport
    }

    fun splitSentences(text: String): List<String> =
        text.split(Regex("(?<=[.!?…])\\s+|\\n+"))
            .map { it.trim().trim('*') }
            .filter { it.length >= 6 }

    private fun extractWordNgrams(normalized: String, n: Int, ignoreNames: Set<String>): Set<String> {
        val words = normalized.split(' ').filter { it.isNotBlank() && it !in ignoreNames }
        if (words.size < n) return emptySet()
        return buildSet {
            for (i in 0..words.size - n) {
                add(words.subList(i, i + n).joinToString(" "))
            }
        }
    }

    /** Pure-Kotlin string list codec for repetition_history columns. */
    fun encodeStringList(items: List<String>): String =
        items.map { it.replace("\n", " ").replace("||", " ").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(24)
            .joinToString("||")

    fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank() || raw.trim() == "[]") return emptyList()
        return raw.split("||").map { it.trim() }.filter { it.isNotEmpty() }
    }
}
