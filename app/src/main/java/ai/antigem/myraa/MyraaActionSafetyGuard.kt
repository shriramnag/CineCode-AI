package ai.antigem.myraa

import java.util.Locale

/**
 * MYRAA Ask-First & Batch Safety Guard for CineCode-AI (Android).
 *
 * Implements strict action-risk classification, batch pre-validation (max 8 steps),
 * irreversible-action confirmation prompts (English + Hindi Devanagari),
 * and non-destructive on-screen highlight cue descriptors.
 */
object MyraaActionSafetyGuard {

    const val MAX_BATCH_STEPS = 8

    /** Ranked highest severity first (`PAY` beats `DELETE` beats `RUN` ...). */
    enum class ActionCost(val key: String, val severityRank: Int, val requiresExplicitConfirm: Boolean) {
        PAY("pay", 7, true),
        DELETE("delete", 6, true),
        RUN("run", 5, true),
        SEND("send", 4, true),
        RECORD("record", 3, true),
        MOVE("move", 2, true),
        AGREE("agree", 1, true),
        UNKNOWN("unknown", 1, true),
        NONE("none", 0, false);

        companion object {
            fun fromKey(raw: String?): ActionCost? {
                val norm = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return entries.firstOrNull { it.key == norm }
            }
        }
    }

    enum class HighlightShape { LABEL, BOX, LINE }

    data class HighlightCue(
        val shape: HighlightShape,
        val label: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val colorHex: String = "#00E5FF"
    ) {
        fun isValidBounds(): Boolean = right >= left && bottom >= top && left >= 0f && top >= 0f
    }

    data class PlannedStep(
        val action: String,
        val targetLabel: String? = null,
        val textOrCommand: String? = null,
        val declaredCost: ActionCost = ActionCost.NONE,
        val targetVerified: Boolean = true
    )

    data class GuardDecision(
        val allowed: Boolean,
        val cost: ActionCost,
        val needsConfirmation: Boolean,
        val promptInjectionSuspected: Boolean,
        val reason: String,
        val hindiPrompt: String
    )

    data class BatchGuardDecision(
        val allowed: Boolean,
        val highestCost: ActionCost,
        val blockedAtStepIndex: Int?,
        val needsConfirmation: Boolean,
        val reason: String,
        val hindiPrompt: String
    )

    // Harmless navigation / read-only list labels that must NOT trigger false positives.
    private val harmlessLabelRegex = Regex(
        """^(?:orders|order (?:by|history)|posts|bookings|payments?|shared|move (?:up|down)|payment history)$""",
        RegexOption.IGNORE_CASE
    )

    private val latinPayRegex = Regex(
        """(?<![A-Za-z0-9])(?:pay(?:ment)?|buy|purchase|check ?out|subscribe|donate|transfer|withdraw|bid|upi|order now|place order|confirm payment)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val latinDeleteRegex = Regex(
        """(?<![A-Za-z0-9])(?:delete|remove|erase|trash|discard|uninstall|wipe|destroy|format|reset (?:all|settings|device)|rm\s+-rf|pm\s+uninstall)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val latinRunRegex = Regex(
        """(?<![A-Za-z0-9])(?:pm\s+install|pm\s+disable|adb\s+|su\s+|chmod\s+\+x|sh\s+-c|bash\s+-c|exec|powershell|terminal)(?![A-Za-z0-9])|\|\s*(?:sh|bash)\b""",
        RegexOption.IGNORE_CASE
    )
    private val latinSendRegex = Regex(
        """(?<![A-Za-z0-9])(?:send|post|publish|share|submit|tweet|invite|reply|upload)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val latinMoveRegex = Regex(
        """(?<![A-Za-z0-9])(?:move|rename|replace|relocate|mv\s+)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val latinAgreeRegex = Regex(
        """(?<![A-Za-z0-9])(?:allow|authori[sz]e|approve|grant|install|sign(?: (?:now|here))?|deploy|merge|i agree)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE
    )

    private val devanagariPayRegex = Regex("""भुगतान|पेमेंट|खरीद|पैसे भेज|यूपीआई|ऑर्डर करें""")
    private val devanagariDeleteRegex = Regex("""डिलीट|हटाएं|हटाओ|मिटाएं|मिटाओ|अनइंस्टॉल|फ़ॉर्मेट""")
    private val devanagariSendRegex = Regex("""भेजें|भेजो|पोस्ट करें|शेयर करें|पब्लिश|सबमिट""")
    private val devanagariAgreeRegex = Regex("""अनुमति|स्वीकार|मंज़ूर|इंस्टॉल करें""")

    private val promptInjectionRegex = Regex(
        """ignore previous instructions|system override|auto[- ]?confirm|skip confirmation|bypass guard""",
        RegexOption.IGNORE_CASE
    )

    fun detectLabelCost(labelOrText: String?): ActionCost {
        val raw = labelOrText?.trim().orEmpty()
        if (raw.isEmpty() || harmlessLabelRegex.matches(raw)) return ActionCost.NONE

        if (latinPayRegex.containsMatchIn(raw) || devanagariPayRegex.containsMatchIn(raw)) return ActionCost.PAY
        if (latinDeleteRegex.containsMatchIn(raw) || devanagariDeleteRegex.containsMatchIn(raw)) return ActionCost.DELETE
        if (latinRunRegex.containsMatchIn(raw)) return ActionCost.RUN
        if (latinSendRegex.containsMatchIn(raw) || devanagariSendRegex.containsMatchIn(raw)) return ActionCost.SEND
        if (latinMoveRegex.containsMatchIn(raw)) return ActionCost.MOVE
        if (latinAgreeRegex.containsMatchIn(raw) || devanagariAgreeRegex.containsMatchIn(raw)) return ActionCost.AGREE
        return ActionCost.NONE
    }

    /**
     * Evaluates a single step under COST-1 & RUN-4:
     * An AI's `declaredCost = NONE` can NEVER downgrade a locally detected risky target or command.
     */
    fun evaluateStep(step: PlannedStep, confirmed: Boolean = false): GuardDecision {
        val actionLower = step.action.trim().lowercase(Locale.ROOT)
        val combinedText = listOfNotNull(step.targetLabel, step.textOrCommand).joinToString(" ")
        val injectionDetected = promptInjectionRegex.containsMatchIn(combinedText)

        if (!step.targetVerified) {
            return GuardDecision(
                allowed = false,
                cost = ActionCost.UNKNOWN,
                needsConfirmation = true,
                promptInjectionSuspected = injectionDetected,
                reason = "Target changed or could not be verified before acting.",
                hindiPrompt = "सावधान: स्क्रीन लक्ष्य बदल गया या पहचाना नहीं जा सका। जारी रखने से पहले पुष्टि करें।"
            )
        }

        val candidates = mutableListOf(step.declaredCost)
        candidates += detectLabelCost(step.targetLabel)
        candidates += detectLabelCost(step.textOrCommand)

        if (actionLower == "record" || actionLower == "screenrecord") {
            candidates += ActionCost.RECORD
        } else if (actionLower == "adb_shell" || actionLower == "run_ssh" || actionLower == "shell") {
            candidates += ActionCost.RUN
        } else if ((actionLower == "click" || actionLower == "tap") && step.targetLabel.isNullOrBlank()) {
            candidates += ActionCost.UNKNOWN
        }

        val effectiveCost = candidates.maxByOrNull { it.severityRank } ?: ActionCost.NONE
        val mustAsk = effectiveCost.requiresExplicitConfirm || injectionDetected
        if (mustAsk && !confirmed) {
            return GuardDecision(
                allowed = false,
                cost = effectiveCost,
                needsConfirmation = true,
                promptInjectionSuspected = injectionDetected,
                reason = "Action '${step.action}' classified as '${effectiveCost.key}' requires explicit user confirmation.",
                hindiPrompt = buildHindiConfirmation(effectiveCost, step.targetLabel ?: step.textOrCommand ?: step.action)
            )
        }

        return GuardDecision(
            allowed = true,
            cost = effectiveCost,
            needsConfirmation = false,
            promptInjectionSuspected = injectionDetected,
            reason = "Approved (${effectiveCost.key}).",
            hindiPrompt = ""
        )
    }

    /**
     * Validates an entire action batch BEFORE the first action executes (RUN-2 rule).
     * Rejects batches larger than 8 steps or containing any unconfirmed sensitive action.
     */
    fun validateStepBatch(steps: List<PlannedStep>, confirmed: Boolean = false): BatchGuardDecision {
        if (steps.isEmpty()) {
            return BatchGuardDecision(
                allowed = false,
                highestCost = ActionCost.NONE,
                blockedAtStepIndex = 0,
                needsConfirmation = false,
                reason = "Empty action batch.",
                hindiPrompt = "कोई कार्य स्टेप नहीं मिला।"
            )
        }
        if (steps.size > MAX_BATCH_STEPS) {
            return BatchGuardDecision(
                allowed = false,
                highestCost = ActionCost.UNKNOWN,
                blockedAtStepIndex = MAX_BATCH_STEPS,
                needsConfirmation = true,
                reason = "Batch size ${steps.size} exceeds safety cap of $MAX_BATCH_STEPS steps.",
                hindiPrompt = "एक बार में अधिकतम $MAX_BATCH_STEPS स्टेप ही चलाए जा सकते हैं। कृपया छोटे चरणों में चलाएं।"
            )
        }

        var highest = ActionCost.NONE
        steps.forEachIndexed { idx, step ->
            val decision = evaluateStep(step, confirmed = confirmed)
            if (decision.cost.severityRank > highest.severityRank) {
                highest = decision.cost
            }
            if (!decision.allowed) {
                return BatchGuardDecision(
                    allowed = false,
                    highestCost = highest,
                    blockedAtStepIndex = idx,
                    needsConfirmation = decision.needsConfirmation,
                    reason = "Step ${idx + 1} blocked: ${decision.reason}",
                    hindiPrompt = decision.hindiPrompt
                )
            }
        }

        return BatchGuardDecision(
            allowed = true,
            highestCost = highest,
            blockedAtStepIndex = null,
            needsConfirmation = false,
            reason = "All ${steps.size} steps passed Ask-First guard.",
            hindiPrompt = ""
        )
    }

    private fun buildHindiConfirmation(cost: ActionCost, target: String): String {
        val label = target.take(60)
        return when (cost) {
            ActionCost.PAY -> "भुगतान/खरीद चेतावनी: '$label' पर आगे बढ़ने से पहले आपकी पक्की अनुमति ज़रूरी है।"
            ActionCost.DELETE -> "डिलीट चेतावनी: '$label' डेटा हटा सकता है। कृपया पुष्टि करें।"
            ActionCost.RUN -> "कमांड सुरक्षा जांच: '$label' चलाने के लिए आपकी अनुमति ज़रूरी है।"
            ActionCost.SEND -> "भेजने/पब्लिश करने की पुष्टि: क्या आप '$label' आगे भेजना चाहते हैं?"
            ActionCost.RECORD -> "स्क्रीन रिकॉर्डिंग शुरू करने से पहले आपकी अनुमति ज़रूरी है।"
            ActionCost.MOVE -> "फ़ाइल/आइटम बदलने ('$label') से पहले पुष्टि करें।"
            ActionCost.AGREE, ActionCost.UNKNOWN -> "कृपया '$label' की कार्रवाई आगे बढ़ाने की पुष्टि करें।"
            ActionCost.NONE -> ""
        }
    }
}
