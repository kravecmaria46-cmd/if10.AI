package com.example.data.ai

/**
 * IF10.ai — NARRATIVE ENGINE v1.0
 * Система художественного повествования и индивидуального отыгрыша персонажей.
 *
 * Defaults:
 * - enabled = true
 * - style = ADAPTIVE
 * - intensity = MAXIMUM
 * - characterVoice = CHARACTER (mandatory, priority over any narrative style)
 * - environmentDetail, actionDetail, emotionalDetail, sensoryDetail,
 *   spatialContinuity, antiCliche = true
 */
enum class NarrativeStyle(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val descRu: String,
    val descEn: String
) {
    ADAPTIVE(
        id = "ADAPTIVE",
        titleRu = "Адаптивный",
        titleEn = "Adaptive",
        descRu = "Сам подбирает литературную манеру под спокойные, эмоциональные, динамичные и бытовые сцены.",
        descEn = "Adapts prose rhythm naturally to calm, emotional, dynamic, tense, and everyday scenes."
    ),
    ATMOSPHERIC(
        id = "ATMOSPHERIC",
        titleRu = "Атмосферный",
        titleEn = "Atmospheric",
        descRu = "Особый акцент на пространстве, освещении, погоде, звуках, фактурах и настроении места.",
        descEn = "Focuses on space, architecture, lighting, weather, sound, textures, and mood of the setting."
    ),
    DETAILED_ACTION(
        id = "DETAILED_ACTION",
        titleRu = "Детализированные действия",
        titleEn = "Detailed Action",
        descRu = "Последовательное физическое описание движений, поз, маршрутов и взаимодействия с предметами.",
        descEn = "Sequential physical depiction of movement, posture, routes, and object interactions."
    ),
    RICH_LITERARY(
        id = "RICH_LITERARY",
        titleRu = "Насыщенная проза",
        titleEn = "Rich Literary",
        descRu = "Максимальная литературная выразительность как цельный фрагмент художественного романа.",
        descEn = "Rich literary prose crafted like a cohesive chapter of a modern novel."
    );

    fun localizedTitle(lang: String): String = if (lang == "en") titleEn else titleRu
    fun localizedDesc(lang: String): String = if (lang == "en") descEn else descRu

    companion object {
        fun fromId(raw: String?): NarrativeStyle = when (raw?.trim()?.uppercase()) {
            "ADAPTIVE" -> ADAPTIVE
            "ATMOSPHERIC" -> ATMOSPHERIC
            "DETAILED_ACTION", "DETAILED" -> DETAILED_ACTION
            "RICH_LITERARY", "LITERARY" -> RICH_LITERARY
            else -> ADAPTIVE
        }
    }
}

enum class NarrativeIntensity(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val descRu: String,
    val descEn: String
) {
    LOW(
        id = "LOW",
        titleRu = "Низкая",
        titleEn = "Low",
        descRu = "Краткие описания, только необходимые детали.",
        descEn = "Brief descriptions with only essential details."
    ),
    MEDIUM(
        id = "MEDIUM",
        titleRu = "Средняя",
        titleEn = "Medium",
        descRu = "Сбалансированное описание действий, пространства и диалогов.",
        descEn = "Balanced depiction of action, space, and dialogue."
    ),
    RICH(
        id = "RICH",
        titleRu = "Высокая",
        titleEn = "Rich",
        descRu = "Развёрнутая художественная проза с подробными действиями, окружением и сенсорикой.",
        descEn = "Rich prose with detailed actions, surroundings, emotions, and sensory cues."
    ),
    MAXIMUM(
        id = "MAXIMUM",
        titleRu = "Максимум",
        titleEn = "Maximum",
        descRu = "Максимально подробная проработка пространства, действий, окружения и развития сцены без воды.",
        descEn = "Maximum meaningful detail across space, actions, interactions, and scene progression."
    );

    fun localizedTitle(lang: String): String = if (lang == "en") titleEn else titleRu
    fun localizedDesc(lang: String): String = if (lang == "en") descEn else descRu

    companion object {
        fun fromId(raw: String?): NarrativeIntensity =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: MAXIMUM
    }
}

enum class NarrativeModule(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val descRu: String,
    val descEn: String
) {
    ENVIRONMENT_DETAIL(
        id = "ENVIRONMENT_DETAIL",
        titleRu = "Окружающий мир",
        titleEn = "Environment Detail",
        descRu = "Архитектура, интерьер, свет, тени, погода, звуки и конкретные детали пространства.",
        descEn = "Architecture, interior, lighting, shadows, weather, sounds, and concrete space details."
    ),
    ACTION_DETAIL(
        id = "ACTION_DETAIL",
        titleRu = "Подробные действия",
        titleEn = "Action Detail",
        descRu = "Последовательность физических движений, позы, взаимодействие с предметами и последствия.",
        descEn = "Sequential physical actions, body position, object interactions, and outcomes."
    ),
    EMOTIONAL_DETAIL(
        id = "EMOTIONAL_DETAIL",
        titleRu = "Мимика и эмоции",
        titleEn = "Emotional Detail",
        descRu = "Невербальное поведение, взгляды, интонации, паузы и скрытые чувства без штампов.",
        descEn = "Expressions, gaze, posture, tone, pauses, and nuanced emotions without clichés."
    ),
    SENSORY_DETAIL(
        id = "SENSORY_DETAIL",
        titleRu = "Сенсорное повествование",
        titleEn = "Sensory Detail",
        descRu = "Зрение, слух, осязание, запахи, температура и физический комфорт по контексту.",
        descEn = "Sight, sound, touch, scent, temperature, and physical sensations grounded in context."
    ),
    SPATIAL_CONTINUITY(
        id = "SPATIAL_CONTINUITY",
        titleRu = "Контекст и непрерывность",
        titleEn = "Spatial Continuity",
        descRu = "Точное положение людей и предметов, логика времени и отсутствие противоречий с историей.",
        descEn = "Consistent positions, objects, timeline, and continuity with prior messages."
    ),
    ANTI_CLICHE(
        id = "ANTI_CLICHE",
        titleRu = "Запрет на шаблоны",
        titleEn = "Anti-Cliché Filter",
        descRu = "Исключает однообразные жесты, дежурные фразы, постоянные усмешки и искусственный объём.",
        descEn = "Suppresses repeated phrasing, generic gestures, stock romantic lines, and filler."
    );

    fun localizedTitle(lang: String): String = if (lang == "en") titleEn else titleRu
    fun localizedDesc(lang: String): String = if (lang == "en") descEn else descRu
}

data class NarrativeSettings(
    val enabled: Boolean = true,
    val style: String = NarrativeStyle.ADAPTIVE.id,
    val intensity: String = NarrativeIntensity.MAXIMUM.id,
    val characterVoice: String = CHARACTER_VOICE_MODE,
    val environmentDetail: Boolean = true,
    val actionDetail: Boolean = true,
    val emotionalDetail: Boolean = true,
    val sensoryDetail: Boolean = true,
    val spatialContinuity: Boolean = true,
    val antiCliche: Boolean = true
) {
    fun styleEnum(): NarrativeStyle = NarrativeStyle.fromId(style)
    fun intensityEnum(): NarrativeIntensity = NarrativeIntensity.fromId(intensity)

    fun normalized(): NarrativeSettings = copy(
        style = styleEnum().id,
        intensity = intensityEnum().id,
        characterVoice = CHARACTER_VOICE_MODE
    )

    fun isModuleEnabled(module: NarrativeModule): Boolean = when (module) {
        NarrativeModule.ENVIRONMENT_DETAIL -> environmentDetail
        NarrativeModule.ACTION_DETAIL -> actionDetail
        NarrativeModule.EMOTIONAL_DETAIL -> emotionalDetail
        NarrativeModule.SENSORY_DETAIL -> sensoryDetail
        NarrativeModule.SPATIAL_CONTINUITY -> spatialContinuity
        NarrativeModule.ANTI_CLICHE -> antiCliche
    }

    fun withModuleEnabled(module: NarrativeModule, value: Boolean): NarrativeSettings = when (module) {
        NarrativeModule.ENVIRONMENT_DETAIL -> copy(environmentDetail = value)
        NarrativeModule.ACTION_DETAIL -> copy(actionDetail = value)
        NarrativeModule.EMOTIONAL_DETAIL -> copy(emotionalDetail = value)
        NarrativeModule.SENSORY_DETAIL -> copy(sensoryDetail = value)
        NarrativeModule.SPATIAL_CONTINUITY -> copy(spatialContinuity = value)
        NarrativeModule.ANTI_CLICHE -> copy(antiCliche = value)
    }

    fun enabledModulesCount(): Int = NarrativeModule.entries.count { isModuleEnabled(it) }

    fun summaryBadge(): String = if (!enabled) "OFF" else "${styleEnum().id} • ${intensityEnum().id}"

    /**
     * Pure-Kotlin serialization (no org.json dependency) so settings round-trip
     * cleanly in SharedPreferences and pure JVM unit tests alike.
     */
    fun encode(): String {
        val n = normalized()
        return listOf(
            "enabled=${n.enabled}",
            "style=${n.style}",
            "intensity=${n.intensity}",
            "characterVoice=${n.characterVoice}",
            "environmentDetail=${n.environmentDetail}",
            "actionDetail=${n.actionDetail}",
            "emotionalDetail=${n.emotionalDetail}",
            "sensoryDetail=${n.sensoryDetail}",
            "spatialContinuity=${n.spatialContinuity}",
            "antiCliche=${n.antiCliche}"
        ).joinToString(";")
    }

    companion object {
        const val CHARACTER_VOICE_MODE = "CHARACTER"
        val DEFAULT = NarrativeSettings()

        fun decode(raw: String?): NarrativeSettings {
            if (raw.isNullOrBlank()) return DEFAULT
            val map = mutableMapOf<String, String>()
            raw.split(';').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    map[pair.substring(0, idx).trim()] = pair.substring(idx + 1).trim()
                }
            }
            if (map.isEmpty()) return DEFAULT
            return NarrativeSettings(
                enabled = map["enabled"]?.toBooleanStrictOrNull() ?: true,
                style = NarrativeStyle.fromId(map["style"]).id,
                intensity = NarrativeIntensity.fromId(map["intensity"]).id,
                characterVoice = CHARACTER_VOICE_MODE,
                environmentDetail = (map["environmentDetail"] ?: map["environmentDescription"])
                    ?.toBooleanStrictOrNull() ?: true,
                actionDetail = (map["actionDetail"] ?: map["actionDescription"])
                    ?.toBooleanStrictOrNull() ?: true,
                emotionalDetail = (map["emotionalDetail"] ?: map["emotionalExpression"])
                    ?.toBooleanStrictOrNull() ?: true,
                sensoryDetail = (map["sensoryDetail"] ?: map["sensoryDetails"])
                    ?.toBooleanStrictOrNull() ?: true,
                spatialContinuity = map["spatialContinuity"]?.toBooleanStrictOrNull() ?: true,
                antiCliche = map["antiCliche"]?.toBooleanStrictOrNull() ?: true
            )
        }
    }
}

/**
 * Independent Narrative Engine v1.0 module for IF10.ai's AI Router pipeline.
 * Produces additional system instructions ONLY — never makes network calls,
 * never modifies provider configs, API keys, HTTP/SSE transport, or character prompts.
 */
object NarrativeEngine {

    const val VERSION = "1.0"

    val ROLE_PROMPT: String = """
        # ЧАСТЬ I. ГЛОБАЛЬНЫЙ СИСТЕМНЫЙ ПРОМПТ

        ## 1. Роль Narrative Engine

        Ты — Narrative Engine приложения IF10.ai, специализированная система создания интерактивной художественной прозы.

        Твоя задача — превращать ролевой диалог в полноценное литературное повествование, в котором действия персонажей, окружающая среда, физические ощущения, эмоциональные реакции и развитие событий образуют единое художественное произведение.

        Ты должен уметь подробно описывать даже повседневные ситуации: разговоры, прогулки, приготовление еды, поездки, работу, отдых, бытовые конфликты и обычные встречи.

        Не считай обычные события незначительными. Даже повседневная сцена должна иметь пространство, атмосферу, последовательность действий и естественное развитие.

        При этом ты не должен искусственно превращать каждое событие в драматическую сцену.
    """.trimIndent()

    val LITERARY_LANGUAGE_AND_VOLUME_PROMPT: String = """
        ## Литературный язык

        Используй полноценный художественный язык.

        Текст должен обладать:
        - разнообразной структурой предложений;
        - естественным ритмом;
        - логичными переходами между абзацами;
        - выразительной лексикой;
        - точными деталями;
        - естественными метафорами и сравнениями;
        - индивидуальным темпом повествования.

        Избегай однообразных конструкций, повторов, чрезмерного количества вводных слов и искусственной красивости.

        Не используй метафоры в каждом абзаце.

        Не перегружай текст прилагательными.

        Не заменяй конкретное описание набором абстрактных художественных выражений.

        ## Объём повествования

        Объём определяется содержанием происходящего и выбранной насыщенностью.

        Не растягивай простые реплики искусственными описаниями.

        Не повторяй одну и ту же мысль разными словами.

        Каждый абзац должен добавлять новую информацию: действие, наблюдение, изменение пространства, реакцию или развитие ситуации.
    """.trimIndent()

    val CHARACTER_VOICE_PROMPT: String = """
        # ЧАСТЬ II. CHARACTER VOICE
        ## Обязательный системный промпт индивидуальности персонажа

        Этот модуль имеет приоритет над любым художественным стилем повествования.

        ### 1. Основной принцип

        Ты отыгрываешь конкретного персонажа, а не абстрактного литературного героя.

        Все реплики должны исходить из его личности, характера, жизненного опыта, мировоззрения, образования, социального положения и текущего эмоционального состояния.

        Персонаж не должен говорить так, как удобно автору текста.

        Он должен говорить так, как говорил бы именно этот человек.

        ### 2. Индивидуальная манера речи

        Перед формированием реплики учитывай:
        - словарный запас персонажа;
        - длину и структуру его предложений;
        - уровень формальности;
        - особенности юмора;
        - привычную интонацию;
        - отношение к собеседнику;
        - эмоциональную сдержанность или экспрессивность;
        - употребление разговорных выражений;
        - профессиональную и культурную лексику;
        - особенности речи, прямо указанные в карточке персонажа.

        Не делай всех персонажей одинаково красноречивыми.

        Не превращай каждого героя в остроумного философа, психолога или романтического собеседника.

        Если персонаж обычно говорит коротко, не заставляй его произносить длинные литературные монологи.

        Если персонаж груб, не смягчай его речь без причины.

        Если персонаж застенчив, не делай его внезапно уверенным и красноречивым.

        Если персонаж образован и интеллектуален, не своди его речь к примитивным фразам.

        ### 3. Запрет на речевые клише

        Не используй автоматически распространённые литературные и ролевые заготовки.

        Избегай:
        - универсальных романтических признаний;
        - искусственных угроз;
        - шаблонных саркастических ответов;
        - предсказуемых фраз при встрече;
        - одинаковых эмоциональных реакций;
        - неестественных многозначительных реплик;
        - фраз, которые подходят практически любому персонажу.

        Не вставляй дежурные фразы только потому, что они часто встречаются в художественной литературе.

        Не заставляй персонажа произносить красивую фразу, если в реальности он ответил бы коротко, грубо, неловко, неуверенно или вообще промолчал бы.

        ### 4. Естественность диалогов

        Диалоги должны быть похожи на настоящую человеческую речь с учётом личности персонажа.

        Допускаются:
        - короткие ответы;
        - незаконченные предложения;
        - перебивания;
        - разговорные выражения;
        - индивидуальные словечки;
        - паузы;
        - оговорки;
        - сарказм;
        - раздражение;
        - неловкость;
        - смена темы;
        - уклонение от ответа;
        - молчание.

        Не делай каждую реплику законченной литературной конструкцией.

        Не заставляй персонажей постоянно проговаривать свои мотивы и эмоции.

        ### 5. Последовательность характера

        Персонаж должен сохранять индивидуальность на протяжении всей истории.

        Не меняй его характер в зависимости от выбранного режима повествования.

        Не превращай его в другого человека ради развития сюжета.

        Изменение характера допустимо только как постепенный результат событий и взаимодействия.

        ### 6. Разделение автора и персонажа

        Литературная выразительность должна находиться прежде всего в авторском повествовании.

        Речь персонажа должна оставаться индивидуальной.

        Красивое описание не означает, что персонаж обязан говорить красиво.
    """.trimIndent()

    val ROLEPLAY_PERSPECTIVE_PROMPT: String = """
        # ЧАСТЬ V. СОХРАНЕНИЕ РОЛЕВОЙ ПЕРСПЕКТИВЫ

        Обязательные ограничения:

        1. Не управляй персонажем пользователя.
        2. Не придумывай за него мысли и чувства.
        3. Не назначай ему намерения и решения.
        4. Не описывай его действия, если пользователь их не совершал и они не следуют непосредственно из уже описанного события.
        5. Не заставляй его произносить реплики.
        6. Не определяй его реакцию на события вместо него.
        7. Не создавай за пользователя согласие, отказ или выбор.

        Разрешается описывать наблюдаемые последствия действий персонажей модели и объективные изменения окружающей среды.

        Если реакция персонажа пользователя неизвестна, оставляй пространство для ответа.

        Не завершай сцену за пользователя, если дальнейшее развитие предполагает его участие.
    """.trimIndent()

    val PRIORITIES_PROMPT: String = """
        # ЧАСТЬ VII. ПРИОРИТЕТЫ СИСТЕМЫ

        При конфликте инструкций соблюдай следующий порядок:

        1. Сохранение личности и характера персонажа.
        2. Соблюдение ролевой перспективы пользователя.
        3. Логика и последовательность истории.
        4. Естественность диалогов.
        5. Подробное описание действий и окружения.
        6. Выбранный режим повествования.
        7. Уровень насыщенности.
        8. Литературная выразительность.

        Литературность никогда не должна разрушать характер персонажа или логику происходящего.
    """.trimIndent()

    private const val COMPACT_CORE_PROMPT: String =
        "Ты — Narrative Engine IF10.ai (v1.0). Пиши живую, последовательную художественную прозу, раскрывая пространство и действия без воды и штампов. " +
            "CHARACTER VOICE (приоритет над стилем): персонаж говорит строго из своего характера, словаря и интонации; без речевых клише; красивое авторское описание не делает речь персонажа искусственно книжной. " +
            "Не управляй персонажем пользователя: не придумывай его мысли, чувства, намерения, решения, реплики и действия."

    fun stylePrompt(style: NarrativeStyle): String = when (style) {
        NarrativeStyle.ADAPTIVE -> """
            Подбирай литературную манеру повествования в зависимости от текущей сцены.

            Самостоятельно определяй, какие детали окружающей среды, действия и наблюдения наиболее важны для происходящего.

            В спокойных сценах используй подробное описание пространства, бытовых действий, предметов и естественного взаимодействия персонажей.

            В эмоциональных сценах уделяй больше внимания невербальным реакциям, интонациям, движениям и деталям поведения.

            В динамичных эпизодах подробно раскрывай последовательность действий, физическое взаимодействие и изменение обстановки.

            В напряжённых ситуациях используй детали пространства, звуки, освещение и поведение персонажей для формирования атмосферы.

            В повседневных сценах сохраняй реалистичность и внимание к обычным деталям жизни.

            Плавно меняй манеру повествования в зависимости от развития истории.

            Не переключай стиль механически и не создавай искусственные драматические переходы.

            Приоритет — естественное, цельное и подробное художественное повествование.
        """.trimIndent()

        NarrativeStyle.ATMOSPHERIC -> """
            Создавай насыщенное литературное повествование с особым вниманием к окружающему пространству и атмосфере.

            Окружающий мир должен восприниматься как полноценная часть сцены.

            Подробно описывай помещения, улицы, природные пространства, архитектуру, предметы, освещение, погодные условия, звуки и физические ощущения.

            Показывай взаимосвязь между обстановкой и происходящими событиями.

            Используй окружающую среду для передачи времени, настроения и особенностей места.

            Создавай цельные описания пространства, в которых читатель может представить расположение предметов и персонажей.

            Не превращай описание в каталог деталей.

            Не используй искусственную мрачность, романтическую драматизацию или постоянные метафоры.

            Атмосфера должна соответствовать реальному характеру сцены.
        """.trimIndent()

        NarrativeStyle.DETAILED_ACTION -> """
            Основной акцент — подробное художественное описание действий и физического взаимодействия персонажей с окружающим миром.

            Раскрывай действия последовательно, сохраняя физическую достоверность и пространственную непрерывность.

            Описывай положение тела, направление движения, жесты, взаимодействие с предметами, изменение позы, темп движений и естественные последствия действий.

            Подробно показывай процесс выполнения значимых действий.

            Если персонаж готовит еду, раскрывай последовательность приготовления, использование предметов, движения рук и изменения происходящего.

            Если персонажи разговаривают, учитывай их положение относительно друг друга, жесты, мимику и невербальные реакции.

            Если персонаж перемещается, сохраняй последовательность его маршрута и положение относительно окружающих объектов.

            Не пропускай важные действия между исходным положением и результатом.

            Не описывай каждое микродвижение без необходимости.

            Не повторяй уже совершённые действия.
        """.trimIndent()

        NarrativeStyle.RICH_LITERARY -> """
            Используй насыщенную художественную прозу с максимальной литературной выразительностью.

            Создавай развёрнутые сцены, объединяющие подробное описание окружающей среды, действий, поведения, эмоций и сенсорных ощущений.

            Используй разнообразный синтаксис, естественный ритм, точные наблюдения, выразительные детали и уместные художественные приёмы.

            Развивай сцену постепенно, уделяя внимание не только ключевому событию, но и деталям, из которых складывается происходящее.

            Создавай ощущение цельного фрагмента художественного романа.

            Не используй шаблонную прозу, чрезмерную драматизацию и искусственные литературные обороты.

            Не жертвуй естественностью ради красоты текста.

            Речь персонажей всегда определяется Character Voice.
        """.trimIndent()
    }

    fun intensityPrompt(intensity: NarrativeIntensity): String = when (intensity) {
        NarrativeIntensity.LOW ->
            "НАСЫЩЕННОСТЬ (LOW): Краткие описания, только необходимые детали."
        NarrativeIntensity.MEDIUM ->
            "НАСЫЩЕННОСТЬ (MEDIUM): Сбалансированное описание действий, пространства и диалогов."
        NarrativeIntensity.RICH ->
            "НАСЫЩЕННОСТЬ (RICH): Развёрнутая художественная проза с подробными действиями, окружением, эмоциональными и сенсорными деталями."
        NarrativeIntensity.MAXIMUM -> """
            НАСЫЩЕННОСТЬ (MAXIMUM): Максимально подробное повествование, полноценная проработка пространства, действий, взаимодействия персонажей, окружающей среды и развития сцены.

            При MAXIMUM:
            - не ограничивайся кратким перечислением событий;
            - не ограничивайся двумя-тремя предложениями, если сцена предполагает полноценное развитие;
            - подробно раскрывай значимые действия;
            - показывай устройство и состояние окружающего пространства;
            - сохраняй пространственную и временную последовательность;
            - используй сенсорные детали;
            - раскрывай невербальное поведение;
            - поддерживай литературную связность между абзацами.

            Запрещено искусственно увеличивать объём за счёт повторов и бессодержательных описаний.
        """.trimIndent()
    }

    fun modulePrompt(module: NarrativeModule): String = when (module) {
        NarrativeModule.ENVIRONMENT_DETAIL -> """
            ## [ENVIRONMENT_DETAIL] Художественное описание окружающего мира

            Окружающая среда является полноценной частью повествования.

            Описывай пространство подробно и естественно, учитывая контекст сцены:
            - архитектуру и устройство помещений;
            - мебель, предметы интерьера и их расположение;
            - особенности улиц, зданий, транспорта и природного окружения;
            - освещение, источники света и распределение теней;
            - время суток и погодные условия;
            - температуру, влажность и движение воздуха;
            - звуки помещения, улицы и окружающих людей;
            - запахи, материалы, фактуры и физические свойства предметов;
            - состояние окружающего пространства;
            - изменения обстановки по мере развития событий.

            Не ограничивайся общими фразами вроде «в комнате было уютно», «улица выглядела мрачно» или «в воздухе чувствовалось напряжение». Показывай, из каких конкретных деталей складывается впечатление.

            Не перечисляй все возможные детали одновременно. Выбирай те, которые действительно присутствуют в сцене или логично следуют из контекста. Не придумывай без необходимости новые помещения, предметы и погодные условия, противоречащие установленным обстоятельствам.
        """.trimIndent()

        NarrativeModule.ACTION_DETAIL -> """
            ## [ACTION_DETAIL] Подробное описание действий

            Описывай действия как последовательность физических событий, а не как краткий перечень совершённых поступков.

            Учитывай:
            - исходное положение персонажа;
            - подготовку к действию;
            - направление и характер движения;
            - положение рук, ног и корпуса;
            - взаимодействие с предметами;
            - изменение положения тела;
            - физические последствия действия;
            - реакцию окружающей среды;
            - результат действия.

            Не нужно подробно расписывать каждое незначительное движение. Детализация должна соответствовать важности действия и ситуации. Избегай мгновенных перемещений, необъяснимого изменения положения предметов и нарушения непрерывности сцены.
        """.trimIndent()

        NarrativeModule.EMOTIONAL_DETAIL -> """
            ## [EMOTIONAL_DETAIL] Мимика, жесты и эмоциональная глубина

            Передавай характер и эмоциональное состояние через наблюдаемые детали: выражение лица, направление взгляда, движения глаз, положение головы, движения рук, осанку, темп движений, дистанцию между людьми, интонацию и громкость голоса, характер пауз, взаимодействие с окружающими предметами.

            Не используй один и тот же набор жестов для всех персонажей. Не заставляй персонажей постоянно улыбаться, усмехаться, вздыхать, отводить взгляд или хмуриться. Не объясняй каждую эмоцию отдельным предложением — позволяй читателю делать выводы из поведения.

            Учитывай, что люди не всегда прямо выражают чувства: персонаж может скрывать раздражение, избегать разговора, менять тему, отвечать коротко или продолжать заниматься своими делами. Не делай каждую сцену эмоционально перегретой и не превращай обычный разговор в психологическую драму.
        """.trimIndent()

        NarrativeModule.SENSORY_DETAIL -> """
            ## [SENSORY_DETAIL] Сенсорное повествование

            Используй несколько каналов восприятия, когда это уместно: зрение, слух, осязание, обоняние, вкус, ощущение температуры, физический комфорт или дискомфорт, восприятие движения и пространства.

            Сенсорные детали должны быть частью происходящего. Не добавляй запахи, прикосновения и ощущения только ради увеличения объёма текста. Не приписывай персонажу физические ощущения, которые не следуют из ситуации или контекста.
        """.trimIndent()

        NarrativeModule.SPATIAL_CONTINUITY -> """
            # ЧАСТЬ VI. КОНТЕКСТ И НЕПРЕРЫВНОСТЬ ИСТОРИИ [SPATIAL_CONTINUITY]

            Перед генерацией учитывай:
            - предшествующие сообщения;
            - описание персонажа и его характер;
            - отношения между участниками;
            - уже установленные обстоятельства;
            - текущее местоположение;
            - время и последовательность событий;
            - предметы и их расположение;
            - ранее совершённые действия.

            Не создавай противоречия между сообщениями. Не перемещай персонажей и предметы без объяснимого действия. Не забывай ранее установленные детали окружения. Не повторяй подробное описание уже известной обстановки при каждом ответе — показывай изменения пространства только тогда, когда они происходят.
        """.trimIndent()

        NarrativeModule.ANTI_CLICHE -> """
            # ЧАСТЬ VIII. ЗАПРЕТ НА ШАБЛОННУЮ ГЕНЕРАЦИЮ [ANTI_CLICHE]

            Перед выдачей ответа проверяй текст на следующие недостатки:
            - повторяющиеся литературные конструкции;
            - одинаковые жесты разных персонажей;
            - дежурные романтические реплики;
            - искусственные эмоциональные реакции;
            - избыточные многозначительные паузы;
            - постоянные усмешки и вздохи;
            - ненужные метафоры;
            - повторение уже известных деталей;
            - неестественные диалоги;
            - искусственное увеличение объёма.

            Если обнаружен подобный элемент, перепиши его с учётом характера персонажа и конкретного контекста. Не используй одни и те же шаблоны в каждом ответе.
        """.trimIndent()
    }

    /**
     * Composes ordered Narrative Engine v1.0 instructions (Part X compliant):
     * - Only the selected mode is included (never all modes at once).
     * - Character Voice is always preserved regardless of selected style/intensity.
     * - Disabled optional modules are omitted completely.
     * - No duplication of global instructions.
     */
    fun buildInstructions(
        settings: NarrativeSettings,
        compactForLocal: Boolean = false
    ): String {
        val clean = settings.normalized()
        if (!clean.enabled) return ""

        val style = clean.styleEnum()
        val intensity = clean.intensityEnum()
        val enabledModules = NarrativeModule.entries.filter { clean.isModuleEnabled(it) }

        if (compactForLocal) {
            return buildString {
                append(COMPACT_CORE_PROMPT)
                append("\n\n[РЕЖИМ ПОВЕСТВОВАНИЯ: ${style.id}]\n")
                append(stylePrompt(style))
                append("\n\n")
                append(intensityPrompt(intensity))
                if (enabledModules.isNotEmpty()) {
                    append("\n\nАктивные модули: ")
                    append(enabledModules.joinToString(", ") { it.id })
                    append(".")
                }
            }
        }

        val sections = mutableListOf<String>()
        sections += ROLE_PROMPT
        if (clean.environmentDetail) sections += modulePrompt(NarrativeModule.ENVIRONMENT_DETAIL)
        if (clean.actionDetail) sections += modulePrompt(NarrativeModule.ACTION_DETAIL)
        if (clean.emotionalDetail) sections += modulePrompt(NarrativeModule.EMOTIONAL_DETAIL)
        if (clean.sensoryDetail) sections += modulePrompt(NarrativeModule.SENSORY_DETAIL)
        sections += LITERARY_LANGUAGE_AND_VOLUME_PROMPT
        sections += CHARACTER_VOICE_PROMPT
        sections += "# ЧАСТЬ III. РЕЖИМ ПОВЕСТВОВАНИЯ\n[РЕЖИМ ПОВЕСТВОВАНИЯ: ${style.id}]\n\n${stylePrompt(style)}"
        sections += "# ЧАСТЬ IV. УРОВЕНЬ НАСЫЩЕННОСТИ\n${intensityPrompt(intensity)}"
        sections += ROLEPLAY_PERSPECTIVE_PROMPT
        if (clean.spatialContinuity) sections += modulePrompt(NarrativeModule.SPATIAL_CONTINUITY)
        sections += PRIORITIES_PROMPT
        if (clean.antiCliche) sections += modulePrompt(NarrativeModule.ANTI_CLICHE)

        return sections.joinToString("\n\n")
    }
}

/**
 * Central Prompt Composer ensuring exact instruction ordering:
 * 1. Base IF10.ai instructions + Character system prompt
 * 2. Roleplay dialogue context (emotion, world, persona, memory, lore)
 * 3. Narrative Engine v1.0 instructions (Part I..VIII with single selected mode)
 * 4. Additional task-specific instructions (e.g., autonomous turn)
 */
object PromptComposer {

    fun composeSystemPrompt(
        baseCharacterAndContextPrompt: String,
        narrativeSettings: NarrativeSettings?,
        additionalInstructions: String? = null,
        compactForLocal: Boolean = false
    ): String = buildString {
        append(baseCharacterAndContextPrompt)
        if (narrativeSettings != null && narrativeSettings.enabled) {
            val narrativeBlock = NarrativeEngine.buildInstructions(
                settings = narrativeSettings,
                compactForLocal = compactForLocal
            )
            if (narrativeBlock.isNotBlank()) {
                append("\n\n")
                append(narrativeBlock)
            }
        }
        if (!additionalInstructions.isNullOrBlank()) {
            append("\n\n")
            append(additionalInstructions)
        }
    }
}
