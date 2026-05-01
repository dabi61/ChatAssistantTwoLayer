package com.example.screensemanticscanner.privacy

import com.example.screensemanticscanner.model.CleanScreenContext
import com.example.screensemanticscanner.model.PrivacyFinding
import com.example.screensemanticscanner.model.PrivacyLevel
import com.example.screensemanticscanner.model.PrivacyReport

class PrivacyGuard(
    private val redactor: Redactor = Redactor(),
) {
    fun apply(context: CleanScreenContext): CleanScreenContext {
        val findings = mutableListOf<PrivacyFinding>()

        fun redactNullable(value: String?): String? {
            if (value == null) return null
            val result = redactor.redact(value)
            findings += result.findings
            return result.text
        }

        fun redactRequired(value: String): String {
            val result = redactor.redact(value)
            findings += result.findings
            return result.text
        }

        val redactedBlocks = context.blocks.map { block ->
            block.copy(
                texts = block.texts.map(::redactRequired),
                mergedText = redactRequired(block.mergedText),
            )
        }

        val redactedConversation = context.conversation?.copy(
            participants = context.conversation.participants.map { participant ->
                participant.copy(name = redactRequired(participant.name))
            },
            messages = context.conversation.messages.map { message ->
                message.copy(
                    text = redactNullable(message.text),
                    label = redactNullable(message.label),
                )
            },
        )

        val redactedWebPage = context.webPage?.copy(
            title = redactNullable(context.webPage.title),
            urlLikeText = redactNullable(context.webPage.urlLikeText),
            mainTexts = context.webPage.mainTexts.map(::redactRequired),
            links = context.webPage.links.map(::redactRequired),
        )

        val redactedTitle = redactNullable(context.title)
        val distinctFindings = findings.distinctBy { "${it.type}:${it.originalValueHash}" }
        val privacyLevel = strongestLevel(
            findings = distinctFindings,
            hasPersonalData = redactedConversation?.participants?.isNotEmpty() == true,
        )
        val report = PrivacyReport(
            privacyLevel = privacyLevel,
            redacted = distinctFindings.isNotEmpty(),
            findings = distinctFindings,
        )

        return context.copy(
            title = redactedTitle,
            blocks = redactedBlocks,
            conversation = redactedConversation,
            webPage = redactedWebPage,
            privacy = report,
        )
    }

    private fun strongestLevel(
        findings: List<PrivacyFinding>,
        hasPersonalData: Boolean,
    ): PrivacyLevel {
        if (findings.any { it.level == PrivacyLevel.BLOCK_CLOUD }) return PrivacyLevel.BLOCK_CLOUD
        if (findings.any { it.level == PrivacyLevel.SENSITIVE }) return PrivacyLevel.SENSITIVE
        if (findings.any { it.level == PrivacyLevel.PERSONAL }) return PrivacyLevel.PERSONAL
        if (hasPersonalData) return PrivacyLevel.PERSONAL
        return PrivacyLevel.SAFE
    }
}
