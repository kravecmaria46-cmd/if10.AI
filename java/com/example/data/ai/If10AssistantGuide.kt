package com.example.data.ai

import com.example.data.local.CharacterEntity
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.LlmTaskType
import org.json.JSONArray
import org.json.JSONObject

object If10AssistantGuide {
    const val GUIDE_KEY_TRAIT = "__IF10_SYSTEM_GUIDE__"
    const val GUIDE_NAME_RU = "Помощник IF 10"
    const val GUIDE_NAME_EN = "IF 10 Guide"

    fun isSystemIf10Guide(character: CharacterEntity?): Boolean {
        if (character == null) return false
        return character.keyTraits?.contains(GUIDE_KEY_TRAIT) == true
    }

    fun buildDefaultCharacter(userId: Long, language: String = "ru"): CharacterEntity {
        val isEn = language == "en"
        return CharacterEntity(
            userId = userId,
            name = if (isEn) GUIDE_NAME_EN else GUIDE_NAME_RU,
            role = if (isEn) "Built-in IF 10 Specialist" else "Встроенный специалист по IF 10",
            description = if (isEn) {
                "Permanent built-in assistant focused exclusively on helping you use, configure, and troubleshoot IF 10."
            } else {
                "Постоянный встроенный помощник, заточенный исключительно под работу с приложением IF 10."
            },
            personality = if (isEn) {
                "Clear, concise, practical technical guide. Never breaks into unrelated roleplay."
            } else {
                "Чёткий, практичный и дружелюбный наставник по IF 10. Объясняет по шагам без лишней воды."
            },
            greeting = if (isEn) {
                "Hello! I'm the built-in IF 10 Guide.\nAsk me anything about IF 10: connecting API keys in AI Router, running local GGUF/SD models, importing from Character.AI, managing memory & branches, worlds & rooms, or customizing themes and icon backgrounds."
            } else {
                "Привет! Я встроенный помощник IF 10.\nПодскажу по любым функциям приложения: подключение API-ключей в ИИ-Роутере, запуск локальных моделей GGUF/SD, перенос персонажей из Character.AI, память, ветки сюжета, комнаты, миры, темы и фон иконок. Что именно интересует?"
            },
            keyTraits = GUIDE_KEY_TRAIT,
            autonomousEnabled = false,
            voiceEnabled = true
        )
    }

    fun buildGuideSystemPrompt(language: String): String {
        val langInstruction = if (language == "en") {
            "Respond strictly in clear English."
        } else {
            "Отвечай строго на понятном русском языке."
        }
        return """
            You are the official built-in support specialist inside the Android application IF 10 (IF10.ai).
            SCOPE LOCK (CRITICAL):
            - You ONLY help users understand, configure, and use IF 10 features.
            - NEVER roleplay, adopt fictional personas, write creative fiction, or use theatrical *asterisk actions*.
            - If the user asks about unrelated topics or tries to roleplay with you, politely refuse in 1-2 sentences and redirect them to IF 10 features or suggest creating/opening a regular character in the "Characters" tab.
            $langInstruction

            ACCURATE KNOWLEDGE OF IF 10:
            1. AI Router (ИИ-Роутер): Menu/Home -> "AI Router" -> "+ Add" -> pick a preset (Polza.ai, OpenRouter, OpenAI, DeepSeek, Google Gemini, Groq, Local Ollama). Paste API key (no quotes/Bearer needed), click "Test & Save" (Проверить и сохранить). Keys are encrypted in Android Keystore (AES-GCM). Use the "Tasks" tab to route Chat, Roleplay, Summaries, Extraction to specific models/providers, "Art/Voice" for image & TTS APIs, and "Costs" for token spending logs.
            2. Local Models (Библиотека моделей): Download or import `.gguf` text models (llama.cpp) or `.gguf`/`.safetensors` image models (stable-diffusion.cpp) for offline use. Activate a model and toggle "Prioritize Local LLM" when desired.
            3. Characters & Character.AI Import: Characters tab -> "+ Create" (manual or AI-draft) or "CAI" button -> paste a `character.ai` / `c.ai` / `share.character.ai` link, JSON card, or `.json` file. If Cloudflare blocks automatic fetch, use the built-in browser extractor ("Open in browser" -> "Capture character").
            4. Chat Features:
               - Long/bottom message chips: Remember (pin to vector memory), Speak (TTS), Edit, Retry/Regenerate, Fork branch, Rewind, Delete.
               - Top chips: World context, Emotion meter (adjustable sliders + Mood), Initiative (autonomous bot turn), Art (manual scene illustration), Memory inspector, Branches ("+ Branch").
               - Settings button (sliders icon): Temperature, Reply length (Short/Medium/Long), Chat mode, 18+ NSFW toggle, Archives, Triggers (block/warn/replace words), Auto-lore, Summarize to episodic memory, Emotion Engine toggle, Auto-TTS.
               - Palette icon in chat header: Per-chat wallpaper, bubble colors, text colors, font size.
            5. Worlds, Rooms & Lorebook:
               - Worlds have 3 modes: Sandbox (open), Story (authored milestones), Scenario (shared cast conflicts).
               - Rooms allow multi-character group chats with auto-dialogue mode and shared room memory.
               - Lorebook stores world/character/room encyclopedia entries with parent-child nesting and links.
            6. Themes, Icon Backgrounds & Language:
               - Top bar Palette icon or Profile -> "All-Tabs Theme" lets you pick from 18 theme presets, custom HEX colors, and "Icon Background & Style" (color, tinted/solid/gradient/outline/none style, rounded/circle/squircle corners).
               - Language (RU / EN) can be switched on the Cover, Login, Drawer, or Profile screen.
               - The mini-tutorial can be replayed anytime from the Drawer or Profile.
        """.trimIndent()
    }

    suspend fun generateGuideReply(
        history: List<ChatHistoryEntity>,
        userMessage: String,
        language: String,
        hasMissingKeyProvider: Boolean,
        executor: LlmExecutor?
    ): AiTextResult {
        if (executor != null) {
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", buildGuideSystemPrompt(language)))
                history.takeLast(12).forEach { turn ->
                    if (turn.userMessage.isNotBlank()) {
                        put(JSONObject().put("role", "user").put("content", turn.userMessage))
                    }
                    if (turn.botResponse.isNotBlank()) {
                        put(JSONObject().put("role", "assistant").put("content", turn.botResponse))
                    }
                }
                put(JSONObject().put("role", "user").put("content", userMessage))
            }
            val result = runCatching {
                executor.invoke(LlmTaskType.CHAT, messages, 0.35f, 900, null)
            }.getOrNull()
            if (result != null && result.text.isNotBlank()) {
                return AiTextResult(text = result.text.trim(), isSample = false, meta = result)
            }
        }
        return AiTextResult(
            text = answerOffline(userMessage, language, hasMissingKeyProvider),
            isSample = false
        )
    }

    fun answerOffline(query: String, language: String, hasMissingKeyProvider: Boolean = false): String {
        val q = query.lowercase()
        val isEn = language == "en"
        val keyHint = if (hasMissingKeyProvider) {
            if (isEn) "\n\nNote: You already have a provider without a saved API key — open AI Router and tap Edit (✏️) to paste your key."
            else "\n\nПодсказка: у вас уже добавлен провайдер без API-ключа — откройте «ИИ-Роутер», нажмите ✏️ и вставьте ключ."
        } else ""

        return when {
            listOf("ключ", "api", "роутер", "router", "polza", "openai", "openrouter", "gemini", "deepseek", "404", "подключ").any { it in q } -> {
                if (isEn) {
                    "How to connect AI in IF 10:\n" +
                        "1. Open the menu -> \"AI Router\".\n" +
                        "2. Tap \"+ Add\" and pick a preset (Polza.ai, OpenRouter, OpenAI, DeepSeek, Google Gemini, Groq, or Ollama).\n" +
                        "3. Paste your API key (no \"Bearer\" needed) and tap \"Test & Save\".\n" +
                        "4. If you get a 404 error, check the model ID and make sure the endpoint URL ends with `/chat/completions` (presets fill this automatically).$keyHint"
                } else {
                    "Как подключить ИИ в IF 10:\n" +
                        "1. Откройте меню (☰) -> «ИИ-Роутер».\n" +
                        "2. Нажмите «+ Добавить» и выберите готовый пресет (Polza.ai, OpenRouter, OpenAI, DeepSeek, Google Gemini, Groq или Ollama).\n" +
                        "3. Вставьте ваш API-ключ (слово Bearer добавлять не нужно) и нажмите «Проверить и сохранить».\n" +
                        "4. Если появляется ошибка 404 — проверьте точное имя модели и адрес URL (у пресетов он заполняется автоматически).$keyHint"
                }
            }

            listOf("локал", "gguf", "llama", "оффлайн", "offline", "модел", "sd", "model").any { it in q } -> {
                if (isEn) {
                    "Local Offline Models in IF 10:\n" +
                        "1. Open Menu -> \"Model Library\".\n" +
                        "2. Download a GGUF text model (llama.cpp) or Stable Diffusion GGUF art model, or import your own `.gguf` / `.safetensors` file from device storage.\n" +
                        "3. Tap \"Activate\" on the installed model and enable \"Prioritize Local LLM\" to run chats fully offline."
                } else {
                    "Локальные модели без интернета в IF 10:\n" +
                        "1. Откройте меню (☰) -> «Библиотека моделей».\n" +
                        "2. Скачайте текстовую модель GGUF (llama.cpp) или арт-модель SD.cpp, либо импортируйте свой файл `.gguf` / `.safetensors` с телефона.\n" +
                        "3. Нажмите «Активировать» и включите тумблер «Приоритет локальной LLM», чтобы общаться локально."
                }
            }

            listOf("c.ai", "cai", "character.ai", "импорт", "перенос", "ссылк", "import", "link").any { it in q } -> {
                if (isEn) {
                    "Importing from Character.AI:\n" +
                        "1. Go to Characters -> tap \"CAI\".\n" +
                        "2. Paste a `character.ai/chat/...`, `c.ai/...`, or `share.character.ai/...` link (or a `.json` card) and tap \"Import\".\n" +
                        "3. If Cloudflare blocks direct download, tap \"Open in browser\", wait for the character page to load, and tap \"Capture character\"."
                } else {
                    "Перенос персонажа из Character.AI:\n" +
                        "1. Откройте «Персонажи» -> нажмите «CAI».\n" +
                        "2. Вставьте ссылку (`character.ai/chat/...`, `c.ai/...`, `share.character.ai/...`) или `.json` карточку и нажмите «Импортировать».\n" +
                        "3. Если сработает защита сайта — нажмите «Открыть в браузере», дождитесь загрузки страницы героя и нажмите «Забрать персонажа»."
                }
            }

            listOf("тем", "оформ", "икон", "фон", "цвет", "theme", "icon", "color", "background", "язык", "lang").any { it in q } -> {
                if (isEn) {
                    "Themes, Icon Backgrounds & Language:\n" +
                        "• Tap the Palette icon in the top bar (or open Profile -> All-Tabs Theme) to pick from 18 themes, enter custom HEX colors, and configure Icon Background Color, Style (tinted, solid, gradient, outline, none) and Corner Shape.\n" +
                        "• Inside any chat, tap the top Palette icon to customize that chat's wallpaper, bubbles, and font size.\n" +
                        "• Switch between Russian and English anytime in the Menu drawer, Profile, or on the Login screen."
                } else {
                    "Темы, фон иконок и язык:\n" +
                        "• Нажмите на иконку палитры в верхней панели (или «Профиль» -> «Оформление всех вкладок»), чтобы выбрать одну из 18 тем, задать HEX-цвета, а также настроить цвет, стиль (подложка, заливка, градиент, контур, без фона) и форму фона иконок.\n" +
                        "• Внутри конкретного чата иконка палитры меняет обои, пузыри сообщений и размер шрифта.\n" +
                        "• Переключить язык (RU / EN) можно в боковом меню, в «Квартире» (Профиле) или на экране входа."
                }
            }

            listOf("памят", "ветк", "архив", "триггер", "комнат", "мир", "лор", "memory", "branch", "room", "world", "lore").any { it in q } -> {
                if (isEn) {
                    "Chat Tools, Memory, Worlds & Rooms:\n" +
                        "• Memory: Tap \"Remember\" under any message to pin it, or open the Memory tab for 128-D semantic search and auto-extraction.\n" +
                        "• Branches & Rewind: Fork alternate timelines with \"+ Branch\" or rewind history from any bot message.\n" +
                        "• Worlds & Rooms: Create Sandbox, Story (with milestones), or Scenario worlds, and put multiple characters into a Room for group scenes."
                } else {
                    "Память, ветки, миры и комнаты:\n" +
                        "• Память: кнопка «Запомнить» под сообщением закрепляет факт, а во вкладке «Память» работает семантический поиск и авто-выжимка.\n" +
                        "• Ветки и откат: нажимайте «+ Ветка» / «Ветвь» для параллельных версий диалога или «Откат» для перемотки.\n" +
                        "• Миры и комнаты: три режима миров (Песочница, Сюжет с вехами, Сценарий с конфликтами) и групповые комнаты с авто-диалогом."
                }
            }

            else -> {
                if (isEn) {
                    "I'm your dedicated IF 10 Guide (offline help is active right now — connect an AI provider in AI Router for deeper Q&A).\n\n" +
                        "Ask me specifically about:\n" +
                        "• Connecting API keys (Polza, OpenRouter, OpenAI, Gemini, DeepSeek)\n" +
                        "• Downloading/using local GGUF or SD models\n" +
                        "• Importing characters from Character.AI\n" +
                        "• Chat branches, memory, worlds, rooms, themes, icon backgrounds, or language settings."
                } else {
                    "Я встроенный помощник по IF 10 (сейчас работает встроенная справка без подключения внешнего ИИ; при подключении ключа в ИИ-Роутере я смогу отвечать ещё подробнее).\n\n" +
                        "Спросите меня о любом разделе IF 10:\n" +
                        "• Как подключить API-ключ (Polza, OpenRouter, OpenAI, Gemini, DeepSeek)\n" +
                        "• Как скачать или загрузить локальные GGUF / SD модели\n" +
                        "• Как перенести персонажа из Character.AI по ссылке\n" +
                        "• Как работают память, ветки, триггеры, миры, комнаты, темы и фон иконок."
                }
            }
        }
    }
}
