package com.example.screensemanticscanner.scanner

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.screensemanticscanner.model.AccessibilitySnapshot
import com.example.screensemanticscanner.model.RawAccessibilityNode
import com.example.screensemanticscanner.model.RectData

class AccessibilityNodeCollector(
    private val maxNodes: Int = 300,
) {
    fun collect(
        root: AccessibilityNodeInfo,
        packageName: String,
        screenWidth: Int,
        screenHeight: Int,
    ): AccessibilitySnapshot {
        val nodes = mutableListOf<RawAccessibilityNode>()
        var nextIndex = 0

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (nodes.size >= maxNodes) return

            val childCount = node.safeInt { childCount } ?: 0
            val bounds = Rect()
            val hasBounds = try {
                node.getBoundsInScreen(bounds)
                true
            } catch (_: RuntimeException) {
                false
            } catch (_: SecurityException) {
                false
            }

            if (hasBounds && !isSeverelyInvalid(bounds, screenWidth, screenHeight)) {
                val index = nextIndex++
                nodes += RawAccessibilityNode(
                    id = "n$index",
                    index = index,
                    depth = depth,
                    text = node.safeText { text },
                    contentDescription = node.safeText { contentDescription },
                    className = node.safeText { className },
                    viewIdResourceName = node.safeString { viewIdResourceName },
                    packageName = node.safeText { this.packageName },
                    bounds = RectData.from(bounds),
                    isClickable = node.safeBoolean { isClickable } ?: false,
                    isEditable = node.safeBoolean { isEditable } ?: false,
                    isScrollable = node.safeBoolean { isScrollable } ?: false,
                    isEnabled = node.safeBoolean { isEnabled } ?: false,
                    isFocused = node.safeBoolean { isFocused } ?: false,
                    childCount = childCount,
                )
            }

            for (i in 0 until childCount) {
                val child = try {
                    node.getChild(i)
                } catch (_: RuntimeException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
                if (child != null) {
                    visit(child, depth + 1)
                }
                if (nodes.size >= maxNodes) return
            }
        }

        visit(root, depth = 0)

        return AccessibilitySnapshot(
            packageName = packageName,
            appName = null,
            timestamp = System.currentTimeMillis(),
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            nodes = nodes,
        )
    }

    private fun isSeverelyInvalid(rect: Rect, screenWidth: Int, screenHeight: Int): Boolean {
        if (rect.width() <= 0 || rect.height() <= 0) return true
        if (rect.right < 0 || rect.bottom < 0) return true
        if (screenWidth > 0 && rect.left > screenWidth * 2) return true
        if (screenHeight > 0 && rect.top > screenHeight * 2) return true
        return false
    }

    private inline fun AccessibilityNodeInfo.safeText(block: AccessibilityNodeInfo.() -> CharSequence?): String? {
        return try {
            block()?.toString()?.trim()?.takeIf { it.isNotBlank() }
        } catch (_: RuntimeException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private inline fun AccessibilityNodeInfo.safeString(block: AccessibilityNodeInfo.() -> String?): String? {
        return try {
            block()?.trim()?.takeIf { it.isNotBlank() }
        } catch (_: RuntimeException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private inline fun AccessibilityNodeInfo.safeBoolean(block: AccessibilityNodeInfo.() -> Boolean): Boolean? {
        return try {
            block()
        } catch (_: RuntimeException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private inline fun AccessibilityNodeInfo.safeInt(block: AccessibilityNodeInfo.() -> Int): Int? {
        return try {
            block()
        } catch (_: RuntimeException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
}
