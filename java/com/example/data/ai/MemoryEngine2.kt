package com.example.data.ai

import com.example.data.local.MemoryEntity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin Russian/English text similarity engine (no org.json dependency)
 * used identically by Memory Engine 2.0 and Repetition Guard 2.0 across Android
 * and local JVM unit tests.
 */
object TextSimilarity {
    private const val DIMS = 128

    private val stopWords = setOf(
        "и", "в", "во", "не", "что", "он", "на", "я", "с", "со", "как", "а", "то", "все", "она",
        "так", "его", "но", "да", "ты", "к", "у", "же", "вы", "за", "бы", "по", "только", "ее",
        "её", "мне", "было", "вот", "от", "меня", "еще", "ещё", "нет", "о", "из", "ему", "теперь",
        "когда", "даже", "ну", "вдруг", "ли", "если", "уже", "или", "ни", "быть", "был", "него",
        "до", "вас", "нибудь", "опять", "уж", "вам", "ведь", "там", "потом", "себя", "ничего",
        "ей", "может", "они", "тут", "где", "есть", "надо", "ней", "для", "мы", "тебя", "их",
        "the", "and", "for", "that", "this", "with", "you", "your", "are", "was", "were", "have",
        "has", "had", "not", "but", "from", "they", "them", "she", "her", "his", "him", "its"
    )

    private val conceptClusters: List<List<String>> = listOf(
        listOf("кафе", "кофейн", "ресторан", "бар", "столик", "кофе", "чай", "cafe", "coffee", "restaurant"),
        listOf("ссор", "конфликт", "поссорил", "поругал", "спор", "крик", "обид", "fight", "argue", "quarrel", "conflict"),
        listOf("примир", "помирил", "прости", "извин", "обня", "forgive", "apolog", "reconcil"),
        listOf("улыб", "усмех", "ухмыл", "рассме", "смех", "smile", "smirk", "grin", "laugh"),
        listOf("вздох", "выдох", "прикры", "глаз", "взгляд", "посмотр", "опусти", "sigh", "gaze", "eyes", "glance"),
        listOf("нахмур", "свел", "брови", "стиснул", "сжал", "frown", "scowl", "clench"),
        listOf("любов", "любл", "роман", "поцел", "чувств", "нежн", "нравит", "обожа", "love", "kiss", "affection"),
        listOf("обеща", "клятв", "клян", "договор", "пообеща", "обязательн", "promise", "swear", "oath", "agree"),
        listOf("тайн", "секрет", "скры", "никому", "не рассказ", "secret", "hidden"),
        listOf("страх", "боюсь", "боит", "испуг", "кошмар", "тревог", "afraid", "fear", "scared"),
        listOf("дом", "квартир", "комнат", "улиц", "город", "вокзал", "парк", "лес", "замок", "школ", "home", "street", "city", "park"),
        listOf("работ", "учеб", "универ", "проект", "професс", "врач", "учител", "work", "job", "study", "school"),
        listOf("семь", "мама", "мать", "отец", "папа", "брат", "сестр", "друзь", "друг", "подруг", "family", "mother", "father", "friend"),
        listOf("подар", "кольц", "книг", "музык", "песн", "кошк", "собак", "еда", "пицц", "gift", "ring", "music", "book", "cat", "dog"),
        listOf("встрет", "увид", "познаком", "впервы", "первый раз", "met", "meeting", "first time"),
        listOf("ревн", "преда", "измен", "ненав", "злост", "гнев", "раздраж", "jealous", "betray", "hate", "angry"),
        listOf("груст", "плач", "слез", "слёз", "тоск", "печал", "одинок", "sad", "cry", "tears", "grief"),
        listOf("уста", "спат", "сон", "боль", "ранен", "болен", "tired", "sleep", "pain", "hurt"),
        listOf("кивн", "пожал", "плеч", "покачал", "головой", "nod", "shrug", "shake head"),
        listOf("тишин", "молча", "пауз", "помолчал", "замр", "замер", "silence", "pause", "freeze"),
        listOf("дрож", "напряж", "замял", "нервн", "побледн", "покрасн", "trembl", "nervous", "blush", "pale")
    )

    fun normalize(text: String): String = text
        .lowercase()
        .replace('ё', 'е')
        .replace(Regex("[^\\p{L}\\p{Nd}\\s]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun contentTokens(text: String, ignoreNames: Set<String> = emptySet()): List<String> {
        val norm = normalize(text)
        if (norm.isEmpty()) return emptyList()
        return norm.split(' ')
            .filter { it.length >= 2 && it !in stopWords && it !in ignoreNames }
    }

    fun stems(text: String, ignoreNames: Set<String> = emptySet()): Set<String> =
        contentTokens(text, ignoreNames).map { token ->
            when {
                token.length >= 6 -> token.take(5)
                token.length >= 4 -> token.take(4)
                else -> token
            }
        }.toSet()

    fun detectClusters(text: String): Set<Int> {
        val norm = normalize(text)
        if (norm.isEmpty()) return emptySet()
        val found = mutableSetOf<Int>()
        conceptClusters.forEachIndexed { idx, keywords ->
            if (keywords.any { norm.contains(it) }) found.add(idx)
        }
        return found
    }

    fun embed(text: String): FloatArray {
        val vec = FloatArray(DIMS)
        val norm = normalize(text)
        if (norm.isEmpty()) return vec
        val tokens = contentTokens(norm)
        for (w in tokens) {
            add(vec, "w:$w", 1.7f)
            if (w.length >= 4) add(vec, "s4:${w.take(4)}", 1.4f)
            if (w.length >= 5) add(vec, "s5:${w.take(5)}", 1.3f)
            if (w.length >= 3) {
                for (i in 0..w.length - 3) {
                    add(vec, "g3:${w.substring(i, i + 3)}", 0.6f)
                }
            }
        }
        detectClusters(norm).forEach { clusterIdx ->
            add(vec, "c:$clusterIdx", 2.4f)
        }
        var sumSq = 0.0
        for (v in vec) sumSq += v * v
        val mag = sqrt(sumSq).toFloat()
        if (mag > 1e-6f) {
            for (i in vec.indices) vec[i] /= mag
        }
        return vec
    }

    private fun add(vec: FloatArray, key: String, weight: Float) {
        val h = key.hashCode()
        val idx = (h and 0x7fffffff) % DIMS
        val sign = if (((h ushr 31) and 1) == 0) 1f else -1f
        vec[idx] += sign * weight
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        return dot.coerceIn(-1f, 1f)
    }

    fun jaccard(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val inter = a.count { it in b }
        val union = a.size + b.size - inter
        return if (union == 0) 0f else inter.toFloat() / union.toFloat()
    }

    fun similarity(a: String, b: String, ignoreNames: Set<String> = emptySet()): Float {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0f
        if (na == nb) return 1f
        val cos = cosine(embed(na), embed(nb)).coerceAtLeast(0f)
        val jac = jaccard(stems(na, ignoreNames), stems(nb, ignoreNames))
        val cA = detectClusters(na)
        val cB = detectClusters(nb)
        val clusterBonus = if (cA.isNotEmpty() && cB.isNotEmpty()) {
            0.25f * cA.count { it in cB }.toFloat() / max(cA.size, cB.size).toFloat()
        } else 0f
        return (cos * 0.55f + jac * 0.45f + clusterBonus).coerceIn(0f, 1f)
    }

    fun encodeVector(vec: FloatArray): String =
        vec.joinToString(",") { "${(it * 10000f).toInt() / 10000.0}" }

    fun decodeVector(raw: String, fallbackText: String): FloatArray {
        val trimmed = raw.trim().removePrefix("[").removeSuffix("]")
        if (trimmed.isEmpty()) return embed(fallbackText)
        val parts = trimmed.split(',')
        if (parts.size != DIMS) return embed(fallbackText)
        return runCatching {
            FloatArray(DIMS) { i -> parts[i].trim().toFloat() }
        }.getOrElse { embed(fallbackText) }
    }
}

// =============================================================================
// MEMORY ENGINE 2.0 ENUMS & MODELS
// =============================================================================

enum class MemoryType2(val id: String, val labelRu: String, val labelEn: String) {
    EPISODIC("EPISODIC", "Событие", "Episodic"),
    SEMANTIC("SEMANTIC", "Факт", "Semantic"),
    RELATIONAL("RELATIONAL", "Отношения", "Relational"),
    EMOTIONAL("EMOTIONAL", "Эмоция", "Emotional"),
    PROCEDURAL("PROCEDURAL", "Привычка", "Procedural"),
    PROSPECTIVE("PROSPECTIVE", "План / Обещание", "Prospective"),
    IDENTITY("IDENTITY", "Личность", "Identity");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromRaw(raw: String?): MemoryType2 = when (raw?.trim()?.uppercase()) {
            "EPISODIC", "EVENT", "SHORT" -> EPISODIC
            "SEMANTIC", "FACT", "PERSONAL", "LONG" -> SEMANTIC
            "RELATIONAL", "RELATIONSHIP" -> RELATIONAL
            "EMOTIONAL", "EMOTION" -> EMOTIONAL
            "PROCEDURAL", "HABIT", "SKILL" -> PROCEDURAL
            "PROSPECTIVE", "PROMISE", "PLAN" -> PROSPECTIVE
            "IDENTITY" -> IDENTITY
            else -> SEMANTIC
        }
    }
}

enum class ContextTag(val id: String) {
    FIRST_MEETING("FIRST_MEETING"),
    CONFLICT("CONFLICT"),
    RECONCILIATION("RECONCILIATION"),
    PROMISE("PROMISE"),
    SECRET("SECRET"),
    IMPORTANT_CONVERSATION("IMPORTANT_CONVERSATION"),
    LOCATION("LOCATION"),
    RELATIONSHIP_CHANGE("RELATIONSHIP_CHANGE"),
    SHARED_EXPERIENCE("SHARED_EXPERIENCE"),
    PERSONAL_INFORMATION("PERSONAL_INFORMATION"),
    PAST_EVENT("PAST_EVENT"),
    UNFINISHED_EVENT("UNFINISHED_EVENT")
}

enum class EmotionTag(val id: String) {
    TRUST("TRUST"),
    DISTRUST("DISTRUST"),
    AFFECTION("AFFECTION"),
    RESENTMENT("RESENTMENT"),
    FEAR("FEAR"),
    JEALOUSY("JEALOUSY"),
    GRIEF("GRIEF"),
    ATTACHMENT("ATTACHMENT"),
    ANGER("ANGER"),
    GUILT("GUILT"),
    SURPRISE("SURPRISE")
}

enum class MemoryReliability(val id: String, val labelRu: String, val labelEn: String) {
    EXPLICIT("EXPLICIT", "Прямо сказано", "Explicit"),
    CONFIRMED("CONFIRMED", "Подтверждено", "Confirmed"),
    INFERRED("INFERRED", "Выведено", "Inferred"),
    UNCERTAIN("UNCERTAIN", "Неточно", "Uncertain"),
    CONTRADICTED("CONTRADICTED", "Противоречие", "Contradicted");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromRaw(raw: String?): MemoryReliability =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: EXPLICIT
    }
}

enum class MemoryImportanceTier(val labelRu: String, val labelEn: String) {
    CRITICAL("Критическая", "Critical"),
    HIGH("Высокая", "High"),
    MEDIUM("Средняя", "Medium"),
    LOW("Низкая", "Low"),
    ZERO("Нулевая", "Zero");

    companion object {
        fun fromScore(score: Float): MemoryImportanceTier = when {
            score >= 0.85f -> CRITICAL
            score >= 0.65f -> HIGH
            score >= 0.40f -> MEDIUM
            score >= 0.18f -> LOW
            else -> ZERO
        }
    }
}

data class MemoryPerspective(
    val perspective: String, // character, shared, observed, user_told
    val sourceType: String   // user_message, character_experience, observation, manual, summary, inferred
)

data class AnalyzedTurnContext(
    val userMessage: String,
    val botResponse: String,
    val userName: String,
    val characterName: String,
    val participants: Set<String>,
    val mentionedLocations: List<String>,
    val timeMarkers: List<String>,
    val isTrivialSmallTalk: Boolean,
    val hasCausalOrPlotCue: Boolean,
    val timestamp: Long
)

data class ExtractedMemoryCandidate(
    val content: String,
    val memoryType: MemoryType2,
    val category: String,
    val contextTags: Set<ContextTag>,
    val emotionalTags: Set<EmotionTag>,
    val reliability: MemoryReliability,
    val perspective: MemoryPerspective,
    val participants: Set<String>,
    val importance: Float,
    val isPermanent: Boolean,
    val sourceEntryId: Long?,
    val eventDate: Long
)

data class ConsolidationDecision(
    val action: Action,
    val existingToUpdate: MemoryEntity? = null,
    val candidateToInsert: ExtractedMemoryCandidate? = null,
    val contradictionNote: String? = null
) {
    enum class Action { INSERT_NEW, MERGE_EXISTING, MARK_CONTRADICTION, SKIP_LOW_VALUE }
}

data class MemoryRevisionRecord(
    val timestamp: Long,
    val previousContent: String,
    val reason: String
)

// =============================================================================
// 1. CONTEXT ANALYZER
// =============================================================================
object ContextAnalyzer {

    private val trivialRegex = Regex(
        "^(привет|прив|здравствуй(те)?|добр(ый|ое) (утро|день|вечер)|хай|йоу|пока|до свидания|спокойной ночи|ок|окей|ладно|хорошо|понял|поняла|ясно|ага|угу|да|нет|спасибо|спс|пожалуйста|круто|класс|лол|хаха+|хм+|ммм+|hi|hello|hey|bye|ok|okay|yes|no|thanks|thx|cool|nice|lol)([,!]?\\s+(как\\s+(ты|дела|жизнь|настроение|оно)|что\\s+нового|how\\s+are\\s+you|what'?s\\s+up))?[!.?…\\s]*$",
        RegexOption.IGNORE_CASE
    )

    private val locationCueRegex = Regex(
        "(?:в|из|до|около|возле|рядом с|у)\\s+(кафе|кофейн[еия]|ресторан[еа]?|парк[еа]?|дом[еа]?|квартир[еы]|школ[еы]|офис[еа]?|универ(?:ситет)?[еа]?|вокзал[еа]?|аэропорт[еау]|больниц[еы]|библиотек[еи]|бар[еа]?|лес[уа]|замк[еа]|таверн[еы]|город[еа]|деревн[еи]|комнат[еы]|кухн[еи]|крыш[еи])",
        RegexOption.IGNORE_CASE
    )

    private val timeCueRegex = Regex(
        "\\b(вчера|сегодня|завтра|утром|днём|днем|вечером|ночью|на прошлой неделе|через год|несколько лет назад|в детстве|впервые|в прошлом|позже|в следующем месяце|yesterday|today|tomorrow|last week|years ago)\\b",
        RegexOption.IGNORE_CASE
    )

    private val causalCueRegex = Regex(
        "\\b(потому что|из-за|после того как|поэтому|решил[аи]?|пришлось|случилось|произошло|изменилось|because|after|therefore|decided|happened)\\b",
        RegexOption.IGNORE_CASE
    )

    fun analyze(
        userMessage: String,
        botResponse: String,
        userName: String,
        characterName: String,
        timestamp: Long = System.currentTimeMillis()
    ): AnalyzedTurnContext {
        val cleanUser = userMessage.trim()
        val cleanBot = botResponse.trim()
        val combined = "$cleanUser\n$cleanBot"

        val locations = locationCueRegex.findAll(combined)
            .map { it.groupValues[1].lowercase() }
            .distinct()
            .take(4)
            .toList()

        val timeMarkers = timeCueRegex.findAll(combined)
            .map { it.value.lowercase() }
            .distinct()
            .take(4)
            .toList()

        val isTrivial = cleanUser.isEmpty() ||
            trivialRegex.matches(cleanUser) ||
            (cleanUser.length < 14 && !cleanUser.contains("?"))

        val participants = buildSet {
            add(userName.ifBlank { "Пользователь" })
            add(characterName.ifBlank { "Персонаж" })
        }

        return AnalyzedTurnContext(
            userMessage = cleanUser,
            botResponse = cleanBot,
            userName = userName.ifBlank { "Пользователь" },
            characterName = characterName.ifBlank { "Персонаж" },
            participants = participants,
            mentionedLocations = locations,
            timeMarkers = timeMarkers,
            isTrivialSmallTalk = isTrivial,
            hasCausalOrPlotCue = causalCueRegex.containsMatchIn(combined),
            timestamp = timestamp
        )
    }
}

// =============================================================================
// 2. CONTEXT TAGGER
// =============================================================================
object ContextTagger {

    fun extractContextTags(text: String): Set<ContextTag> {
        val low = text.lowercase()
        val tags = mutableSetOf<ContextTag>()
        if (containsAny(low, "впервые", "познакомил", "первая встреча", "первый раз", "first met", "first meeting")) tags += ContextTag.FIRST_MEETING
        if (containsAny(low, "поссорил", "ссора", "конфликт", "поругал", "спор", "разозлил", "обидел", "предал", "fight", "conflict", "quarrel", "argue")) tags += ContextTag.CONFLICT
        if (containsAny(low, "помирил", "простил", "прости", "извини", "примирен", "forgive", "apolog", "reconcil")) tags += ContextTag.RECONCILIATION
        if (containsAny(low, "обещаю", "обещал", "пообещай", "клянусь", "клятва", "договорились", "встретимся", "сделаю для тебя", "promise", "swear", "oath")) tags += ContextTag.PROMISE
        if (containsAny(low, "секрет", "тайна", "тайну", "никому не говор", "только между нами", "скрыва", "secret", "between us")) tags += ContextTag.SECRET
        if (containsAny(low, "признался", "призналась", "откровенн", "честно говоря", "серьезн разговор", "серьёзный разговор", "важно поговорить", "confess", "important talk")) tags += ContextTag.IMPORTANT_CONVERSATION
        if (containsAny(low, "кафе", "кофейн", "парк", "город", "улиц", "дом", "квартир", "школ", "универ", "офис", "вокзал", "таверн", "замок", "лес", "комнат", "кухн", "ресторан", "place", "cafe", "city", "home")) tags += ContextTag.LOCATION
        if (containsAny(low, "теперь мы", "больше не", "стали ближе", "расстал", "влюбил", "признал в любви", "не доверяю", "прошу останься", "broke up", "closer", "fell in love")) tags += ContextTag.RELATIONSHIP_CHANGE
        if (containsAny(low, "мы вместе", "ходили", "поехали", "гуляли", "пережили", "спасли", "побывали", "went together", "shared")) tags += ContextTag.SHARED_EXPERIENCE
        if (containsAny(low, "меня зовут", "зови меня", "мне ", "лет", "живу", "работаю", "учусь", "моя семья", "мой брат", "моя сестра", "мой отец", "моя мать", "аллергия", "люблю", "ненавижу", "боюсь", "мечтаю", "родился", "my name", "i live", "i work", "i love", "i hate", "i fear")) tags += ContextTag.PERSONAL_INFORMATION
        if (containsAny(low, "вчера", "прошл", "раньше", "когда-то", "в детстве", "несколько лет", "однажды", "тогда", "years ago", "yesterday", "once")) tags += ContextTag.PAST_EVENT
        if (containsAny(low, "позже", "завтра", "ещё не", "еще не", "нужно", "предстоит", "вернёмся", "вернемся", "потом", "обязательно", "tomorrow", "still need", "unfinished")) tags += ContextTag.UNFINISHED_EVENT
        return tags
    }

    /**
     * Extracts emotional tags strictly attributed to the speaker of `text`,
     * preventing accidental bleed of one participant's emotion onto another.
     */
    fun extractEmotionTags(text: String, isCharacterSpeaker: Boolean): Set<EmotionTag> {
        val low = text.lowercase()
        val tags = mutableSetOf<EmotionTag>()
        if (containsAny(low, "доверяю", "верю тебе", "могу положиться", "trust you")) tags += EmotionTag.TRUST
        if (containsAny(low, "не доверяю", "не верю", "подозрева", "обман", "лжёшь", "лжешь", "distrust", "don't trust")) tags += EmotionTag.DISTRUST
        if (containsAny(low, "люблю", "нравишься", "дорожу", "нежно", "тепло к тебе", "affection", "love you", "care about")) tags += EmotionTag.AFFECTION
        if (containsAny(low, "обида", "обижен", "не прощу", "помню это", "осадок", "resent", "bitter")) tags += EmotionTag.RESENTMENT
        if (containsAny(low, "боюсь", "страшно", "испуг", "ужас", "паник", "afraid", "scared", "fear")) tags += EmotionTag.FEAR
        if (containsAny(low, "ревну", "ревность", "jealous")) tags += EmotionTag.JEALOUSY
        if (containsAny(low, "скорб", "умер", "погиб", "потерял", "потеряла", "горе", "grief", "passed away", "lost my")) tags += EmotionTag.GRIEF
        if (containsAny(low, "привязан", "скучаю", "не хочу терять", "нуждаюсь", "miss you", "attached")) tags += EmotionTag.ATTACHMENT
        if (containsAny(low, "бесит", "ненавижу", "ярость", "злюсь", "разозлил", "furious", "angry", "hate")) tags += EmotionTag.ANGER
        if (containsAny(low, "виноват", "вина", "стыдно", "сожалею", "раскаиваюсь", "guilty", "ashamed", "regret")) tags += EmotionTag.GUILT
        if (containsAny(low, "не ожидал", "ого", "шок", "поразил", "удивил", "surprised", "shocked")) tags += EmotionTag.SURPRISE
        // Only record speaker-attributed emotions when text clearly expresses first-person state or character cue
        return if (isCharacterSpeaker || containsAny(low, "я ", "мне ", "меня ", "мой ", "моя ", "i ", "my ")) tags else emptySet()
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it) }
}

// =============================================================================
// 3. MEMORY CLASSIFIER
// =============================================================================
object MemoryClassifier {
    fun classify(text: String, tags: Set<ContextTag>, emotions: Set<EmotionTag>): Pair<MemoryType2, String> {
        val low = text.lowercase()
        return when {
            ContextTag.PROMISE in tags || containsAny(low, "планирую", "собираюсь", "намерен", "встретимся", "сделаю завтра", "plan to") ->
                MemoryType2.PROSPECTIVE to "promise"
            ContextTag.CONFLICT in tags || ContextTag.RECONCILIATION in tags || ContextTag.RELATIONSHIP_CHANGE in tags ->
                MemoryType2.RELATIONAL to "relationship"
            containsAny(low, "обычно", "всегда", "привык", "умею", "навык", "по утрам", "перед сном", "habit", "usually", "always") ->
                MemoryType2.PROCEDURAL to "habit"
            identityHints.any { low.contains(it) } ->
                MemoryType2.IDENTITY to "identity"
            ContextTag.PERSONAL_INFORMATION in tags || containsAny(low, "меня зовут", "зови меня", "люблю", "ненавижу", "работаю", "живу", "аллергия", "родился") ->
                MemoryType2.SEMANTIC to "fact"
            emotions.isNotEmpty() && containsAny(low, "почувствовал", "больно", "страшно", "обидно", "счастлив", "плакал", "слез", "слёз", "пережива") ->
                MemoryType2.EMOTIONAL to "emotion"
            ContextTag.FIRST_MEETING in tags || ContextTag.SHARED_EXPERIENCE in tags || ContextTag.PAST_EVENT in tags || ContextTag.LOCATION in tags || ContextTag.SECRET in tags ->
                MemoryType2.EPISODIC to "event"
            else -> MemoryType2.SEMANTIC to "general"
        }
    }

    private val identityHints = listOf(
        "по характеру", "я интроверт", "я экстраверт", "мой принцип", "для меня главное", "моя мечта", "я вырос", "выросла"
    )

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it) }
}

// =============================================================================
// 4. MEMORY SCORER (0.0 .. 1.0)
// =============================================================================
object MemoryScorer {

    fun score(
        content: String,
        type: MemoryType2,
        contextTags: Set<ContextTag>,
        emotionalTags: Set<EmotionTag>,
        reliability: MemoryReliability,
        isTrivial: Boolean,
        hasCausalCue: Boolean
    ): Float {
        if (isTrivial || content.trim().length < 10) return 0f

        var s = 0.18f
        if (ContextTag.SECRET in contextTags) s += 0.34f
        if (ContextTag.PROMISE in contextTags) s += 0.32f
        if (ContextTag.FIRST_MEETING in contextTags) s += 0.28f
        if (ContextTag.CONFLICT in contextTags || ContextTag.RECONCILIATION in contextTags) s += 0.28f
        if (ContextTag.RELATIONSHIP_CHANGE in contextTags) s += 0.28f
        if (ContextTag.PERSONAL_INFORMATION in contextTags) s += 0.25f
        if (ContextTag.IMPORTANT_CONVERSATION in contextTags) s += 0.22f
        if (ContextTag.UNFINISHED_EVENT in contextTags) s += 0.18f
        if (ContextTag.SHARED_EXPERIENCE in contextTags) s += 0.18f
        if (ContextTag.LOCATION in contextTags) s += 0.10f

        if (emotionalTags.isNotEmpty()) {
            s += min(0.24f, emotionalTags.size * 0.12f)
        }

        if (type == MemoryType2.PROSPECTIVE || type == MemoryType2.RELATIONAL || type == MemoryType2.IDENTITY) {
            s += 0.10f
        }
        if (hasCausalCue) s += 0.08f

        when (reliability) {
            MemoryReliability.CONFIRMED -> s += 0.05f
            MemoryReliability.EXPLICIT -> Unit
            MemoryReliability.INFERRED -> s -= 0.08f
            MemoryReliability.UNCERTAIN -> s -= 0.12f
            MemoryReliability.CONTRADICTED -> Unit
        }

        // If no meaningful tag, no emotion, and short — treat as zero long-term value
        if (contextTags.isEmpty() && emotionalTags.isEmpty() && !hasCausalCue && content.length < 70) {
            return 0f
        }

        return s.coerceIn(0f, 1.0f)
    }

    /**
     * Converts legacy 0..2 importance values cleanly into normalized 0..1 scale.
     */
    fun normalizeLegacyImportance(raw: Float): Float =
        if (raw > 1.0f) (raw / 2.0f).coerceIn(0.1f, 1.0f) else raw.coerceIn(0f, 1.0f)
}

// =============================================================================
// 5. MEMORY EXTRACTOR (strict filter — NEVER stores every message)
// =============================================================================
object MemoryExtractor {

    const val MIN_SAVE_SCORE = 0.36f

    private val highSignalRegex = Regex(
        "(меня зовут|зови меня|мой |моя |моё |мое |я люблю|мне нравится|я ненавижу|я боюсь|обещаю|обещал|клянусь|секрет|тайн|никому не|подарил|подарила|договорились|встретимся|признаюсь|признался|поссорились|помирились|прости|извини|кафе|переехал|работаю|учусь|мечтаю|аллергия|болезнь|умер|погиб|день рождения|впервые|расстались|влюбил|ненавижу|планирую|собираюсь|привык)",
        RegexOption.IGNORE_CASE
    )

    fun extractFromTurn(
        context: AnalyzedTurnContext,
        sourceEntryId: Long?,
        botEmotionShifted: Boolean = false
    ): List<ExtractedMemoryCandidate> {
        if (context.isTrivialSmallTalk && !botEmotionShifted) return emptyList()

        val results = mutableListOf<ExtractedMemoryCandidate>()
        val uText = context.userMessage

        // Analyze user message for durable facts, events, promises, secrets, preferences
        if (uText.length >= 12 && !context.isTrivialSmallTalk) {
            val ctxTags = ContextTagger.extractContextTags(uText)
            val emoTags = ContextTagger.extractEmotionTags(uText, isCharacterSpeaker = false)
            val hasSignal = highSignalRegex.containsMatchIn(uText) || ctxTags.isNotEmpty() || emoTags.isNotEmpty()

            if (hasSignal) {
                val (type, category) = MemoryClassifier.classify(uText, ctxTags, emoTags)
                val score = MemoryScorer.score(
                    content = uText,
                    type = type,
                    contextTags = ctxTags,
                    emotionalTags = emoTags,
                    reliability = MemoryReliability.EXPLICIT,
                    isTrivial = false,
                    hasCausalCue = context.hasCausalOrPlotCue
                )
                if (score >= MIN_SAVE_SCORE) {
                    val isPermanent = score >= 0.72f ||
                        ContextTag.PERSONAL_INFORMATION in ctxTags ||
                        ContextTag.SECRET in ctxTags ||
                        ContextTag.FIRST_MEETING in ctxTags ||
                        ContextTag.PROMISE in ctxTags ||
                        type == MemoryType2.IDENTITY
                    results += ExtractedMemoryCandidate(
                        content = "${context.userName}: ${uText.take(240)}",
                        memoryType = type,
                        category = category,
                        contextTags = ctxTags,
                        emotionalTags = emoTags,
                        reliability = MemoryReliability.EXPLICIT,
                        perspective = MemoryPerspective(perspective = "user_told", sourceType = "user_message"),
                        participants = context.participants,
                        importance = score,
                        isPermanent = isPermanent,
                        sourceEntryId = sourceEntryId,
                        eventDate = context.timestamp
                    )
                }
            }
        }

        // Analyze bot response ONLY for explicit shared events, promises, or significant character experiences
        val bText = context.botResponse
        if (bText.length >= 24) {
            val bTags = ContextTagger.extractContextTags(bText).filterTo(mutableSetOf()) {
                it in setOf(
                    ContextTag.PROMISE,
                    ContextTag.SECRET,
                    ContextTag.CONFLICT,
                    ContextTag.RECONCILIATION,
                    ContextTag.RELATIONSHIP_CHANGE,
                    ContextTag.FIRST_MEETING,
                    ContextTag.UNFINISHED_EVENT
                )
            }
            if (bTags.isNotEmpty()) {
                val bEmo = ContextTagger.extractEmotionTags(bText, isCharacterSpeaker = true)
                val (type, category) = MemoryClassifier.classify(bText, bTags, bEmo)
                val snippet = extractMostRelevantSentence(bText, bTags)
                val score = MemoryScorer.score(
                    content = snippet,
                    type = type,
                    contextTags = bTags,
                    emotionalTags = bEmo,
                    reliability = MemoryReliability.EXPLICIT,
                    isTrivial = false,
                    hasCausalCue = context.hasCausalOrPlotCue
                )
                if (score >= 0.48f) {
                    results += ExtractedMemoryCandidate(
                        content = "${context.characterName}: ${snippet.take(220)}",
                        memoryType = type,
                        category = category,
                        contextTags = bTags,
                        emotionalTags = bEmo,
                        reliability = MemoryReliability.EXPLICIT,
                        perspective = MemoryPerspective(perspective = "character", sourceType = "character_experience"),
                        participants = context.participants,
                        importance = score,
                        isPermanent = ContextTag.PROMISE in bTags || ContextTag.SECRET in bTags || ContextTag.FIRST_MEETING in bTags,
                        sourceEntryId = sourceEntryId,
                        eventDate = context.timestamp
                    )
                }
            }
        }

        return results
    }

    private fun extractMostRelevantSentence(text: String, targetTags: Set<ContextTag>): String {
        val sentences = text.split(Regex("(?<=[.!?…])\\s+")).map { it.trim() }.filter { it.length >= 10 }
        if (sentences.isEmpty()) return text.take(200)
        return sentences.maxByOrNull { s ->
            val st = ContextTagger.extractContextTags(s)
            st.count { it in targetTags } * 10 + (if (s.length in 20..180) 2 else 0)
        } ?: sentences.first()
    }
}

// =============================================================================
// 6. MEMORY CONSOLIDATOR (dedup + merge + contradiction preservation)
// =============================================================================
object MemoryConsolidator {

    private val contradictionPairs = listOf(
        listOf("люблю", "обожаю", "нравится") to listOf("ненавижу", "не люблю", "не нравится", "терпеть не могу"),
        listOf("живу в") to listOf("переехал в", "переехала в", "больше не живу в", "теперь живу в"),
        listOf("работаю") to listOf("уволился", "уволилась", "больше не работаю", "теперь работаю"),
        listOf("доверяю") to listOf("не доверяю", "предал", "предала"),
        listOf("есть кот", "есть кошка", "есть собака") to listOf("нет кота", "нет собаки", "умер кот", "умерла собака"),
        listOf("мы друзья", "вместе") to listOf("расстались", "враги", "больше не вместе")
    )

    fun decide(
        candidate: ExtractedMemoryCandidate,
        existingMemories: List<MemoryEntity>,
        characterId: Long
    ): ConsolidationDecision {
        if (candidate.importance < MemoryExtractor.MIN_SAVE_SCORE) {
            return ConsolidationDecision(ConsolidationDecision.Action.SKIP_LOW_VALUE)
        }

        // Strict perspective isolation: only consolidate against memories known by this character
        val scoped = existingMemories.filter { it.characterId == null || it.characterId == characterId }
        val candLow = candidate.content.lowercase()

        // 1. Check for contradiction BEFORE deduplication so conflicting facts are never silently overwritten
        val contradictory = scoped.firstOrNull { old ->
            hasContradiction(old.content.lowercase(), candLow)
        }
        if (contradictory != null) {
            val note = "Противоречие: ранее «${contradictory.content.take(120)}», теперь «${candidate.content.take(120)}»"
            return ConsolidationDecision(
                action = ConsolidationDecision.Action.MARK_CONTRADICTION,
                existingToUpdate = contradictory,
                candidateToInsert = candidate.copy(reliability = MemoryReliability.CONTRADICTED),
                contradictionNote = note
            )
        }

        // 2. Check for semantic duplicate / merge target
        val bestMatch = scoped
            .map { old -> old to TextSimilarity.similarity(old.content, candidate.content) }
            .maxByOrNull { it.second }

        if (bestMatch != null && bestMatch.second >= 0.78f) {
            return ConsolidationDecision(
                action = ConsolidationDecision.Action.MERGE_EXISTING,
                existingToUpdate = bestMatch.first,
                candidateToInsert = candidate
            )
        }

        return ConsolidationDecision(
            action = ConsolidationDecision.Action.INSERT_NEW,
            candidateToInsert = candidate
        )
    }

    fun hasContradiction(oldLow: String, newLow: String): Boolean {
        for ((posSet, negSet) in contradictionPairs) {
            val oldPos = posSet.any { oldLow.contains(it) }
            val oldNeg = negSet.any { oldLow.contains(it) }
            val newPos = posSet.any { newLow.contains(it) }
            val newNeg = negSet.any { newLow.contains(it) }

            if ((oldPos && !oldNeg && newNeg) || (oldNeg && newPos && !newNeg)) {
                val oldTokens = TextSimilarity.stems(oldLow)
                val newTokens = TextSimilarity.stems(newLow)
                // Require at least one shared subject/object stem or relocation/job verb pair
                val sharedSubject = oldTokens.any { it in newTokens } ||
                    (oldLow.contains("живу") && newLow.contains("переехал")) ||
                    (oldLow.contains("работаю") && newLow.contains("уволил"))
                if (sharedSubject) return true
            }
        }
        return false
    }

    fun mergeCsv(existing: String, extra: Collection<String>): String =
        (existing.split(',').map { it.trim() }.filter { it.isNotEmpty() } + extra.map { it.trim() }.filter { it.isNotEmpty() })
            .distinct()
            .joinToString(",")
}

// =============================================================================
// 7. MEMORY DECAY MANAGER
// =============================================================================
object MemoryDecayManager {

    /**
     * Computes effective freshness/relevance decay score (0.25 .. 1.0).
     * Permanent memories, pinned facts, critical events, unfinished promises,
     * and significant relationships NEVER decay below 0.90.
     */
    fun computeDecay(memory: MemoryEntity, nowMs: Long = System.currentTimeMillis()): Float {
        val normImp = MemoryScorer.normalizeLegacyImportance(memory.importance)
        val tags = memory.contextTagsCsv.split(',').map { it.trim() }.toSet()
        val type = MemoryType2.fromRaw(memory.memoryType)
        val protected = memory.isPinned ||
            memory.isPermanent ||
            normImp >= 0.72f ||
            ContextTag.PROMISE.id in tags ||
            ContextTag.UNFINISHED_EVENT.id in tags ||
            ContextTag.SECRET.id in tags ||
            ContextTag.FIRST_MEETING.id in tags ||
            type == MemoryType2.IDENTITY ||
            type == MemoryType2.RELATIONAL ||
            type == MemoryType2.PROSPECTIVE

        if (protected) return 1.0f

        val ageDays = ((nowMs - memory.lastAccessed).coerceAtLeast(0L) / 86_400_000.0).toFloat()
        val rate = if (normImp >= 0.50f) 0.01f else 0.04f
        return (1.0f / (1.0f + ageDays * rate)).coerceIn(0.25f, 1.0f)
    }
}

// =============================================================================
// 8. MEMORY RETRIEVER (associative, perspective-isolated, budget-safe)
// =============================================================================
object MemoryRetriever {

    fun isWitnessOfMemory(mem: MemoryEntity, characterId: Long, characterName: String? = null): Boolean {
        if (!mem.isEnabled) return false
        // If memory belongs to another specific character, only that character may access it.
        if (mem.characterId != null && mem.characterId != characterId) return false
        val participants = mem.participantsCsv
            .split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        if (participants.isEmpty()) return true
        val idToken = characterId.toString()
        val nameLow = characterName?.trim()?.lowercase().orEmpty()
        return participants.any { p -> p == idToken || (nameLow.isNotEmpty() && p == nameLow) }
    }

    fun retrieve(
        allMemories: List<MemoryEntity>,
        characterId: Long,
        roomId: Long? = null,
        query: String,
        limit: Int = 8,
        nowMs: Long = System.currentTimeMillis(),
        characterName: String? = null
    ): List<MemoryEntity> {
        // STRICT PERSPECTIVE & WITNESS ISOLATION:
        // Character sees ONLY their own memories, global (characterId == null, roomId == null),
        // or room memories where they were actually a witness (characterId matches/null AND participantsCsv includes them when specified).
        val scoped = allMemories.filter { mem ->
            if (!mem.isEnabled) return@filter false
            if (roomId != null) {
                val belongsToScope = mem.roomId == roomId ||
                    mem.characterId == characterId ||
                    (mem.characterId == null && mem.roomId == null)
                belongsToScope && isWitnessOfMemory(mem, characterId, characterName)
            } else {
                mem.roomId == null && (mem.characterId == null || mem.characterId == characterId)
            }
        }
        if (scoped.isEmpty()) return emptyList()

        val pinned = scoped.filter { it.isPinned }.sortedByDescending {
            MemoryScorer.normalizeLegacyImportance(it.importance)
        }.take(limit)

        val remaining = (limit - pinned.size).coerceAtLeast(0)
        if (remaining == 0) return pinned

        val queryTags = ContextTagger.extractContextTags(query)
        val queryEmotions = ContextTagger.extractEmotionTags(query, isCharacterSpeaker = false)
        val queryClusters = TextSimilarity.detectClusters(query)
        val queryTokens = TextSimilarity.stems(query)

        val dynamic = scoped.filter { !it.isPinned }.map { mem ->
            val sim = TextSimilarity.similarity(query, mem.content)
            val memTags = mem.contextTagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val memEmos = mem.emotionalTagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val memClusters = TextSimilarity.detectClusters(mem.content)
            val memTokens = TextSimilarity.stems(mem.content)

            val tagOverlap = queryTags.count { it.id in memTags }
            val emoOverlap = queryEmotions.count { it.id in memEmos }
            val clusterOverlap = queryClusters.count { it in memClusters }
            val stemOverlap = queryTokens.count { it in memTokens }

            val normImp = MemoryScorer.normalizeLegacyImportance(mem.importance)
            val decay = MemoryDecayManager.computeDecay(mem, nowMs)
            val reliabilityFactor = when (MemoryReliability.fromRaw(mem.reliability)) {
                MemoryReliability.CONFIRMED -> 1.10f
                MemoryReliability.EXPLICIT -> 1.0f
                MemoryReliability.CONTRADICTED -> 1.05f // surface contradictions honestly so character doesn't blindly assert one side
                MemoryReliability.INFERRED -> 0.85f
                MemoryReliability.UNCERTAIN -> 0.72f
            }
            val ownerBoost = if (mem.characterId == characterId) 0.20f else 0.0f
            val promiseBoost = if (ContextTag.PROMISE.id in memTags || ContextTag.UNFINISHED_EVENT.id in memTags) 0.16f else 0f

            val score = (sim * 2.8f +
                clusterOverlap * 0.48f +
                tagOverlap * 0.55f +
                emoOverlap * 0.35f +
                stemOverlap * 0.32f +
                normImp * 0.75f +
                ownerBoost +
                promiseBoost) * decay * reliabilityFactor

            mem to score
        }
            .sortedByDescending { it.second }
            .take(remaining)
            .map { it.first }

        return pinned + dynamic
    }

    fun formatMemoryBlockLine(mem: MemoryEntity): String {
        val type = MemoryType2.fromRaw(mem.memoryType)
        val rel = MemoryReliability.fromRaw(mem.reliability)
        val parts = mutableListOf<String>()
        if (mem.isPinned) parts += "ЗАКРЕПЛЕНО"
        parts += type.id
        if (rel != MemoryReliability.EXPLICIT) parts += rel.id
        val tags = mem.contextTagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3)
        if (tags.isNotEmpty()) parts += tags.joinToString("/")
        val persp = when (mem.perspective) {
            "character" -> "личный опыт"
            "observed" -> "наблюдал"
            "user_told" -> "со слов собеседника"
            else -> ""
        }
        if (persp.isNotEmpty()) parts += persp
        val conflict = mem.contradictionNote?.takeIf { it.isNotBlank() }?.let { " [⚠ $it]" } ?: ""
        return "[${parts.joinToString(" • ")}] ${mem.content}$conflict"
    }
}

// =============================================================================
// 9. MEMORY UPDATER (revision trail codec — pure Kotlin, no org.json)
// =============================================================================
object MemoryUpdater {

    fun appendRevision(existingJson: String, previousContent: String, reason: String, nowMs: Long = System.currentTimeMillis()): String {
        val safePrev = previousContent.replace("|", " ").replace("\n", " ").take(180)
        val safeReason = reason.replace("|", " ").replace("\n", " ").take(60)
        val existing = decodeRevisions(existingJson)
        val updated = (existing + MemoryRevisionRecord(nowMs, safePrev, safeReason)).takeLast(8)
        return updated.joinToString("\n") { "${it.timestamp}|${it.reason}|${it.previousContent}" }
    }

    fun decodeRevisions(raw: String?): List<MemoryRevisionRecord> {
        if (raw.isNullOrBlank() || raw.trim() == "[]") return emptyList()
        return raw.lines().mapNotNull { line ->
            val p1 = line.indexOf('|')
            if (p1 <= 0) return@mapNotNull null
            val p2 = line.indexOf('|', p1 + 1)
            if (p2 <= p1) return@mapNotNull null
            val ts = line.substring(0, p1).toLongOrNull() ?: return@mapNotNull null
            val reason = line.substring(p1 + 1, p2)
            val content = line.substring(p2 + 1)
            MemoryRevisionRecord(ts, content, reason)
        }
    }

    fun withUserEdit(memory: MemoryEntity, newContent: String, nowMs: Long = System.currentTimeMillis()): MemoryEntity {
        val cleaned = newContent.trim()
        val rev = if (cleaned != memory.content.trim()) {
            appendRevision(memory.revisionHistoryJson, memory.content, "Изменено пользователем", nowMs)
        } else {
            memory.revisionHistoryJson
        }
        return memory.copy(
            content = cleaned,
            reliability = MemoryReliability.CONFIRMED.id,
            sourceType = "manual",
            embeddingJson = TextSimilarity.encodeVector(TextSimilarity.embed(cleaned)),
            revisionHistoryJson = rev,
            updatedAt = nowMs
        )
    }

    fun withConsolidationMerge(
        existing: MemoryEntity,
        candidate: ExtractedMemoryCandidate,
        nowMs: Long = System.currentTimeMillis()
    ): MemoryEntity {
        val mergedTags = MemoryConsolidator.mergeCsv(existing.contextTagsCsv, candidate.contextTags.map { it.id })
        val mergedEmos = MemoryConsolidator.mergeCsv(existing.emotionalTagsCsv, candidate.emotionalTags.map { it.id })
        val mergedParticipants = MemoryConsolidator.mergeCsv(existing.participantsCsv, candidate.participants)
        val normOld = MemoryScorer.normalizeLegacyImportance(existing.importance)
        val newImp = max(normOld, candidate.importance).coerceIn(0f, 1.0f)
        val newReliability = if (existing.reliability == MemoryReliability.EXPLICIT.id &&
            candidate.reliability == MemoryReliability.EXPLICIT
        ) {
            MemoryReliability.CONFIRMED.id
        } else {
            existing.reliability
        }
        return existing.copy(
            importance = newImp,
            contextTagsCsv = mergedTags,
            emotionalTagsCsv = mergedEmos,
            participantsCsv = mergedParticipants,
            reliability = newReliability,
            isPermanent = existing.isPermanent || candidate.isPermanent,
            decayScore = 1.0f,
            lastAccessed = nowMs,
            updatedAt = nowMs
        )
    }

    fun withContradiction(
        existing: MemoryEntity,
        note: String,
        relatedId: Long? = null,
        nowMs: Long = System.currentTimeMillis()
    ): MemoryEntity {
        val rel = relatedId?.let { MemoryConsolidator.mergeCsv(existing.relatedMemoryIdsCsv, listOf(it.toString())) }
            ?: existing.relatedMemoryIdsCsv
        return existing.copy(
            reliability = MemoryReliability.CONTRADICTED.id,
            contradictionNote = note.take(260),
            relatedMemoryIdsCsv = rel,
            revisionHistoryJson = appendRevision(existing.revisionHistoryJson, existing.content, "Отмечено противоречие", nowMs),
            updatedAt = nowMs
        )
    }
}
