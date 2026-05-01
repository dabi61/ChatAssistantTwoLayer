package com.example.screensemanticscanner.preprocess

class LayoutFeatureExtractor {
    fun inferScreenSize(input: RawScreenJson): Pair<Int, Int> {
        val maxRight = input.blocks.mapNotNull { it.bounds?.right }.maxOrNull() ?: 0
        val maxBottom = input.blocks.mapNotNull { it.bounds?.bottom }.maxOrNull() ?: 0
        return (input.screenWidth ?: maxRight).coerceAtLeast(0) to
            (input.screenHeight ?: maxBottom).coerceAtLeast(0)
    }

    fun extract(
        block: RawBlockJson,
        text: String,
        screenWidth: Int,
        screenHeight: Int,
    ): LayoutBlock {
        val bounds = block.bounds ?: RawBoundsJson()
        val width = screenWidth.takeIf { it > 0 } ?: bounds.right.coerceAtLeast(1)
        val height = screenHeight.takeIf { it > 0 } ?: bounds.bottom.coerceAtLeast(1)
        val centerXRatio = bounds.centerX.toFloat() / width
        val topRatio = bounds.top.toFloat() / height
        val widthRatio = bounds.width.toFloat() / width
        val heightRatio = bounds.height.toFloat() / height
        val side = when {
            widthRatio > 0.85f -> FeatureSide.FULL_WIDTH
            bounds.left < width * 0.25f && bounds.right < width * 0.90f -> FeatureSide.LEFT
            bounds.right > width * 0.75f && bounds.left > width * 0.10f -> FeatureSide.RIGHT
            centerXRatio < 0.42f -> FeatureSide.LEFT
            centerXRatio > 0.58f -> FeatureSide.RIGHT
            else -> FeatureSide.CENTER
        }
        val wordCount = text.split(Regex("""\s+""")).count { it.isNotBlank() }

        return LayoutBlock(
            raw = block,
            text = text,
            side = side,
            bounds = FeatureBounds.from(bounds),
            baseFeatures = BaseLayoutFeatures(
                textLength = text.length,
                wordCount = wordCount,
                centerXRatio = centerXRatio.coerceIn(0f, 1f),
                topRatio = topRatio.coerceIn(0f, 1f),
                widthRatio = widthRatio.coerceIn(0f, 1f),
                heightRatio = heightRatio.coerceIn(0f, 1f),
                isNearTop = topRatio < 0.12f,
                isNearBottom = topRatio > 0.80f,
                isShortText = text.length <= 40,
                isLongText = text.length >= 140,
            ),
        )
    }
}

data class LayoutBlock(
    val raw: RawBlockJson,
    val text: String,
    val side: FeatureSide,
    val bounds: FeatureBounds,
    val baseFeatures: BaseLayoutFeatures,
)

data class BaseLayoutFeatures(
    val textLength: Int,
    val wordCount: Int,
    val centerXRatio: Float,
    val topRatio: Float,
    val widthRatio: Float,
    val heightRatio: Float,
    val isNearTop: Boolean,
    val isNearBottom: Boolean,
    val isShortText: Boolean,
    val isLongText: Boolean,
)
