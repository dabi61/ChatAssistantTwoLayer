package com.example.screensemanticscanner.model

import android.graphics.Rect
import kotlinx.serialization.Serializable

@Serializable
data class AccessibilitySnapshot(
    val packageName: String,
    val appName: String?,
    val timestamp: Long,
    val screenWidth: Int,
    val screenHeight: Int,
    val nodes: List<RawAccessibilityNode>,
)

@Serializable
data class RawAccessibilityNode(
    val id: String,
    val index: Int,
    val depth: Int,
    val text: String?,
    val contentDescription: String?,
    val className: String?,
    val viewIdResourceName: String?,
    val packageName: String?,
    val bounds: RectData,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val isEnabled: Boolean,
    val isFocused: Boolean,
    val childCount: Int,
)

@Serializable
data class RectData(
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
        fun from(rect: Rect): RectData {
            val width = (rect.right - rect.left).coerceAtLeast(0)
            val height = (rect.bottom - rect.top).coerceAtLeast(0)
            return RectData(
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom,
                width = width,
                height = height,
                centerX = rect.left + width / 2,
                centerY = rect.top + height / 2,
            )
        }
    }
}

@Serializable
data class ScreenBlock(
    val id: String,
    val texts: List<String>,
    val mergedText: String,
    val bounds: RectData,
    val side: BlockSide,
    val typeHint: BlockTypeHint,
    val sourceNodeIds: List<String>,
    val confidence: Float,
)

@Serializable
enum class BlockSide {
    LEFT,
    RIGHT,
    CENTER,
    UNKNOWN,
}

@Serializable
enum class BlockTypeHint {
    POSSIBLE_MESSAGE,
    INPUT_BAR,
    HEADER,
    TOOLBAR,
    BUTTON,
    MEDIA_IMAGE,
    MEDIA_VOICE,
    MEDIA_STICKER,
    MEDIA_VIDEO,
    LINK,
    SYSTEM,
    UNKNOWN,
}

@Serializable
enum class ScreenType {
    CONVERSATION,
    NOT_CONVERSATION,
    WEB_PAGE,
    APP_SCREEN,
    UNKNOWN,
}

@Serializable
data class CleanScreenContext(
    val schemaVersion: String = SCHEMA_VERSION,
    val scanStatus: ScanStatus,
    val reasonCodes: List<String>,
    val screenType: ScreenType,
    val confidence: Float,
    val packageName: String,
    val appName: String?,
    val title: String?,
    val blocks: List<ScreenBlock>,
    val conversation: ConversationContext?,
    val webPage: WebPageContext?,
    val privacy: PrivacyReport,
) {
    companion object {
        const val SCHEMA_VERSION = "conversation_scan_v1"
    }
}

@Serializable
enum class ScanStatus {
    SUPPORTED_DIRECT_CONVERSATION,
    UNSUPPORTED_GROUP_CHAT,
    NOT_CONVERSATION,
}

@Serializable
data class ConversationContext(
    val kind: ConversationKind = ConversationKind.UNKNOWN,
    val supportStatus: ConversationSupportStatus = ConversationSupportStatus.SUPPORTED,
    val statusMessage: String? = null,
    val participantCountHint: Int? = null,
    val participants: List<ConversationParticipant> = emptyList(),
    val messages: List<ParsedMessage>,
)

@Serializable
enum class ConversationKind {
    DIRECT,
    GROUP,
    UNKNOWN,
}

@Serializable
enum class ConversationSupportStatus {
    SUPPORTED,
    GROUP_CHAT_IN_DEVELOPMENT,
}

@Serializable
data class ConversationParticipant(
    val name: String,
    val role: ConversationParticipantRole,
    val source: ParticipantNameSource,
    val confidence: Float,
)

@Serializable
enum class ConversationParticipantRole {
    ME,
    OTHER,
    UNKNOWN,
}

@Serializable
enum class ParticipantNameSource {
    TITLE,
}

@Serializable
data class ParsedMessage(
    val sender: MessageSender,
    val type: MessageType,
    val text: String?,
    val label: String?,
    val duration: String?,
    val bounds: RectData,
    val confidence: Float,
)

@Serializable
enum class MessageSender {
    ME,
    OTHER,
    SYSTEM,
    UNKNOWN,
}

@Serializable
enum class MessageType {
    TEXT,
    IMAGE,
    VOICE,
    STICKER,
    VIDEO,
    LINK,
    SYSTEM,
    UNKNOWN,
}

@Serializable
data class WebPageContext(
    val title: String?,
    val urlLikeText: String?,
    val mainTexts: List<String>,
    val links: List<String>,
)

@Serializable
data class PrivacyReport(
    val privacyLevel: PrivacyLevel,
    val redacted: Boolean,
    val findings: List<PrivacyFinding>,
)

@Serializable
enum class PrivacyLevel {
    SAFE,
    PERSONAL,
    SENSITIVE,
    BLOCK_CLOUD,
}

@Serializable
data class PrivacyFinding(
    val type: String,
    val originalValueHash: String,
    val replacement: String,
    val level: PrivacyLevel,
)

data class ScreenClassificationResult(
    val screenType: ScreenType,
    val confidence: Float,
    val reasons: List<String>,
)

sealed class ScanResult {
    data class Success(
        val context: CleanScreenContext,
        val json: String,
    ) : ScanResult()

    data class Error(
        val message: String,
    ) : ScanResult()
}
