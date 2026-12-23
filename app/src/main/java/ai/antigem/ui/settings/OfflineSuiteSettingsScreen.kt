package ai.antigem.ui.settings

import ai.antigem.data.offline.OfflineSuiteBridge
import ai.antigem.data.offline.OfflineSuiteStatus
import ai.antigem.ui.components.bouncyVerticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Isolated Settings screen for `cinecode_ai_fallback/` (`feature/offline-suite-v1-0-2`):
 * - Force Offline Mode toggle + live status badge (`● Offline: Qwen 0.5B` / `● Online: Groq`)
 * - Secure copy-paste inputs for the 6 free API keys written atomically (0600) to `.env`
 */
@Composable
fun OfflineSuiteSettingsScreen(
    cardBg: Color,
    cardBorder: BorderStroke,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var status by remember { mutableStateOf<OfflineSuiteStatus?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var feedbackError by remember { mutableStateOf(false) }

    val inputs = remember {
        mutableStateMapOf<String, String>().apply {
            OfflineSuiteBridge.ALLOWED_KEYS.forEach { put(it.envKey, "") }
        }
    }
    val visible = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(Unit) {
        status = withContext(Dispatchers.IO) { OfflineSuiteBridge.readStatus(context) }
    }

    val current = status
    val isOnlineBadge = current?.badge?.startsWith("● Online") == true
    val badgeColor = if (isOnlineBadge) Color(0xFF22C55E) else Color(0xFFF59E0B)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .bouncyVerticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Card 1: Force Offline toggle + Live Badge
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Force Offline Mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeColor.copy(alpha = 0.14f))
                    .border(BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = current?.badge ?: "● Loading...",
                    color = badgeColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = if (current?.forceOffline == true) {
                            "Offline ON (llama.cpp active)"
                        } else {
                            "Online + Auto Fallback"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "ON: starts ./start_ai.sh · OFF: stops ./stop_ai.sh to free RAM",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = current?.forceOffline == true,
                    enabled = !busy && current?.found == true,
                    onCheckedChange = { checked ->
                        busy = true
                        feedback = ""
                        feedbackError = false
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                OfflineSuiteBridge.setForceOffline(context, checked)
                            }
                            status = res.status
                            feedbackError = !res.ok
                            feedback = if (res.ok) {
                                if (checked) "Force Offline ON — local llama.cpp started."
                                else "Online mode ON — local server stopped to free RAM."
                            } else {
                                res.error.ifBlank { "Mode switch failed." }
                            }
                            busy = false
                        }
                    },
                )
            }
            if (current != null && !current.found) {
                Text(
                    text = "Not found at: ${current.suiteDirPath}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        // Card 2: Free API Key copy-paste box (.env)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Free API Keys (.env)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Paste keys below and tap Save. Blank fields keep existing saved keys. Saved securely (0600) to cinecode_ai_fallback/.env.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OfflineSuiteBridge.ALLOWED_KEYS.forEach { spec ->
                val saved = current?.keys?.firstOrNull { it.spec.envKey == spec.envKey }
                val isShown = visible[spec.envKey] == true
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(spec.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = if (saved?.configured == true) "Saved: ${saved.masked}" else "Not set",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (saved?.configured == true) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedTextField(
                        value = inputs[spec.envKey].orEmpty(),
                        onValueChange = { inputs[spec.envKey] = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(spec.envKey) },
                        visualTransformation = if (isShown) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { visible[spec.envKey] = !isShown }) {
                                Icon(
                                    imageVector = if (isShown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (isShown) "Hide key" else "Show key",
                                )
                            }
                        },
                    )
                }
            }

            Button(
                onClick = {
                    val toSave = inputs.filterValues { it.isNotBlank() }.toMap()
                    if (toSave.isEmpty()) {
                        feedbackError = true
                        feedback = "Paste at least one API key before saving."
                        return@Button
                    }
                    busy = true
                    feedback = ""
                    feedbackError = false
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            OfflineSuiteBridge.saveApiKeys(context, toSave, keepExistingOnBlank = true)
                        }
                        status = res.status
                        if (res.ok) {
                            toSave.keys.forEach { inputs[it] = "" }
                            feedbackError = false
                            feedback = "Keys saved securely to cinecode_ai_fallback/.env (0600)."
                        } else {
                            feedbackError = true
                            feedback = res.error.ifBlank { "Failed to save keys." }
                        }
                        busy = false
                    }
                },
                enabled = !busy && current?.found == true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "Saving..." else "Save (.env)")
            }

            if (feedback.isNotEmpty()) {
                Text(
                    text = feedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (feedbackError) MaterialTheme.colorScheme.error else Color(0xFF22C55E),
                )
            }
        }
    }
}
