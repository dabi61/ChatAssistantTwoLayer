package com.example.screensemanticscanner.scanner

import android.graphics.Rect
import com.example.screensemanticscanner.model.BlockSide
import com.example.screensemanticscanner.model.BlockTypeHint
import com.example.screensemanticscanner.model.RawAccessibilityNode
import com.example.screensemanticscanner.model.RectData
import com.example.screensemanticscanner.model.ScreenBlock
import kotlin.math.abs
import kotlin.math.max

class VisualBlockGrouper(
    private val maxBlocks: Int = 80,
) {
    private val noiseFilter = NodeNoiseFilter()
    private val durationRegex = Regex("""\b\d{1,2}:\d{2}\b""")
    private val urlRegex = Regex(
        pattern = """(?i)\b((https?://)?([a-z0-9-]+\.)+[a-z]{2,})(/[^\s]*)?""",
    )

    fun group(
        usefulNodes: List<RawAccessibilityNode>,
        screenWidth: Int,
        screenHeight: Int,
    ): List<ScreenBlock> {
        val candidates = usefulNodes
            .sortedWith(compareBy<RawAccessibilityNode> { it.bounds.top }.thenBy { it.bounds.left })
            .map { node ->
                val text = noiseFilter.readableText(node)
                NodeCandidate(
                    node = node,
                    text = text,
                    side = detectSide(node.bounds, screenWidth),
                    typeHint = detectTypeHint(node, text, screenHeight),
                )
            }

        val mutableBlocks = mutableListOf<MutableBlock>()
        for (candidate in candidates) {
            val last = mutableBlocks.lastOrNull()
            if (last != null && shouldMerge(last, candidate, screenHeight)) {
                last.add(candidate)
            } else {
                mutableBlocks += MutableBlock(candidate)
            }
        }

        return mutableBlocks
            .mapIndexed { index, block -> block.toScreenBlock("b${index + 1}") }
            .dedupe()
            .take(maxBlocks)
    }

    private fun shouldMerge(
        block: MutableBlock,
        candidate: NodeCandidate,
        screenHeight: Int,
    ): Boolean {
        if (block.typeHint.isStandalone() || candidate.typeHint.isStandalone()) return false
        if (block.side != candidate.side || block.side == BlockSide.UNKNOWN) return false
        if (block.typeHint == BlockTypeHint.POSSIBLE_MESSAGE &&
            candidate.typeHint == BlockTypeHint.POSSIBLE_MESSAGE
        ) {
            return false
        }
        if (block.typeHint == BlockTypeHint.SYSTEM && candidate.typeHint == BlockTypeHint.SYSTEM) {
            return false
        }

        val verticalGap = candidate.node.bounds.top - block.bounds.bottom
        val maxVerticalGap = max(12, (screenHeight * 0.018f).toInt())
        if (verticalGap < -8 || verticalGap > maxVerticalGap) return false

        val horizontalOverlap =
            minOf(block.bounds.right, candidate.node.bounds.right) -
                maxOf(block.bounds.left, candidate.node.bounds.left)
        val horizontallyNear = horizontalOverlap > 0 ||
            abs(block.bounds.centerX - candidate.node.bounds.centerX) < max(80, block.bounds.width)
        return horizontallyNear
    }

    private fun detectSide(bounds: RectData, screenWidth: Int): BlockSide {
        if (screenWidth <= 0) return BlockSide.UNKNOWN
        return when {
            bounds.left < screenWidth * 0.25f && bounds.right < screenWidth * 0.90f -> BlockSide.LEFT
            bounds.right > screenWidth * 0.75f && bounds.left > screenWidth * 0.10f -> BlockSide.RIGHT
            bounds.centerX < screenWidth * 0.40f -> BlockSide.LEFT
            bounds.centerX > screenWidth * 0.60f -> BlockSide.RIGHT
            else -> BlockSide.CENTER
        }
    }

    private fun detectTypeHint(
        node: RawAccessibilityNode,
        text: String,
        screenHeight: Int,
    ): BlockTypeHint {
        val lower = text.lowercase()
        val topRatio = if (screenHeight > 0) node.bounds.top.toFloat() / screenHeight else 0f
        val bottomRatio = if (screenHeight > 0) node.bounds.bottom.toFloat() / screenHeight else 0f

        return when {
            node.isEditable && bottomRatio > 0.72f -> BlockTypeHint.INPUT_BAR
            topRatio < 0.10f && node.isClickable && text.length <= 28 -> BlockTypeHint.TOOLBAR
            topRatio < 0.10f -> BlockTypeHint.HEADER
            TextSanitizer.isMessengerDateDivider(text) || TextSanitizer.isMessengerSystemText(text) ->
                BlockTypeHint.SYSTEM
            lower.contains("sticker") ||
                lower.contains("nhãn dán") ||
                lower.contains("nhan dan") -> BlockTypeHint.MEDIA_STICKER
            lower.contains("voice") ||
                lower.contains("audio") ||
                lower.contains("tin nhắn thoại") ||
                lower.contains("tin nhan thoai") ||
                durationRegex.containsMatchIn(lower) -> BlockTypeHint.MEDIA_VOICE
            lower.contains("photo") ||
                lower.contains("image") ||
                Regex("""(?i)(^|\P{L})ảnh(\P{L}|$)""").containsMatchIn(text) ||
                Regex("""(?i)(^|\P{L})anh(\P{L}|$)""").containsMatchIn(text) -> BlockTypeHint.MEDIA_IMAGE
            lower.contains("video") -> BlockTypeHint.MEDIA_VIDEO
            urlRegex.containsMatchIn(text) -> BlockTypeHint.LINK
            node.isClickable && text.length <= 24 -> BlockTypeHint.BUTTON
            topRatio in 0.10f..0.94f && text.isNotBlank() -> BlockTypeHint.POSSIBLE_MESSAGE
            else -> BlockTypeHint.UNKNOWN
        }
    }

    private fun BlockTypeHint.isStandalone(): Boolean {
        return this == BlockTypeHint.INPUT_BAR ||
            this == BlockTypeHint.HEADER ||
            this == BlockTypeHint.TOOLBAR ||
            this == BlockTypeHint.BUTTON
    }

    private fun List<ScreenBlock>.dedupe(): List<ScreenBlock> {
        val seen = mutableSetOf<String>()
        return filter { block ->
            val key = listOf(
                block.mergedText.lowercase(),
                block.bounds.left / 24,
                block.bounds.top / 24,
                block.bounds.right / 24,
                block.bounds.bottom / 24,
            ).joinToString("|")
            seen.add(key)
        }
    }

    private data class NodeCandidate(
        val node: RawAccessibilityNode,
        val text: String,
        val side: BlockSide,
        val typeHint: BlockTypeHint,
    )

    private class MutableBlock(candidate: NodeCandidate) {
        private val rect = Rect(
            candidate.node.bounds.left,
            candidate.node.bounds.top,
            candidate.node.bounds.right,
            candidate.node.bounds.bottom,
        )
        private val texts = mutableListOf(candidate.text)
        private val sourceNodeIds = mutableListOf(candidate.node.id)

        var side: BlockSide = candidate.side
            private set

        var typeHint: BlockTypeHint = candidate.typeHint
            private set

        val bounds: RectData
            get() = RectData.from(rect)

        fun add(candidate: NodeCandidate) {
            rect.union(
                candidate.node.bounds.left,
                candidate.node.bounds.top,
                candidate.node.bounds.right,
                candidate.node.bounds.bottom,
            )
            if (candidate.text.isNotBlank() && candidate.text !in texts) {
                texts += candidate.text
            }
            sourceNodeIds += candidate.node.id
            typeHint = mergeType(typeHint, candidate.typeHint)
        }

        fun toScreenBlock(id: String): ScreenBlock {
            val merged = texts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
            return ScreenBlock(
                id = id,
                texts = texts.toList(),
                mergedText = merged,
                bounds = RectData.from(rect),
                side = side,
                typeHint = typeHint,
                sourceNodeIds = sourceNodeIds.toList(),
                confidence = confidenceFor(typeHint, merged),
            )
        }

        private fun mergeType(
            current: BlockTypeHint,
            incoming: BlockTypeHint,
        ): BlockTypeHint {
            if (current == incoming) return current
            if (current == BlockTypeHint.LINK || incoming == BlockTypeHint.LINK) return BlockTypeHint.LINK
            if (current.name.startsWith("MEDIA_")) return current
            if (incoming.name.startsWith("MEDIA_")) return incoming
            if (current == BlockTypeHint.POSSIBLE_MESSAGE || incoming == BlockTypeHint.POSSIBLE_MESSAGE) {
                return BlockTypeHint.POSSIBLE_MESSAGE
            }
            return current
        }

        private fun confidenceFor(typeHint: BlockTypeHint, mergedText: String): Float {
            val base = when (typeHint) {
                BlockTypeHint.POSSIBLE_MESSAGE -> 0.88f
                BlockTypeHint.LINK -> 0.82f
                BlockTypeHint.MEDIA_IMAGE,
                BlockTypeHint.MEDIA_VOICE,
                BlockTypeHint.MEDIA_STICKER,
                BlockTypeHint.MEDIA_VIDEO -> 0.72f
                BlockTypeHint.INPUT_BAR,
                BlockTypeHint.HEADER,
                BlockTypeHint.TOOLBAR -> 0.78f
                BlockTypeHint.BUTTON -> 0.68f
                BlockTypeHint.SYSTEM -> 0.64f
                BlockTypeHint.UNKNOWN -> 0.5f
            }
            val lengthBoost = if (mergedText.length in 2..240) 0.04f else 0f
            return (base + lengthBoost).coerceAtMost(0.95f)
        }
    }
}
