package com.example.screensemanticscanner.preprocess

import kotlin.math.abs

class BlockDeduplicator(
    private val normalizer: TextNormalizer = TextNormalizer(),
) {
    fun deduplicate(blocks: List<PreparedRawBlock>): List<PreparedRawBlock> {
        return blocks
            .groupBy { block ->
                val bounds = block.raw.bounds
                listOf(
                    normalizer.comparable(block.text),
                    (bounds?.left ?: 0) / 24,
                    (bounds?.top ?: 0) / 24,
                    (bounds?.right ?: 0) / 24,
                    (bounds?.bottom ?: 0) / 24,
                ).joinToString("|")
            }
            .map { (_, group) -> group.maxBy { it.raw.confidence ?: 0f } }
            .sortedBy { it.originalIndex }
            .fold(mutableListOf()) { acc, candidate ->
                val previous = acc.lastOrNull()
                val duplicateWithPrevious = previous != null &&
                    normalizer.comparable(previous.text) == normalizer.comparable(candidate.text) &&
                    near(previous.raw.bounds, candidate.raw.bounds)
                if (!duplicateWithPrevious) acc += candidate
                acc
            }
    }

    private fun near(a: RawBoundsJson?, b: RawBoundsJson?): Boolean {
        if (a == null || b == null) return false
        return abs(a.left - b.left) < 16 &&
            abs(a.top - b.top) < 16 &&
            abs(a.right - b.right) < 16 &&
            abs(a.bottom - b.bottom) < 16
    }
}

data class PreparedRawBlock(
    val raw: RawBlockJson,
    val text: String,
    val originalIndex: Int,
)
