package ai.antigem.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.memory.AgentMemory
import ai.antigem.data.memory.MemoryBridgeClient
import ai.antigem.data.memory.ProjectBrain
import ai.antigem.myraa.MyraaAgentMonitor
import ai.antigem.theme.GeminiBlue
import ai.antigem.theme.QuotaGreen
import ai.antigem.ui.components.bouncyVerticalScroll
import kotlinx.coroutines.launch

/**
 * Settings → Antigravity → Project Rules & Memory:
 * Lets the user view/edit AGENTS.md & GEMINI.md (global or for the active project)
 * and inspect or manually refresh the automatic Project Brain / Known Fixes memory.
 */
@Composable
fun AgyProjectMemoryScreen(
    cardBg: Color,
    cardBorder: BorderStroke,
    onOpenAgentMemory: () -> Unit
) {
    val activeProject by IdeDaemonManager.activeProject.collectAsState()
    val memoryChanges by AgentMemory.changes.collectAsState()
    val activePath = activeProject?.path?.removePrefix("file://")?.trimEnd('/')?.takeIf { it.isNotBlank() }
    val activeName = activeProject?.name?.takeIf { it.isNotBlank() }
        ?: activePath?.substringAfterLast('/')
        ?: "Active Project"

    var selectedFile by remember { mutableStateOf("AGENTS.md") }
    var selectedScope by remember(activePath) { mutableStateOf(if (activePath != null) "project" else "user") }
    var rules by remember { mutableStateOf<MemoryBridgeClient.RulesFile?>(null) }
    var editorText by remember { mutableStateOf("") }
    var loadingRules by remember { mutableStateOf(true) }
    var savingRules by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var statusErr by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    var brainMemories by remember { mutableStateOf<List<MemoryBridgeClient.Memory>>(emptyList()) }
    var loadingBrain by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(selectedFile, selectedScope, activePath, reloadKey) {
        loadingRules = true
        statusMsg = null
        statusErr = false
        val effectiveScope = if (selectedScope == "project" && activePath != null) "project" else "user"
        MemoryBridgeClient.rulesGet(effectiveScope, selectedFile, activePath)
            .onSuccess { rf ->
                rules = rf
                editorText = rf.content
            }
            .onFailure { e ->
                rules = null
                statusErr = true
                statusMsg = e.message ?: "Could not load $selectedFile from bridge."
            }
        loadingRules = false
    }

    LaunchedEffect(activePath, memoryChanges, reloadKey) {
        if (activePath == null) {
            brainMemories = emptyList()
            return@LaunchedEffect
        }
        loadingBrain = true
        MemoryBridgeClient.list()
            .onSuccess { (_, list) ->
                brainMemories = list.filter {
                    it.isProject && it.project.trimEnd('/') == activePath
                }.sortedByDescending { it.updated }
            }
        loadingBrain = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .bouncyVerticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Antigravity Rules Card (AGENTS.md / GEMINI.md)
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg),
            border = cardBorder
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Description, null, tint = GeminiBlue, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Antigravity Rules & Instructions", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { reloadKey++ }) {
                        Icon(Icons.Outlined.Refresh, "Reload", modifier = Modifier.size(18.dp))
                    }
                }
                Text(
                    "Rules saved in AGENTS.md or GEMINI.md guide Antigravity on architecture, build commands, and coding style in every session.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = muted
                )

                // File selector (AGENTS.md vs GEMINI.md)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("AGENTS.md", "GEMINI.md").forEach { file ->
                        FilterChip(
                            selected = selectedFile == file,
                            onClick = { selectedFile = file },
                            label = { Text(file, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
                        )
                    }
                }

                // Scope selector (Active Project vs All Projects)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedScope == "user" || activePath == null,
                        onClick = { selectedScope = "user" },
                        label = { Text("All Projects", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = selectedScope == "project" && activePath != null,
                        enabled = activePath != null,
                        onClick = { selectedScope = "project" },
                        label = { Text(if (activePath != null) activeName else "No Project Open", fontSize = 12.sp) }
                    )
                }

                rules?.let { rf ->
                    val stateTag = if (rf.exists) "existing file" else "created on save"
                    Text(
                        "${rf.path} ($stateTag)",
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = muted
                    )
                }

                if (loadingRules) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    OutlinedTextField(
                        value = editorText,
                        onValueChange = { editorText = it },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        placeholder = {
                            Text(
                                "# Project Rules for Antigravity\n" +
                                    "- Language: Explain in pure Hindi Devanagari\n" +
                                    "- Architecture & Build: Document main entry points and test commands"
                            )
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 190.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            enabled = !savingRules && editorText != (rules?.content ?: ""),
                            colors = ButtonDefaults.buttonColors(containerColor = GeminiBlue),
                            onClick = {
                                savingRules = true
                                statusMsg = null
                                statusErr = false
                                val effectiveScope = if (selectedScope == "project" && activePath != null) "project" else "user"
                                scope.launch {
                                    MemoryBridgeClient.rulesSave(effectiveScope, selectedFile, activePath, editorText)
                                        .onSuccess { saved ->
                                            rules = saved.copy(content = editorText)
                                            statusMsg = "Saved ${saved.path}"
                                        }
                                        .onFailure { e ->
                                            statusErr = true
                                            statusMsg = e.message ?: "Failed saving $selectedFile"
                                        }
                                    savingRules = false
                                }
                            }
                        ) {
                            Text(if (savingRules) "Saving..." else "Save")
                        }
                        if (editorText.isBlank()) {
                            OutlinedButton(onClick = {
                                editorText = buildString {
                                    appendLine("# $selectedFile — $activeName")
                                    appendLine()
                                    appendLine("## Overview")
                                    appendLine("- Main Creator: Shriram Nag (@shriramnag)")
                                    appendLine("- Workspace: ${activePath ?: "Global"}")
                                    appendLine()
                                    appendLine("## Rules for Antigravity")
                                    appendLine("- Inspect files before editing and explain clearly.")
                                    appendLine("- Record important decisions and fixes in Agent Memory.")
                                }
                            }) {
                                Text("Insert Template")
                            }
                        }
                    }
                }

                statusMsg?.let { msg ->
                    Text(
                        msg,
                        fontSize = 12.sp,
                        color = if (statusErr) MaterialTheme.colorScheme.error else QuotaGreen
                    )
                }
            }
        }

        // 2. Automatic Project Brain Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg),
            border = cardBorder
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Memory, null, tint = QuotaGreen, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Automatic Project Brain", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                Text(
                    "CineCode-AI automatically saves recent changed files, build errors/fixes, and next steps per project so Antigravity & MYRAA stay synced across chats.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = muted
                )

                if (activePath == null) {
                    Text(
                        "Open a workspace/project in Files or Chat to view and sync its Project Brain.",
                        fontSize = 12.sp,
                        color = muted
                    )
                } else {
                    if (loadingBrain) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else if (brainMemories.isEmpty()) {
                        Text(
                            "No project memory saved for $activeName yet. Tap Sync Now or complete a task with Antigravity.",
                            fontSize = 12.sp,
                            color = muted
                        )
                    } else {
                        brainMemories.take(4).forEach { mem ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("${mem.file} (${mem.mode})", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        mem.text.take(260),
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = muted
                                    )
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val snap = MyraaAgentMonitor.refreshNow()
                            val files = snap.changedFiles.map { it.path.ifBlank { it.name } }.distinct().take(8)
                            val err = snap.errors.firstOrNull()?.detail
                            ProjectBrain.recordCompletion(
                                workspaceUriOrPath = activePath,
                                agent = snap.currentChatAgent,
                                title = snap.currentChatTitle.ifBlank { "Workspace Sync ($activeName)" },
                                state = if (err != null) "needs-fix" else "synced",
                                mainFiles = files.ifEmpty { listOf("workspace: $activeName") },
                                errorSummary = err,
                                summary = snap.lastCompletion?.summary ?: "Synced workspace snapshot from Antigravity settings",
                                remainingSteps = snap.remainingItems
                            )
                            statusErr = false
                            statusMsg = "Synced Project Brain for $activeName."
                            reloadKey++
                        }) {
                            Text("Sync Project Brain Now")
                        }
                        TextButton(onClick = onOpenAgentMemory) {
                            Text("All Memories")
                        }
                    }
                }
            }
        }
    }
}
