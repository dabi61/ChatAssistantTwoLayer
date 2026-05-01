package com.example.screensemanticscanner.scanner

import java.text.Normalizer

object TextSanitizer {
    private val whitespaceRegex = Regex("""\s+""")
    private val combiningMarksRegex = Regex("""\p{Mn}+""")
    private val duplicatedCommaRegex = Regex("""\s*,\s*,""")
    private val messengerHintRegexes = listOf(
        Regex("""(?i),?\s*nhấn đúp để xem ngày giờ gửi/nhận.*$"""),
        Regex("""(?i),?\s*nhấn đúp và giữ để bày tỏ cảm xúc về tin nhắn.*$"""),
        Regex("""(?i),?\s*double tap to view sent/received time.*$"""),
        Regex("""(?i),?\s*double tap and hold.*$"""),
        Regex("""(?i),?\s*double tap.*$"""),
    )
    private val senderPrefixRegex = Regex("""^[\p{L}\p{M}0-9 ._'’-]{1,40},\s+(.+)$""")
    private val messengerDateDividerRegex = Regex("""(?i)^\d{1,2}\s+thg\s+\d{1,2}\s+lúc\s+\d{1,2}:\d{2}$""")
    private val punctuationSpacingRegex = Regex("""([a-zà-ỹ])\.([A-ZÀ-Ỹ])""")

    private val headerNoiseSegments = setOf(
        "active now",
        "dang hoat dong",
        "messenger",
        "chi tiet",
        "chi tiet chuoi bai",
        "cuoc goi thoai",
        "goi video",
        "voice call",
        "audio call",
        "video call",
        "conversation details",
        "thread details",
    )

    private val uiOnlyExactTexts = setOf(
        "anh dai dien",
        "cuoc goi thoai",
        "goi video",
        "messenger",
        "active now",
        "chi tiet chuoi bai",
        "chi tiet",
        "dang hoat dong",
        "chuyen tiep",
        "hien thi them lua chon",
        "mo camera",
        "mo thu vien anh",
        "mo may ghi am",
        "mo ban phim nhan dan, bieu tuong cam xuc va gif",
        "nhan tin nhap tin nhan",
        "chuyen den tin nhan moi nhat",
        "jump to latest message",
        "newest message",
        "latest message",
        "trang chu",
        "moi nhat",
        "xem them",
        "xa hoi",
        "an - choi - di",
        "soan",
    )

    fun cleanAccessibilityText(value: String): String {
        var cleaned = normalizeWhitespace(value)
        messengerHintRegexes.forEach { regex ->
            cleaned = regex.replace(cleaned, "")
        }
        cleaned = removeHeaderNoiseSegments(cleaned)
        cleaned = punctuationSpacingRegex.replace(cleaned, "$1. $2")
        cleaned = duplicatedCommaRegex.replace(cleaned, ",")
        return trimSeparators(normalizeWhitespace(cleaned))
    }

    fun cleanConversationText(value: String): String {
        val cleaned = cleanAccessibilityText(value)
        if (cleaned.startsWith("Bạn đã ", ignoreCase = true)) return cleaned
        if (isMessengerDateDivider(cleaned)) return cleaned
        return senderPrefixRegex.replace(cleaned) { match ->
            match.groupValues[1]
        }.let(::trimSeparators)
    }

    fun cleanTitle(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val cleaned = cleanAccessibilityText(value)
        return cleaned.takeIf { it.isNotBlank() && !isUiOnlyText(it) }
    }

    fun isUiOnlyText(value: String): Boolean {
        val normalized = normalizeForCompare(value.removeSuffix("."))
        return normalized in uiOnlyExactTexts ||
            normalized.startsWith("viet cho ") ||
            normalized == "gui" ||
            normalized.startsWith("gui 👍") ||
            normalized == "gui like"
    }

    fun isAvatarText(value: String): Boolean {
        val normalized = normalizeForCompare(value.removeSuffix("."))
        return normalized == "anh dai dien" ||
            normalized == "avatar" ||
            normalized == "profile picture"
    }

    fun isMessengerDateDivider(value: String): Boolean {
        return messengerDateDividerRegex.matches(normalizeWhitespace(value))
    }

    fun isMessengerSystemText(value: String): Boolean {
        val normalized = normalizeForCompare(value)
        return isMessengerDateDivider(value) ||
            normalized.startsWith("ban da dat biet danh") ||
            normalized.startsWith("ban da doi")
    }

    fun isMeaninglessText(value: String): Boolean {
        val compact = value.replace(Regex("""\s+"""), "")
        if (compact.isBlank()) return true
        if (compact.all { !it.isLetterOrDigit() } && compact.length <= 3) return true
        return compact.all { it in listOf('.', ',', '-', '_', '|', '/', '\\', ':', ';', '•') }
    }

    fun normalizeForCompare(value: String): String {
        val lower = normalizeWhitespace(value)
            .lowercase()
            .replace('đ', 'd')
        return Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(combiningMarksRegex, "")
            .removeSuffix(".")
            .trim()
    }

    private fun normalizeWhitespace(value: String): String {
        return value.replace(whitespaceRegex, " ").trim()
    }

    private fun removeHeaderNoiseSegments(value: String): String {
        val parts = value
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }

        if (parts.size <= 1) return value

        val kept = parts.filterNot { part ->
            normalizeForCompare(part) in headerNoiseSegments
        }
        return kept.joinToString(", ")
    }

    private fun trimSeparators(value: String): String {
        return value
            .trim()
            .trim(',', '.', ' ', '\n', '\t')
            .trim()
    }
}
