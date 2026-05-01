package com.example.screensemanticscanner.scanner

import com.example.screensemanticscanner.model.BlockSide
import com.example.screensemanticscanner.model.BlockTypeHint
import com.example.screensemanticscanner.model.ConversationKind
import com.example.screensemanticscanner.model.ConversationParticipant
import com.example.screensemanticscanner.model.ConversationParticipantRole
import com.example.screensemanticscanner.model.ParticipantNameSource
import com.example.screensemanticscanner.model.ScreenBlock

class ConversationKindDetector {
    private val senderPrefixRegex = Regex("""^([\p{L}\p{M}0-9 ._'’-]{2,40}),\s+(.{2,})$""")
    private val groupSizeRegex = Regex("""(?i)\b\d{2,}\s*(người|thành viên|members?|participants?)\b""")

    fun detect(
        blocks: List<ScreenBlock>,
        title: String?,
    ): ConversationKindResult {
        val titleLooksGroup = titleLooksLikeGroup(title)
        val senderNamesFromMessages = blocks
            .asSequence()
            .filter(::isMessageCandidate)
            .mapNotNull { block -> senderNameFromMessagePrefix(block.mergedText) }
            .map { TextSanitizer.normalizeForCompare(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()

        val titleParticipant = if (titleLooksGroup) null else participantFromTitle(title)

        val hasLeft = blocks.any { isMessageCandidate(it) && it.side == BlockSide.LEFT }
        val hasRight = blocks.any { isMessageCandidate(it) && it.side == BlockSide.RIGHT }
        val otherParticipants = blocks
            .asSequence()
            .filter(::isMessageCandidate)
            .filter { it.side == BlockSide.LEFT }
            .mapNotNull { block -> senderNameFromMessagePrefix(block.mergedText) }
            .map { TextSanitizer.normalizeForCompare(it) }
            .distinct()
            .count()
        val messageParticipantCount = senderNamesFromMessages.size
        val participantCount = when {
            otherParticipants >= 2 -> otherParticipants + 1
            messageParticipantCount >= 3 -> messageParticipantCount
            titleLooksGroup -> null
            titleParticipant != null && hasLeft && hasRight -> 2
            hasLeft && hasRight -> 2
            else -> null
        }

        val kind = when {
            titleLooksGroup -> ConversationKind.GROUP
            otherParticipants >= 2 -> ConversationKind.GROUP
            messageParticipantCount >= 3 -> ConversationKind.GROUP
            hasLeft && hasRight -> ConversationKind.DIRECT
            else -> ConversationKind.UNKNOWN
        }

        return ConversationKindResult(
            kind = kind,
            participantCountHint = when (kind) {
                ConversationKind.GROUP -> participantCount?.coerceAtLeast(3)
                ConversationKind.DIRECT -> 2
                ConversationKind.UNKNOWN -> participantCount
            },
            participants = if (kind == ConversationKind.DIRECT) {
                listOfNotNull(titleParticipant)
            } else {
                emptyList()
            },
        )
    }

    private fun isMessageCandidate(block: ScreenBlock): Boolean {
        if (block.typeHint != BlockTypeHint.POSSIBLE_MESSAGE) return false
        if (block.side != BlockSide.LEFT && block.side != BlockSide.RIGHT) return false
        val cleaned = TextSanitizer.cleanAccessibilityText(block.mergedText)
        return cleaned.isNotBlank() &&
            !TextSanitizer.isUiOnlyText(cleaned) &&
            !TextSanitizer.isAvatarText(cleaned) &&
            !TextSanitizer.isMeaninglessText(cleaned)
    }

    private fun senderNameFromMessagePrefix(text: String): String? {
        val cleaned = TextSanitizer.cleanAccessibilityText(text)
        val match = senderPrefixRegex.matchEntire(cleaned) ?: return null
        val prefix = match.groupValues[1].trim()
        val body = match.groupValues[2].trim()
        if (body.isBlank()) return null
        if (TextSanitizer.isUiOnlyText(prefix) || TextSanitizer.isMeaninglessText(prefix)) return null
        return prefix
    }

    private fun participantFromTitle(title: String?): ConversationParticipant? {
        val cleaned = TextSanitizer.cleanTitle(title) ?: return null
        if (cleaned.length !in 2..60) return null
        if (TextSanitizer.isMeaninglessText(cleaned)) return null
        return ConversationParticipant(
            name = cleaned,
            role = ConversationParticipantRole.OTHER,
            source = ParticipantNameSource.TITLE,
            confidence = 0.72f,
        )
    }

    private fun titleLooksLikeGroup(title: String?): Boolean {
        if (title.isNullOrBlank()) return false
        val normalized = TextSanitizer.normalizeForCompare(title)
        return normalized.contains("nhom") ||
            normalized.contains("group") ||
            groupSizeRegex.containsMatchIn(title) ||
            title.count { it == ',' } >= 2
    }

    private companion object {
        val nonSenderPrefixes = setOf(
            "ok",
            "oke",
            "uh",
            "u",
            "um",
            "co",
            "khong",
            "vang",
            "da",
            "roi",
            "nay",
        )
    }
}

data class ConversationKindResult(
    val kind: ConversationKind,
    val participantCountHint: Int?,
    val participants: List<ConversationParticipant>,
)
