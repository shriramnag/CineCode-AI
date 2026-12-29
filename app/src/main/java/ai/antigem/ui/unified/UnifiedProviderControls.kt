package ai.antigem.ui.unified

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.unified.OpenRouterFreeModelCatalog
import ai.antigem.data.agent.unified.OpenRouterToolClient
import ai.antigem.data.agent.unified.UnifiedBadgeResolver
import ai.antigem.data.agent.unified.UnifiedChatStore
import ai.antigem.data.agent.unified.UnifiedProviderId
import ai.antigem.data.agent.unified.UnifiedRouteMode
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import ai.antigem.myraa.ProviderToggleManager
import ai.antigem.myraa.ProviderToggleRules
import ai.antigem.ui.components.AgyAccent
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import ai.antigem.ui.components.OpenCodeAccent
import kotlinx.coroutines.launch

/**
 * Unified Chat Update #4: Lightweight Material You Per-Message AI Provider Badge.
 *
 * Displays clearly beneath each AI response whether it was authored by
 * `⚡ Antigravity`, `🔄 OpenRouter (Backup)`, or `🛠️ OpenCode`.
 */
@Composable
fun UnifiedProviderBadgePill(
    message: ChatMessage,
    activeAgent: AgentKind = AgentKind.AGY,
    modifier: Modifier = Modifier
) {
    val badge = remember(message.providerBadge, message.providerId, message.modelId, message.isBackupFallback, activeAgent) {
        UnifiedBadgeResolver.resolveBadge(message, activeAgent)
    }
    if (badge.isBlank()) return

    val backupPurple = Color(0xFF9333EA)
    val freeAiCyan = Color(0xFF06B6D4)
    val accent = when {
        badge.contains("FreeAI", ignoreCase = true) -> freeAiCyan
        badge.contains("OpenRouter", ignoreCase = true) -> backupPurple
        badge.contains("OpenCode", ignoreCase = true) -> OpenCodeAccent
        badge.contains("Antigravity", ignoreCase = true) -> AgyAccent
        else -> MaterialTheme.colorScheme.primary
    }

    val modelTag = message.modelId?.trim()?.takeIf { it.isNotBlank() && !it.equals("gemini", ignoreCase = true) }
        ?.substringAfterLast('/')
        ?.removePrefix("MODEL_")
        ?.take(22)

    Surface(
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.11f),
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.30f)),
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = if (modelTag != null) "$badge ($modelTag)" else badge
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = badge,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                softWrap = false
            )
            if (!modelTag.isNullOrBlank()) {
                Text(
                    text = "· $modelTag",
                    fontSize = 9.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Clean Material You panel hosted inside the Model Selector sheet so the user can switch
 * between Auto (Google First → Backup), Google Antigravity, OpenRouter (Free), and OpenCode
 * inside the exact same conversation AND configure an optional OpenRouter API key once.
 */
@Composable
fun UnifiedRouterQuickPanel(
    currentMode: UnifiedRouteMode,
    autoFallbackEnabled: Boolean,
    commonChatEnabled: Boolean,
    hasOpenRouterKey: Boolean,
    preferredOpenRouterModel: String,
    mcpCount: Int,
    onSelectMode: (UnifiedRouteMode) -> Unit,
    onToggleAutoFallback: (Boolean) -> Unit,
    onToggleCommonChat: (Boolean) -> Unit,
    onSaveOpenRouterKey: (String) -> Unit,
    onSelectOpenRouterModel: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val freeModels by OpenRouterToolClient.freeToolModels.collectAsState()
    val toggles by ProviderToggleManager.toggleStates.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    var keyDraft by remember { mutableStateOf("") }
    var refreshing by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            ) {
                Icon(
                    imageVector = Icons.Outlined.SwapHoriz,
                    contentDescription = null,
                    tint = AgyAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Unified AI Router · एक कॉमन चैट",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${currentMode.displayLabel} · MCP: $mcpCount जुड़े",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = "Toggle Unified Router Settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                UnifiedRouteMode.entries.forEach { mode ->
                    val providerKey = when (mode) {
                        UnifiedRouteMode.AUTO_GOOGLE_FIRST -> null
                        UnifiedRouteMode.MANUAL_ANTIGRAVITY -> ProviderToggleRules.ID_ANTIGRAVITY
                        UnifiedRouteMode.MANUAL_OPENROUTER -> ProviderToggleRules.ID_OPENROUTER
                        UnifiedRouteMode.MANUAL_FREEAI -> ProviderToggleRules.ID_FREEAI
                        UnifiedRouteMode.MANUAL_OPENCODE -> ProviderToggleRules.ID_OPENCODE
                    }
                    val enabled = providerKey == null || ProviderToggleRules.isEnabledInMap(providerKey, toggles)
                    val selected = mode == currentMode
                    val chipAccent = when (mode) {
                        UnifiedRouteMode.AUTO_GOOGLE_FIRST -> AgyAccent
                        UnifiedRouteMode.MANUAL_ANTIGRAVITY -> AgyAccent
                        UnifiedRouteMode.MANUAL_OPENROUTER -> Color(0xFF9333EA)
                        UnifiedRouteMode.MANUAL_FREEAI -> Color(0xFF06B6D4)
                        UnifiedRouteMode.MANUAL_OPENCODE -> OpenCodeAccent
                    }
                    FilterChip(
                        selected = selected && enabled,
                        enabled = true,
                        onClick = {
                            if (enabled) {
                                onSelectMode(mode)
                            } else {
                                val pName = providerKey?.let { ProviderToggleRules.displayName(it) } ?: "Provider"
                                AppToastHelper.showToast(
                                    "$pName बंद (OFF) है — Settings → AI Providers में ON करें।",
                                    ChatToastType.INFO
                                )
                            }
                        },
                        label = {
                            val baseLabel = when (mode) {
                                UnifiedRouteMode.AUTO_GOOGLE_FIRST -> "⚡ Auto (AGY→Backup)"
                                UnifiedRouteMode.MANUAL_ANTIGRAVITY -> "⚡ Antigravity"
                                UnifiedRouteMode.MANUAL_OPENROUTER -> "🔄 OpenRouter Free"
                                UnifiedRouteMode.MANUAL_FREEAI -> "✨ FreeAI.com"
                                UnifiedRouteMode.MANUAL_OPENCODE -> "🛠️ OpenCode"
                            }
                            Text(
                                text = if (enabled) baseLabel else "$baseLabel (OFF)",
                                fontSize = 11.sp,
                                color = if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else Color.Unspecified,
                                fontWeight = if (selected && enabled) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = chipAccent.copy(alpha = 0.16f),
                            selectedLabelColor = chipAccent
                        )
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "ऑटो-फ़ॉलबैक (429 / Quota / 403 पर)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "पहले Google Antigravity, सीमा पर तुरंत OpenRouter / OpenCode",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = autoFallbackEnabled, onCheckedChange = onToggleAutoFallback)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "कॉमन चैट सेक्शन (Unified Chat)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "सभी प्रोवाइडर एक कॉमन चैट इतिहास में दिखें",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = commonChatEnabled, onCheckedChange = onToggleCommonChat)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = { keyDraft = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            leadingIcon = { Icon(Icons.Outlined.Key, null, modifier = Modifier.size(16.dp)) },
                            placeholder = {
                                Text(
                                    if (hasOpenRouterKey) "OpenRouter कुंजी सेट है (बदलने के लिए पेस्ट करें)" else "OpenRouter API कुंजी (sk-or-...) डालें",
                                    fontSize = 11.sp
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(onClick = {
                            if (keyDraft.isNotBlank()) {
                                onSaveOpenRouterKey(keyDraft.trim())
                                keyDraft = ""
                                AppToastHelper.showToast("OpenRouter कुंजी सुरक्षित की गई ✔", ChatToastType.SUCCESS)
                            }
                        }) {
                            Icon(Icons.Outlined.Check, contentDescription = "Save OpenRouter Key", tint = OpenCodeAccent)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = Color(0xFF9333EA), modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "फ़्री Tool-Calling मॉडल (${if (freeModels.isEmpty()) OpenRouterFreeModelCatalog.DEFAULT_FREE_TOOL_MODELS.size else freeModels.size}):",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            if (!refreshing) {
                                refreshing = true
                                scope.launch {
                                    val list = OpenRouterToolClient.refreshFreeToolModels(force = true)
                                    refreshing = false
                                    AppToastHelper.showToast(
                                        if (list.isNotEmpty()) "${list.size} फ़्री Tool-Calling मॉडल मिले ✔" else "डिफ़ॉल्ट फ़्री मॉडल सक्रिय हैं",
                                        ChatToastType.INFO
                                    )
                                }
                            }
                        }) {
                            Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(if (refreshing) "लोडिंग..." else "रिफ़्रेश", fontSize = 11.sp)
                        }
                    }

                    val displayModels = remember(freeModels) {
                        if (freeModels.isNotEmpty()) freeModels.map { it.id }.take(12)
                        else OpenRouterFreeModelCatalog.DEFAULT_FREE_TOOL_MODELS
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        displayModels.forEach { mId ->
                            val isChosen = preferredOpenRouterModel.equals(mId, ignoreCase = true) ||
                                (preferredOpenRouterModel.isBlank() && mId == displayModels.first())
                            FilterChip(
                                selected = isChosen,
                                onClick = {
                                    onSelectOpenRouterModel(mId)
                                    UnifiedChatStore.setPreferredOpenRouterModel(context, mId)
                                    AppToastHelper.showToast("बैकअप मॉडल: ${mId.substringAfterLast('/')}", ChatToastType.INFO)
                                },
                                label = {
                                    Text(
                                        text = mId.substringAfterLast('/').removeSuffix(":free"),
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
