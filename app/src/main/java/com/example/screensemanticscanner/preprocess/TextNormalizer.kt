package com.example.screensemanticscanner.preprocess

import java.text.Normalizer

class TextNormalizer {
    private val whitespaceRegex = Regex("""[ \t\r\n]+""")
    private val combiningMarksRegex = Regex("""\p{Mn}+""")

    fun normalize(value: String?): String? {
        val normalized = value
            ?.replace("\r\n", "\n")
            ?.replace('\r', '\n')
            ?.replace(whitespaceRegex, " ")
            ?.trim()
            .orEmpty()
        return normalized.takeIf { it.isNotBlank() }
    }

    fun comparable(value: String?): String {
        val normalized = normalize(value).orEmpty().lowercase().replace('đ', 'd')
        return Normalizer.normalize(normalized, Normalizer.Form.NFD)
            .replace(combiningMarksRegex, "")
            .trim()
    }

    fun isMeaningless(value: String): Boolean {
        val compact = value.replace(Regex("""\s+"""), "")
        if (compact.isBlank()) return true
        if (compact.length <= 2 && compact.all { !it.isLetterOrDigit() }) return true
        return compact.all { char -> char in listOf('.', ',', '-', '_', '|', '/', '\\', ':', ';', '•') }
    }
}
