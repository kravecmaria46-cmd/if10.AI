package com.example.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

data class ImportedCharacterCard(
    val name: String,
    val role: String,
    val description: String,
    val personality: String,
    val backstory: String,
    val appearance: String,
    val greeting: String,
    val keyTraits: String,
    val avatarUrl: String,
    val faceHairEyes: String = "",
    val bodyBuild: String = "",
    val distinguishingFeatures: String = "",
    val baseOutfit: String = ""
)

data class CaiLinkInfo(
    val normalizedUrl: String,
    val externalId: String,
    val slugHint: String
)

sealed interface CaiLinkFetchOutcome {
    data class Success(val card: ImportedCharacterCard, val resolvedUrl: String) : CaiLinkFetchOutcome
    data class NeedsBrowser(val url: String, val reason: String) : CaiLinkFetchOutcome
    data class Error(val message: String) : CaiLinkFetchOutcome
}

/**
 * Parses and fetches Character.AI / TavernAI / Chub V1 & V2 character cards,
 * Character.AI / c.ai links (HTML meta, __NEXT_DATA__, RSC hydration, public APIs, WebView payload),
 * or key-value text exports into an editable character card.
 */
object CaiImporter {

    private val CAI_URL_REGEX = Regex(
        """(?:https?://)?(?:[a-z0-9-]+\.)?(?:character\.ai|c\.ai)(?:/[^\s"'<>)\]]*)?""",
        RegexOption.IGNORE_CASE
    )

    private val GENERIC_PATH_SEGMENTS = setOf(
        "chat", "chat2", "c", "character", "characters", "profile", "feed", "discover", "search", "login", "signup"
    )

    private val BLOCKED_OR_GENERIC_TITLES = setOf(
        "character.ai",
        "character ai",
        "c.ai",
        "just a moment...",
        "just a moment",
        "attention required!",
        "attention required",
        "access denied",
        "cloudflare",
        "404",
        "not found",
        "page not found",
        "sign in",
        "log in",
        "login",
        "chat with ai"
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private const val CHROME_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val PREVIEW_BOT_UA =
        "Mozilla/5.0 (compatible; Discordbot/2.0; +https://discordapp.com)"

    fun isCaiUrl(rawInput: String): Boolean = extractCaiLinkInfo(rawInput) != null

    fun extractCaiLinkInfo(rawInput: String): CaiLinkInfo? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("{") || trimmed.startsWith("[")) return null
        val match = CAI_URL_REGEX.find(trimmed)?.value ?: return null
        val cleanedMatch = match.trimEnd('.', ',', ';', '!', '?')
        val withScheme = if (cleanedMatch.startsWith("http://", true) || cleanedMatch.startsWith("https://", true)) {
            cleanedMatch
        } else {
            "https://$cleanedMatch"
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.trim() ?: return null
        val isCaiHost = host == "character.ai" || host.endsWith(".character.ai") ||
            host == "c.ai" || host.endsWith(".c.ai")
        if (!isCaiHost) return null

        val queryMap = parseQueryParams(uri.rawQuery)
        val queryCharId = firstNonBlank(
            queryMap["char"].orEmpty(),
            queryMap["character_id"].orEmpty(),
            queryMap["external_id"].orEmpty(),
            queryMap["id"].orEmpty()
        )

        val segments = (uri.path ?: "")
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val candidateSegment = segments.lastOrNull { it.lowercase() !in GENERIC_PATH_SEGMENTS }.orEmpty()
        val externalId = when {
            queryCharId.isNotBlank() -> queryCharId
            segments.size >= 2 && segments[0].lowercase() in setOf("chat", "chat2", "c") -> segments[1]
            candidateSegment.isNotBlank() && !candidateSegment.contains('-') && !candidateSegment.contains('_') -> candidateSegment
            candidateSegment.length >= 16 -> candidateSegment
            else -> ""
        }

        val slugHint = if (
            candidateSegment.isNotBlank() &&
            candidateSegment != externalId &&
            (candidateSegment.contains('-') || candidateSegment.contains('_')) &&
            !looksLikeRandomId(candidateSegment)
        ) {
            prettySlug(candidateSegment)
        } else {
            ""
        }

        return CaiLinkInfo(
            normalizedUrl = uri.toString(),
            externalId = externalId,
            slugHint = slugHint
        )
    }

    suspend fun fetchFromUrl(rawInput: String): CaiLinkFetchOutcome = withContext(Dispatchers.IO) {
        val linkInfo = extractCaiLinkInfo(rawInput)
            ?: return@withContext CaiLinkFetchOutcome.Error("Ссылка не распознана как Character.AI / c.ai")

        var resolvedUrl = linkInfo.normalizedUrl
        var discoveredId = linkInfo.externalId
        var sawCloudflareOrBlock = false
        var lastNetworkError: String? = null

        // 1. Fetch HTML as mobile browser (resolves share.character.ai / c.ai redirects & reads __NEXT_DATA__ / RSC / OG)
        runCatching {
            val req = Request.Builder()
                .url(linkInfo.normalizedUrl)
                .addHeader("User-Agent", CHROME_MOBILE_UA)
                .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .addHeader("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                resolvedUrl = resp.request.url.toString()
                extractCaiLinkInfo(resolvedUrl)?.externalId?.takeIf { it.isNotBlank() }?.let {
                    discoveredId = it
                }
                val html = resp.body?.string().orEmpty()
                if (resp.code == 403 || resp.code == 429 || looksLikeCloudflareChallenge(html)) {
                    sawCloudflareOrBlock = true
                }
                if (html.isNotBlank()) {
                    extractExternalIdFromHtml(html)?.takeIf { it.isNotBlank() }?.let {
                        if (discoveredId.isBlank()) discoveredId = it
                    }
                    parseHtmlDocument(html, resolvedUrl, discoveredId)?.let { card ->
                        return@withContext CaiLinkFetchOutcome.Success(card, resolvedUrl)
                    }
                }
            }
        }.onFailure { lastNetworkError = it.localizedMessage }

        // 2. Fetch HTML as link-preview bot (some Next.js/Cloudflare setups return clean OG tags to preview bots)
        runCatching {
            val req = Request.Builder()
                .url(resolvedUrl)
                .addHeader("User-Agent", PREVIEW_BOT_UA)
                .addHeader("Accept", "text/html,application/xhtml+xml")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val finalUrl2 = resp.request.url.toString()
                resolvedUrl = finalUrl2
                extractCaiLinkInfo(finalUrl2)?.externalId?.takeIf { it.isNotBlank() }?.let {
                    discoveredId = it
                }
                val html = resp.body?.string().orEmpty()
                if (resp.code == 403 || looksLikeCloudflareChallenge(html)) {
                    sawCloudflareOrBlock = true
                }
                if (html.isNotBlank()) {
                    extractExternalIdFromHtml(html)?.takeIf { it.isNotBlank() }?.let {
                        if (discoveredId.isBlank()) discoveredId = it
                    }
                    parseHtmlDocument(html, resolvedUrl, discoveredId)?.let { card ->
                        return@withContext CaiLinkFetchOutcome.Success(card, resolvedUrl)
                    }
                }
            }
        }.onFailure { if (lastNetworkError == null) lastNetworkError = it.localizedMessage }

        // 3. Query Character.AI JSON info endpoints if external_id is known
        if (discoveredId.isNotBlank()) {
            val jsonMedia = "application/json; charset=utf-8".toMediaType()
            val getUrls = listOf(
                "https://neo.character.ai/character/v1/get_character?external_id=$discoveredId",
                "https://neo.character.ai/character/v1/character/$discoveredId"
            )
            for (endpoint in getUrls) {
                runCatching {
                    val req = Request.Builder()
                        .url(endpoint)
                        .addHeader("User-Agent", CHROME_MOBILE_UA)
                        .addHeader("Accept", "application/json")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            parseApiCharacterJson(body, resolvedUrl)?.let { card ->
                                return@withContext CaiLinkFetchOutcome.Success(card, resolvedUrl)
                            }
                        } else if (resp.code == 403) {
                            sawCloudflareOrBlock = true
                        }
                    }
                }
            }

            val postUrls = listOf(
                "https://plus.character.ai/chat/character/info/",
                "https://beta.character.ai/chat/character/info/"
            )
            val payload = JSONObject().put("external_id", discoveredId).toString()
            for (endpoint in postUrls) {
                runCatching {
                    val req = Request.Builder()
                        .url(endpoint)
                        .addHeader("User-Agent", CHROME_MOBILE_UA)
                        .addHeader("Accept", "application/json")
                        .addHeader("Origin", "https://character.ai")
                        .addHeader("Referer", "https://character.ai/")
                        .post(payload.toRequestBody(jsonMedia))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            parseApiCharacterJson(body, resolvedUrl)?.let { card ->
                                return@withContext CaiLinkFetchOutcome.Success(card, resolvedUrl)
                            }
                        } else if (resp.code == 403) {
                            sawCloudflareOrBlock = true
                        }
                    }
                }
            }
        }

        // 4. If URL had a readable character slug (e.g. /character/author/Gojo-Satoru), we still prefer browser if Cloudflare blocked,
        //    otherwise offer browser extraction so user gets exact greeting, description & avatar.
        val reason = when {
            sawCloudflareOrBlock ->
                "Character.AI включил защиту от ботов (Cloudflare) или требует вход. Откройте ссылку во встроенном окне и нажмите «Забрать персонажа»."
            lastNetworkError != null ->
                "Не удалось напрямую загрузить страницу ($lastNetworkError). Попробуйте открыть ссылку во встроенном окне."
            else ->
                "Страница C.ai загружается через JavaScript и не отдала карточку напрямую. Откройте её во встроенном окне и нажмите «Забрать персонажа»."
        }
        CaiLinkFetchOutcome.NeedsBrowser(url = resolvedUrl, reason = reason)
    }

    fun parse(rawInput: String): ImportedCharacterCard? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        // 1. JSON (Character.AI dump, TavernAI / Character Card V2)
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseApiCharacterJson(trimmed)?.let { return it }
        }

        // 2. Character.AI / c.ai link (synchronous fallback if caller does not run fetchFromUrl)
        val linkInfo = extractCaiLinkInfo(trimmed)
        if (linkInfo != null) {
            val fallbackName = linkInfo.slugHint.ifBlank { "Персонаж Character.AI" }
            return ImportedCharacterCard(
                name = fallbackName.take(60),
                role = "Импортирован по ссылке Character.AI",
                description = "Персонаж импортирован из ${linkInfo.normalizedUrl}.",
                personality = "Выразительный, разговорчивый, следует заданной роли.",
                backstory = "Источник: ${linkInfo.normalizedUrl}",
                appearance = "",
                greeting = "Привет! Я $fallbackName. О чём поговорим?",
                keyTraits = "импорт CAI",
                avatarUrl = ""
            )
        }

        // 3. Key-value / multi-line text export
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isNotEmpty()) {
            var name = ""
            var role = ""
            var personality = ""
            var greeting = ""
            var backstory = ""
            val rest = mutableListOf<String>()
            for (line in lines) {
                val lower = line.lowercase()
                when {
                    lower.startsWith("name:") || lower.startsWith("имя:") ->
                        name = line.substringAfter(":").trim()
                    lower.startsWith("title:") || lower.startsWith("role:") || lower.startsWith("роль:") ->
                        role = line.substringAfter(":").trim()
                    lower.startsWith("personality:") || lower.startsWith("характер:") ->
                        personality = line.substringAfter(":").trim()
                    lower.startsWith("greeting:") || lower.startsWith("приветствие:") ->
                        greeting = line.substringAfter(":").trim()
                    lower.startsWith("scenario:") || lower.startsWith("backstory:") || lower.startsWith("предыстория:") ->
                        backstory = line.substringAfter(":").trim()
                    else -> rest.add(line)
                }
            }
            val finalName = name.ifBlank { lines.first().take(48) }
            return ImportedCharacterCard(
                name = finalName,
                role = role.ifBlank { "Импорт из текста / CAI" },
                description = rest.joinToString("\n"),
                personality = personality,
                backstory = backstory,
                appearance = "",
                greeting = greeting.ifBlank { "Привет! Рад встрече." },
                keyTraits = "",
                avatarUrl = ""
            )
        }

        return null
    }

    fun parseApiCharacterJson(jsonStr: String, sourceUrl: String = ""): ImportedCharacterCard? {
        return runCatching {
            val trimmed = jsonStr.trim()
            if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return null
            val root = if (trimmed.startsWith("[")) JSONArray(trimmed).getJSONObject(0) else JSONObject(trimmed)
            val obj = findCharacterJsonObject(root)
                ?: root.optJSONObject("data")
                ?: root.optJSONObject("character")
                ?: root

            val name = firstNonBlank(
                obj.optString("name"),
                obj.optString("char_name"),
                obj.optString("participant__name"),
                obj.optString("character_name")
            )
            if (name.isBlank() || isBlockedOrGenericTitle(name)) {
                val titleFallback = firstNonBlank(obj.optString("title"))
                if (titleFallback.isBlank() || isBlockedOrGenericTitle(titleFallback)) return null
            }
            val finalName = name.ifBlank { obj.optString("title") }.trim()
            if (finalName.isBlank()) return null

            val role = firstNonBlank(
                obj.optString("title"),
                obj.optString("tagline"),
                obj.optString("role"),
                "Импортирован из Character.AI"
            )

            val definition = obj.optString("definition", "").takeIf { it != "null" }.orEmpty()
            val description = firstNonBlank(
                obj.optString("description"),
                obj.optString("char_persona"),
                definition.take(1600)
            )

            val personality = firstNonBlank(
                obj.optString("personality"),
                obj.optString("traits"),
                obj.optString("char_persona"),
                if (definition.isNotBlank() && description != definition.take(1600)) definition.take(1200) else ""
            )

            val backstory = firstNonBlank(
                obj.optString("scenario"),
                obj.optString("world_scenario"),
                obj.optString("backstory"),
                obj.optString("mes_example"),
                sourceUrl.takeIf { it.isNotBlank() }?.let { "Источник: $it" }.orEmpty()
            )

            val greeting = firstNonBlank(
                obj.optString("greeting"),
                obj.optString("first_mes"),
                obj.optString("char_greeting"),
                "Привет! Я $finalName."
            )

            val tagsArr = obj.optJSONArray("tags")
            val tagsStr = if (tagsArr != null) {
                (0 until tagsArr.length()).mapNotNull {
                    tagsArr.optString(it).takeIf { s -> s.isNotBlank() && s != "null" }
                }.joinToString(", ")
            } else {
                firstNonBlank(obj.optString("key_traits"), "импорт CAI")
            }

            val avatar = normalizeCaiAvatarUrl(
                firstNonBlank(
                    obj.optString("avatar_file_name"),
                    obj.optString("avatar_url"),
                    obj.optString("avatar")
                )
            )

            ImportedCharacterCard(
                name = finalName.take(80),
                role = role.take(120),
                description = description,
                personality = personality,
                backstory = backstory,
                appearance = obj.optString("appearance", "").takeIf { it != "null" }.orEmpty(),
                greeting = greeting,
                keyTraits = tagsStr,
                avatarUrl = avatar
            )
        }.getOrNull()
    }

    fun parseHtmlDocument(
        html: String,
        pageUrl: String = "",
        externalIdHint: String = ""
    ): ImportedCharacterCard? {
        if (html.isBlank()) return null
        if (looksLikeCloudflareChallenge(html) && !html.contains("__NEXT_DATA__") && !html.contains("\"greeting\"")) {
            return null
        }

        // 1. Try <script id="__NEXT_DATA__">
        val nextDataMatch = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        ).find(html)
        if (nextDataMatch != null) {
            val jsonText = nextDataMatch.groupValues[1].trim()
            parseApiCharacterJson(jsonText, pageUrl)?.let { return it }
        }

        // 2. Try Next.js App Router RSC payload (`self.__next_f.push(...)`)
        parseNextFlightHtml(html, pageUrl)?.let { return it }

        // 3. Try JSON-LD
        val ldMatches = Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        ).findAll(html)
        for (m in ldMatches) {
            parseApiCharacterJson(m.groupValues[1].trim(), pageUrl)?.let { return it }
        }

        // 4. OpenGraph / HTML <meta> tags
        val ogTitle = extractMetaContent(html, "og:title").ifBlank { extractMetaContent(html, "twitter:title") }
        val rawTitle = ogTitle.ifBlank { extractHtmlTitleTag(html) }
        val cleanName = cleanCaiPageTitle(rawTitle)
        if (cleanName.isBlank() || isBlockedOrGenericTitle(cleanName)) {
            return null
        }

        val ogDesc = unescapeHtml(
            firstNonBlank(
                extractMetaContent(html, "og:description"),
                extractMetaContent(html, "twitter:description"),
                extractMetaContent(html, "description")
            )
        )
        val filteredDesc = ogDesc.takeUnless { isBoilerplateOgDescription(it, cleanName) }.orEmpty()

        val ogImage = normalizeCaiAvatarUrl(
            firstNonBlank(
                extractMetaContent(html, "og:image"),
                extractMetaContent(html, "twitter:image")
            )
        ).takeUnless { it.contains("favicon", ignoreCase = true) || it.contains("logo", ignoreCase = true) }.orEmpty()

        val fallbackLinkInfo = extractCaiLinkInfo(pageUrl)
        val finalDesc = filteredDesc.ifBlank {
            "Персонаж «$cleanName» импортирован с Character.AI" +
                (fallbackLinkInfo?.normalizedUrl?.let { " ($it)" } ?: ".")
        }
        val greetingCandidate = if (filteredDesc.length >= 25 && !filteredDesc.startsWith("Chat with ", true)) {
            filteredDesc
        } else {
            "Привет! Я $cleanName. О чём поговорим?"
        }

        return ImportedCharacterCard(
            name = cleanName.take(80),
            role = "Персонаж Character.AI",
            description = finalDesc,
            personality = "Следует своему каноническому образу из Character.AI.",
            backstory = pageUrl.takeIf { it.isNotBlank() }?.let { "Источник: $it" }.orEmpty(),
            appearance = "",
            greeting = greetingCandidate,
            keyTraits = if (externalIdHint.isNotBlank()) "импорт CAI" else "импорт CAI",
            avatarUrl = ogImage
        )
    }

    fun parseWebViewExtractionJson(jsonStr: String, sourceUrl: String): ImportedCharacterCard? {
        val obj = runCatching { JSONObject(jsonStr.trim()) }.getOrNull() ?: return null

        // 1. Direct API JSON fetched inside authenticated WebView session
        val apiJson = obj.optString("apiJson", "").takeIf { it.isNotBlank() && it != "null" }
        if (apiJson != null) {
            parseApiCharacterJson(apiJson, sourceUrl)?.let { return it }
        }

        // 2. __NEXT_DATA__ extracted inside WebView
        val nextData = obj.optString("nextData", "").takeIf { it.isNotBlank() && it != "null" }
        if (nextData != null) {
            parseApiCharacterJson(nextData, sourceUrl)?.let { return it }
        }

        // 3. Next.js App Router RSC payload extracted from <script> tags
        val nextFlight = obj.optString("nextFlight", "").takeIf { it.isNotBlank() && it != "null" }
        if (nextFlight != null) {
            parseNextFlightHtml(nextFlight, sourceUrl)?.let { return it }
        }

        // 4. Rendered DOM + OpenGraph metadata from WebView
        val domName = cleanCaiPageTitle(obj.optString("domName", ""))
        val ogTitle = cleanCaiPageTitle(obj.optString("ogTitle", ""))
        val name = domName.takeUnless { it.isBlank() || isBlockedOrGenericTitle(it) }
            ?: ogTitle.takeUnless { it.isBlank() || isBlockedOrGenericTitle(it) }
            ?: return null

        val tagline = obj.optString("domTagline", "").takeIf { it != "null" }.orEmpty().trim()
        val domDesc = obj.optString("domDescription", "").takeIf { it != "null" }.orEmpty().trim()
        val ogDesc = obj.optString("ogDescription", "").takeIf { it != "null" }.orEmpty().trim()
            .takeUnless { isBoilerplateOgDescription(it, name) }.orEmpty()
        val domGreeting = obj.optString("domGreeting", "").takeIf { it != "null" }.orEmpty().trim()
        val avatar = normalizeCaiAvatarUrl(
            firstNonBlank(
                obj.optString("domAvatar", ""),
                obj.optString("ogImage", "")
            )
        )

        return ImportedCharacterCard(
            name = name.take(80),
            role = tagline.ifBlank { "Персонаж Character.AI" }.take(120),
            description = firstNonBlank(domDesc, ogDesc, tagline, "Импортирован с $sourceUrl"),
            personality = "Выразительный и последовательный характер по профилю Character.AI.",
            backstory = "Источник: $sourceUrl",
            appearance = "",
            greeting = firstNonBlank(domGreeting, ogDesc.takeIf { it.length > 20 }.orEmpty(), "Привет! Я $name."),
            keyTraits = "импорт CAI",
            avatarUrl = avatar
        )
    }

    /**
     * JavaScript executed inside the interactive WebView fallback when the user opens a C.ai page.
     * Delivers a JSON string consumable by [parseWebViewExtractionJson] via `window.IF10CaiBridge`.
     */
    val WEBVIEW_EXTRACTION_JS: String = """
        (async function() {
            function q(sel) {
                var el = document.querySelector(sel);
                return el ? (el.innerText || el.content || el.getAttribute('content') || el.src || '').trim() : '';
            }
            async function fetchWithTimeout(url, opts) {
                var ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
                var timer = ctrl ? setTimeout(function() { ctrl.abort(); }, 4000) : null;
                try {
                    var finalOpts = Object.assign({}, opts || {});
                    if (ctrl) finalOpts.signal = ctrl.signal;
                    var resp = await fetch(url, finalOpts);
                    if (resp && resp.ok) return await resp.text();
                } catch (e) {
                } finally {
                    if (timer) clearTimeout(timer);
                }
                return '';
            }
            try {
                var href = window.location.href || '';
                var extMatch = href.match(/\/(?:chat|chat2|c)\/([A-Za-z0-9_-]{8,})/) || href.match(/[?&](?:char|external_id|character_id)=([A-Za-z0-9_-]{8,})/);
                var extId = extMatch ? extMatch[1] : '';
                var apiJson = '';
                if (extId) {
                    apiJson = await fetchWithTimeout(
                        'https://neo.character.ai/character/v1/get_character?external_id=' + encodeURIComponent(extId),
                        { credentials: 'include' }
                    );
                    if (!apiJson) {
                        apiJson = await fetchWithTimeout(
                            'https://neo.character.ai/character/v1/character/' + encodeURIComponent(extId),
                            { credentials: 'include' }
                        );
                    }
                    if (!apiJson) {
                        var tok = '';
                        try { tok = localStorage.getItem('char_token') || ''; } catch (ignored) {}
                        var hdrs = { 'Content-Type': 'application/json' };
                        if (tok) hdrs['Authorization'] = 'Token ' + tok.replace(/"/g, '');
                        apiJson = await fetchWithTimeout(
                            'https://plus.character.ai/chat/character/info/',
                            { method: 'POST', headers: hdrs, body: JSON.stringify({ external_id: extId }) }
                        );
                    }
                }
                var nextEl = document.getElementById('__NEXT_DATA__');
                var nextData = nextEl ? (nextEl.textContent || '') : '';
                var nextFlight = '';
                if (!apiJson && !nextData) {
                    var scripts = Array.from(document.scripts || []);
                    var parts = [];
                    for (var s = 0; s < scripts.length; s++) {
                        var sc = scripts[s].textContent || '';
                        if (sc.indexOf('__next_f') !== -1 && (sc.indexOf('greeting') !== -1 || sc.indexOf('avatar_file_name') !== -1)) {
                            parts.push(sc);
                        }
                    }
                    nextFlight = parts.join('\n');
                }
                var ogTitle = q('meta[property="og:title"]') || document.title || '';
                var ogDescription = q('meta[property="og:description"]') || q('meta[name="description"]');
                var ogImage = q('meta[property="og:image"]') || q('meta[name="twitter:image"]');
                var h1 = q('h1') || q('[data-testid="character-name"]');
                var tagline = q('[data-testid="character-tagline"]') || q('h1 + p') || q('h1 + div');
                var imgs = Array.from(document.querySelectorAll('img[src*="characterai.io"], img[src*="avatars"]'));
                var domAvatar = imgs.length ? (imgs[0].src || '') : '';
                var msgBubbles = Array.from(document.querySelectorAll('[data-testid*="message"], .swiper-slide p, main p'));
                var domGreeting = '';
                for (var i = 0; i < msgBubbles.length; i++) {
                    var txt = (msgBubbles[i].innerText || '').trim();
                    if (txt.length >= 15 && txt.indexOf('c.ai') === -1 && txt.indexOf('Remember: Everything') === -1 && txt.indexOf('A.I. generated') === -1) {
                        domGreeting = txt;
                        break;
                    }
                }
                var payload = JSON.stringify({
                    apiJson: apiJson,
                    nextData: nextData,
                    nextFlight: nextFlight,
                    ogTitle: ogTitle,
                    ogDescription: ogDescription,
                    ogImage: ogImage,
                    domName: h1,
                    domTagline: tagline,
                    domDescription: '',
                    domGreeting: domGreeting,
                    domAvatar: domAvatar
                });
                if (window.IF10CaiBridge && window.IF10CaiBridge.onExtractResult) {
                    window.IF10CaiBridge.onExtractResult(href, payload);
                }
                return payload;
            } catch (err) {
                if (window.IF10CaiBridge && window.IF10CaiBridge.onExtractError) {
                    window.IF10CaiBridge.onExtractError(String(err));
                }
                return '';
            }
        })();
    """.trimIndent()

    private fun parseNextFlightHtml(html: String, pageUrl: String): ImportedCharacterCard? {
        if (!html.contains("__next_f")) return null
        val pushMatches = Regex("""self\.__next_f\.push\(\[\s*\d+\s*,\s*"((?:[^"\\]|\\.)*)"\s*]\)""")
            .findAll(html)
        val combined = buildString {
            for (m in pushMatches) {
                val unescaped = unescapeJsString(m.groupValues[1])
                if (unescaped.contains("greeting") || unescaped.contains("avatar_file_name") || unescaped.contains("external_id")) {
                    append(unescaped).append('\n')
                }
            }
        }
        if (combined.isBlank()) return null

        // Look for an embedded JSON object representing character details
        val candidatePattern = Regex("""\{[^{}]{10,4000}"greeting"\s*:\s*"(?:[^"\\]|\\.)*"[^{}]{0,2000}\}""")
        for (m in candidatePattern.findAll(combined)) {
            parseApiCharacterJson(m.value, pageUrl)?.let { return it }
        }
        val name = extractJsonStringField(combined, "participant__name")
            .ifBlank { extractJsonStringField(combined, "name") }
        val greeting = extractJsonStringField(combined, "greeting")
        if (name.isNotBlank() && !isBlockedOrGenericTitle(name) && greeting.isNotBlank()) {
            val title = extractJsonStringField(combined, "title")
            val desc = extractJsonStringField(combined, "description")
            val avatar = normalizeCaiAvatarUrl(extractJsonStringField(combined, "avatar_file_name"))
            return ImportedCharacterCard(
                name = name.take(80),
                role = title.ifBlank { "Персонаж Character.AI" }.take(120),
                description = desc.ifBlank { title.ifBlank { "Импортирован из $pageUrl" } },
                personality = "Характер из профиля Character.AI.",
                backstory = "Источник: $pageUrl",
                appearance = "",
                greeting = greeting,
                keyTraits = "импорт CAI",
                avatarUrl = avatar
            )
        }
        return null
    }

    private fun findCharacterJsonObject(root: Any?, depth: Int = 0): JSONObject? {
        if (root == null || depth > 10) return null
        when (root) {
            is JSONObject -> {
                val hasCharName = (root.has("name") || root.has("char_name") || root.has("participant__name"))
                val hasCharField = root.has("greeting") || root.has("first_mes") || root.has("char_greeting") ||
                    root.has("description") || root.has("char_persona") || root.has("definition") ||
                    root.has("avatar_file_name") || root.has("external_id")
                if (hasCharName && hasCharField) {
                    val candidateName = firstNonBlank(
                        root.optString("name"),
                        root.optString("char_name"),
                        root.optString("participant__name")
                    )
                    if (candidateName.isNotBlank() && !isBlockedOrGenericTitle(candidateName)) {
                        return root
                    }
                }
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    findCharacterJsonObject(root.opt(k), depth + 1)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until minOf(root.length(), 40)) {
                    findCharacterJsonObject(root.opt(i), depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    private fun extractExternalIdFromHtml(html: String): String? {
        val m = Regex("""["'](?:external_id|char_external_id)["']\s*:\s*["']([A-Za-z0-9_-]{8,})["']""")
            .find(html)
        return m?.groupValues?.getOrNull(1)
    }

    private fun extractMetaContent(html: String, key: String): String {
        val escapedKey = Regex.escape(key)
        val pattern1 = Regex(
            """<meta[^>]+(?:property|name)=["']$escapedKey["'][^>]+content=["']([^"']*)["']""",
            RegexOption.IGNORE_CASE
        )
        val pattern2 = Regex(
            """<meta[^>]+content=["']([^"']*)["'][^>]+(?:property|name)=["']$escapedKey["']""",
            RegexOption.IGNORE_CASE
        )
        val raw = pattern1.find(html)?.groupValues?.getOrNull(1)
            ?: pattern2.find(html)?.groupValues?.getOrNull(1)
            ?: ""
        return unescapeHtml(raw).trim()
    }

    private fun extractHtmlTitleTag(html: String): String {
        val m = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(html) ?: return ""
        return unescapeHtml(m.groupValues[1]).replace(Regex("\\s+"), " ").trim()
    }

    private fun cleanCaiPageTitle(rawTitle: String): String {
        var title = unescapeHtml(rawTitle).trim()
        val suffixes = listOf(
            " | character.ai", " | Character.AI", " - character.ai", " - Character.AI",
            " on character.ai", " on Character.AI", " | c.ai", " - c.ai"
        )
        suffixes.forEach { suf ->
            val idx = title.indexOf(suf, ignoreCase = true)
            if (idx > 0) title = title.substring(0, idx).trim()
        }
        val prefixes = listOf("Chat with ", "Пообщайтесь с ", "Чат с ")
        prefixes.forEach { pref ->
            if (title.startsWith(pref, ignoreCase = true) && title.length > pref.length) {
                title = title.substring(pref.length).trim()
            }
        }
        return title
    }

    private fun isBlockedOrGenericTitle(title: String): Boolean {
        val lower = title.lowercase().trim()
        return lower.isEmpty() ||
            lower in BLOCKED_OR_GENERIC_TITLES ||
            lower.startsWith("just a moment") ||
            lower.startsWith("attention required") ||
            lower.startsWith("cloudflare")
    }

    private fun isBoilerplateOgDescription(desc: String, charName: String): Boolean {
        val lower = desc.lowercase().trim()
        if (lower.isEmpty()) return true
        return lower.startsWith("chat with ${charName.lowercase()} on character.ai") ||
            lower.startsWith("meet ${charName.lowercase()} on character.ai") ||
            lower.contains("character.ai lets you create characters") ||
            lower.contains("personalized ai for every moment")
    }

    private fun looksLikeCloudflareChallenge(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("cf-browser-verification") ||
            lower.contains("cf_chl_opt") ||
            lower.contains("just a moment...") ||
            lower.contains("enable javascript and cookies to continue") ||
            lower.contains("attention required! | cloudflare")
    }

    private fun normalizeCaiAvatarUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return ""
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "https://characterai.io$trimmed"
            else -> "https://characterai.io/i/400/static/avatars/${trimmed.trimStart('/')}"
        }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else pair.substring(0, idx) to runCatching {
                java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            }.getOrDefault(pair.substring(idx + 1))
        }.toMap()
    }

    private fun looksLikeRandomId(segment: String): Boolean {
        // Opaque C.ai IDs typically have mixed uppercase+lowercase+digits without readable hyphens
        val hasDash = segment.contains('-')
        val hasDigit = segment.any { it.isDigit() }
        val hasUpper = segment.any { it.isUpperCase() }
        val hasLower = segment.any { it.isLowerCase() }
        return !hasDash && hasDigit && hasUpper && hasLower && segment.length >= 10
    }

    private fun prettySlug(slug: String): String =
        slug.replace('-', ' ').replace('_', ' ').trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { w -> w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() } }

    private fun extractJsonStringField(src: String, key: String): String {
        val m = Regex(""""$key"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(src) ?: return ""
        return unescapeJsString(m.groupValues[1]).trim()
    }

    private fun unescapeJsString(s: String): String {
        val wrapped = "\"$s\""
        return runCatching { JSONObject("{\"v\":$wrapped}").getString("v") }.getOrElse {
            s.replace("\\\"", "\"")
                .replace("\\n", "\n")
                .replace("\\r", "")
                .replace("\\t", "\t")
                .replace("\\\\", "\\")
        }
    }

    private fun unescapeHtml(raw: String): String {
        if (!raw.contains('&')) return raw
        var out = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        out = Regex("&#(\\d+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.let { code -> String(Character.toChars(code)) } ?: m.value
        }
        out = Regex("&#x([0-9a-fA-F]+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { code -> String(Character.toChars(code)) } ?: m.value
        }
        return out
    }

    private fun firstNonBlank(vararg values: String): String =
        values.firstOrNull { it.isNotBlank() && it != "null" }?.trim().orEmpty()
}
