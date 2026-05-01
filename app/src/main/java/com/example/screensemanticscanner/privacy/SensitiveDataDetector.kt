package com.example.screensemanticscanner.privacy

import com.example.screensemanticscanner.model.PrivacyLevel

data class SensitiveMatch(
    val type: String,
    val value: String,
    val replacement: String,
    val level: PrivacyLevel,
    val start: Int,
    val end: Int,
)

class SensitiveDataDetector {
    private val emailRegex = Regex("""(?i)\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b""")
    private val vietnamPhoneRegex = Regex("""(?<!\d)(?:\+?84|0)(?:[\s.-]?\d){9,10}(?!\d)""")
    private val otpRegex = Regex(
        pattern = """(?i)\b(?:otp|one[- ]time password|verification code|mã xác thực|ma xac thuc|mã otp|ma otp|code)\b[^\n]{0,32}?\b\d{4,8}\b""",
    )
    private val secretRegex = Regex(
        pattern = """(?i)\b(?:password|mật khẩu|mat khau|pass|token|api[_ -]?key|secret|private key)\b\s*[:=]?\s*["']?[^\s"',;]{4,}""",
    )
    private val standaloneSecretRegex = Regex(
        pattern = """(?i)\b(?:sk-[a-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|ghp_[A-Za-z0-9_]{20,})\b""",
    )
    private val privateKeyRegex = Regex(
        pattern = """(?s)-----BEGIN [A-Z ]*PRIVATE KEY-----.*?-----END [A-Z ]*PRIVATE KEY-----""",
    )
    private val cardRegex = Regex("""(?<!\d)(?:\d[ -]?){13,19}(?!\d)""")
    private val urlTokenRegex = Regex("""(?i)\b(?:access_token|refresh_token|auth_token|token)=([^&\s]+)""")

    fun detect(text: String): List<SensitiveMatch> {
        if (text.isBlank()) return emptyList()
        val matches = mutableListOf<SensitiveMatch>()

        addRegexMatches(matches, text, emailRegex, "EMAIL", "[REDACTED_EMAIL]", PrivacyLevel.SENSITIVE)
        addRegexMatches(matches, text, vietnamPhoneRegex, "PHONE", "[REDACTED_PHONE]", PrivacyLevel.SENSITIVE)
        addRegexMatches(matches, text, otpRegex, "OTP", "[REDACTED_OTP]", PrivacyLevel.BLOCK_CLOUD)
        addRegexMatches(matches, text, secretRegex, "SECRET", "[REDACTED_SECRET]", PrivacyLevel.BLOCK_CLOUD)
        addRegexMatches(matches, text, standaloneSecretRegex, "SECRET", "[REDACTED_SECRET]", PrivacyLevel.BLOCK_CLOUD)
        addRegexMatches(matches, text, privateKeyRegex, "PRIVATE_KEY", "[REDACTED_SECRET]", PrivacyLevel.BLOCK_CLOUD)

        urlTokenRegex.findAll(text).forEach { match ->
            val key = match.value.substringBefore("=")
            matches += SensitiveMatch(
                type = "URL_TOKEN",
                value = match.value,
                replacement = "$key=[REDACTED_SECRET]",
                level = PrivacyLevel.BLOCK_CLOUD,
                start = match.range.first,
                end = match.range.last + 1,
            )
        }

        cardRegex.findAll(text).forEach { match ->
            val digits = match.value.filter(Char::isDigit)
            if (isLikelyCardNumber(digits)) {
                matches += SensitiveMatch(
                    type = "BANK_CARD",
                    value = match.value,
                    replacement = "[REDACTED_CARD]",
                    level = PrivacyLevel.BLOCK_CLOUD,
                    start = match.range.first,
                    end = match.range.last + 1,
                )
            }
        }

        return matches
            .sortedWith(
                compareBy<SensitiveMatch> { it.start }
                    .thenByDescending { severityRank(it.level) }
                    .thenByDescending { it.end - it.start },
            )
            .fold(mutableListOf()) { accepted, candidate ->
                if (accepted.none { rangesOverlap(it.start, it.end, candidate.start, candidate.end) }) {
                    accepted += candidate
                }
                accepted
            }
    }

    fun containsBlockingSecret(text: String): Boolean {
        return detect(text).any { it.level == PrivacyLevel.BLOCK_CLOUD }
    }

    private fun addRegexMatches(
        matches: MutableList<SensitiveMatch>,
        text: String,
        regex: Regex,
        type: String,
        replacement: String,
        level: PrivacyLevel,
    ) {
        regex.findAll(text).forEach { match ->
            matches += SensitiveMatch(
                type = type,
                value = match.value,
                replacement = replacement,
                level = level,
                start = match.range.first,
                end = match.range.last + 1,
            )
        }
    }

    private fun isLikelyCardNumber(digits: String): Boolean {
        if (digits.length !in 13..19) return false
        if (digits.toSet().size <= 1) return false
        var sum = 0
        var alternate = false
        for (i in digits.length - 1 downTo 0) {
            var number = digits[i].digitToInt()
            if (alternate) {
                number *= 2
                if (number > 9) number -= 9
            }
            sum += number
            alternate = !alternate
        }
        return sum % 10 == 0
    }

    private fun severityRank(level: PrivacyLevel): Int {
        return when (level) {
            PrivacyLevel.BLOCK_CLOUD -> 4
            PrivacyLevel.SENSITIVE -> 3
            PrivacyLevel.PERSONAL -> 2
            PrivacyLevel.SAFE -> 1
        }
    }

    private fun rangesOverlap(aStart: Int, aEnd: Int, bStart: Int, bEnd: Int): Boolean {
        return aStart < bEnd && bStart < aEnd
    }
}
