package com.example.data.ai

import com.example.data.local.ChatHistoryEntity
import com.example.data.local.ResponseVersionEntity

/**
 * Pure domain helpers for Response Versioning invariants:
 * - Preserving pre-existing replies as version 1 before saving regenerated variants
 * - Computing monotonically increasing version numbers even after deletions
 * - Selecting deterministic fallback versions when deleting an active variant
 * - Updating active response content without shifting chronological message order/timestamps
 */
object ResponseVersioningLogic {

    fun shouldPreserveLegacyVersion(
        existingVersions: List<ResponseVersionEntity>,
        currentEntryResponse: String
    ): Boolean = existingVersions.isEmpty() && currentEntryResponse.isNotBlank()

    fun nextVersionNumber(existingMaxVersionNumber: Int): Int =
        existingMaxVersionNumber.coerceAtLeast(0) + 1

    fun selectFallbackAfterDelete(
        orderedVersions: List<ResponseVersionEntity>,
        deletedVersionId: Long
    ): ResponseVersionEntity? {
        if (orderedVersions.size <= 1) return null
        val targetIdx = orderedVersions.indexOfFirst { it.id == deletedVersionId }
        if (targetIdx < 0) return null
        val target = orderedVersions[targetIdx]
        if (!target.isActive) return null
        val remaining = orderedVersions.filter { it.id != deletedVersionId }
        return remaining.getOrNull((targetIdx - 1).coerceAtLeast(0)) ?: remaining.lastOrNull()
    }

    fun hasSubsequentDialogue(
        history: List<ChatHistoryEntity>,
        entryId: Long
    ): Boolean = history.any {
        it.id > entryId && (it.userMessage.isNotBlank() || it.botResponse.isNotBlank())
    }

    fun applyUpdatedResponsePreservingOrder(
        entry: ChatHistoryEntity,
        newContent: String
    ): ChatHistoryEntity = entry.copy(botResponse = sanitizeLlmOutputText(newContent))
}
