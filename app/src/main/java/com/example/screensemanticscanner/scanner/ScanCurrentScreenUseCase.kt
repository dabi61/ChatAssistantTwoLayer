package com.example.screensemanticscanner.scanner

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.example.screensemanticscanner.model.BlockTypeHint
import com.example.screensemanticscanner.model.CleanScreenContext
import com.example.screensemanticscanner.model.ConversationContext
import com.example.screensemanticscanner.model.ConversationKind
import com.example.screensemanticscanner.model.ConversationSupportStatus
import com.example.screensemanticscanner.model.PrivacyLevel
import com.example.screensemanticscanner.model.PrivacyReport
import com.example.screensemanticscanner.model.ScanResult
import com.example.screensemanticscanner.model.ScanStatus
import com.example.screensemanticscanner.model.ScreenBlock
import com.example.screensemanticscanner.model.ScreenType
import com.example.screensemanticscanner.privacy.PrivacyGuard
import com.example.screensemanticscanner.serialization.ScreenContextSerializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ScanCurrentScreenUseCase(
    private val context: Context,
    private val collector: AccessibilityNodeCollector = AccessibilityNodeCollector(),
    private val noiseFilter: NodeNoiseFilter = NodeNoiseFilter(),
    private val grouper: VisualBlockGrouper = VisualBlockGrouper(),
    private val classifier: RuleBasedScreenClassifier = RuleBasedScreenClassifier(),
    private val blockCleaner: ScreenBlockCleaner = ScreenBlockCleaner(),
    private val conversationKindDetector: ConversationKindDetector = ConversationKindDetector(),
    private val conversationParser: ConversationParser = ConversationParser(),
    private val webPageParser: WebPageParser = WebPageParser(),
    private val privacyGuard: PrivacyGuard = PrivacyGuard(),
    private val serializer: ScreenContextSerializer = ScreenContextSerializer(),
) {
    suspend fun execute(
        root: AccessibilityNodeInfo,
        packageName: String,
        screenWidth: Int,
        screenHeight: Int,
    ): ScanResult {
        return try {
            val snapshot = collector.collect(
                root = root,
                packageName = packageName,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
            )

            withContext(Dispatchers.Default) {
                val usefulNodes = noiseFilter.filter(snapshot)
                val blocks = grouper.group(
                    usefulNodes = usefulNodes,
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                )
                val classification = classifier.classify(
                    packageName = packageName,
                    blocks = blocks,
                    nodes = snapshot.nodes,
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                )
                val appName = resolveAppName(packageName)
                if (classification.screenType != ScreenType.CONVERSATION) {
                    val notConversationContext = CleanScreenContext(
                        scanStatus = ScanStatus.NOT_CONVERSATION,
                        reasonCodes = reasonCodes(
                            classification.reasons,
                            "not_conversation",
                        ),
                        screenType = ScreenType.NOT_CONVERSATION,
                        confidence = classification.confidence,
                        packageName = packageName,
                        appName = appName,
                        title = null,
                        blocks = emptyList(),
                        conversation = null,
                        webPage = null,
                        privacy = PrivacyReport(
                            privacyLevel = PrivacyLevel.SAFE,
                            redacted = false,
                            findings = emptyList(),
                        ),
                    )
                    return@withContext ScanResult.Success(
                        context = notConversationContext,
                        json = serializer.toJson(notConversationContext),
                    )
                }
                val title = inferTitle(classification.screenType, blocks, null)
                val conversationKind = conversationKindDetector.detect(
                    blocks = blocks,
                    title = title,
                )
                if (conversationKind.kind == ConversationKind.GROUP) {
                    val groupContext = CleanScreenContext(
                        scanStatus = ScanStatus.UNSUPPORTED_GROUP_CHAT,
                        reasonCodes = reasonCodes(
                            classification.reasons,
                            "group_chat_detected",
                            "group_chat_not_supported_yet",
                        ),
                        screenType = ScreenType.CONVERSATION,
                        confidence = classification.confidence,
                        packageName = packageName,
                        appName = appName,
                        title = null,
                        blocks = emptyList(),
                        conversation = ConversationContext(
                            kind = ConversationKind.GROUP,
                            supportStatus = ConversationSupportStatus.GROUP_CHAT_IN_DEVELOPMENT,
                            statusMessage = GROUP_CHAT_IN_DEVELOPMENT_MESSAGE,
                            participantCountHint = conversationKind.participantCountHint,
                            participants = emptyList(),
                            messages = emptyList(),
                        ),
                        webPage = null,
                        privacy = PrivacyReport(
                            privacyLevel = PrivacyLevel.SAFE,
                            redacted = false,
                            findings = emptyList(),
                        ),
                    )
                    return@withContext ScanResult.Success(
                        context = groupContext,
                        json = serializer.toJson(groupContext),
                    )
                }
                val outputBlocks = blockCleaner.cleanForOutput(
                    blocks = blocks,
                    screenType = classification.screenType,
                )
                val conversation = conversationParser.parse(
                    blocks = outputBlocks,
                    classification = classification,
                    kind = conversationKind.kind,
                    supportStatus = ConversationSupportStatus.SUPPORTED,
                    statusMessage = null,
                    participantCountHint = conversationKind.participantCountHint,
                    participants = conversationKind.participants,
                )

                val rawContext = CleanScreenContext(
                    scanStatus = ScanStatus.SUPPORTED_DIRECT_CONVERSATION,
                    reasonCodes = reasonCodes(
                        classification.reasons,
                        "direct_conversation_supported",
                    ),
                    screenType = classification.screenType,
                    confidence = classification.confidence,
                    packageName = packageName,
                    appName = appName,
                    title = title,
                    blocks = outputBlocks,
                    conversation = conversation,
                    webPage = null,
                    privacy = PrivacyReport(
                        privacyLevel = PrivacyLevel.SAFE,
                        redacted = false,
                        findings = emptyList(),
                    ),
                )

                val guardedContext = privacyGuard.apply(rawContext)
                ScanResult.Success(
                    context = guardedContext,
                    json = serializer.toJson(guardedContext),
                )
            }
        } catch (error: Throwable) {
            ScanResult.Error(error.message ?: "Scan failed")
        }
    }

    private fun inferTitle(
        screenType: ScreenType,
        blocks: List<ScreenBlock>,
        webTitle: String?,
    ): String? {
        if (screenType == ScreenType.WEB_PAGE && !webTitle.isNullOrBlank()) return webTitle
        return blocks
            .firstOrNull { it.typeHint == BlockTypeHint.HEADER && it.mergedText.isNotBlank() }
            ?.mergedText
            ?.let(TextSanitizer::cleanTitle)
    }

    private fun resolveAppName(packageName: String): String? {
        return try {
            val packageManager = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= 33) {
                packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
            packageManager.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun reasonCodes(
        base: List<String>,
        vararg extra: String,
    ): List<String> {
        return (base + extra.asList())
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private companion object {
        const val GROUP_CHAT_IN_DEVELOPMENT_MESSAGE =
            "Tính năng quét nhóm chat đang trong quá trình phát triển"
    }
}
