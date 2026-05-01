package com.example.screensemanticscanner.scanner

import com.example.screensemanticscanner.model.BlockSide
import com.example.screensemanticscanner.model.BlockTypeHint
import com.example.screensemanticscanner.model.ConversationContext
import com.example.screensemanticscanner.model.ConversationKind
import com.example.screensemanticscanner.model.ConversationParticipant
import com.example.screensemanticscanner.model.ConversationSupportStatus
import com.example.screensemanticscanner.model.MessageSender
import com.example.screensemanticscanner.model.MessageType
import com.example.screensemanticscanner.model.ParsedMessage
import com.example.screensemanticscanner.model.ScreenBlock
import com.example.screensemanticscanner.model.ScreenClassificationResult
import com.example.screensemanticscanner.model.ScreenType

class ConversationParser(
    private val maxMessages: Int = 20,
) {
    private val durationRegex = Regex("""\b\d{1,2}:\d{2}\b""")

    fun parse(
        blocks: List<ScreenBlock>,
        classification: ScreenClassificationResult,
        kind: ConversationKind = ConversationKind.UNKNOWN,
        supportStatus: ConversationSupportStatus = ConversationSupportStatus.SUPPORTED,
        statusMessage: String? = null,
        participantCountHint: Int? = null,
        participants: List<ConversationParticipant> = emptyList(),
    ): ConversationContext? {
        if (classification.screenType != ScreenType.CONVERSATION) return null

        val messages = blocks
            .asSequence()
            .filter { it.typeHint !in excludedHints }
            .filter { it.typeHint != BlockTypeHint.UNKNOWN }
            .filterNot { TextSanitizer.isUiOnlyText(it.mergedText) || TextSanitizer.isAvatarText(it.mergedText) }
            .filter { it.bounds.height >= 28 }
            .sortedBy { it.bounds.top }
            .toList()
            .takeLast(maxMessages)
            .map { block ->
                val messageType = block.typeHint.toMessageType()
                val cleanText = TextSanitizer.cleanConversationText(block.mergedText)
                ParsedMessage(
                    sender = if (block.typeHint == BlockTypeHint.SYSTEM) {
                        MessageSender.SYSTEM
                    } else {
                        block.side.toMessageSender()
                    },
                    type = messageType,
                    text = if (
                        messageType == MessageType.TEXT ||
                        messageType == MessageType.LINK ||
                        messageType == MessageType.SYSTEM
                    ) {
                        cleanText.takeIf { it.isNotBlank() }
                    } else {
                        null
                    },
                    label = if (messageType.isMedia()) cleanText.takeIf { it.isNotBlank() } else null,
                    duration = if (messageType == MessageType.VOICE) {
                        durationRegex.find(cleanText)?.value
                    } else {
                        null
                    },
                    bounds = block.bounds,
                    confidence = when (block.side) {
                        BlockSide.LEFT,
                        BlockSide.RIGHT -> block.confidence
                        BlockSide.CENTER -> (block.confidence * 0.82f).coerceAtLeast(0.4f)
                        BlockSide.UNKNOWN -> (block.confidence * 0.65f).coerceAtLeast(0.3f)
                    },
                )
            }

        return ConversationContext(
            kind = kind,
            supportStatus = supportStatus,
            statusMessage = statusMessage,
            participantCountHint = participantCountHint,
            participants = participants,
            messages = messages,
        )
    }

    private fun BlockSide.toMessageSender(): MessageSender {
        return when (this) {
            BlockSide.LEFT -> MessageSender.OTHER
            BlockSide.RIGHT -> MessageSender.ME
            BlockSide.CENTER -> MessageSender.SYSTEM
            BlockSide.UNKNOWN -> MessageSender.UNKNOWN
        }
    }

    private fun BlockTypeHint.toMessageType(): MessageType {
        return when (this) {
            BlockTypeHint.POSSIBLE_MESSAGE -> MessageType.TEXT
            BlockTypeHint.MEDIA_IMAGE -> MessageType.IMAGE
            BlockTypeHint.MEDIA_VOICE -> MessageType.VOICE
            BlockTypeHint.MEDIA_STICKER -> MessageType.STICKER
            BlockTypeHint.MEDIA_VIDEO -> MessageType.VIDEO
            BlockTypeHint.LINK -> MessageType.LINK
            BlockTypeHint.SYSTEM -> MessageType.SYSTEM
            else -> MessageType.UNKNOWN
        }
    }

    private fun MessageType.isMedia(): Boolean {
        return this == MessageType.IMAGE ||
            this == MessageType.VOICE ||
            this == MessageType.STICKER ||
            this == MessageType.VIDEO
    }

    private companion object {
        val excludedHints = setOf(
            BlockTypeHint.INPUT_BAR,
            BlockTypeHint.TOOLBAR,
            BlockTypeHint.BUTTON,
            BlockTypeHint.HEADER,
        )
    }
}
