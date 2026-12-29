package ai.antigem.myraa

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.agent.unified.UnifiedChatStore
import ai.antigem.domain.model.AgentKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure JVM-testable rules for CineCode-AI `Settings → AI Providers (ON / OFF)`.
 *
 * Zero Android / `org.json` dependencies so plain JUnit tests run cleanly on JVM stubs.
 */
object ProviderToggleRules {
    const val ID_ANTIGRAVITY = "ANTIGRAVITY"
    const val ID_OPENROUTER = "OPENROUTER"
    const val ID_FREEAI = "FREEAI"
    const val ID_OPENCODE = "OPENCODE"
    const val ID_GEMINI_POOL = "GEMINI_POOL"

    /** Approved main-chat fallback order (strictly skips any provider switched OFF). */
    val MAIN_CHAT_FALLBACK_ORDER: List<String> = listOf(
        ID_ANTIGRAVITY,
        ID_OPENROUTER,
        ID_FREEAI,
        ID_OPENCODE
    )

    val ALL_TOGGLE_IDS: List<String> = listOf(
        ID_ANTIGRAVITY,
        ID_OPENROUTER,
        ID_FREEAI,
        ID_OPENCODE,
        ID_GEMINI_POOL
    )

    const val ALL_DISABLED_MESSAGE_HI =
        "सभी AI प्रोवाइडर बंद हैं — Settings → AI Providers में कम से कम एक ON करें।"

    fun displayName(providerId: String): String = when (providerId.trim().uppercase()) {
        ID_ANTIGRAVITY -> "Antigravity"
        ID_OPENROUTER -> "OpenRouter"
        ID_FREEAI -> "FreeAI.com"
        ID_OPENCODE -> "OpenCode"
        ID_GEMINI_POOL -> "Gemini / MYRAA API Pool"
        else -> providerId.trim().ifBlank { "Unknown" }
    }

    fun isEnabledInMap(providerId: String, enabledMap: Map<String, Boolean>): Boolean =
        enabledMap[providerId] ?: true

    fun filterEnabledChain(
        chain: List<String> = MAIN_CHAT_FALLBACK_ORDER,
        enabledMap: Map<String, Boolean>
    ): List<String> = chain.filter { isEnabledInMap(it, enabledMap) }

    /**
     * Picks [preferred] when it is ON, otherwise the first ON provider inside [fallbackChain].
     * Returns `null` when every provider in [fallbackChain] is OFF.
     */
    fun resolveNextEnabledProvider(
        preferred: String?,
        enabledMap: Map<String, Boolean>,
        fallbackChain: List<String> = MAIN_CHAT_FALLBACK_ORDER
    ): String? {
        val clean = preferred?.trim()?.uppercase().orEmpty()
        if (clean.isNotEmpty() && isEnabledInMap(clean, enabledMap)) {
            return clean
        }
        return fallbackChain.firstOrNull { isEnabledInMap(it, enabledMap) }
    }

    /** Returns enabled backup providers after [failedProvider], preserving fallback order. */
    fun buildFailoverChainAfter(
        failedProvider: String,
        enabledMap: Map<String, Boolean>,
        fallbackChain: List<String> = MAIN_CHAT_FALLBACK_ORDER
    ): List<String> {
        val failed = failedProvider.trim().uppercase()
        return fallbackChain.filter { it != failed && isEnabledInMap(it, enabledMap) }
    }

    fun formatActiveLabel(providerId: String?): String {
        val clean = providerId?.trim().orEmpty()
        if (clean.isEmpty() || clean.equals("NONE", ignoreCase = true)) {
            return "Active: None (All OFF)"
        }
        return "Active: ${displayName(clean)}"
    }

    fun countEnabled(
        enabledMap: Map<String, Boolean>,
        ids: List<String> = ALL_TOGGLE_IDS
    ): Int = ids.count { isEnabledInMap(it, enabledMap) }

    fun summaryBadge(
        enabledMap: Map<String, Boolean>,
        ids: List<String> = ALL_TOGGLE_IDS
    ): String {
        val onCount = countEnabled(enabledMap, ids)
        return if (onCount == 0) "All OFF" else "$onCount/${ids.size} ON"
    }

    /**
     * Decides whether a slot inside [MyraaApiFallbackManager] must be skipped because its
     * provider toggle is OFF (stored encrypted API keys remain completely untouched).
     */
    fun shouldSkipMyraaPoolSlot(
        slotId: String,
        provider: String,
        endpointUrl: String,
        freeAiSlotId: String,
        geminiProvider: String,
        enabledMap: Map<String, Boolean>
    ): Boolean {
        if (slotId == freeAiSlotId && !isEnabledInMap(ID_FREEAI, enabledMap)) {
            return true
        }
        if (endpointUrl.contains("openrouter.ai", ignoreCase = true) && !isEnabledInMap(ID_OPENROUTER, enabledMap)) {
            return true
        }
        if (provider == geminiProvider && !isEnabledInMap(ID_GEMINI_POOL, enabledMap)) {
            return true
        }
        return false
    }
}

/**
 * Lightweight SharedPreferences-backed manager for `Settings → AI Providers (ON / OFF)`.
 *
 * - Stores ONLY boolean ON/OFF flags (`enabled_<ID>`), defaulting to `true`.
 * - Turning a provider OFF NEVER deletes or modifies its API key, token, or model setting.
 * - Exposes a live [activeProviderLabel] (`Active: <Provider>`) for chat status indicators.
 */
object ProviderToggleManager {
    private const val PREFS_NAME = "cinecode_ai_provider_toggles"
    private const val KEY_PREFIX = "enabled_"

    @Volatile
    private var loaded = false

    private val _toggleStates = MutableStateFlow(defaultToggleMap())
    val toggleStates: StateFlow<Map<String, Boolean>> = _toggleStates.asStateFlow()

    private val _activeProviderId = MutableStateFlow(ProviderToggleRules.ID_ANTIGRAVITY)
    val activeProviderId: StateFlow<String> = _activeProviderId.asStateFlow()

    private val _activeProviderLabel = MutableStateFlow(
        ProviderToggleRules.formatActiveLabel(ProviderToggleRules.ID_ANTIGRAVITY)
    )
    val activeProviderLabel: StateFlow<String> = _activeProviderLabel.asStateFlow()

    private fun defaultToggleMap(): Map<String, Boolean> =
        ProviderToggleRules.ALL_TOGGLE_IDS.associateWith { true }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context) {
        ensureLoaded(context, force = true)
    }

    fun ensureLoaded(context: Context, force: Boolean = false) {
        if (loaded && !force) return
        synchronized(this) {
            if (loaded && !force) return
            val sp = prefs(context)
            val map = LinkedHashMap<String, Boolean>(ProviderToggleRules.ALL_TOGGLE_IDS.size)
            for (id in ProviderToggleRules.ALL_TOGGLE_IDS) {
                map[id] = sp.getBoolean("$KEY_PREFIX$id", true)
            }
            _toggleStates.value = map
            loaded = true
            syncActiveLabelWithToggles(map)
        }
    }

    fun snapshot(context: Context): Map<String, Boolean> {
        ensureLoaded(context)
        return _toggleStates.value
    }

    fun isEnabled(context: Context, providerId: String): Boolean {
        ensureLoaded(context)
        return ProviderToggleRules.isEnabledInMap(providerId, _toggleStates.value)
    }

    /**
     * Switches a provider ON or OFF without touching any saved API key, token, or model setting.
     */
    fun setEnabled(context: Context, providerId: String, enabled: Boolean) {
        val cleanId = providerId.trim().uppercase()
        ensureLoaded(context)
        prefs(context).edit().putBoolean("$KEY_PREFIX$cleanId", enabled).apply()
        val updated = _toggleStates.value.toMutableMap().apply { put(cleanId, enabled) }
        _toggleStates.value = updated
        syncActiveLabelWithToggles(updated)
        runCatching { MyraaApiFallbackManager.refreshPoolCount(context) }
    }

    /** Records the provider that actually responded so UI displays live `Active: <Provider>`. */
    fun recordActiveProvider(providerId: String, modelId: String = "") {
        val cleanId = providerId.trim().uppercase()
        if (cleanId.isEmpty()) return
        _activeProviderId.value = cleanId
        _activeProviderLabel.value = ProviderToggleRules.formatActiveLabel(cleanId)
    }

    fun summaryBadge(context: Context): String {
        ensureLoaded(context)
        return ProviderToggleRules.summaryBadge(_toggleStates.value)
    }

    private fun syncActiveLabelWithToggles(map: Map<String, Boolean>) {
        val current = _activeProviderId.value
        val next = ProviderToggleRules.resolveNextEnabledProvider(
            preferred = if (current in ProviderToggleRules.MAIN_CHAT_FALLBACK_ORDER) current else null,
            enabledMap = map,
            fallbackChain = ProviderToggleRules.MAIN_CHAT_FALLBACK_ORDER
        )
        if (next == null) {
            _activeProviderId.value = "NONE"
            _activeProviderLabel.value = ProviderToggleRules.formatActiveLabel(null)
        } else if (!ProviderToggleRules.isEnabledInMap(current, map)) {
            _activeProviderId.value = next
            _activeProviderLabel.value = ProviderToggleRules.formatActiveLabel(next)
        } else {
            _activeProviderLabel.value = ProviderToggleRules.formatActiveLabel(current)
        }
    }
}

private data class ProviderRowUiSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val statusText: String,
    val statusReady: Boolean
)

/**
 * Animated Gold-Round Capsule dialog for `Settings → AI Providers (ON / OFF)`.
 */
@Composable
fun AiProvidersToggleDialog(
    enabledAgents: Set<AgentKind> = setOf(AgentKind.AGY),
    onDismiss: () -> Unit,
    onChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val palette = rememberGlowPalette()
    val toggles by ProviderToggleManager.toggleStates.collectAsState()
    val activeLabel by ProviderToggleManager.activeProviderLabel.collectAsState()

    val statusSnapshot = remember(context, toggles, enabledAgents) {
        val orHasKey = runCatching { UnifiedChatStore.resolveOpenRouterApiKey(context).isNotBlank() }.getOrDefault(false)
        val freeAiReady = runCatching { FreeAiApiManager.status(context).tokenSet }.getOrDefault(false)
        val geminiReady = runCatching { MyraaNativeBridge.readSavedGeminiKey(context).isNotBlank() }.getOrDefault(false)
        val openCodeLinked = AgentKind.OPENCODE in enabledAgents
        listOf(
            ProviderRowUiSpec(
                id = ProviderToggleRules.ID_ANTIGRAVITY,
                title = "Antigravity (AGY)",
                subtitle = "प्राथमिक मुख्य चैट एजेंट",
                statusText = if (AgentKind.AGY in enabledAgents) "Online" else "Agents OFF",
                statusReady = AgentKind.AGY in enabledAgents
            ),
            ProviderRowUiSpec(
                id = ProviderToggleRules.ID_OPENROUTER,
                title = "OpenRouter",
                subtitle = "फ़्री Tool-Calling बैकअप #1",
                statusText = if (orHasKey) "Key Saved" else "Not set",
                statusReady = orHasKey
            ),
            ProviderRowUiSpec(
                id = ProviderToggleRules.ID_FREEAI,
                title = "FreeAI.com",
                subtitle = "388 फ़्री मॉडल बैकअप #2",
                statusText = if (freeAiReady) "Key Saved" else "Not set",
                statusReady = freeAiReady
            ),
            ProviderRowUiSpec(
                id = ProviderToggleRules.ID_OPENCODE,
                title = "OpenCode",
                subtitle = "लोकल/कोडिंग बैकअप #3",
                statusText = if (openCodeLinked) "Linked" else "Not linked",
                statusReady = openCodeLinked
            ),
            ProviderRowUiSpec(
                id = ProviderToggleRules.ID_GEMINI_POOL,
                title = "Gemini / MYRAA API Pool",
                subtitle = "MYRAA वॉइस व मल्टी-API पूल",
                statusText = if (geminiReady) "Key Saved" else "Not set",
                statusReady = geminiReady
            )
        )
    }

    val enabledMainChain = ProviderToggleRules.filterEnabledChain(enabledMap = toggles)
    val anyMainEnabled = enabledMainChain.isNotEmpty()
    val linkedOtherAgents = remember(enabledAgents) {
        buildList {
            if (AgentKind.CLAUDE in enabledAgents) add("Claude")
            if (AgentKind.CODEX in enabledAgents) add("Codex")
            if (AgentKind.DSH in enabledAgents) add("DeepSeek Harness")
            if (AgentKind.LOCAL in enabledAgents) add("Local AI")
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        CinemaAnimatedDialogCard(horizontalPadding = 16.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cyan.copy(alpha = 0.14f))
                        .border(1.dp, palette.cyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = palette.cyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "AI Providers (ON / OFF)",
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "OFF करने पर API Key सुरक्षित रहेगी",
                        color = palette.muted,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = palette.muted,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onDismiss() }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlowActivePill(
                    label = activeLabel,
                    active = anyMainEnabled
                )
                Text(
                    text = if (anyMainEnabled) {
                        "क्रम: ${enabledMainChain.joinToString(" → ") { ProviderToggleRules.displayName(it) }}"
                    } else {
                        "कोई मुख्य प्रोवाइडर चालू नहीं"
                    },
                    color = if (anyMainEnabled) palette.muted else palette.red,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                statusSnapshot.forEach { spec ->
                    val isOn = ProviderToggleRules.isEnabledInMap(spec.id, toggles)
                    val rowShape = RoundedCornerShape(18.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(if (isOn) palette.card else palette.pillBg.copy(alpha = 0.65f))
                            .border(
                                1.dp,
                                if (isOn) palette.goldRim.copy(alpha = 0.42f) else palette.border.copy(alpha = 0.6f),
                                rowShape
                            )
                            .clickable {
                                ProviderToggleManager.setEnabled(context, spec.id, !isOn)
                                onChanged()
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = spec.title,
                                    color = if (isOn) palette.text else palette.muted,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val badgeColor = when {
                                    !isOn -> palette.red
                                    spec.statusReady -> palette.green
                                    else -> palette.muted
                                }
                                Text(
                                    text = if (!isOn) "OFF" else spec.statusText,
                                    color = badgeColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(badgeColor.copy(alpha = 0.13f))
                                        .border(0.8.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(50))
                                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                )
                            }
                            Text(
                                text = spec.subtitle,
                                color = palette.muted.copy(alpha = if (isOn) 0.92f else 0.65f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = isOn,
                            onCheckedChange = { checked ->
                                ProviderToggleManager.setEnabled(context, spec.id, checked)
                                onChanged()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.onAccent,
                                checkedTrackColor = palette.gold,
                                checkedBorderColor = palette.goldRim,
                                uncheckedThumbColor = palette.muted,
                                uncheckedTrackColor = palette.pillBg,
                                uncheckedBorderColor = palette.border
                            )
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.pillBg)
                        .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (linkedOtherAgents.isNotEmpty()) {
                            "जुड़े एजेंट (Settings → Agents): ${linkedOtherAgents.joinToString(", ")}"
                        } else {
                            "अन्य एजेंट (Claude, Codex, DeepSeek, Local AI): Settings → Agents से ON करें"
                        },
                        color = palette.muted,
                        fontSize = 10.sp
                    )
                }
            }

            if (!anyMainEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.red.copy(alpha = 0.11f))
                        .border(1.dp, palette.red.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = ProviderToggleRules.ALL_DISABLED_MESSAGE_HI,
                        color = palette.red,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                CinemaCapsuleButton(
                    text = "बंद करें",
                    onClick = onDismiss,
                    style = CapsuleStyle.GOLD,
                    height = 38.dp
                )
            }
        }
    }
}
