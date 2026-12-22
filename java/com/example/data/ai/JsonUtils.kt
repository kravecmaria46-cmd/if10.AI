package com.example.data.ai

import org.json.JSONObject

/**
 * Safe string extraction from Android org.json.JSONObject.
 * Android's JSONObject.optString(key) returns the literal "null" when the value is JSONObject.NULL!
 * This helper ensures JSON null values never leak as "null" text into AI replies or drafts.
 */
fun JSONObject.optNonNullString(key: String, fallback: String = ""): String {
    if (!has(key) || isNull(key)) return fallback
    val value = optString(key, fallback)
    return if (value == "null") fallback else value
}

/**
 * Strips accidental JSON "null" artifacts emitted by non-standard OpenAI-compatible streams or parsers
 * without altering normal words (like "nullable"/"nullify") or trailing streaming spaces.
 */
fun sanitizeLlmOutputText(raw: String): String {
    if (raw.isEmpty()) return ""
    if (raw.trim() == "null") return ""

    var result = raw
    // 1. Standalone "null" lines at start, end (with trailing newlines), or middle
    result = result.replace(STANDALONE_NULL_START_REGEX, "")
    result = result.replace(STANDALONE_NULL_END_REGEX, "")
    result = result.replace(STANDALONE_NULL_LINE_REGEX, "")

    // 2. Leading "null" artifact attached to response start ("nullПривет", "null *вздох*", "null Привет")
    val leadingMatch = LEADING_NULL_REGEX.find(result)
    if (leadingMatch != null) {
        result = result.removeRange(leadingMatch.range).trimStart(' ', '\t')
    }

    // 3. Trailing "null" (with optional trailing whitespace/newlines) preceded by delimiter or whitespace
    val trailingMatch = TRAILING_NULL_REGEX.find(result)
    if (trailingMatch != null) {
        result = result.substring(0, trailingMatch.range.first)
            .trimEnd(' ', '\t')
    }

    return if (result.trim() == "null") "" else result
}

private val STANDALONE_NULL_START_REGEX = Regex("^[ \\t]*null[ \\t]*(?:\\r?\\n)+")
private val STANDALONE_NULL_END_REGEX = Regex("(?:\\r?\\n)[ \\t]*null[ \\t]*(?:\\r?\\n)*$")
private val STANDALONE_NULL_LINE_REGEX = Regex("(?:\\r?\\n)[ \\t]*null[ \\t]*(?=\\r?\\n)")
private val LEADING_NULL_REGEX = Regex("^null(?=[\\s\\p{Lu}А-ЯЁ*\"«(\\[—\\-.,!?])")
private val TRAILING_NULL_REGEX = Regex("(?<=[\\s.!?…\"»*)\\]},:—\\-\\n])null[ \\t\\r\\n]*$")
