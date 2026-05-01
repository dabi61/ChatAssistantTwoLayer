package com.example.screensemanticscanner.preprocess

import java.security.MessageDigest

class PrivacyScanner {
    private val emailRegex = Regex("""(?i)\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b""")
    private val phoneRegex = Regex("""(?<!\d)(?:\+?84|0)(?:[\s.-]?\d){9,10}(?!\d)""")
    private val otpRegex = Regex("""(?i)\b(?:otp|mã otp|ma otp|mã xác thực|ma xac thuc|verification code|code)\b[^\n]{0,32}\b\d{4,8}\b""")
    private val secretRegex = Regex("""(?i)\b(?:password|mật khẩu|mat khau|pass|token|api[_ -]?key|secret|private key|auth[_ -]?token)\b\s*[:=]?\s*["']?[^\s"',;]{4,}""")
    private val apiKeyRegex = Regex("""(?i)\b(?:sk-[a-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|ghp_[A-Za-z0-9_]{20,})\b""")
    private val bankAccountRegex = Regex("""(?i)\b(?:stk|số tài khoản|so tai khoan|bank account|account number)\b[^\d]{0,16}(\d[\d\s.-]{5,20}\d)\b""")
    private val cardRegex = Regex("""(?<!\d)(?:\d[ -]?){13,19}(?!\d)""")
    private val moneyRegex = Regex("""(?i)(?:₫|\$|\bVND\b|\bVNĐ\b)\s?\d[\d.,]*|\b\d[\d.,]*\s?(?:₫|đ|vnd|vnđ|usd)""")
    private val addressHintRegex = Regex("""(?i)\b(?:địa chỉ|dia chi|address|số nhà|so nha|phường|phuong|quận|quan)\b""")

    fun scan(text: String?): PrivacyScanResult {
        if (text.isNullOrBlank()) return PrivacyScanResult(text.orEmpty(), emptyList())
        val matches = mutableListOf<PrivacyMatch>()

        add(matches, text, emailRegex, "EMAIL", PrivacyRiskLevel.MEDIUM) { "[EMAIL_${it}]" }
        add(matches, text, phoneRegex, "PHONE", PrivacyRiskLevel.MEDIUM) { "[PHONE_${it}]" }
        add(matches, text, otpRegex, "OTP", PrivacyRiskLevel.BLOCKED) { "[OTP_BLOCKED]" }
        add(matches, text, secretRegex, "SECRET", PrivacyRiskLevel.BLOCKED) { "[SECRET_BLOCKED]" }
        add(matches, text, apiKeyRegex, "API_KEY", PrivacyRiskLevel.BLOCKED) { "[SECRET_BLOCKED]" }
        add(matches, text, bankAccountRegex, "BANK_ACCOUNT", PrivacyRiskLevel.HIGH) { "[BANK_ACCOUNT_${it}]" }
        add(matches, text, moneyRegex, "MONEY_AMOUNT", PrivacyRiskLevel.LOW) { "[AMOUNT_${it}]" }
        if (addressHintRegex.containsMatchIn(text)) {
            matches += PrivacyMatch(
                type = "ADDRESS_HINT",
                value = "ADDRESS_HINT",
                start = 0,
                end = 0,
                replacement = "[ADDRESS_HINT]",
                riskLevel = PrivacyRiskLevel.MEDIUM,
                maskText = false,
            )
        }
        cardRegex.findAll(text).forEach { match ->
            val digits = match.value.filter(Char::isDigit)
            if (isLikelyCard(digits)) {
                matches += PrivacyMatch(
                    type = "CARD_NUMBER",
                    value = match.value,
                    start = match.range.first,
                    end = match.range.last + 1,
                    replacement = "[CARD_BLOCKED]",
                    riskLevel = PrivacyRiskLevel.HIGH,
                )
            }
        }

        val accepted = matches
            .sortedWith(compareBy<PrivacyMatch> { it.start }.thenByDescending { it.end - it.start })
            .fold(mutableListOf<PrivacyMatch>()) { acc, candidate ->
                if (candidate.start == candidate.end || acc.none { rangesOverlap(it, candidate) }) acc += candidate
                acc
            }

        val masked = StringBuilder(text)
        accepted
            .filter { it.maskText }
            .sortedByDescending { it.start }
            .forEach { masked.replace(it.start, it.end, it.replacement) }

        return PrivacyScanResult(
            maskedText = masked.toString(),
            findings = accepted.map {
                PrivacyFindingFeatures(
                    type = it.type,
                    valueHash = sha256(it.value),
                    replacement = it.replacement,
                    riskLevel = it.riskLevel,
                )
            },
        )
    }

    private fun add(
        matches: MutableList<PrivacyMatch>,
        text: String,
        regex: Regex,
        type: String,
        riskLevel: PrivacyRiskLevel,
        replacement: (Int) -> String,
    ) {
        var index = 1
        regex.findAll(text).forEach { match ->
            matches += PrivacyMatch(
                type = type,
                value = match.value,
                start = match.range.first,
                end = match.range.last + 1,
                replacement = replacement(index++),
                riskLevel = riskLevel,
            )
        }
    }

    private fun isLikelyCard(digits: String): Boolean {
        if (digits.length !in 13..19 || digits.toSet().size <= 1) return false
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

    private fun rangesOverlap(a: PrivacyMatch, b: PrivacyMatch): Boolean = a.start < b.end && b.start < a.end

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}

data class PrivacyScanResult(
    val maskedText: String,
    val findings: List<PrivacyFindingFeatures>,
) {
    val riskLevel: PrivacyRiskLevel = findings.map { it.riskLevel }.strongestRisk()
    val hasOtp: Boolean = findings.any { it.type == "OTP" }
    val hasPasswordOrToken: Boolean = findings.any { it.type == "SECRET" || it.type == "API_KEY" || it.type == "AUTH_TOKEN" }
    val hasBankAccount: Boolean = findings.any { it.type == "BANK_ACCOUNT" }
    val hasPhone: Boolean = findings.any { it.type == "PHONE" }
    val hasEmail: Boolean = findings.any { it.type == "EMAIL" }
    val hasMoney: Boolean = findings.any { it.type == "MONEY_AMOUNT" }
    val hasCard: Boolean = findings.any { it.type == "CARD_NUMBER" }
}

private data class PrivacyMatch(
    val type: String,
    val value: String,
    val start: Int,
    val end: Int,
    val replacement: String,
    val riskLevel: PrivacyRiskLevel,
    val maskText: Boolean = true,
)

fun Iterable<PrivacyRiskLevel>.strongestRisk(): PrivacyRiskLevel {
    return maxByOrNull {
        when (it) {
            PrivacyRiskLevel.SAFE -> 0
            PrivacyRiskLevel.LOW -> 1
            PrivacyRiskLevel.MEDIUM -> 2
            PrivacyRiskLevel.HIGH -> 3
            PrivacyRiskLevel.BLOCKED -> 4
        }
    } ?: PrivacyRiskLevel.SAFE
}
