package com.example.screensemanticscanner.preprocess

class PreprocessorResultValidator {
    fun validate(features: ScreenFeatures): List<String> {
        val warnings = mutableListOf<String>()
        if (features.schemaVersion != ScreenFeatures.SCHEMA_VERSION) {
            warnings += "invalid_schema_version"
        }
        if (features.privacy.riskLevel == PrivacyRiskLevel.BLOCKED && features.modelRouting.shouldCallServerModel) {
            warnings += "blocked_privacy_must_not_call_server"
        }
        features.blocks.forEach { block ->
            if (block.textNormalized.isNullOrBlank() && block.includeForModel) {
                warnings += "included_block_has_blank_text:${block.id}"
            }
            if (block.bounds.width <= 0 || block.bounds.height <= 0) {
                warnings += "invalid_bounds:${block.id}"
            }
        }
        return warnings.distinct()
    }
}
