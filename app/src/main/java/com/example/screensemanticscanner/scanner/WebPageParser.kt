package com.example.screensemanticscanner.scanner

import com.example.screensemanticscanner.model.BlockTypeHint
import com.example.screensemanticscanner.model.ScreenBlock
import com.example.screensemanticscanner.model.ScreenClassificationResult
import com.example.screensemanticscanner.model.ScreenType
import com.example.screensemanticscanner.model.WebPageContext
import com.example.screensemanticscanner.privacy.SensitiveDataDetector

class WebPageParser(
    private val sensitiveDataDetector: SensitiveDataDetector = SensitiveDataDetector(),
) {
    private val urlRegex = Regex(
        pattern = """(?i)\b((https?://)?([a-z0-9-]+\.)+[a-z]{2,})(/[^\s]*)?""",
    )

    fun parse(
        blocks: List<ScreenBlock>,
        classification: ScreenClassificationResult,
    ): WebPageContext? {
        if (classification.screenType != ScreenType.WEB_PAGE) return null

        val contentBlocks = blocks
            .filter { it.typeHint !in excludedHints }
            .filterNot { sensitiveDataDetector.containsBlockingSecret(it.mergedText) }

        val title = blocks
            .firstOrNull { it.typeHint == BlockTypeHint.HEADER && it.mergedText.length >= 4 }
            ?.mergedText
            ?: contentBlocks.firstOrNull { it.mergedText.length in 8..140 }?.mergedText

        val urlLikeText = blocks
            .mapNotNull { urlRegex.find(it.mergedText)?.value }
            .firstOrNull { !sensitiveDataDetector.containsBlockingSecret(it) }

        val mainTexts = contentBlocks
            .asSequence()
            .map { it.mergedText }
            .filter { text -> text.length >= 40 || text.split(Regex("\\s+")).size >= 7 }
            .distinct()
            .take(30)
            .toList()

        val links = blocks
            .asSequence()
            .filter { it.typeHint == BlockTypeHint.LINK || urlRegex.containsMatchIn(it.mergedText) }
            .map { it.mergedText }
            .filterNot { sensitiveDataDetector.containsBlockingSecret(it) }
            .distinct()
            .take(30)
            .toList()

        return WebPageContext(
            title = title,
            urlLikeText = urlLikeText,
            mainTexts = mainTexts,
            links = links,
        )
    }

    private companion object {
        val excludedHints = setOf(
            BlockTypeHint.INPUT_BAR,
            BlockTypeHint.TOOLBAR,
            BlockTypeHint.BUTTON,
        )
    }
}
