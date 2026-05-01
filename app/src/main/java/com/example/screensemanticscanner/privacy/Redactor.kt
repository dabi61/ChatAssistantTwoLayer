package com.example.screensemanticscanner.privacy

import com.example.screensemanticscanner.model.PrivacyFinding
import java.security.MessageDigest

data class RedactionResult(
    val text: String,
    val findings: List<PrivacyFinding>,
    val redacted: Boolean,
)

class Redactor(
    private val detector: SensitiveDataDetector = SensitiveDataDetector(),
) {
    fun redact(text: String): RedactionResult {
        val matches = detector.detect(text)
        if (matches.isEmpty()) {
            return RedactionResult(text = text, findings = emptyList(), redacted = false)
        }

        val builder = StringBuilder(text)
        matches.sortedByDescending { it.start }.forEach { match ->
            builder.replace(match.start, match.end, match.replacement)
        }

        val findings = matches.map { match ->
            PrivacyFinding(
                type = match.type,
                originalValueHash = sha256(match.value),
                replacement = match.replacement,
                level = match.level,
            )
        }

        return RedactionResult(
            text = builder.toString(),
            findings = findings,
            redacted = true,
        )
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(value.toByteArray())
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
