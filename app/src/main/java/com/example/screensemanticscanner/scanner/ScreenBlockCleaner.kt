package com.example.screensemanticscanner.scanner

import com.example.screensemanticscanner.model.BlockTypeHint
import com.example.screensemanticscanner.model.ScreenBlock
import com.example.screensemanticscanner.model.ScreenType

class ScreenBlockCleaner(
    private val maxBlocks: Int = 80,
) {
    fun cleanForOutput(
        blocks: List<ScreenBlock>,
        screenType: ScreenType,
    ): List<ScreenBlock> {
        val inputTop = blocks
            .filter { it.typeHint == BlockTypeHint.INPUT_BAR }
            .minOfOrNull { it.bounds.top }
            ?: Int.MAX_VALUE

        return blocks
            .asSequence()
            .mapNotNull { block -> cleanBlock(block, screenType, inputTop) }
            .distinctBy {
                listOf(
                    it.mergedText.lowercase(),
                    it.bounds.left / 24,
                    it.bounds.top / 24,
                    it.bounds.right / 24,
                    it.bounds.bottom / 24,
                ).joinToString("|")
            }
            .take(maxBlocks)
            .mapIndexed { index, block -> block.copy(id = "b${index + 1}") }
            .toList()
    }

    private fun cleanBlock(
        block: ScreenBlock,
        screenType: ScreenType,
        inputTop: Int,
    ): ScreenBlock? {
        var typeHint = normalizedTypeHint(block)
        val cleanedTexts = block.texts
            .map { text ->
                if (screenType == ScreenType.CONVERSATION) {
                    TextSanitizer.cleanConversationText(text)
                } else {
                    TextSanitizer.cleanAccessibilityText(text)
                }
            }
            .filter { it.isNotBlank() }
            .filterNot { TextSanitizer.isUiOnlyText(it) || TextSanitizer.isAvatarText(it) }
            .distinct()

        val mergedText = cleanedTexts.joinToString(" ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (mergedText.isBlank()) return null

        if (screenType == ScreenType.CONVERSATION) {
            if (typeHint == BlockTypeHint.UNKNOWN) {
                typeHint = BlockTypeHint.POSSIBLE_MESSAGE
            }
            if (typeHint in excludedConversationHints) return null
            if (block.bounds.height < 28) return null
            if (block.bounds.top >= inputTop - 8) return null
        }

        return block.copy(
            texts = cleanedTexts,
            mergedText = mergedText,
            typeHint = typeHint,
            confidence = adjustedConfidence(block.confidence, block.typeHint, typeHint),
        )
    }

    private fun normalizedTypeHint(block: ScreenBlock): BlockTypeHint {
        val text = TextSanitizer.cleanAccessibilityText(block.mergedText)
        if (TextSanitizer.isMessengerDateDivider(text) || TextSanitizer.isMessengerSystemText(text)) {
            return BlockTypeHint.SYSTEM
        }
        if (block.typeHint == BlockTypeHint.MEDIA_IMAGE && !looksLikeImageMessage(text)) {
            return BlockTypeHint.POSSIBLE_MESSAGE
        }
        return block.typeHint
    }

    private fun looksLikeImageMessage(text: String): Boolean {
        val normalized = TextSanitizer.normalizeForCompare(text)
        return normalized.contains(" da gui anh") ||
            normalized.contains(" sent a photo") ||
            normalized == "photo" ||
            normalized == "image"
    }

    private fun adjustedConfidence(
        original: Float,
        originalType: BlockTypeHint,
        normalizedType: BlockTypeHint,
    ): Float {
        return if (originalType == normalizedType) {
            original
        } else {
            (original + 0.08f).coerceAtMost(0.94f)
        }
    }

    private companion object {
        val excludedConversationHints = setOf(
            BlockTypeHint.INPUT_BAR,
            BlockTypeHint.TOOLBAR,
            BlockTypeHint.BUTTON,
            BlockTypeHint.HEADER,
        )
    }
}
