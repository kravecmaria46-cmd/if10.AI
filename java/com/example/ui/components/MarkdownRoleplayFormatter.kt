package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Parses roleplay markdown markers (*action*, **bold**) into a styled AnnotatedString
 * without displaying raw '*' characters in the message bubble.
 */
fun formatRoleplayMarkdown(
    rawText: String,
    baseTextColor: Color,
    actionColor: Color = baseTextColor.copy(alpha = 0.78f),
    boldColor: Color = baseTextColor
): AnnotatedString {
    if (rawText.isEmpty()) return AnnotatedString("")

    return buildAnnotatedString {
        var i = 0
        val n = rawText.length
        while (i < n) {
            // Escaped asterisk \*
            if (rawText[i] == '\\' && i + 1 < n && rawText[i + 1] == '*') {
                append('*')
                i += 2
                continue
            }

            // Bold **...**
            if (rawText[i] == '*' && i + 1 < n && rawText[i + 1] == '*') {
                val lineEnd = rawText.indexOf('\n', startIndex = i + 2)
                val closeIdx = rawText.indexOf("**", startIndex = i + 2)
                if (closeIdx != -1 && (lineEnd == -1 || closeIdx < lineEnd)) {
                    val inner = rawText.substring(i + 2, closeIdx)
                    if (inner.isNotEmpty()) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)) {
                            append(inner)
                        }
                    }
                    i = closeIdx + 2
                    continue
                } else if (lineEnd == -1) {
                    // Unclosed ** on trailing line during streaming: style remaining text as bold without showing **
                    val rest = rawText.substring(i + 2)
                    if (rest.isNotEmpty()) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)) {
                            append(rest)
                        }
                    }
                    break
                } else {
                    append("**")
                    i += 2
                    continue
                }
            }

            // Italic / action *...*
            if (rawText[i] == '*') {
                // Treat standalone ' * ' surrounded by spaces as literal asterisk
                val prevIsSpace = i > 0 && rawText[i - 1].isWhitespace()
                val nextIsSpace = i + 1 < n && rawText[i + 1].isWhitespace()
                if (prevIsSpace && nextIsSpace) {
                    append('*')
                    i += 1
                    continue
                }

                // Find matching closing single * (not **) within the same line
                val lineEnd = rawText.indexOf('\n', startIndex = i + 1)
                val scanLimit = if (lineEnd == -1) n else lineEnd
                var searchFrom = i + 1
                var closeIdx = -1
                while (searchFrom < scanLimit) {
                    val idx = rawText.indexOf('*', startIndex = searchFrom)
                    if (idx == -1 || idx >= scanLimit) break
                    if (rawText[idx - 1] == '\\') {
                        searchFrom = idx + 1
                        continue
                    }
                    if (idx + 1 < scanLimit && rawText[idx + 1] == '*') {
                        searchFrom = idx + 2
                        continue
                    }
                    closeIdx = idx
                    break
                }

                if (closeIdx != -1) {
                    val inner = rawText.substring(i + 1, closeIdx)
                    if (inner.isNotEmpty()) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = actionColor)) {
                            append(inner.replace("\\*", "*"))
                        }
                    }
                    i = closeIdx + 1
                    continue
                } else if (lineEnd == -1) {
                    // Unclosed * on trailing line (e.g. during live streaming): render rest as italic action without showing *
                    val rest = rawText.substring(i + 1)
                    if (rest.isNotEmpty()) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = actionColor)) {
                            append(rest.replace("\\*", "*"))
                        }
                    }
                    break
                } else {
                    // Stray unclosed * on a completed line: emit literally so it never bleeds into next lines
                    append('*')
                    i += 1
                    continue
                }
            }

            append(rawText[i])
            i += 1
        }
    }
}

fun stripMarkdownForSpeech(rawText: String): String {
    return rawText
        .replace("**", "")
        .replace("*", "")
        .replace(Regex("\\s+"), " ")
        .trim()
}
