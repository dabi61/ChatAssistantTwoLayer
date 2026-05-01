package com.example.screensemanticscanner.scanner

import com.example.screensemanticscanner.model.AccessibilitySnapshot
import com.example.screensemanticscanner.model.RawAccessibilityNode
import kotlin.math.abs

class NodeNoiseFilter {
    private val noiseTexts = setOf(
        "back",
        "more",
        "search",
        "send",
        "like",
        "camera",
        "photo",
        "attach",
        "active now",
        "aa",
        "gui",
        "gửi",
        "thich",
        "thích",
        "quay lai",
        "quay lại",
        "tim kiem",
        "tìm kiếm",
        "dang hoat dong",
        "đang hoạt động",
    )

    fun filter(snapshot: AccessibilitySnapshot): List<RawAccessibilityNode> {
        val accepted = mutableListOf<RawAccessibilityNode>()

        snapshot.nodes
            .asSequence()
            .filter { readableText(it).isNotBlank() }
            .filter { it.bounds.width >= 4 && it.bounds.height >= 4 }
            .forEach { node ->
                val readable = readableText(node)
                val normalized = normalize(readable)
                if (TextSanitizer.isUiOnlyText(readable) || TextSanitizer.isAvatarText(readable)) {
                    return@forEach
                }
                if (normalized in noiseTexts && shouldDropNoiseText(node, snapshot.screenHeight)) {
                    return@forEach
                }
                val duplicateNearby = accepted.any { existing ->
                    normalize(readableText(existing)) == normalized &&
                        abs(existing.bounds.centerX - node.bounds.centerX) < 24 &&
                        abs(existing.bounds.centerY - node.bounds.centerY) < 24
                }
                if (!duplicateNearby) accepted += node
            }

        return accepted
    }

    fun readableText(node: RawAccessibilityNode): String {
        val text = node.text?.let(TextSanitizer::cleanAccessibilityText).orEmpty()
        val description = node.contentDescription?.let(TextSanitizer::cleanAccessibilityText).orEmpty()

        val values = when {
            text.isNotBlank() && description.isNotBlank() && description.contains(text) -> listOf(text)
            text.isNotBlank() && description.isNotBlank() && text.contains(description) -> listOf(description)
            else -> listOf(text, description)
        }

        return values
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalize(value: String): String {
        return value
            .lowercase()
            .replace('đ', 'd')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun shouldDropNoiseText(
        node: RawAccessibilityNode,
        screenHeight: Int,
    ): Boolean {
        val smallControl = node.bounds.width < 180 && node.bounds.height < 96
        val nearChrome = screenHeight > 0 &&
            (node.bounds.top < screenHeight * 0.14f || node.bounds.bottom > screenHeight * 0.86f)
        return smallControl || (node.isClickable && nearChrome)
    }
}
