package com.example.screensemanticscanner.preprocess

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RawScreenJson(
    val screenType: String? = null,
    val confidence: Float? = null,
    val packageName: String? = null,
    val appName: String? = null,
    val title: String? = null,
    val screenWidth: Int? = null,
    val screenHeight: Int? = null,
    val blocks: List<RawBlockJson> = emptyList(),
    val conversation: RawConversationJson? = null,
    val privacy: RawPrivacyJson? = null,
)

@Serializable
data class RawBlockJson(
    val id: String? = null,
    val texts: List<String> = emptyList(),
    val mergedText: String? = null,
    val bounds: RawBoundsJson? = null,
    val side: String? = null,
    val typeHint: String? = null,
    val sourceNodeIds: List<String> = emptyList(),
    val confidence: Float? = null,
)

@Serializable
data class RawBoundsJson(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val width: Int = (right - left).coerceAtLeast(0),
    val height: Int = (bottom - top).coerceAtLeast(0),
    val centerX: Int = left + width / 2,
    val centerY: Int = top + height / 2,
) {
    fun isValid(): Boolean = right > left && bottom > top && width > 0 && height > 0
}

@Serializable
data class RawConversationJson(
    val messages: List<RawConversationMessageJson> = emptyList(),
)

@Serializable
data class RawConversationMessageJson(
    val sender: String? = null,
    val type: String? = null,
    val text: String? = null,
    val label: String? = null,
    val duration: String? = null,
    val bounds: RawBoundsJson? = null,
    val confidence: Float? = null,
)

@Serializable
data class RawPrivacyJson(
    val privacyLevel: String? = null,
    val redacted: Boolean = false,
    val findings: List<RawPrivacyFindingJson> = emptyList(),
)

@Serializable
data class RawPrivacyFindingJson(
    val type: String? = null,
    val originalValueHash: String? = null,
    val replacement: String? = null,
    val level: String? = null,
)

@Serializable
data class PreprocessErrorJson(
    @SerialName("schema_version")
    val schemaVersion: String = ScreenFeatures.SCHEMA_VERSION,
    val error: String,
    val warnings: List<String>,
)
