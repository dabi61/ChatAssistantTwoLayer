package com.example.screensemanticscanner.preprocess

class ScreenCandidateClassifier {
    fun classify(
        raw: RawScreenJson,
        packageInfo: PackageInfoFeatures,
        blocks: List<BlockFeaturesOutput>,
        privacy: PrivacyFeatures,
    ): ScreenCandidateFeatures {
        val reasons = mutableListOf<String>()
        val messageBlocks = blocks.filter { it.features.looksLikeMessage }
        val hasLeftMessage = messageBlocks.any { it.side == FeatureSide.LEFT }
        val hasRightMessage = messageBlocks.any { it.side == FeatureSide.RIGHT }
        val hasSystem = blocks.any {
            it.preLabel == BlockPreLabel.SYSTEM_TIMESTAMP || it.preLabel == BlockPreLabel.SYSTEM_EVENT
        }
        val hasInputNearBottom = blocks.any {
            it.preLabel == BlockPreLabel.INPUT_FIELD && it.features.isNearBottom
        }
        val verticalOrder = blocks.zipWithNext().count { (a, b) -> a.bounds.top <= b.bounds.top }
            .toFloat() / (blocks.size - 1).coerceAtLeast(1)
        val textDensityLooksChat = messageBlocks.size >= 3 &&
            messageBlocks.map { it.features.wordCount }.average().let { it in 1.0..18.0 }

        var conversationScore = 0f
        if (packageInfo.isKnownChatApp) {
            conversationScore += 0.25f
            reasons += "known_chat_package"
        }
        if (hasLeftMessage && hasRightMessage) {
            conversationScore += 0.20f
            reasons += "left_right_message_pattern"
        }
        if (messageBlocks.size >= 3) {
            conversationScore += 0.15f
            reasons += "message_like_block_count_ge_3"
        }
        if (hasSystem) {
            conversationScore += 0.10f
            reasons += "has_system_timestamp_or_event"
        }
        if (verticalOrder >= 0.90f && blocks.size >= 4) {
            conversationScore += 0.10f
            reasons += "vertical_ordered_blocks"
        }
        if (hasInputNearBottom) {
            conversationScore += 0.10f
            reasons += "input_field_near_bottom"
        }
        if (textDensityLooksChat) {
            conversationScore += 0.10f
            reasons += "chat_text_density"
        }

        if (packageInfo.categoryGuess == PackageCategory.BANKING || privacy.riskLevel.atLeast(PrivacyRiskLevel.HIGH)) {
            val type = if (packageInfo.categoryGuess == PackageCategory.BANKING) {
                CandidateScreenType.BANKING
            } else {
                CandidateScreenType.SENSITIVE
            }
            return ScreenCandidateFeatures(
                candidateType = type,
                candidateConfidence = 0.90f,
                reasonCodes = (reasons + "sensitive_or_banking_screen").distinct(),
                isSupportedCandidate = false,
            )
        }

        val longTextBlocks = blocks.count { it.features.isLongText }
        val urlRegex = Regex("""(?i)https?://|([a-z0-9-]+\.)+[a-z]{2,}""")
        val hasUrl = blocks.any { urlRegex.containsMatchIn(it.textNormalized.orEmpty()) }
        if (packageInfo.categoryGuess == PackageCategory.BROWSER && (longTextBlocks > 0 || hasUrl)) {
            return ScreenCandidateFeatures(
                candidateType = CandidateScreenType.WEB_PAGE,
                candidateConfidence = 0.82f,
                reasonCodes = (reasons + "browser_package_with_web_text").distinct(),
                isSupportedCandidate = true,
            )
        }

        val priceCount = blocks.count { it.preLabel == BlockPreLabel.PRICE }
        val productCount = blocks.count { it.preLabel == BlockPreLabel.PRODUCT }
        val buyButton = blocks.any {
            it.preLabel == BlockPreLabel.BUTTON &&
                it.textNormalized?.contains(Regex("""(?i)mua ngay|buy now|thêm vào giỏ|add to cart""")) == true
        }
        if (packageInfo.categoryGuess == PackageCategory.SHOPPING || (priceCount > 0 && (productCount > 0 || buyButton))) {
            return ScreenCandidateFeatures(
                candidateType = CandidateScreenType.SHOPPING,
                candidateConfidence = 0.78f,
                reasonCodes = (reasons + "shopping_price_product_pattern").distinct(),
                isSupportedCandidate = true,
            )
        }

        if (conversationScore >= 0.75f) {
            return ScreenCandidateFeatures(
                candidateType = CandidateScreenType.CONVERSATION,
                candidateConfidence = conversationScore.coerceAtMost(0.98f),
                reasonCodes = reasons.distinct(),
                isSupportedCandidate = true,
            )
        }

        if (conversationScore >= 0.45f) {
            return ScreenCandidateFeatures(
                candidateType = CandidateScreenType.UNKNOWN,
                candidateConfidence = conversationScore,
                reasonCodes = (reasons + "ambiguous_conversation_score").distinct(),
                isSupportedCandidate = true,
            )
        }

        val fallbackType = when (packageInfo.categoryGuess) {
            PackageCategory.VIDEO -> CandidateScreenType.VIDEO
            PackageCategory.SOCIAL -> CandidateScreenType.SOCIAL_FEED
            PackageCategory.BROWSER -> CandidateScreenType.WEB_PAGE
            PackageCategory.SHOPPING -> CandidateScreenType.SHOPPING
            PackageCategory.BANKING -> CandidateScreenType.BANKING
            PackageCategory.SYSTEM -> CandidateScreenType.SETTINGS
            else -> raw.screenType?.uppercase()?.toCandidateOrNull() ?: CandidateScreenType.UNKNOWN
        }

        return ScreenCandidateFeatures(
            candidateType = fallbackType.takeUnless { it == CandidateScreenType.CONVERSATION } ?: CandidateScreenType.UNKNOWN,
            candidateConfidence = if (fallbackType == CandidateScreenType.UNKNOWN) 0.25f else 0.55f,
            reasonCodes = reasons.ifEmpty { listOf("fallback_category_guess") },
            isSupportedCandidate = fallbackType != CandidateScreenType.BANKING,
        )
    }

    private fun String.toCandidateOrNull(): CandidateScreenType? {
        return runCatching { CandidateScreenType.valueOf(this) }.getOrNull()
    }
}

private fun PrivacyRiskLevel.atLeast(other: PrivacyRiskLevel): Boolean = riskRank(this) >= riskRank(other)

private fun riskRank(risk: PrivacyRiskLevel): Int {
    return when (risk) {
        PrivacyRiskLevel.SAFE -> 0
        PrivacyRiskLevel.LOW -> 1
        PrivacyRiskLevel.MEDIUM -> 2
        PrivacyRiskLevel.HIGH -> 3
        PrivacyRiskLevel.BLOCKED -> 4
    }
}
