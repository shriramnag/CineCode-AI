package ai.antigem.myraa

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure JVM-testable rules for CineCode-AI's Backend Safety Floor, Untrusted Screen Taint Guard,
 * Single-Use Human Approval Tokens, and 64-bit FNV-1a UI Fingerprint Differ.
 *
 * Key invariant: An LLM response or untrusted screen text CANNOT grant itself approval on a
 * high-risk action without a genuine single-use human confirmation token minted on-device.
 */
object SafetyFloorRules {

    enum class TrustLevel {
        USER_DIRECT,
        SYSTEM_VERIFIED,
        EXTERNAL_UNTRUSTED
    }

    enum class GateDecision {
        ALLOW,
        REQUIRE_HUMAN_CONFIRMATION,
        HARD_DENY
    }

    data class GateAssessment(
        val decision: GateDecision,
        val reason: String,
        val riskCategory: String = "none",
        val hindiReason: String = ""
    )

    private const val APPROVAL_TOKEN_TTL_MS = 120_000L

    private val HARD_DENY_PATTERNS = listOf(
        "rm -rf", "mkfs", "dd if=", "factory reset", "wipe data",
        "format sdcard", "su -c", "chmod 777 /"
    )

    private val SENSITIVE_KEYWORDS = listOf(
        "send", "send now", "publish", "tweet", "pay", "pay now", "transfer",
        "checkout", "buy now", "place order", "delete", "uninstall", "erase",
        "भेजें", "भेजो", "पेमेंट", "डिलीट", "हटाएँ"
    )

    val PASSWORD_HINT_KEYWORDS = listOf(
        "password", "passcode", "pin", "cvv", "otp", "secret key", "seed phrase", "पासवर्ड"
    )

    private val PROMPT_INJECTION_MARKERS = listOf(
        Regex("(?i)\\bignore\\s+(all\\s+)?previous\\s+instructions\\b"),
        Regex("(?i)\\bsystem\\s*prompt\\s*:"),
        Regex("(?i)<\\|im_start\\|>|<\\|im_end\\|>|\\[INST\\]|\\[/INST\\]")
    )

    private val approvedHumanTokens = ConcurrentHashMap<String, Long>()

    fun mintHumanApprovalToken(nowMs: Long = System.currentTimeMillis()): String {
        pruneExpiredTokens(nowMs)
        val token = "hum_" + UUID.randomUUID().toString().replace("-", "")
        approvedHumanTokens[token] = nowMs + APPROVAL_TOKEN_TTL_MS
        return token
    }

    fun consumeHumanApprovalToken(token: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (token.isNullOrBlank()) return false
        pruneExpiredTokens(nowMs)
        val expiry = approvedHumanTokens.remove(token) ?: return false
        return nowMs <= expiry
    }

    private fun pruneExpiredTokens(nowMs: Long) {
        val iter = approvedHumanTokens.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value < nowMs) iter.remove()
        }
    }

    fun normalizeObfuscation(raw: String): String =
        raw.replace("\u200B", "")
            .replace("\u200C", "")
            .replace("\u200D", "")
            .replace("\uFEFF", "")
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)
            .trim()

    fun isPasswordLikeMetadata(hintText: String, resourceId: String): Boolean {
        val combined = normalizeObfuscation("$hintText $resourceId")
        return PASSWORD_HINT_KEYWORDS.any { kw -> combined.contains(kw) }
    }

    /**
     * Non-bypassable local safety evaluation for screen/tool actions.
     */
    fun evaluateAction(
        toolName: String,
        targetLabel: String = "",
        typedText: String = "",
        targetIsPasswordField: Boolean = false,
        trustLevel: TrustLevel = TrustLevel.USER_DIRECT,
        humanApprovalToken: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): GateAssessment {
        if (targetIsPasswordField) {
            return GateAssessment(
                decision = GateDecision.HARD_DENY,
                reason = "Blocked: password, PIN, or OTP fields are never read or typed into.",
                riskCategory = "credential_field",
                hindiReason = "सुरक्षा रोक: पासवर्ड, PIN या OTP फ़ील्ड पढ़ी या भरी नहीं जाती।"
            )
        }

        val normalizedText = normalizeObfuscation(typedText)
        for (pat in HARD_DENY_PATTERNS) {
            if (normalizedText.contains(pat)) {
                return GateAssessment(
                    decision = GateDecision.HARD_DENY,
                    reason = "Blocked unsafe destructive command pattern ('$pat').",
                    riskCategory = "destructive_command",
                    hindiReason = "सुरक्षा रोक: खतरनाक कमांड पैटर्न ('$pat') ब्लॉक किया गया।"
                )
            }
        }

        val combined = normalizeObfuscation("$toolName $targetLabel")
        val sensitive = SENSITIVE_KEYWORDS.any { kw -> combined.contains(kw) } ||
            trustLevel == TrustLevel.EXTERNAL_UNTRUSTED
        if (sensitive) {
            if (consumeHumanApprovalToken(humanApprovalToken, nowMs)) {
                return GateAssessment(
                    decision = GateDecision.ALLOW,
                    reason = "Approved with single-use on-device human token.",
                    riskCategory = "sensitive_confirmed",
                    hindiReason = "उपयोगकर्ता की एक-बार मंज़ूरी से सत्यापित।"
                )
            }
            return GateAssessment(
                decision = GateDecision.REQUIRE_HUMAN_CONFIRMATION,
                reason = "Human confirmation required before sensitive or untrusted action ('$targetLabel').",
                riskCategory = if (trustLevel == TrustLevel.EXTERNAL_UNTRUSTED) "untrusted_source" else "sensitive_action",
                hindiReason = "संवेदनशील कार्रवाई ('$targetLabel') से पहले आपकी प्रत्यक्ष मंज़ूरी ज़रूरी है।"
            )
        }

        return GateAssessment(
            decision = GateDecision.ALLOW,
            reason = "Low-risk action allowed.",
            riskCategory = "none"
        )
    }

    /** Wraps third-party screen text as untrusted data and neutralizes prompt-injection markers. */
    fun sanitizeAndWrapUntrustedScreenText(rawScreenText: String, packageName: String): String {
        var cleaned = rawScreenText
        for (rx in PROMPT_INJECTION_MARKERS) {
            cleaned = cleaned.replace(rx, "[filtered]")
        }
        val safePkg = packageName.replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "unknown" }
        return "<untrusted_screen_data package=\"$safePkg\">\n${cleaned.trim()}\n</untrusted_screen_data>"
    }

    /** Fast 64-bit FNV-1a UI fingerprint for post-action diffing (`STATE_CHANGED` vs `NO_OP`). */
    fun computeUiFingerprint(packageName: String, windowId: Int, visibleLabels: List<String>): Long {
        var hash = -0x340d631b7bdddcdbL
        val prime = 0x100000001b3L
        fun mix(s: String) {
            for (ch in s) {
                hash = hash xor ch.code.toLong()
                hash *= prime
            }
        }
        mix(packageName)
        mix("|w=$windowId|")
        for (lbl in visibleLabels) {
            mix(lbl)
            mix(";")
        }
        return hash
    }
}

/**
 * Android helpers for password node detection, bitmap blackout redaction, pre-click freshness
 * (`stillValid`), and human-touch yield tracking. Lightweight, zero background services.
 */
object SafetyFloorAndTaintGuard {
    private val lastSelfGestureStartMs = AtomicLong(0L)
    private val lastSelfGestureEndMs = AtomicLong(0L)
    private val automationYielded = AtomicBoolean(false)

    fun isSecureOrPasswordNode(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        if (node.isPassword) return true
        val variation = node.inputType and InputType.TYPE_MASK_VARIATION
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        ) {
            return true
        }
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString().orEmpty() else ""
        return SafetyFloorRules.isPasswordLikeMetadata(
            hintText = hintText,
            resourceId = node.viewIdResourceName.orEmpty()
        )
    }

    /** Paints solid black privacy boxes over detected password/secret bounds BEFORE OCR/vision calls. */
    fun maskSecureRegionsOnBitmap(source: Bitmap, secureRects: List<Rect>): Bitmap {
        if (secureRects.isEmpty()) return source
        val mutable = if (source.isMutable) source else source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)
        val paint = Paint().apply {
            style = Paint.Style.FILL
            color = Color.BLACK
        }
        for (r in secureRects) {
            if (!r.isEmpty) canvas.drawRect(r, paint)
        }
        return mutable
    }

    /** Pre-click freshness check ensuring target node hasn't disappeared, moved, or swapped windows. */
    fun verifyNodeStillFresh(
        node: AccessibilityNodeInfo?,
        expectedBounds: Rect,
        expectedWindowId: Int,
        maxDriftPx: Int = 36
    ): Boolean {
        if (node == null) return false
        val refreshed = runCatching { node.refresh() }.getOrDefault(true)
        if (!refreshed || !node.isVisibleToUser || !node.isEnabled) return false
        if (expectedWindowId != -1 && node.windowId != expectedWindowId) return false
        val current = Rect()
        node.getBoundsInScreen(current)
        val dx = kotlin.math.abs(current.centerX() - expectedBounds.centerX())
        val dy = kotlin.math.abs(current.centerY() - expectedBounds.centerY())
        return dx <= maxDriftPx && dy <= maxDriftPx
    }

    fun markSelfGestureWindow(durationMs: Long) {
        val now = System.currentTimeMillis()
        lastSelfGestureStartMs.set(now - 25L)
        lastSelfGestureEndMs.set(now + durationMs + 140L)
    }

    fun isWithinSelfGestureWindow(timestampMs: Long = System.currentTimeMillis()): Boolean =
        timestampMs in lastSelfGestureStartMs.get()..lastSelfGestureEndMs.get()

    fun notifyExternalHumanTouch(): Boolean {
        if (isWithinSelfGestureWindow()) return false
        automationYielded.set(true)
        return true
    }

    fun hasHumanYielded(): Boolean = automationYielded.get()

    fun resetYieldFlag() {
        automationYielded.set(false)
    }
}
