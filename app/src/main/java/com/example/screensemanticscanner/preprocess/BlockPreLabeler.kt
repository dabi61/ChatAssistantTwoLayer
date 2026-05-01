package com.example.screensemanticscanner.preprocess

class BlockPreLabeler(
    private val normalizer: TextNormalizer = TextNormalizer(),
) {
    private val timestampRegexes = listOf(
        Regex("""(?i)^\d{1,2}\s+thg\s+\d{1,2}\s+lúc\s+\d{1,2}:\d{2}$"""),
        Regex("""(?i)^(hôm nay|hôm qua|today|yesterday)$"""),
        Regex("""(?i)^thứ\s+(hai|ba|tư|tu|năm|nam|sáu|sau|bảy|bay|chủ nhật|chu nhat)$"""),
        Regex("""^\d{1,2}:\d{2}$"""),
        Regex("""^\d{1,2}/\d{1,2}/\d{2,4}$"""),
        Regex("""(?i)^(mon|tue|wed|thu|fri|sat|sun)(day)?$"""),
    )
    private val comparableTimestampRegexes = listOf(
        Regex("""^\d{1,2}\s+thg\s+\d{1,2}\s+luc\s+\d{1,2}:\d{2}$"""),
        Regex("""^(hom nay|hom qua|today|yesterday)$"""),
        Regex("""^thu\s+(hai|ba|tu|nam|sau|bay|chu nhat)$"""),
        Regex("""^\d{1,2}:\d{2}$"""),
        Regex("""^\d{1,2}/\d{1,2}/\d{2,4}$"""),
    )
    private val systemEventRegex = Regex(
        """(?i)(bạn đã đặt biệt danh|đã đặt biệt danh|đã thay đổi ảnh|đã tham gia|đã rời khỏi|đã gửi nhãn dán|đã gửi ảnh|đã gửi video|missed call|cuộc gọi nhỡ|đã bắt đầu cuộc gọi|đã kết thúc cuộc gọi)""",
    )
    private val buttonTexts = setOf(
        "gui",
        "send",
        "ok",
        "cancel",
        "huy",
        "tiep tuc",
        "dang nhap",
        "mua ngay",
        "buy now",
    )
    private val inputTexts = setOf("nhap tin nhan", "aa", "type a message", "tim kiem", "search")
    private val navigationTexts = setOf("trang chu", "ban be", "thong bao", "ca nhan", "home", "friends", "notifications", "profile")
    private val adRegex = Regex("""(?i)(được tài trợ|duoc tai tro|sponsored|quảng cáo|quang cao)""")
    private val priceRegex = Regex("""(?i)(?:₫|\$|\bVND\b|\bVNĐ\b)\s?\d[\d.,]*|\b\d[\d.,]*\s?(?:₫|đ|vnd|vnđ|usd)""")
    private val urlRegex = Regex("""(?i)\bhttps?://|\b([a-z0-9-]+\.)+[a-z]{2,}\b""")

    fun label(
        block: LayoutBlock,
        privacy: PrivacyScanResult,
        packageCategory: PackageCategory,
    ): LabelResult {
        val text = block.text
        val comparable = normalizer.comparable(text)
        val originalTypeHint = block.raw.typeHint.orEmpty().uppercase()
        val looksTimestamp = timestampRegexes.any { it.matches(text) } ||
            comparableTimestampRegexes.any { it.matches(comparable) }
        val looksSystemEvent = systemEventRegex.containsMatchIn(text)
        val looksButton = comparable in buttonTexts || originalTypeHint == "BUTTON"
        val looksInput = comparable in inputTexts || originalTypeHint == "INPUT_BAR"
        val looksMoney = privacy.hasMoney || priceRegex.containsMatchIn(text)
        val looksAd = adRegex.containsMatchIn(text)

        val label = when {
            looksTimestamp && (block.side == FeatureSide.CENTER || block.baseFeatures.isShortText) && block.bounds.height <= 80 ->
                BlockPreLabel.SYSTEM_TIMESTAMP
            comparable.contains("nhan dan") || comparable.contains("sticker") ->
                BlockPreLabel.MEDIA_STICKER
            comparable.contains("tin nhan thoai") || comparable.contains("voice message") || comparable.contains("audio") ->
                BlockPreLabel.MEDIA_AUDIO
            comparable.contains("da gui anh") || comparable.contains("sent a photo") ->
                BlockPreLabel.MEDIA_IMAGE
            looksSystemEvent -> BlockPreLabel.SYSTEM_EVENT
            looksAd -> BlockPreLabel.ADVERTISEMENT
            looksButton -> BlockPreLabel.BUTTON
            looksInput -> BlockPreLabel.INPUT_FIELD
            looksMoney -> BlockPreLabel.PRICE
            packageCategory == PackageCategory.SHOPPING && block.baseFeatures.wordCount in 2..16 && !block.baseFeatures.isNearBottom ->
                BlockPreLabel.PRODUCT
            block.baseFeatures.isNearTop &&
                block.baseFeatures.isShortText &&
                originalTypeHint in setOf("HEADER", "TOOLBAR", "TITLE") -> BlockPreLabel.TITLE
            block.baseFeatures.isNearBottom && comparable in navigationTexts -> BlockPreLabel.NAVIGATION
            looksLikeMessage(block, originalTypeHint, looksTimestamp, looksSystemEvent, looksButton, looksInput) ->
                BlockPreLabel.TEXT_MESSAGE_CANDIDATE
            urlRegex.containsMatchIn(text) && packageCategory == PackageCategory.BROWSER -> BlockPreLabel.TITLE
            else -> BlockPreLabel.UNKNOWN
        }

        val looksLikeMessage = label == BlockPreLabel.TEXT_MESSAGE_CANDIDATE
        val senderHint = when {
            label == BlockPreLabel.SYSTEM_TIMESTAMP || label == BlockPreLabel.SYSTEM_EVENT -> SenderHint.SYSTEM
            looksLikeMessage && block.side == FeatureSide.RIGHT -> SenderHint.ME
            looksLikeMessage && block.side == FeatureSide.LEFT -> SenderHint.OTHER
            else -> SenderHint.UNKNOWN
        }

        val features = block.baseFeatures.toRuleFeatures(
            looksLikeTimestamp = looksTimestamp,
            looksLikeSystemEvent = looksSystemEvent,
            looksLikeMessage = looksLikeMessage,
            looksLikeButton = looksButton,
            looksLikeInput = looksInput,
            looksLikeMoney = looksMoney,
            privacy = privacy,
        )

        return LabelResult(label, senderHint, features)
    }

    private fun looksLikeMessage(
        block: LayoutBlock,
        originalTypeHint: String,
        timestamp: Boolean,
        systemEvent: Boolean,
        button: Boolean,
        input: Boolean,
    ): Boolean {
        if (timestamp || systemEvent || button || input) return false
        if (block.side != FeatureSide.LEFT && block.side != FeatureSide.RIGHT) return false
        if (block.baseFeatures.widthRatio > 0.82f) return false
        if (block.baseFeatures.topRatio < 0.08f || block.baseFeatures.isNearBottom) return false
        if (block.baseFeatures.wordCount == 0) return false
        return originalTypeHint == "POSSIBLE_MESSAGE" ||
            block.raw.confidence.orZero() >= 0.70f ||
            block.baseFeatures.wordCount in 1..28
    }
}

data class LabelResult(
    val preLabel: BlockPreLabel,
    val senderHint: SenderHint,
    val features: BlockRuleFeatures,
)

private fun BaseLayoutFeatures.toRuleFeatures(
    looksLikeTimestamp: Boolean,
    looksLikeSystemEvent: Boolean,
    looksLikeMessage: Boolean,
    looksLikeButton: Boolean,
    looksLikeInput: Boolean,
    looksLikeMoney: Boolean,
    privacy: PrivacyScanResult,
): BlockRuleFeatures {
    return BlockRuleFeatures(
        textLength = textLength,
        wordCount = wordCount,
        centerXRatio = centerXRatio,
        topRatio = topRatio,
        widthRatio = widthRatio,
        heightRatio = heightRatio,
        isNearTop = isNearTop,
        isNearBottom = isNearBottom,
        isShortText = isShortText,
        isLongText = isLongText,
        looksLikeTimestamp = looksLikeTimestamp,
        looksLikeSystemEvent = looksLikeSystemEvent,
        looksLikeMessage = looksLikeMessage,
        looksLikeButton = looksLikeButton,
        looksLikeInput = looksLikeInput,
        looksLikeMoney = looksLikeMoney,
        looksLikePhone = privacy.hasPhone,
        looksLikeEmail = privacy.hasEmail,
        looksLikeOtp = privacy.hasOtp,
        looksLikePasswordOrToken = privacy.hasPasswordOrToken,
        looksLikeBankAccount = privacy.hasBankAccount,
    )
}

private fun Float?.orZero(): Float = this ?: 0f
