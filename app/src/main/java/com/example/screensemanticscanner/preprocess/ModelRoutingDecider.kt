package com.example.screensemanticscanner.preprocess

class ModelRoutingDecider {
    fun decide(
        screen: ScreenCandidateFeatures,
        privacy: PrivacyFeatures,
        blocks: List<BlockFeaturesOutput>,
    ): ModelRoutingFeatures {
        val includedTextCount = blocks.count { it.includeForModel }
        val shouldCallLocal = when {
            privacy.riskLevel == PrivacyRiskLevel.BLOCKED -> true
            screen.candidateType == CandidateScreenType.CONVERSATION && screen.candidateConfidence < 0.95f -> true
            screen.candidateType == CandidateScreenType.UNKNOWN && includedTextCount > 0 -> true
            screen.candidateType == CandidateScreenType.SENSITIVE && includedTextCount > 0 -> true
            else -> false
        }
        val reason = when {
            privacy.riskLevel == PrivacyRiskLevel.BLOCKED -> "local_only_due_to_sensitive_data"
            screen.candidateType == CandidateScreenType.UNKNOWN && includedTextCount > 0 -> "ambiguous_screen_needs_local_model"
            screen.candidateType == CandidateScreenType.CONVERSATION && shouldCallLocal -> "conversation_needs_semantic_normalization"
            !shouldCallLocal -> "no_local_model_needed"
            else -> "local_model_allowed"
        }
        return ModelRoutingFeatures(
            shouldCallLocalModel = shouldCallLocal,
            shouldCallServerModel = false,
            reason = reason,
        )
    }
}
