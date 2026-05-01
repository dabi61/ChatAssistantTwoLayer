package com.example.screensemanticscanner.scanner

object DebugConfig {
    const val logRawNodes: Boolean = false
    const val logFilteredNodes: Boolean = false
    const val logSensitiveText: Boolean = false
    const val logSuccessfulScanSummary: Boolean = true
    const val logSuccessfulScanJson: Boolean = false
    const val maxLoggedTextLength: Int = 64
    const val maxLoggedJsonLength: Int = 12_000

    fun safeForLog(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return if (logSensitiveText) {
            value.take(maxLoggedTextLength)
        } else {
            "[redacted]"
        }
    }
}
