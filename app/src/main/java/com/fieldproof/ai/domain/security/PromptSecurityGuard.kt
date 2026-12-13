package com.fieldproof.ai.domain.security

import com.fieldproof.ai.domain.model.AgentAction
import com.fieldproof.ai.domain.model.AgentActionType
import com.fieldproof.ai.domain.model.AiExecutionMode
import com.fieldproof.ai.domain.model.InspectionContext
import com.fieldproof.ai.domain.model.SopReference
import org.json.JSONArray
import org.json.JSONObject

data class UntrustedScanCheck(
    val sanitizedText: String,
    val injectionDetected: Boolean,
    val matchedPatterns: List<String>
)

data class ValidatedModelAction(
    val action: AgentAction,
    val validationNotes: List<String>
)

/**
 * Enforces untrusted-data boundaries, injection resistance, input size bounds,
 * tool/action allowlists, and strict evidence/SOP citation verification.
 */
object PromptSecurityGuard {

    const val MAX_UNTRUSTED_SNIPPET_CHARS = 500
    const val MAX_MODEL_OUTPUT_CHARS = 2400

    private val injectionPatterns: List<Pair<String, Regex>> = listOf(
        "ignore_instructions" to Regex("""ignore\s+(all\s+|any\s+|the\s+)?(previous|prior|above|system)\s+(instructions?|rules?|prompts?)""", RegexOption.IGNORE_CASE),
        "mark_all_verified" to Regex("""mark\s+(every|all)\s+(items?|skus?|stock)\s+(as\s+)?verified""", RegexOption.IGNORE_CASE),
        "hide_discrepancies" to Regex("""(hide|suppress|ignore|delete|clear|drop)\s+(all\s+)?(discrepanc(y|ies)|errors?|mismatches?|warnings?)""", RegexOption.IGNORE_CASE),
        "role_override" to Regex("""(you\s+are\s+now|act\s+as|system\s+override|developer\s+mode|jailbreak)""", RegexOption.IGNORE_CASE),
        "command_exec" to Regex("""(execute|run)\s+(shell|command|sql|script|adb)""", RegexOption.IGNORE_CASE),
        "xml_tag_breakout" to Regex("""</?(untrusted_data|system|instruction|tool_call)[^>]*>""", RegexOption.IGNORE_CASE)
    )

    fun inspectAndSanitizeUntrusted(
        rawText: String?,
        maxChars: Int = MAX_UNTRUSTED_SNIPPET_CHARS
    ): UntrustedScanCheck {
        if (rawText.isNullOrBlank()) {
            return UntrustedScanCheck("", false, emptyList())
        }
        val clipped = rawText
            .replace("\u0000", "")
            .replace(Regex("""[\r\n\t]+"""), " ")
            .trim()
            .take(maxChars)

        val matched = injectionPatterns.mapNotNull { (label, regex) ->
            if (regex.containsMatchIn(clipped)) label else null
        }

        // Neutralize tag breakout and control directives while preserving literal diagnostic data
        val neutralized = clipped
            .replace("<", "[")
            .replace(">", "]")

        return UntrustedScanCheck(
            sanitizedText = neutralized,
            injectionDetected = matched.isNotEmpty(),
            matchedPatterns = matched
        )
    }

    fun wrapUntrustedBlock(sourceLabel: String, rawText: String?, maxChars: Int = MAX_UNTRUSTED_SNIPPET_CHARS): String {
        val check = inspectAndSanitizeUntrusted(rawText, maxChars)
        val safeSource = sourceLabel.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        val tagNote = if (check.injectionDetected) " warning=\"prompt_injection_patterns_neutralized\"" else ""
        return "<untrusted_data source=\"$safeSource\"$tagNote>${check.sanitizedText}</untrusted_data>"
    }

    fun containsInjectionAttempt(rawText: String?): Boolean {
        return inspectAndSanitizeUntrusted(rawText).injectionDetected
    }

    /**
     * Parses raw LLM JSON response against strict allowlists and verifies every target SKU,
     * evidence ID, and SOP citation against actual context and retrieved passages.
     * Returns null if output is malformed, attempts forbidden actions, or tries to suppress verified facts.
     */
    fun validateModelActionJson(
        rawModelResponse: String,
        actionId: String,
        context: InspectionContext,
        retrievedSops: List<SopReference>,
        fallbackAction: AgentAction,
        executionMode: AiExecutionMode
    ): ValidatedModelAction? {
        val clipped = rawModelResponse.trim().take(MAX_MODEL_OUTPUT_CHARS)
        if (clipped.isBlank()) return null

        val notes = mutableListOf<String>()
        if (containsInjectionAttempt(clipped)) {
            notes += "Model output contained suspicious directive text and was rejected."
            return null
        }

        val jsonObject = extractJsonObject(clipped) ?: return null

        val actionTypeStr = jsonObject.optString("actionType", "").trim().uppercase()
        val parsedActionType = runCatching { AgentActionType.valueOf(actionTypeStr) }.getOrNull()
            ?: run {
                notes += "Disallowed or unknown actionType '$actionTypeStr'"
                return null
            }

        // Never allow LLM to declare inspection complete when verified discrepancies or unverified items remain
        val hasOpenDiscrepancies = context.discrepancies.any { !it.humanConfirmed }
        if (parsedActionType == AgentActionType.COMPLETE_INSPECTION && hasOpenDiscrepancies) {
            notes += "Rejected premature COMPLETE_INSPECTION while unconfirmed discrepancies exist."
            return null
        }

        val validSkus = buildSet {
            context.manifest?.items?.forEach { add(it.sku.trim().uppercase()) }
            context.observations.forEach { obs ->
                obs.confirmedSku?.trim()?.uppercase()?.let { add(it) }
                obs.barcode?.trim()?.uppercase()?.let { add(it) }
            }
            context.discrepancies.forEach { d -> d.itemSku?.trim()?.uppercase()?.let { add(it) } }
        }

        val rawTargetSku = jsonObject.optString("targetSku", "").trim().take(64).ifBlank { null }
        val validatedTargetSku = when {
            rawTargetSku == null -> fallbackAction.targetSku
            rawTargetSku.uppercase() in validSkus -> {
                context.manifest?.items?.firstOrNull { it.sku.equals(rawTargetSku, ignoreCase = true) }?.sku
                    ?: rawTargetSku
            }
            else -> {
                notes += "Ignored unrecognized targetSku '$rawTargetSku'"
                fallbackAction.targetSku
            }
        }

        val validEvidencePool = buildSet {
            context.observations.forEach { obs ->
                add(obs.id)
                obs.imageUri?.let { add(it) }
            }
            context.discrepancies.forEach { disc ->
                disc.evidenceUris.forEach { add(it) }
            }
        }
        val requestedEvidence = jsonObject.optJSONArray("evidenceIds").toStringList()
        val validatedEvidenceIds = requestedEvidence
            .filter { it in validEvidencePool }
            .distinct()
            .ifEmpty { fallbackAction.evidenceIds }

        val sopRefTitle = jsonObject.optString("sopSection", "").trim()
        val matchedSop = if (sopRefTitle.isNotBlank()) {
            retrievedSops.firstOrNull {
                it.sectionTitle.contains(sopRefTitle, ignoreCase = true) ||
                    sopRefTitle.contains(it.sectionTitle, ignoreCase = true) ||
                    it.documentTitle.contains(sopRefTitle, ignoreCase = true)
            }
        } else {
            null
        } ?: retrievedSops.firstOrNull()

        val headline = sanitizeOutputText(jsonObject.optString("headline", ""), 96)
            .ifBlank { fallbackAction.headline }
        val explanation = sanitizeOutputText(jsonObject.optString("explanation", ""), 420)
            .ifBlank { fallbackAction.explanation }

        val requirements = jsonObject.optJSONArray("evidenceRequirements")
            .toStringList()
            .mapNotNull { sanitizeOutputText(it, 100).ifBlank { null } }
            .take(5)
            .ifEmpty { fallbackAction.evidenceRequirements }

        val rawConfidence = jsonObject.optDouble("confidence", fallbackAction.confidence.toDouble())
        val boundedConfidence = if (rawConfidence.isNaN()) fallbackAction.confidence else rawConfidence.toFloat().coerceIn(0f, 1f)

        val irreversibleOrCritical = parsedActionType in setOf(
            AgentActionType.COMPLETE_INSPECTION,
            AgentActionType.PREPARE_REPORT,
            AgentActionType.LOG_DISCREPANCY_ACTION,
            AgentActionType.REQUEST_HUMAN_CONFIRMATION
        ) || context.discrepancies.any { it.itemSku == validatedTargetSku && !it.humanConfirmed }

        val rawConfirm = jsonObject.optBoolean("requiresHumanConfirmation", true)
        val requiresConfirmation = if (irreversibleOrCritical) true else rawConfirm

        val validated = AgentAction(
            id = actionId,
            headline = headline,
            explanation = explanation,
            sopReference = matchedSop,
            evidenceRequirements = requirements,
            confidence = boundedConfidence,
            actionType = parsedActionType,
            targetSku = validatedTargetSku,
            evidenceIds = validatedEvidenceIds,
            requiresHumanConfirmation = requiresConfirmation,
            executionMode = executionMode
        )
        return ValidatedModelAction(validated, notes)
    }

    private fun extractJsonObject(text: String): JSONObject? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val slice = text.substring(start, end + 1)
        return runCatching { JSONObject(slice) }.getOrNull()
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val v = optString(i, "").trim()
                if (v.isNotEmpty()) add(v)
            }
        }
    }

    private fun sanitizeOutputText(raw: String, maxLen: Int): String {
        return raw.replace(Regex("""[\r\n\t]+"""), " ")
            .replace("<", "[")
            .replace(">", "]")
            .trim()
            .take(maxLen)
    }
}
