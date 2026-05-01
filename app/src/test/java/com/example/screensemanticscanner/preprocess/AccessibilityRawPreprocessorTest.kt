package com.example.screensemanticscanner.preprocess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityRawPreprocessorTest {
    private val preprocessor = AccessibilityRawPreprocessor()

    @Test
    fun messengerChatScreenLabelsMessagesTimestampAndSticker() {
        val result = preprocessor.preprocess(
            RawScreenJson(
                screenType = "CONVERSATION",
                confidence = 0.74f,
                packageName = "com.facebook.orca",
                blocks = listOf(
                    block("b1", "23 THG 2 LÚC 15:55", 395, 100, 684, 143, "CENTER", "SYSTEM"),
                    block("b2", "Tớ muốn hỏi cậu về bài tập sáng nay ạ", 138, 180, 878, 275, "LEFT", "POSSIBLE_MESSAGE"),
                    block("b3", "đúng rùi", 843, 300, 1059, 395, "RIGHT", "POSSIBLE_MESSAGE"),
                    block("b4", "bài nào thế cậu", 711, 410, 1059, 505, "RIGHT", "POSSIBLE_MESSAGE"),
                    block("b5", "Bạn đã gửi Nhãn dán ngón cái giơ lên", 964, 540, 1059, 635, "RIGHT", "MEDIA_STICKER"),
                    block("b6", "Nhập tin nhắn", 424, 1880, 870, 1970, "CENTER", "INPUT_BAR"),
                ),
            ),
        )

        assertEquals(debugSummary(result), CandidateScreenType.CONVERSATION, result.screen.candidateType)
        assertEquals(BlockPreLabel.SYSTEM_TIMESTAMP, result.blocks.first { it.id == "b1" }.preLabel)
        assertEquals(BlockPreLabel.MEDIA_STICKER, result.blocks.first { it.id == "b5" }.preLabel)
        assertEquals(BlockPreLabel.TEXT_MESSAGE_CANDIDATE, result.blocks.first { it.id == "b2" }.preLabel)
        assertEquals(SenderHint.OTHER, result.blocks.first { it.id == "b2" }.senderHint)
        assertEquals(SenderHint.ME, result.blocks.first { it.id == "b3" }.senderHint)
    }

    @Test
    fun shoppingScreenDoesNotBecomeConversation() {
        val result = preprocessor.preprocess(
            RawScreenJson(
                packageName = "com.shopee.vn",
                blocks = listOf(
                    block("p1", "Áo khoác chống nắng nữ", 40, 160, 760, 230, "CENTER", "UNKNOWN"),
                    block("p2", "129.000₫", 40, 250, 300, 310, "LEFT", "UNKNOWN"),
                    block("p3", "Mua ngay", 700, 1820, 1040, 1920, "RIGHT", "BUTTON"),
                ),
            ),
        )

        assertEquals(CandidateScreenType.SHOPPING, result.screen.candidateType)
        assertEquals(0, result.layout.messageLikeBlockCount)
        assertEquals(BlockPreLabel.PRICE, result.blocks.first { it.id == "p2" }.preLabel)
        assertEquals(BlockPreLabel.BUTTON, result.blocks.first { it.id == "p3" }.preLabel)
    }

    @Test
    fun otpScreenBlocksRemoteProcessingAndMasksOtp() {
        val result = preprocessor.preprocess(
            RawScreenJson(
                packageName = "com.bank.example",
                blocks = listOf(
                    block("otp", "Mã OTP của bạn là 123456", 80, 400, 980, 500, "CENTER", "UNKNOWN"),
                ),
            ),
        )

        assertEquals(PrivacyRiskLevel.BLOCKED, result.privacy.riskLevel)
        assertTrue(result.privacy.shouldBlockRemoteProcessing)
        assertTrue(result.blocks.first().textMasked!!.contains("[OTP_BLOCKED]"))
        assertFalse(result.modelRouting.shouldCallServerModel)
    }

    @Test
    fun chromeWebPageIsNotConversation() {
        val result = preprocessor.preprocess(
            RawScreenJson(
                packageName = "com.android.chrome",
                blocks = listOf(
                    block("title", "Create an accessibility service", 60, 120, 980, 190, "CENTER", "HEADER"),
                    block("url", "developer.android.com", 120, 200, 760, 250, "CENTER", "UNKNOWN"),
                    block(
                        "para",
                        "Accessibility services are intended to assist users with disabilities in using Android devices and apps.",
                        60,
                        320,
                        980,
                        520,
                        "CENTER",
                        "POSSIBLE_MESSAGE",
                    ),
                ),
            ),
        )

        assertEquals(CandidateScreenType.WEB_PAGE, result.screen.candidateType)
        assertFalse(result.screen.candidateType == CandidateScreenType.CONVERSATION)
    }

    @Test
    fun ambiguousScreenRoutesToLocalModel() {
        val result = preprocessor.preprocess(
            RawScreenJson(
                packageName = "com.example.notes",
                blocks = listOf(
                    block("a", "Ghi chú hôm nay", 60, 100, 600, 170, "CENTER", "HEADER"),
                    block("b", "Mua sữa và chuẩn bị tài liệu", 60, 260, 800, 340, "LEFT", "UNKNOWN"),
                    block("c", "Hẹn họp nhóm lúc 7 giờ", 60, 380, 800, 460, "LEFT", "UNKNOWN"),
                ),
            ),
        )

        assertEquals(CandidateScreenType.UNKNOWN, result.screen.candidateType)
        assertTrue(result.modelRouting.shouldCallLocalModel)
        assertEquals("ambiguous_screen_needs_local_model", result.modelRouting.reason)
    }

    private fun block(
        id: String,
        text: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        side: String,
        typeHint: String,
        confidence: Float = 0.92f,
    ): RawBlockJson {
        val bounds = RawBoundsJson(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            width = right - left,
            height = bottom - top,
            centerX = left + (right - left) / 2,
            centerY = top + (bottom - top) / 2,
        )
        return RawBlockJson(
            id = id,
            texts = listOf(text),
            mergedText = text,
            bounds = bounds,
            side = side,
            typeHint = typeHint,
            sourceNodeIds = listOf("n_$id"),
            confidence = confidence,
        )
    }

    private fun debugSummary(result: ScreenFeatures): String {
        return "screen=${result.screen}; blocks=" + result.blocks.joinToString { block ->
            "${block.id}:${block.preLabel}:${block.side}:${block.senderHint}:${block.textNormalized}"
        }
    }
}
