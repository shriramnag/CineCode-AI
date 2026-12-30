package ai.antigem.myraa

import android.graphics.Rect
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import ai.antigem.data.automation.AutomationAccessibilityService
import ai.antigem.data.privatespace.PrivateSpace

/**
 * Lightweight on-demand Accessibility tree reader built directly on top of CineCode-AI's existing
 * [AutomationAccessibilityService] (`AndroidAutomation.kt`).
 *
 * - ZERO new Android `Service` declarations.
 * - ZERO background loops or live video streaming (reads ONLY when explicitly called).
 * - Respects `PrivateSpace.pageOpen` privacy lock and redacts every password/PIN/OTP field.
 */
object OnDemandScreenReader {
    private const val DEFAULT_MAX_ELEMENTS = 120
    private const val HARD_MAX_ELEMENTS = 250
    private const val MAX_DEPTH = 18

    fun isServiceAvailable(): Boolean = AutomationAccessibilityService.instance != null

    /** Captures a single immutable redacted [ScreenSnapshot] from the active foreground window. */
    fun readCurrentScreen(maxElements: Int = DEFAULT_MAX_ELEMENTS): ScreenSnapshot? {
        if (PrivateSpace.pageOpen) return null
        val svc = AutomationAccessibilityService.instance ?: return null
        val root = resolveMainWindowRoot(svc) ?: return null

        val safeMax = maxElements.coerceIn(10, HARD_MAX_ELEMENTS)
        val pkgName = root.packageName?.toString().orEmpty().ifBlank { svc.foregroundPackage.orEmpty() }
        val windowId = root.windowId
        val elements = ArrayList<ScreenElement>(minOf(safeMax, 64))
        val secureBounds = ArrayList<ScreenIntRect>()
        val visibleLabels = ArrayList<String>(minOf(safeMax, 64))
        val scratchRect = Rect()

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_DEPTH || elements.size >= safeMax) return
            if (!runCatching { node.isVisibleToUser }.getOrDefault(true)) return

            node.getBoundsInScreen(scratchRect)
            val bounds = ScreenIntRect(scratchRect.left, scratchRect.top, scratchRect.right, scratchRect.bottom)
            val isPassword = SafetyFloorAndTaintGuard.isSecureOrPasswordNode(node)
            if (isPassword && bounds.isValid) {
                secureBounds.add(bounds)
            }

            val rawText = if (isPassword) "" else node.text?.toString().orEmpty().trim()
            val rawDesc = if (isPassword) "" else node.contentDescription?.toString().orEmpty().trim()
            val rawHint = if (isPassword || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                ""
            } else {
                node.hintText?.toString().orEmpty().trim()
            }
            val resId = node.viewIdResourceName.orEmpty().trim()
            val clickable = node.isClickable
            val editable = node.isEditable
            val scrollable = node.isScrollable

            val meaningful = isPassword || rawText.isNotEmpty() || rawDesc.isNotEmpty() ||
                clickable || editable || scrollable
            if (meaningful && bounds.isValid) {
                val idx = elements.size
                val el = ScreenElement(
                    index = idx,
                    id = "el_$idx",
                    text = rawText.take(120),
                    contentDescription = rawDesc.take(120),
                    hint = rawHint.take(80),
                    resourceId = resId,
                    className = node.className?.toString().orEmpty(),
                    bounds = bounds,
                    depth = depth,
                    clickable = clickable,
                    editable = editable,
                    enabled = node.isEnabled,
                    scrollable = scrollable,
                    checked = node.isChecked,
                    selected = node.isSelected,
                    password = isPassword
                )
                elements.add(el)
                if (el.safeLabel.isNotBlank()) visibleLabels.add(el.safeLabel)
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (elements.size >= safeMax) break
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                walk(child, depth + 1)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    @Suppress("DEPRECATION")
                    runCatching { child.recycle() }
                }
            }
        }

        walk(root, 0)
        val fp = SafetyFloorRules.computeUiFingerprint(pkgName, windowId, visibleLabels)
        return ScreenSnapshot(
            packageName = pkgName,
            windowId = windowId,
            capturedAtMs = System.currentTimeMillis(),
            elements = elements,
            secureBounds = secureBounds,
            fingerprint = fp
        )
    }

    /** Convenience helper returning prompt-safe untrusted text ready for on-demand AI reading. */
    fun readSanitizedScreenText(maxElements: Int = 60): String {
        if (PrivateSpace.pageOpen) {
            return "Private Space खुला है — स्क्रीन रीडिंग सुरक्षा के लिए रोकी गई है।"
        }
        if (AutomationAccessibilityService.instance == null) {
            return "Accessibility सर्विस चालू नहीं है — Settings → Android Automation में चालू करें।"
        }
        val snap = readCurrentScreen(maxElements = maxElements)
            ?: return "Accessibility सर्विस चालू है, पर अभी सक्रिय विंडो पढ़ने लायक नहीं है (स्क्रीन लॉक, ट्रांज़िशन या सुरक्षित/FLAG_SECURE ऐप हो सकता है)। कुछ पल बाद फिर प्रयास करें।"
        return snap.toSanitizedPromptSummary(maxElements = maxElements)
    }

    private fun pickPreferredWindowRoot(windows: List<AccessibilityWindowInfo>): AccessibilityNodeInfo? {
        val sorted = windows.sortedByDescending { it.layer }
        val preferred = sorted.firstOrNull { it.isActive && runCatching { it.root != null }.getOrDefault(false) }
            ?: sorted.firstOrNull { it.isFocused && runCatching { it.root != null }.getOrDefault(false) }
            ?: sorted.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && runCatching { it.root != null }.getOrDefault(false) }
            ?: sorted.firstOrNull { runCatching { it.root != null }.getOrDefault(false) }
        return runCatching { preferred?.root }.getOrNull()
    }

    private fun resolveMainWindowRoot(svc: AutomationAccessibilityService): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val displayWindows = runCatching {
                svc.windowsOnAllDisplays.get(Display.DEFAULT_DISPLAY).orEmpty()
            }.getOrDefault(emptyList())
            pickPreferredWindowRoot(displayWindows)?.let { return it }
        }
        // API 21+ fallback (minSdk = 24): covers Android 7–10 and cases where windowsOnAllDisplays returns empty.
        val legacyWindows = runCatching { svc.windows.orEmpty() }.getOrDefault(emptyList())
        pickPreferredWindowRoot(legacyWindows)?.let { return it }
        return runCatching { svc.rootInActiveWindow }.getOrNull()
    }
}
