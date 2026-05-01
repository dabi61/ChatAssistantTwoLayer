package com.example.screensemanticscanner.scanner

import com.example.screensemanticscanner.model.BlockSide
import com.example.screensemanticscanner.model.BlockTypeHint
import com.example.screensemanticscanner.model.RawAccessibilityNode
import com.example.screensemanticscanner.model.ScreenBlock
import com.example.screensemanticscanner.model.ScreenClassificationResult
import com.example.screensemanticscanner.model.ScreenType

class RuleBasedScreenClassifier {
    private val chatPackages = setOf(
        "com.facebook.orca",
        "com.zing.zalo",
        "com.whatsapp",
        "org.telegram.messenger",
        "com.google.android.apps.messaging",
    )

    private val browserPackages = setOf(
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.sec.android.app.sbrowser",
    )

    private val urlRegex = Regex(
        pattern = """(?i)\b((https?://)?([a-z0-9-]+\.)+[a-z]{2,})(/[^\s]*)?""",
    )

    fun classify(
        packageName: String,
        blocks: List<ScreenBlock>,
        nodes: List<RawAccessibilityNode>,
        screenWidth: Int,
        screenHeight: Int,
    ): ScreenClassificationResult {
        val reasons = mutableListOf<String>()
        val isKnownChatPackage = packageName in chatPackages
        val isKnownBrowserPackage = packageName in browserPackages
        val hasWebSignals = isKnownBrowserPackage ||
            nodes.any { it.className?.contains("WebView", ignoreCase = true) == true } ||
            blocks.any { urlRegex.containsMatchIn(it.mergedText) } ||
            blocks.count { it.mergedText.length >= 140 } >= 2

        if (isKnownChatPackage) reasons += "known_chat_package"
        if (hasWebSignals) reasons += "web_or_browser_signal"

        val messageCandidates = blocks.filter { block ->
            block.typeHint == BlockTypeHint.POSSIBLE_MESSAGE &&
                (block.side == BlockSide.LEFT || block.side == BlockSide.RIGHT) &&
                block.mergedText.length in 1..220 &&
                !TextSanitizer.isUiOnlyText(block.mergedText) &&
                !TextSanitizer.isMeaninglessText(block.mergedText)
        }
        val leftMessages = messageCandidates.count { it.side == BlockSide.LEFT }
        val rightMessages = messageCandidates.count { it.side == BlockSide.RIGHT }
        val hasLeftAndRightMessages = leftMessages > 0 && rightMessages > 0
        val hasEnoughMessages = messageCandidates.size >= 3
        val hasSystemTimestamp = blocks.any { it.typeHint == BlockTypeHint.SYSTEM }
        val hasInputBar = blocks.any { it.typeHint == BlockTypeHint.INPUT_BAR }
        val verticallyOrdered = messageCandidates
            .zipWithNext()
            .count { (a, b) -> a.bounds.top <= b.bounds.top }
            .let { ordered ->
                messageCandidates.size < 2 || ordered.toFloat() / (messageCandidates.size - 1) >= 0.85f
            }

        var score = 0f
        if (isKnownChatPackage) score += 0.35f
        if (hasLeftAndRightMessages) {
            score += 0.25f
            reasons += "left_right_bubble_pattern"
        }
        if (hasEnoughMessages) {
            score += 0.18f
            reasons += "message_count_ge_3"
        }
        if (hasSystemTimestamp) {
            score += 0.12f
            reasons += "system_timestamp_present"
        }
        if (hasInputBar) {
            score += 0.08f
            reasons += "input_bar_present"
        }
        if (verticallyOrdered && hasEnoughMessages) {
            score += 0.07f
            reasons += "vertical_message_order"
        }

        val isConversation = score >= 0.72f &&
            hasLeftAndRightMessages &&
            hasEnoughMessages &&
            (!hasWebSignals || isKnownChatPackage)

        return if (isConversation) {
            ScreenClassificationResult(
                screenType = ScreenType.CONVERSATION,
                confidence = score.coerceIn(0.75f, 0.98f),
                reasons = reasons.distinct(),
            )
        } else {
            ScreenClassificationResult(
                screenType = ScreenType.NOT_CONVERSATION,
                confidence = if (hasWebSignals) 0.80f else (1f - score).coerceIn(0.45f, 0.90f),
                reasons = (reasons + "not_conversation").distinct(),
            )
        }
    }
}
