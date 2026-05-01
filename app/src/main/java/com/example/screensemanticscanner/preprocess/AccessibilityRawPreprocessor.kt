package com.example.screensemanticscanner.preprocess

import java.util.UUID
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AccessibilityRawPreprocessor(
    private val normalizer: TextNormalizer = TextNormalizer(),
    private val deduplicator: BlockDeduplicator = BlockDeduplicator(normalizer),
    private val layoutExtractor: LayoutFeatureExtractor = LayoutFeatureExtractor(),
    private val packageCategoryDetector: PackageCategoryDetector = PackageCategoryDetector(),
    private val labeler: BlockPreLabeler = BlockPreLabeler(normalizer),
    private val privacyScanner: PrivacyScanner = PrivacyScanner(),
    private val classifier: ScreenCandidateClassifier = ScreenCandidateClassifier(),
    private val routingDecider: ModelRoutingDecider = ModelRoutingDecider(),
    private val validator: PreprocessorResultValidator = PreprocessorResultValidator(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = true
        prettyPrint = true
        isLenient = true
    }

    fun preprocessJson(input: String): ScreenFeatures {
        val parsed = try {
            json.decodeFromString<RawScreenJson>(input)
        } catch (error: SerializationException) {
            return errorFeatures("invalid_json_format", error.message ?: "JSON parse failed")
        } catch (error: IllegalArgumentException) {
            return errorFeatures("invalid_json_format", error.message ?: "JSON parse failed")
        }
        return preprocess(parsed)
    }

    fun preprocess(input: RawScreenJson): ScreenFeatures {
        val warnings = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val packageInfo = packageCategoryDetector.detect(input.packageName)
        val (screenWidth, screenHeight) = layoutExtractor.inferScreenSize(input)

        val validBlocks = input.blocks.mapIndexedNotNull { index, block ->
            val text = normalizer.normalize(block.mergedText ?: block.texts.joinToString(" "))
            val id = block.id ?: "raw_$index"
            when {
                text.isNullOrBlank() -> {
                    removed += "$id:blank_text"
                    null
                }
                block.bounds?.isValid() != true -> {
                    removed += "$id:invalid_bounds"
                    null
                }
                normalizer.isMeaningless(text) -> {
                    removed += "$id:meaningless_text"
                    null
                }
                else -> PreparedRawBlock(block.copy(id = id), text, index)
            }
        }

        val deduped = deduplicator.deduplicate(validBlocks)
        val outputBlocks = deduped.mapIndexed { index, prepared ->
            buildOutputBlock(
                index = index,
                prepared = prepared,
                packageCategory = packageInfo.categoryGuess,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
            )
        }

        val finalPrivacy = aggregatePrivacy(outputBlocks, packageInfo)
        val finalScreen = classifier.classify(input, packageInfo, outputBlocks, finalPrivacy)
        val blocksWithCandidateSender = adjustBlocksForScreen(outputBlocks, finalScreen)
        val layout = buildLayoutSummary(input.blocks.size, screenWidth, screenHeight, blocksWithCandidateSender)
        val routing = routingDecider.decide(finalScreen, finalPrivacy, blocksWithCandidateSender)

        val preValidation = ScreenFeatures(
            requestId = UUID.randomUUID().toString(),
            timestampMs = System.currentTimeMillis(),
            packageInfo = packageInfo,
            screen = finalScreen,
            layout = layout,
            blocks = blocksWithCandidateSender,
            privacy = finalPrivacy,
            modelRouting = routing,
            debug = DebugFeatures(removedBlocks = removed, warnings = warnings),
        )
        val validationWarnings = validator.validate(preValidation)
        return preValidation.copy(
            debug = preValidation.debug.copy(
                warnings = (warnings + validationWarnings).distinct(),
            ),
        )
    }

    fun toJson(features: ScreenFeatures): String = json.encodeToString(features)

    fun toJson(input: RawScreenJson): String = toJson(preprocess(input))

    private fun buildOutputBlock(
        index: Int,
        prepared: PreparedRawBlock,
        packageCategory: PackageCategory,
        screenWidth: Int,
        screenHeight: Int,
    ): BlockFeaturesOutput {
        val layout = layoutExtractor.extract(prepared.raw, prepared.text, screenWidth, screenHeight)
        val privacy = privacyScanner.scan(prepared.text)
        val label = labeler.label(layout, privacy, packageCategory)
        val include = shouldIncludeForModel(label.preLabel, privacy, prepared.text)

        return BlockFeaturesOutput(
            id = prepared.raw.id ?: "b${index + 1}",
            text = prepared.text,
            textNormalized = prepared.text,
            textMasked = privacy.maskedText,
            includeForModel = include,
            preLabel = label.preLabel,
            side = layout.side,
            senderHint = label.senderHint,
            bounds = layout.bounds,
            features = label.features,
            privacyFindings = privacy.findings,
            source = BlockSourceFeatures(
                sourceNodeIds = prepared.raw.sourceNodeIds,
                originalTypeHint = prepared.raw.typeHint,
                originalConfidence = prepared.raw.confidence ?: 0f,
            ),
        )
    }

    private fun shouldIncludeForModel(
        preLabel: BlockPreLabel,
        privacy: PrivacyScanResult,
        text: String,
    ): Boolean {
        if (privacy.riskLevel == PrivacyRiskLevel.BLOCKED) return false
        if (text.isBlank()) return false
        return when (preLabel) {
            BlockPreLabel.TEXT_MESSAGE_CANDIDATE,
            BlockPreLabel.SYSTEM_TIMESTAMP,
            BlockPreLabel.SYSTEM_EVENT,
            BlockPreLabel.MEDIA_STICKER,
            BlockPreLabel.MEDIA_IMAGE,
            BlockPreLabel.MEDIA_AUDIO,
            BlockPreLabel.UNKNOWN -> true
            BlockPreLabel.INPUT_FIELD,
            BlockPreLabel.BUTTON,
            BlockPreLabel.TITLE,
            BlockPreLabel.APP_BAR,
            BlockPreLabel.NAVIGATION,
            BlockPreLabel.ADVERTISEMENT,
            BlockPreLabel.PRICE,
            BlockPreLabel.PRODUCT,
            BlockPreLabel.USERNAME -> false
        }
    }

    private fun inferConversationSender(block: BlockFeaturesOutput): SenderHint {
        if (block.preLabel == BlockPreLabel.SYSTEM_TIMESTAMP || block.preLabel == BlockPreLabel.SYSTEM_EVENT) {
            return SenderHint.SYSTEM
        }
        if (block.preLabel != BlockPreLabel.TEXT_MESSAGE_CANDIDATE) return block.senderHint
        return when (block.side) {
            FeatureSide.RIGHT -> SenderHint.ME
            FeatureSide.LEFT -> SenderHint.OTHER
            FeatureSide.CENTER,
            FeatureSide.FULL_WIDTH,
            FeatureSide.UNKNOWN -> SenderHint.UNKNOWN
        }
    }

    private fun adjustBlocksForScreen(
        blocks: List<BlockFeaturesOutput>,
        screen: ScreenCandidateFeatures,
    ): List<BlockFeaturesOutput> {
        return if (screen.candidateType == CandidateScreenType.CONVERSATION) {
            blocks.map { block -> block.copy(senderHint = inferConversationSender(block)) }
        } else {
            blocks.map { block ->
                if (block.preLabel == BlockPreLabel.TEXT_MESSAGE_CANDIDATE) {
                    block.copy(
                        preLabel = BlockPreLabel.UNKNOWN,
                        senderHint = SenderHint.UNKNOWN,
                        features = block.features.copy(looksLikeMessage = false),
                    )
                } else {
                    block.copy(senderHint = SenderHint.UNKNOWN)
                }
            }
        }
    }

    private fun aggregatePrivacy(
        blocks: List<BlockFeaturesOutput>,
        packageInfo: PackageInfoFeatures,
    ): PrivacyFeatures {
        val findings = blocks.flatMap { it.privacyFindings }.distinctBy { "${it.type}:${it.valueHash}" }
        val baseRisk = findings.map { it.riskLevel }.strongestRisk()
        val risk = when {
            baseRisk == PrivacyRiskLevel.BLOCKED -> PrivacyRiskLevel.BLOCKED
            packageInfo.categoryGuess == PackageCategory.BANKING && !baseRisk.atLeast(PrivacyRiskLevel.HIGH) -> PrivacyRiskLevel.HIGH
            else -> baseRisk
        }
        val shouldBlockRemote = risk == PrivacyRiskLevel.BLOCKED ||
            findings.any { it.type in setOf("OTP", "SECRET", "API_KEY", "AUTH_TOKEN", "CARD_NUMBER", "BANK_ACCOUNT") }
        return PrivacyFeatures(
            riskLevel = risk,
            shouldBlockRemoteProcessing = shouldBlockRemote,
            redacted = findings.isNotEmpty(),
            findings = findings,
        )
    }

    private fun buildLayoutSummary(
        rawCount: Int,
        screenWidth: Int,
        screenHeight: Int,
        blocks: List<BlockFeaturesOutput>,
    ): LayoutSummaryFeatures {
        return LayoutSummaryFeatures(
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            blockCountRaw = rawCount,
            blockCountAfterFilter = blocks.size,
            leftBlockCount = blocks.count { it.side == FeatureSide.LEFT },
            rightBlockCount = blocks.count { it.side == FeatureSide.RIGHT },
            centerBlockCount = blocks.count { it.side == FeatureSide.CENTER || it.side == FeatureSide.FULL_WIDTH },
            messageLikeBlockCount = blocks.count { it.features.looksLikeMessage },
            systemLikeBlockCount = blocks.count {
                it.preLabel == BlockPreLabel.SYSTEM_TIMESTAMP || it.preLabel == BlockPreLabel.SYSTEM_EVENT
            },
            sensitiveLikeBlockCount = blocks.count { it.privacyFindings.isNotEmpty() },
        )
    }

    private fun errorFeatures(code: String, message: String): ScreenFeatures {
        val packageInfo = packageCategoryDetector.detect(null)
        val privacy = PrivacyFeatures(
            riskLevel = PrivacyRiskLevel.SAFE,
            shouldBlockRemoteProcessing = false,
            redacted = false,
            findings = emptyList(),
        )
        val screen = ScreenCandidateFeatures(
            candidateType = CandidateScreenType.UNKNOWN,
            candidateConfidence = 0f,
            reasonCodes = listOf(code),
            isSupportedCandidate = false,
        )
        return ScreenFeatures(
            requestId = UUID.randomUUID().toString(),
            timestampMs = System.currentTimeMillis(),
            packageInfo = packageInfo,
            screen = screen,
            layout = LayoutSummaryFeatures(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            blocks = emptyList(),
            privacy = privacy,
            modelRouting = ModelRoutingFeatures(false, false, "parse_error"),
            debug = DebugFeatures(emptyList(), listOf("$code:$message")),
        )
    }
}

private fun PrivacyRiskLevel.atLeast(other: PrivacyRiskLevel): Boolean = riskRank(this) >= riskRank(other)

private fun riskRank(risk: PrivacyRiskLevel): Int {
    return when (risk) {
        PrivacyRiskLevel.SAFE -> 0
        PrivacyRiskLevel.LOW -> 1
        PrivacyRiskLevel.MEDIUM -> 2
        PrivacyRiskLevel.HIGH -> 3
        PrivacyRiskLevel.BLOCKED -> 4
    }
}
