package com.example.screensemanticscanner.preprocess

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ScreenFeatures(
    @SerialName("schema_version")
    val schemaVersion: String = SCHEMA_VERSION,
    @SerialName("request_id")
    val requestId: String,
    @SerialName("timestamp_ms")
    val timestampMs: Long,
    @SerialName("package")
    val packageInfo: PackageInfoFeatures,
    val screen: ScreenCandidateFeatures,
    val layout: LayoutSummaryFeatures,
    val blocks: List<BlockFeaturesOutput>,
    val privacy: PrivacyFeatures,
    @SerialName("model_routing")
    val modelRouting: ModelRoutingFeatures,
    val debug: DebugFeatures,
) {
    companion object {
        const val SCHEMA_VERSION = "screen_features_v1"
    }
}

@Serializable
data class PackageInfoFeatures(
    val name: String?,
    val hash: String,
    @SerialName("category_guess")
    val categoryGuess: PackageCategory,
    @SerialName("is_known_chat_app")
    val isKnownChatApp: Boolean,
)

@Serializable
data class ScreenCandidateFeatures(
    @SerialName("candidate_type")
    val candidateType: CandidateScreenType,
    @SerialName("candidate_confidence")
    val candidateConfidence: Float,
    @SerialName("reason_codes")
    val reasonCodes: List<String>,
    @SerialName("is_supported_candidate")
    val isSupportedCandidate: Boolean,
)

@Serializable
data class LayoutSummaryFeatures(
    @SerialName("screen_width")
    val screenWidth: Int,
    @SerialName("screen_height")
    val screenHeight: Int,
    @SerialName("block_count_raw")
    val blockCountRaw: Int,
    @SerialName("block_count_after_filter")
    val blockCountAfterFilter: Int,
    @SerialName("left_block_count")
    val leftBlockCount: Int,
    @SerialName("right_block_count")
    val rightBlockCount: Int,
    @SerialName("center_block_count")
    val centerBlockCount: Int,
    @SerialName("message_like_block_count")
    val messageLikeBlockCount: Int,
    @SerialName("system_like_block_count")
    val systemLikeBlockCount: Int,
    @SerialName("sensitive_like_block_count")
    val sensitiveLikeBlockCount: Int,
)

@Serializable
data class BlockFeaturesOutput(
    val id: String,
    val text: String?,
    @SerialName("text_normalized")
    val textNormalized: String?,
    @SerialName("text_masked")
    val textMasked: String?,
    @SerialName("include_for_model")
    val includeForModel: Boolean,
    @SerialName("pre_label")
    val preLabel: BlockPreLabel,
    val side: FeatureSide,
    @SerialName("sender_hint")
    val senderHint: SenderHint,
    val bounds: FeatureBounds,
    val features: BlockRuleFeatures,
    @SerialName("privacy_findings")
    val privacyFindings: List<PrivacyFindingFeatures>,
    val source: BlockSourceFeatures,
)

@Serializable
data class FeatureBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val width: Int,
    val height: Int,
    val centerX: Int,
    val centerY: Int,
) {
    companion object {
        fun from(raw: RawBoundsJson): FeatureBounds {
            return FeatureBounds(
                left = raw.left,
                top = raw.top,
                right = raw.right,
                bottom = raw.bottom,
                width = raw.width,
                height = raw.height,
                centerX = raw.centerX,
                centerY = raw.centerY,
            )
        }
    }
}

@Serializable
data class BlockRuleFeatures(
    @SerialName("text_length")
    val textLength: Int,
    @SerialName("word_count")
    val wordCount: Int,
    @SerialName("center_x_ratio")
    val centerXRatio: Float,
    @SerialName("top_ratio")
    val topRatio: Float,
    @SerialName("width_ratio")
    val widthRatio: Float,
    @SerialName("height_ratio")
    val heightRatio: Float,
    @SerialName("is_near_top")
    val isNearTop: Boolean,
    @SerialName("is_near_bottom")
    val isNearBottom: Boolean,
    @SerialName("is_short_text")
    val isShortText: Boolean,
    @SerialName("is_long_text")
    val isLongText: Boolean,
    @SerialName("looks_like_timestamp")
    val looksLikeTimestamp: Boolean,
    @SerialName("looks_like_system_event")
    val looksLikeSystemEvent: Boolean,
    @SerialName("looks_like_message")
    val looksLikeMessage: Boolean,
    @SerialName("looks_like_button")
    val looksLikeButton: Boolean,
    @SerialName("looks_like_input")
    val looksLikeInput: Boolean,
    @SerialName("looks_like_money")
    val looksLikeMoney: Boolean,
    @SerialName("looks_like_phone")
    val looksLikePhone: Boolean,
    @SerialName("looks_like_email")
    val looksLikeEmail: Boolean,
    @SerialName("looks_like_otp")
    val looksLikeOtp: Boolean,
    @SerialName("looks_like_password_or_token")
    val looksLikePasswordOrToken: Boolean,
    @SerialName("looks_like_bank_account")
    val looksLikeBankAccount: Boolean,
)

@Serializable
data class PrivacyFindingFeatures(
    val type: String,
    @SerialName("value_hash")
    val valueHash: String,
    val replacement: String,
    @SerialName("risk_level")
    val riskLevel: PrivacyRiskLevel,
)

@Serializable
data class BlockSourceFeatures(
    @SerialName("source_node_ids")
    val sourceNodeIds: List<String>,
    @SerialName("original_type_hint")
    val originalTypeHint: String?,
    @SerialName("original_confidence")
    val originalConfidence: Float,
)

@Serializable
data class PrivacyFeatures(
    @SerialName("risk_level")
    val riskLevel: PrivacyRiskLevel,
    @SerialName("should_block_remote_processing")
    val shouldBlockRemoteProcessing: Boolean,
    val redacted: Boolean,
    val findings: List<PrivacyFindingFeatures>,
)

@Serializable
data class ModelRoutingFeatures(
    @SerialName("should_call_local_model")
    val shouldCallLocalModel: Boolean,
    @SerialName("should_call_server_model")
    val shouldCallServerModel: Boolean,
    val reason: String,
)

@Serializable
data class DebugFeatures(
    @SerialName("removed_blocks")
    val removedBlocks: List<String>,
    val warnings: List<String>,
)

@Serializable
enum class PackageCategory {
    MESSAGING,
    SOCIAL,
    BANKING,
    SHOPPING,
    BROWSER,
    VIDEO,
    SYSTEM,
    UNKNOWN,
}

@Serializable
enum class CandidateScreenType {
    CONVERSATION,
    SOCIAL_FEED,
    WEB_PAGE,
    FORM,
    BANKING,
    SHOPPING,
    VIDEO,
    SETTINGS,
    SENSITIVE,
    UNKNOWN,
}

@Serializable
enum class FeatureSide {
    LEFT,
    RIGHT,
    CENTER,
    FULL_WIDTH,
    UNKNOWN,
}

@Serializable
enum class SenderHint {
    ME,
    OTHER,
    SYSTEM,
    UNKNOWN,
}

@Serializable
enum class BlockPreLabel {
    TEXT_MESSAGE_CANDIDATE,
    SYSTEM_TIMESTAMP,
    SYSTEM_EVENT,
    MEDIA_STICKER,
    MEDIA_IMAGE,
    MEDIA_AUDIO,
    INPUT_FIELD,
    BUTTON,
    TITLE,
    APP_BAR,
    NAVIGATION,
    ADVERTISEMENT,
    PRICE,
    PRODUCT,
    USERNAME,
    UNKNOWN,
}

@Serializable
enum class PrivacyRiskLevel {
    SAFE,
    LOW,
    MEDIUM,
    HIGH,
    BLOCKED,
}
