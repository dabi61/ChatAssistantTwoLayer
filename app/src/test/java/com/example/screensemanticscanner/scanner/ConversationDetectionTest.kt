package com.example.screensemanticscanner.scanner

import com.example.screensemanticscanner.model.BlockSide
import com.example.screensemanticscanner.model.BlockTypeHint
import com.example.screensemanticscanner.model.CleanScreenContext
import com.example.screensemanticscanner.model.ConversationContext
import com.example.screensemanticscanner.model.ConversationKind
import com.example.screensemanticscanner.model.ConversationParticipantRole
import com.example.screensemanticscanner.model.ConversationSupportStatus
import com.example.screensemanticscanner.model.ParticipantNameSource
import com.example.screensemanticscanner.model.PrivacyLevel
import com.example.screensemanticscanner.model.PrivacyReport
import com.example.screensemanticscanner.model.RectData
import com.example.screensemanticscanner.model.RawAccessibilityNode
import com.example.screensemanticscanner.model.ScreenBlock
import com.example.screensemanticscanner.model.ScreenClassificationResult
import com.example.screensemanticscanner.model.ScanStatus
import com.example.screensemanticscanner.model.ScreenType
import com.example.screensemanticscanner.serialization.ScreenContextSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationDetectionTest {
    private val kindDetector = ConversationKindDetector()
    private val parser = ConversationParser()
    private val classifier = RuleBasedScreenClassifier()

    @Test
    fun cleanTitle_removesMessengerHeaderNoise() {
        assertEquals("dabi", TextSanitizer.cleanTitle("dabi, Đang hoạt động, Chi tiết chuỗi bài"))
        assertEquals("dabi", TextSanitizer.cleanTitle("dabi, Messenger, Cuộc gọi thoại, Gọi video"))
        assertNull(TextSanitizer.cleanTitle("Messenger"))
    }

    @Test
    fun directChat_hasTwoSidedMessages_isDirectConversation() {
        val rawBlocks = listOf(
            block("b1", "Bình, Cậu có phải là Bình lớp 9a2 không", 120, 300, 820, 390, BlockSide.LEFT),
            block("b2", "Nghĩa, đúng rùi", 780, 430, 1040, 520, BlockSide.RIGHT),
            block("b3", "Bình, Tớ muốn hỏi cậu về bài tập sáng nay ạ", 120, 560, 900, 660, BlockSide.LEFT),
        )

        val kind = kindDetector.detect(rawBlocks, title = "dabi")
        val cleanedBlocks = ScreenBlockCleaner().cleanForOutput(rawBlocks, ScreenType.CONVERSATION)
        val conversation = parser.parse(
            blocks = cleanedBlocks,
            classification = ScreenClassificationResult(ScreenType.CONVERSATION, 0.9f, emptyList()),
            kind = kind.kind,
            participantCountHint = kind.participantCountHint,
            participants = kind.participants,
        )

        assertEquals(ConversationKind.DIRECT, conversation?.kind)
        assertEquals(ConversationSupportStatus.SUPPORTED, conversation?.supportStatus)
        assertEquals(2, conversation?.participantCountHint)
        assertEquals(
            listOf("dabi"),
            conversation?.participants?.map { it.name },
        )
        assertEquals(ConversationParticipantRole.OTHER, conversation?.participants?.first()?.role)
        assertEquals(ParticipantNameSource.TITLE, conversation?.participants?.first()?.source)
        assertEquals("Cậu có phải là Bình lớp 9a2 không", conversation?.messages?.first()?.text)

        val context = directContext(conversation)
        assertEquals("conversation_scan_v1", context.schemaVersion)
        assertEquals(ScanStatus.SUPPORTED_DIRECT_CONVERSATION, context.scanStatus)
        assertEquals(ScreenType.CONVERSATION, context.screenType)
        assertTrue("direct_conversation_supported" in context.reasonCodes)
    }

    @Test
    fun directChatWithoutMessagePrefixes_usesTitleAsOtherParticipantName() {
        val rawBlocks = listOf(
            block("b1", "Cậu có phải là Bình lớp 9a2 không", 120, 300, 820, 390, BlockSide.LEFT),
            block("b2", "đúng rùi", 780, 430, 1040, 520, BlockSide.RIGHT),
            block("b3", "Tớ muốn hỏi cậu về bài tập sáng nay ạ", 120, 560, 900, 660, BlockSide.LEFT),
        )

        val kind = kindDetector.detect(rawBlocks, title = "dabi")

        assertEquals(ConversationKind.DIRECT, kind.kind)
        assertEquals(2, kind.participantCountHint)
        assertEquals(listOf("dabi"), kind.participants.map { it.name })
        assertEquals(ConversationParticipantRole.OTHER, kind.participants.first().role)
        assertEquals(ParticipantNameSource.TITLE, kind.participants.first().source)
    }

    @Test
    fun groupChat_hasThreeSpeakerPrefixes_isGroupConversation() {
        val rawBlocks = listOf(
            block("b1", "An, Mai đi học nhóm không?", 120, 300, 820, 390, BlockSide.LEFT),
            block("b2", "Nghĩa, Có nhé", 780, 430, 1040, 520, BlockSide.RIGHT),
            block("b3", "Bình, Tớ qua muộn chút", 120, 560, 760, 650, BlockSide.LEFT),
            block("b4", "An, Ok vậy hẹn 7h", 120, 690, 720, 780, BlockSide.LEFT),
        )

        val kind = kindDetector.detect(rawBlocks, title = "Nhóm học toán")

        assertEquals(ConversationKind.GROUP, kind.kind)
        assertEquals(3, kind.participantCountHint)
        assertEquals(emptyList<String>(), kind.participants.map { it.name })

        val context = groupUnsupportedContext(kind.participantCountHint)
        assertEquals(ScanStatus.UNSUPPORTED_GROUP_CHAT, context.scanStatus)
        assertEquals(ScreenType.CONVERSATION, context.screenType)
        assertEquals(ConversationKind.GROUP, context.conversation?.kind)
        assertEquals(ConversationSupportStatus.GROUP_CHAT_IN_DEVELOPMENT, context.conversation?.supportStatus)
        assertEquals(emptyList<ScreenBlock>(), context.blocks)
        assertEquals(emptyList<String>(), context.conversation?.participants?.map { it.name })
        assertEquals(emptyList<String>(), context.conversation?.messages?.mapNotNull { it.text })
        assertTrue("group_chat_not_supported_yet" in context.reasonCodes)
    }

    @Test
    fun browserArticleWithText_isNotConversation() {
        val blocks = listOf(
            block(
                id = "b1",
                text = "Kênh tin tức giải trí - Xã hội - Kenh14.vn",
                left = 0,
                top = 128,
                right = 1080,
                bottom = 260,
                side = BlockSide.CENTER,
                typeHint = BlockTypeHint.HEADER,
            ),
            block(
                id = "b2",
                text = "Sáng 1/5 tại Hà Nội, nhiều tuyến đường trung tâm vốn thường xuyên ùn tắc bỗng trở nên thông thoáng và vắng vẻ bất ngờ trong giờ cao điểm nghỉ lễ.",
                left = 42,
                top = 420,
                right = 1030,
                bottom = 600,
                side = BlockSide.CENTER,
            ),
            block(
                id = "b3",
                text = "Thời tiết đẹp, cảnh sắc nên thơ cùng loạt điểm check-in nổi bật đã khiến Huế trở thành lựa chọn hàng đầu dịp lễ.",
                left = 42,
                top = 700,
                right = 1030,
                bottom = 880,
                side = BlockSide.CENTER,
            ),
        )

        val result = classifier.classify(
            packageName = "com.android.chrome",
            blocks = blocks,
            nodes = listOf(webNode()),
            screenWidth = 1080,
            screenHeight = 2400,
        )

        assertEquals(ScreenType.NOT_CONVERSATION, result.screenType)

        val context = notConversationContext(result.reasons)
        assertEquals(ScanStatus.NOT_CONVERSATION, context.scanStatus)
        assertEquals(ScreenType.NOT_CONVERSATION, context.screenType)
        assertEquals(emptyList<ScreenBlock>(), context.blocks)
        assertNull(context.conversation)
        assertNull(context.webPage)
        assertTrue("not_conversation" in context.reasonCodes)
    }

    @Test
    fun serializer_includesRuntimeContractFields() {
        val json = ScreenContextSerializer().toJson(
            notConversationContext(reasonCodes = listOf("web_or_browser_signal", "not_conversation")),
        )

        assertTrue(json.contains(""""schemaVersion": "conversation_scan_v1""""))
        assertTrue(json.contains(""""scanStatus": "NOT_CONVERSATION""""))
        assertTrue(json.contains(""""reasonCodes": ["""))
    }

    private fun directContext(conversation: ConversationContext?): CleanScreenContext {
        return CleanScreenContext(
            scanStatus = ScanStatus.SUPPORTED_DIRECT_CONVERSATION,
            reasonCodes = listOf(
                "known_chat_package",
                "left_right_bubble_pattern",
                "direct_conversation_supported",
            ),
            screenType = ScreenType.CONVERSATION,
            confidence = 0.9f,
            packageName = "com.facebook.orca",
            appName = "Messenger",
            title = "dabi",
            blocks = emptyList(),
            conversation = conversation,
            webPage = null,
            privacy = safePrivacy(),
        )
    }

    private fun groupUnsupportedContext(participantCountHint: Int?): CleanScreenContext {
        return CleanScreenContext(
            scanStatus = ScanStatus.UNSUPPORTED_GROUP_CHAT,
            reasonCodes = listOf(
                "known_chat_package",
                "group_chat_detected",
                "group_chat_not_supported_yet",
            ),
            screenType = ScreenType.CONVERSATION,
            confidence = 0.9f,
            packageName = "com.facebook.orca",
            appName = "Messenger",
            title = null,
            blocks = emptyList(),
            conversation = ConversationContext(
                kind = ConversationKind.GROUP,
                supportStatus = ConversationSupportStatus.GROUP_CHAT_IN_DEVELOPMENT,
                statusMessage = "Tính năng quét nhóm chat đang trong quá trình phát triển",
                participantCountHint = participantCountHint,
                participants = emptyList(),
                messages = emptyList(),
            ),
            webPage = null,
            privacy = safePrivacy(),
        )
    }

    private fun notConversationContext(reasonCodes: List<String>): CleanScreenContext {
        return CleanScreenContext(
            scanStatus = ScanStatus.NOT_CONVERSATION,
            reasonCodes = reasonCodes.distinct(),
            screenType = ScreenType.NOT_CONVERSATION,
            confidence = 0.8f,
            packageName = "com.android.chrome",
            appName = "Chrome",
            title = null,
            blocks = emptyList(),
            conversation = null,
            webPage = null,
            privacy = safePrivacy(),
        )
    }

    private fun safePrivacy(): PrivacyReport {
        return PrivacyReport(
            privacyLevel = PrivacyLevel.SAFE,
            redacted = false,
            findings = emptyList(),
        )
    }

    private fun block(
        id: String,
        text: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        side: BlockSide,
        typeHint: BlockTypeHint = BlockTypeHint.POSSIBLE_MESSAGE,
    ): ScreenBlock {
        val width = right - left
        val height = bottom - top
        return ScreenBlock(
            id = id,
            texts = listOf(text),
            mergedText = text,
            bounds = RectData(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                width = width,
                height = height,
                centerX = left + width / 2,
                centerY = top + height / 2,
            ),
            side = side,
            typeHint = typeHint,
            sourceNodeIds = listOf("n$id"),
            confidence = 0.92f,
        )
    }

    private fun webNode(): RawAccessibilityNode {
        return RawAccessibilityNode(
            id = "n1",
            index = 0,
            depth = 0,
            text = null,
            contentDescription = null,
            className = "android.webkit.WebView",
            viewIdResourceName = null,
            packageName = "com.android.chrome",
            bounds = RectData(
                left = 0,
                top = 0,
                right = 1080,
                bottom = 2400,
                width = 1080,
                height = 2400,
                centerX = 540,
                centerY = 1200,
            ),
            isClickable = false,
            isEditable = false,
            isScrollable = true,
            isEnabled = true,
            isFocused = false,
            childCount = 3,
        )
    }
}
