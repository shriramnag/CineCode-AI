package ai.antigem.myraa

import java.util.Locale

/** Explicit lifecycle state for on-demand local screen actions (pure Kotlin JVM-safe). */
enum class ScreenActionPhase {
    IDLE,
    READING_SCREEN,
    TARGET_FOUND,
    EXECUTING,
    VERIFYING,
    SUCCESS,
    FAILED,
    CANCELLED
}

enum class ScreenExecutionLevel {
    NONE,
    L1_ACCESSIBILITY_CLICK,
    L2_PHYSICAL_GESTURE
}

enum class ScreenGestureStatus {
    SUBMITTED,
    COMPLETED,
    CANCELLED,
    FAILED,
    BLOCKED
}

/** Pure JVM rectangle for targeting, bounds checks, and redaction without Android `Rect`. */
data class ScreenIntRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Long get() = width.toLong() * height.toLong()
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val isValid: Boolean get() = width > 0 && height > 0

    fun contains(x: Float, y: Float): Boolean =
        x >= left && x < right && y >= top && y < bottom

    fun encloses(other: ScreenIntRect): Boolean =
        left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom
}

/** Immutable UI node captured on-demand; password/OTP fields always redact their visible text. */
data class ScreenElement(
    val index: Int,
    val id: String,
    val text: String,
    val contentDescription: String,
    val hint: String,
    val resourceId: String,
    val className: String,
    val bounds: ScreenIntRect,
    val depth: Int = 0,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val enabled: Boolean = true,
    val scrollable: Boolean = false,
    val checked: Boolean = false,
    val selected: Boolean = false,
    val password: Boolean = false
) {
    /** Never exposes text/desc/hint for password, PIN, or OTP nodes. */
    val safeLabel: String
        get() = if (password) "[REDACTED_PASSWORD_FIELD]"
        else text.ifBlank { contentDescription }.ifBlank { hint }.trim().take(120)

    val shortResourceId: String
        get() = resourceId.substringAfterLast('/', resourceId).trim()

    val isActionable: Boolean
        get() = enabled && !password && clickable
}

/** Lightweight immutable snapshot returned by [OnDemandScreenReader] (zero live streaming). */
data class ScreenSnapshot(
    val packageName: String,
    val windowId: Int,
    val capturedAtMs: Long,
    val elements: List<ScreenElement>,
    val secureBounds: List<ScreenIntRect> = emptyList(),
    val fingerprint: Long = 0L
) {
    /**
     * Compact prompt-safe representation wrapped inside `<untrusted_screen_data>` with password
     * fields redacted and inline prompt-injection strings filtered.
     */
    fun toSanitizedPromptSummary(maxElements: Int = 60): String {
        val safeMax = maxElements.coerceIn(1, 150)
        val body = buildString {
            appendLine("window=$windowId elements=${elements.size} redacted=${secureBounds.size} fp=$fingerprint")
            elements.take(safeMax).forEach { el ->
                val flags = buildList {
                    if (el.clickable) add("click")
                    if (el.editable) add("edit")
                    if (el.scrollable) add("scroll")
                    if (el.checked) add("checked")
                    if (el.password) add("PASSWORD")
                }.joinToString(",")
                val label = el.safeLabel.ifBlank { el.shortResourceId.ifBlank { el.className.substringAfterLast('.') } }
                val tag = if (flags.isNotEmpty()) " [$flags]" else ""
                appendLine("#${el.index} (${el.bounds.left},${el.bounds.top}-${el.bounds.right},${el.bounds.bottom})$tag $label")
            }
        }
        return SafetyFloorRules.sanitizeAndWrapUntrustedScreenText(body, packageName)
    }

    /**
     * Lightweight Hindi/English/Hinglish confidence scorer inspired by `ScreenTargetResolver`,
     * skipping password/disabled nodes cleanly.
     */
    fun findBestTarget(query: String): ScreenElement? {
        val q = SafetyFloorRules.normalizeObfuscation(query)
        if (q.isEmpty()) return null
        var bestEl: ScreenElement? = null
        var bestScore = 0
        for (el in elements) {
            if (!el.enabled || el.password) continue
            val label = SafetyFloorRules.normalizeObfuscation(el.safeLabel)
            val resId = SafetyFloorRules.normalizeObfuscation(el.shortResourceId)
            var score = when {
                label == q -> 100
                resId == q -> 90
                label.startsWith(q) -> 75
                label.contains(q) -> 60
                resId.contains(q) -> 45
                else -> 0
            }
            if (score > 0 && el.clickable) score += 15
            if (score > bestScore) {
                bestScore = score
                bestEl = el
            }
        }
        return bestEl
    }
}
