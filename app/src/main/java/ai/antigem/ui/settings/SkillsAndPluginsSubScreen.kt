package ai.antigem.ui.settings

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import ai.antigem.data.remote.dto.BuildWithGooglePluginItemDto
import ai.antigem.data.remote.dto.InstalledPluginDto
import ai.antigem.data.remote.dto.SkillDefinitionDto
import ai.antigem.theme.*
import ai.antigem.ui.components.MarkdownContent
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.components.AgyAccent
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.data.skills.AgentSkillDto
import ai.antigem.data.skills.AgentSkillsClient
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.launch
import ai.antigem.myraa.GlowCapsuleBox
import ai.antigem.myraa.GlowPillButton
import ai.antigem.myraa.rememberGlowPalette
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.a11yMinTouchTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsAndPluginsSubScreen(
    skills: List<SkillDefinitionDto>,
    isSkillsLoading: Boolean,
    skillsFilterScope: String,
    onSetSkillsFilterScope: (String) -> Unit,
    onRefreshSkills: () -> Unit,
    installedPlugins: List<InstalledPluginDto>,
    isInstalledPluginsLoading: Boolean,
    onRefreshInstalledPlugins: () -> Unit,
    googlePlugins: List<BuildWithGooglePluginItemDto>,
    isGooglePluginsLoading: Boolean,
    installingGooglePluginId: String?,
    deletingPluginId: String? = null,
    onRefreshGooglePlugins: () -> Unit,
    onInstallGooglePlugin: (String, String) -> Unit,
    onDeletePlugin: (String, String) -> Unit = { _, _ -> },
    statusMessage: String?,
    errorMessage: String?,
    onClearStatus: () -> Unit,
    cardBg: Color,
    cardBorder: BorderStroke
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Skills, 1: Installed Plugins, 2: Google Marketplace
    var selectedSkillForDetail by remember { mutableStateOf<SkillDefinitionDto?>(null) }
    var showSkillsFromGitHub by remember { mutableStateOf(false) }
    var showPluginFromGitHub by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshSkills()
        onRefreshInstalledPlugins()
        onRefreshGooglePlugins()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Status/Error Banners
            if (!errorMessage.isNullOrBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Text(text = errorMessage, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                        IconButton(onClick = onClearStatus, modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = L.common.dismiss, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = QuotaGreen.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, QuotaGreen.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = QuotaGreen, modifier = Modifier.size(18.dp))
                        Text(text = statusMessage, fontSize = 12.5.sp, color = QuotaGreen, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                        IconButton(onClick = onClearStatus, modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = L.common.dismiss, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Top Navigation Tabs
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.primary,
                divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)) }
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Skills (${skills.size})", fontSize = 13.sp, fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Extension, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Plugins (${installedPlugins.size})", fontSize = 13.sp, fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    modifier = Modifier.searchableSetting(SettingsSection.SKILLS_PLUGINS, L.settings.skillsAndPlugins.store, keywords = "google official plugins catalog marketplace"),
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Storefront, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(L.settings.skillsAndPlugins.store, fontSize = 13.sp, fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                )
            }

            // Tab Content
            when (selectedTab) {
                0 -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ai.antigem.myraa.LocalSkillsManagerCard(onSkillsChanged = onRefreshSkills)
                    SearchableSetting(SettingsSection.SKILLS_PLUGINS, L.settings.skillsAndPlugins.addSkillsFromGithub, hint = L.settings.skillsAndPlugins.pickSkillsFromAnyRepositoryUpdate, keywords = "repository install skill") {
                        GitHubActionRow(
                            L.settings.skillsAndPlugins.addSkillsFromGithub, L.settings.skillsAndPlugins.pickSkillsFromAnyRepositoryUpdate,
                            L.settings.skillsAndPlugins.fromGithub, AgyAccent
                        ) { showSkillsFromGitHub = true }
                    }
                    SkillsTabView(
                        skills = skills,
                        isLoading = isSkillsLoading,
                        filterScope = skillsFilterScope,
                        onSetScope = onSetSkillsFilterScope,
                        onRefresh = onRefreshSkills,
                        onSkillClick = { selectedSkillForDetail = it }
                    )
                }
                1 -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModernHorrorPluginCard()
                    SearchableSetting(SettingsSection.SKILLS_PLUGINS, L.settings.skillsAndPlugins.installAPluginFromGithub, hint = L.settings.skillsAndPlugins.antigravityOrClaudeCodePluginsWith, keywords = "repository plugin add") {
                        GitHubActionRow(
                            L.settings.skillsAndPlugins.installAPluginFromGithub, L.settings.skillsAndPlugins.antigravityOrClaudeCodePluginsWith,
                            L.settings.skillsAndPlugins.fromGithub, AgyAccent
                        ) { showPluginFromGitHub = true }
                    }
                    InstalledPluginsTabView(
                        plugins = installedPlugins,
                        isLoading = isInstalledPluginsLoading,
                        deletingPluginId = deletingPluginId,
                        onRefresh = onRefreshInstalledPlugins,
                        onDeletePlugin = onDeletePlugin,
                        onSkillClick = { skillName ->
                            val matching = skills.find { it.name.equals(skillName, ignoreCase = true) }
                            if (matching != null) {
                                selectedSkillForDetail = matching
                            }
                        }
                    )
                }
                2 -> GooglePluginsStoreTabView(
                    catalog = googlePlugins,
                    isLoading = isGooglePluginsLoading,
                    installedPlugins = installedPlugins,
                    installingPluginId = installingGooglePluginId,
                    onRefresh = onRefreshGooglePlugins,
                    onInstall = onInstallGooglePlugin
                )
            }
        }
    }

    if (showSkillsFromGitHub) {
        AgentSkillsDialog(AgentKind.AGY, AgyAccent, L.settings.skillsAndPlugins.antigravitySkills) {
            showSkillsFromGitHub = false
            onRefreshSkills()
        }
    }
    if (showPluginFromGitHub) {
        AgyGitHubPluginDialog(
            accent = AgyAccent,
            onInstalled = { onRefreshInstalledPlugins(); onRefreshSkills() },
            onDismiss = { showPluginFromGitHub = false }
        )
    }

    // Detail Dialog for Skill Markdown
    selectedSkillForDetail?.let { skill ->
        SkillDetailMarkdownDialog(
            skill = skill,
            onDismiss = { selectedSkillForDetail = null }
        )
    }
}

// ==================== TAB 1: SKILLS LIST & SCOPE ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkillsTabView(
    skills: List<SkillDefinitionDto>,
    isLoading: Boolean,
    filterScope: String,
    onSetScope: (String) -> Unit,
    onRefresh: () -> Unit,
    onSkillClick: (SkillDefinitionDto) -> Unit
) {
    // the user's own skills folder (from the bridge): which listed skills can be turned off, and the ones already off
    // (Antigravity has no switch: a turned-off skill is moved aside, so Antigravity no longer lists it)
    val scope = rememberCoroutineScope()
    var userDir by remember { mutableStateOf("") }
    var userSkills by remember { mutableStateOf<List<AgentSkillDto>>(emptyList()) }
    var toggling by remember { mutableStateOf<String?>(null) }
    suspend fun loadUserSkills() {
        AgentSkillsClient.list(AgentKind.AGY).onSuccess { userDir = it.dir; userSkills = it.skills }
    }
    LaunchedEffect(skills) { loadUserSkills() }
    val prefix = userDir.trimEnd('/').let { if (it.isBlank()) "" else "$it/" }
    fun idOf(path: String): String? {
        val p = path.removePrefix("file://")
        return if (prefix.isNotEmpty() && p.startsWith(prefix)) p.removePrefix(prefix).substringBefore('/').takeIf { it.isNotBlank() } else null
    }
    val userIds = userSkills.map { it.id }.toSet()
    val offIds = userSkills.filter { !it.enabled }.map { it.id }.toSet()
    val shown = skills.filter { s -> idOf(s.path)?.let { it !in offIds } ?: true }
    val offSkills = if (filterScope == "WORKSPACE") emptyList() else userSkills.filter { !it.enabled }
    fun toggle(id: String, name: String, on: Boolean) {
        toggling = id
        scope.launch {
            AgentSkillsClient.setEnabled(AgentKind.AGY, id, on)
                .onSuccess {
                    AppToastHelper.showToast(if (on) L.settings.skillsAndPlugins.nameTurnedOnStartANew(name) else L.settings.skillsAndPlugins.nameTurnedOffNewChatsWont(name), ChatToastType.SUCCESS)
                }
                .onFailure { AppToastHelper.showToast(L.settings.skillsAndPlugins.couldNotChangeNameError(name, it.message.orEmpty()), ChatToastType.ERROR) }
            loadUserSkills()
            toggling = null
            onRefresh()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Scope Filter Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = filterScope == "GLOBAL",
                    onClick = { onSetScope("GLOBAL") },
                    label = { Text(L.settings.skillsAndPlugins.globalDefault, fontSize = 11.5.sp) },
                    leadingIcon = if (filterScope == "GLOBAL") {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                    } else null,
                    shape = RoundedCornerShape(8.dp)
                )
                FilterChip(
                    selected = filterScope == "WORKSPACE",
                    onClick = { onSetScope("WORKSPACE") },
                    label = { Text(L.settings.skillsAndPlugins.projectWorkspace, fontSize = 11.5.sp) },
                    leadingIcon = if (filterScope == "WORKSPACE") {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                    } else null,
                    shape = RoundedCornerShape(8.dp)
                )
                FilterChip(
                    selected = filterScope == "ALL",
                    onClick = { onSetScope("ALL") },
                    label = { Text(L.settings.skillsAndPlugins.all, fontSize = 11.5.sp) },
                    shape = RoundedCornerShape(8.dp)
                )
            }

            IconButton(onClick = onRefresh, modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(32.dp)) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp).semantics { contentDescription = L.common.loading }, strokeWidth = 2.dp, color = GeminiBlue)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = L.common.refresh, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (isLoading && skills.isEmpty() && offSkills.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = L.common.loading }, color = GeminiBlue)
            }
        } else if (shown.isEmpty() && offSkills.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (filterScope == "WORKSPACE") L.settings.skillsAndPlugins.noWorkspaceScopedSkillsAgentsSkills else L.settings.skillsAndPlugins.noSkillsDiscovered,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        } else {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val bounce = ai.antigem.ui.components.rememberBouncyLazyScroll(listState)
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().then(bounce.modifier),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                userScrollEnabled = bounce.userScrollEnabled,
                overscrollEffect = bounce.overscrollEffect
            ) {
                items(shown.distinctBy { it.path.ifBlank { it.name } }, key = { it.path.ifBlank { it.name } }) { skill ->
                    // a skill of the user's own folder can be turned off
                    val id = idOf(skill.path)?.takeIf { it in userIds }
                    SkillItemCard(
                        skill = skill, onClick = { onSkillClick(skill) },
                        enabled = if (id != null) true else null, busy = id != null && toggling == id,
                        onToggle = id?.let { i -> { on: Boolean -> toggle(i, skill.name, on) } }
                    )
                }
                items(offSkills, key = { "off_" + it.id }) { s ->
                    SkillItemCard(
                        skill = SkillDefinitionDto(path = s.path + "/SKILL.md", name = s.id, displayName = s.name, description = s.description),
                        onClick = {}, enabled = false, busy = toggling == s.id,
                        onToggle = { on -> toggle(s.id, s.name, on) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SkillItemCard(
    skill: SkillDefinitionDto,
    onClick: () -> Unit,
    enabled: Boolean? = null, // null: no switch (built-in, plugin and project skills)
    busy: Boolean = false,
    onToggle: ((Boolean) -> Unit)? = null
) {
    val categoryColor = when (skill.discoveryCategory) {
        "DISCOVERY_CATEGORY_BUILTIN" -> ClaudeTerracotta
        "DISCOVERY_CATEGORY_INSTALLED" -> GeminiBlue
        "DISCOVERY_CATEGORY_WORKSPACE" -> QuotaGreen
        else -> ai.antigem.theme.AppColors.accentAlt
    }

    val categoryBadgeText = when (skill.discoveryCategory) {
        "DISCOVERY_CATEGORY_BUILTIN" -> L.common.builtIn
        "DISCOVERY_CATEGORY_INSTALLED" -> L.settings.skillsAndPlugins.installedPlugin
        "DISCOVERY_CATEGORY_WORKSPACE" -> L.common.workspace
        else -> L.common.global
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (!skill.logo.isNullOrBlank()) {
                        AsyncImage(
                            model = skill.logo,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = categoryColor, modifier = Modifier.size(18.dp))
                    }

                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "/${skill.name}",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!skill.displayName.isNullOrBlank() && skill.displayName != skill.name) {
                                Text(
                                    text = "(${skill.displayName})",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (!skill.pluginName.isNullOrBlank()) {
                            Text(
                                text = "from ${skill.pluginName}",
                                fontSize = 11.sp,
                                color = GeminiBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = categoryColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, categoryColor.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = categoryBadgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = categoryColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (onToggle != null && enabled != null) {
                    Spacer(Modifier.width(6.dp))
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = L.common.working }, strokeWidth = 2.dp, color = AgyAccent)
                    else Switch(
                        checked = enabled, onCheckedChange = onToggle, colors = SwitchDefaults.colors(checkedTrackColor = AgyAccent),
                        // TalkBack: which skill this turns on or off
                        modifier = Modifier.semantics { contentDescription = "/${skill.name}" }
                    )
                }
            }

            if (enabled == false) Text(
                L.settings.skillsAndPlugins.offKeptAsideAntigravityDoesntLoad,
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )

            Text(
                text = skill.description.ifBlank { L.settings.skillsAndPlugins.agentCapabilityInstructionsAndWorkflows },
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = skill.path.ifBlank { skill.discoveredIn },
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (enabled != false) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L.settings.skillsAndPlugins.viewSkillMd, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// ==================== TAB 2: INSTALLED PLUGINS ====================

@Composable
private fun InstalledPluginsTabView(
    plugins: List<InstalledPluginDto>,
    isLoading: Boolean,
    deletingPluginId: String?,
    onRefresh: () -> Unit,
    onDeletePlugin: (String, String) -> Unit,
    onSkillClick: (String) -> Unit
) {
    // agy's plugin switches (~/.gemini/config/config.json, changed with `agy plugin enable|disable`)
    val scope = rememberCoroutineScope()
    var states by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var toggling by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(plugins) { AgentSkillsClient.agyPluginStates().onSuccess { states = it } }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = L.settings.skillsAndPlugins.installedBundlesExtensions,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                modifier = Modifier.semantics { heading() }
            )
            IconButton(onClick = onRefresh, modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(32.dp)) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp).semantics { contentDescription = L.common.loading }, strokeWidth = 2.dp, color = GeminiBlue)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = L.common.refresh, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (isLoading && plugins.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = L.common.loading }, color = GeminiBlue)
            }
        } else if (plugins.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(L.settings.skillsAndPlugins.noPluginBundlesInstalledInGemini, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        } else {
            val palette = rememberGlowPalette()
            val uniquePlugins = remember(plugins) { plugins.distinctBy { it.name } }
            val activePlugins = remember(uniquePlugins, states) { uniquePlugins.filter { states[it.name] != false } }
            val availablePlugins = remember(uniquePlugins, states) { uniquePlugins.filter { states[it.name] == false } }
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val bounce = ai.antigem.ui.components.rememberBouncyLazyScroll(listState)
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().then(bounce.modifier),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                userScrollEnabled = bounce.userScrollEnabled,
                overscrollEffect = bounce.overscrollEffect
            ) {
                if (activePlugins.isNotEmpty()) {
                    item(key = "header_active") {
                        PluginGroupHeader(title = "Active (चालू)", count = activePlugins.size, active = true, accent = palette.gold)
                    }
                    items(activePlugins, key = { "active_${it.name}" }) { plugin ->
                        val title = plugin.displayName.ifBlank { plugin.name }
                        InstalledPluginCard(
                            plugin = plugin,
                            isDeleting = deletingPluginId == plugin.name,
                            onDelete = { onDeletePlugin(plugin.name, title) },
                            onSkillClick = onSkillClick,
                            enabled = true,
                            toggling = toggling == plugin.name,
                            onToggle = { on ->
                                toggling = plugin.name
                                scope.launch {
                                    AgentSkillsClient.setAgyPluginEnabled(plugin.name, on)
                                        .onSuccess {
                                            AppToastHelper.showToast(if (on) L.settings.skillsAndPlugins.nameTurnedOnStartANew(title) else L.settings.skillsAndPlugins.nameTurnedOffNewChatsWont(title), ChatToastType.SUCCESS)
                                        }
                                        .onFailure { AppToastHelper.showToast(L.settings.skillsAndPlugins.couldNotChangeNameError(title, it.message.orEmpty()), ChatToastType.ERROR) }
                                    AgentSkillsClient.agyPluginStates().onSuccess { states = it }
                                    toggling = null
                                }
                            }
                        )
                    }
                }
                if (availablePlugins.isNotEmpty()) {
                    item(key = "header_available") {
                        PluginGroupHeader(
                            title = "Available (उपलब्ध)",
                            count = availablePlugins.size,
                            active = false,
                            accent = palette.muted,
                            modifier = Modifier.padding(top = if (activePlugins.isNotEmpty()) 6.dp else 0.dp)
                        )
                    }
                    items(availablePlugins, key = { "avail_${it.name}" }) { plugin ->
                        val title = plugin.displayName.ifBlank { plugin.name }
                        InstalledPluginCard(
                            plugin = plugin,
                            isDeleting = deletingPluginId == plugin.name,
                            onDelete = { onDeletePlugin(plugin.name, title) },
                            onSkillClick = onSkillClick,
                            enabled = false,
                            toggling = toggling == plugin.name,
                            onToggle = { on ->
                                toggling = plugin.name
                                scope.launch {
                                    AgentSkillsClient.setAgyPluginEnabled(plugin.name, on)
                                        .onSuccess {
                                            AppToastHelper.showToast(if (on) L.settings.skillsAndPlugins.nameTurnedOnStartANew(title) else L.settings.skillsAndPlugins.nameTurnedOffNewChatsWont(title), ChatToastType.SUCCESS)
                                        }
                                        .onFailure { AppToastHelper.showToast(L.settings.skillsAndPlugins.couldNotChangeNameError(title, it.message.orEmpty()), ChatToastType.ERROR) }
                                    AgentSkillsClient.agyPluginStates().onSuccess { states = it }
                                    toggling = null
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginGroupHeader(
    title: String,
    count: Int,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
            modifier = Modifier.semantics { heading() }
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = accent.copy(alpha = 0.14f)
        ) {
            Text(
                text = count.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun InstalledPluginCard(
    plugin: InstalledPluginDto,
    isDeleting: Boolean,
    onDelete: () -> Unit,
    onSkillClick: (String) -> Unit,
    enabled: Boolean = true,
    toggling: Boolean = false,
    onToggle: ((Boolean) -> Unit)? = null
) {
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text(L.settings.skillsAndPlugins.deletePlugin) },
            text = {
                Text("Are you sure you want to delete '${plugin.displayName.ifBlank { plugin.name }}' (${plugin.name})? This will remove its bundled skills from ~/.gemini/config/plugins/.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(L.common.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    val palette = rememberGlowPalette()
    GlowCapsuleBox(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        active = enabled,
        animateSweep = false,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (plugin.logo.isNotBlank()) {
                    AsyncImage(
                        model = plugin.logo,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background((if (enabled) palette.gold else palette.cyan).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = if (enabled) palette.gold else palette.cyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = plugin.displayName.ifBlank { plugin.name },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (plugin.version.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.pillBg
                            ) {
                                Text(
                                    text = "v${plugin.version}",
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = palette.muted,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = plugin.description.ifBlank { plugin.name },
                        fontSize = 11.5.sp,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Gold-Round Switch (off: agy keeps it installed but loads it in no chat)
                if (onToggle != null) {
                    if (toggling) CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = L.common.working }, strokeWidth = 2.dp, color = palette.gold)
                    else Switch(
                        checked = enabled,
                        onCheckedChange = onToggle,
                        enabled = !isDeleting,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.onAccent,
                            checkedTrackColor = palette.activeSwitchTrackColor(),
                            checkedBorderColor = palette.goldRim.copy(alpha = 0.85f),
                            uncheckedThumbColor = palette.muted,
                            uncheckedTrackColor = palette.pillBg,
                            uncheckedBorderColor = palette.border
                        ),
                        // TalkBack: which plugin this turns on or off
                        modifier = Modifier.semantics { contentDescription = plugin.displayName.ifBlank { plugin.name } }
                    )
                }

                IconButton(
                    onClick = { showDeleteConfirmDialog = true },
                    enabled = !isDeleting,
                    modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(30.dp)
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp).semantics { contentDescription = L.common.removing },
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = L.settings.skillsAndPlugins.deletePlugin2,
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            // Exposed Skills
            if (plugin.skills.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(plugin.skills) { s ->
                        AssistChip(
                            onClick = { onSkillClick(s.name) },
                            label = { Text("/${s.name}", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace) },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(12.dp)) },
                            shape = RoundedCornerShape(50)
                        )
                    }
                }
            }
        }
    }
}

// ==================== TAB 3: GOOGLE PLUGINS STORE ====================

private enum class StoreCategory(val label: String, val keywords: List<String>) {
    ALL("सभी", emptyList()),
    VIDEO("वीडियो", listOf("video", "film", "cinema", "render", "flow", "animation", "ffmpeg", "media", "image", "visual", "vision")),
    AUDIO("ऑडियो", listOf("audio", "voice", "sound", "tts", "music", "speech", "whisper", "lip", "podcast")),
    SCRIPT("स्क्रिप्ट", listOf("script", "story", "write", "docs", "markdown", "prompt", "search", "web", "seo", "text", "content")),
    NOTEBOOK("नोटबुक", listOf("notebook", "jupyter", "colab", "kaggle", "gpu", "python", "data", "science", "code", "git", "github", "cloud"))
}

@Composable
private fun GooglePluginsStoreTabView(
    catalog: List<BuildWithGooglePluginItemDto>,
    isLoading: Boolean,
    installedPlugins: List<InstalledPluginDto>,
    installingPluginId: String?,
    onRefresh: () -> Unit,
    onInstall: (String, String) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(StoreCategory.ALL) }
    val filteredCatalog = remember(catalog, selectedCategory) {
        val unique = catalog.distinctBy { it.plugin?.uid ?: "" }
        if (selectedCategory == StoreCategory.ALL) unique
        else unique.filter { item ->
            val p = item.plugin ?: return@filter false
            val hay = "${p.name} ${p.uid} ${p.description}".lowercase()
            selectedCategory.keywords.any { kw -> hay.contains(kw) }
        }
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = L.settings.skillsAndPlugins.officialBuildWithGooglePlugins,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                modifier = Modifier.semantics { heading() }
            )
            IconButton(onClick = onRefresh, modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(32.dp)) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp).semantics { contentDescription = L.common.loading }, strokeWidth = 2.dp, color = GeminiBlue)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = L.common.refresh, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Single-row horizontal Category Pill Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StoreCategory.entries.forEach { cat ->
                GlowPillButton(
                    text = cat.label,
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    height = 32.dp
                )
            }
        }

        if (isLoading && catalog.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = L.common.loading }, color = GeminiBlue)
            }
        } else if (catalog.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(L.settings.skillsAndPlugins.noOfficialGooglePluginsCatalogAvailable, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        } else if (filteredCatalog.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "\"${selectedCategory.label}\" श्रेणी में अभी कोई प्लगइन नहीं मिला",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                    GlowPillButton(
                        text = "सभी दिखाएँ",
                        selected = true,
                        onClick = { selectedCategory = StoreCategory.ALL },
                        height = 32.dp
                    )
                }
            }
        } else {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val bounce = ai.antigem.ui.components.rememberBouncyLazyScroll(listState)
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().then(bounce.modifier),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                userScrollEnabled = bounce.userScrollEnabled,
                overscrollEffect = bounce.overscrollEffect
            ) {
                items(filteredCatalog, key = { it.plugin?.uid ?: "" }) { item ->
                    val p = item.plugin ?: return@items
                    val isInstalled = installedPlugins.any { it.name.equals(p.uid, ignoreCase = true) }
                    val isInstalling = installingPluginId == p.uid

                    GoogleCatalogPluginCard(
                        item = item,
                        isInstalled = isInstalled,
                        isInstalling = isInstalling,
                        onInstall = { onInstall(p.uid, p.name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GoogleCatalogPluginCard(
    item: BuildWithGooglePluginItemDto,
    isInstalled: Boolean,
    isInstalling: Boolean,
    onInstall: () -> Unit
) {
    val p = item.plugin ?: return
    val palette = rememberGlowPalette()

    GlowCapsuleBox(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        active = isInstalling,
        animateSweep = isInstalling,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.cyan.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = palette.cyan,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = p.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (p.trustLevel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.cyan.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = p.trustLevel,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.cyan,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = p.uid,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isInstalled) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = palette.green.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, palette.green.copy(alpha = 0.45f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = palette.green, modifier = Modifier.size(13.dp))
                            Text(L.common.installed, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.green)
                        }
                    }
                } else if (isInstalling) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = palette.gold.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, palette.gold.copy(alpha = 0.55f)),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp).semantics { contentDescription = L.common.installing },
                                strokeWidth = 2.dp,
                                color = palette.gold
                            )
                        }
                    }
                } else {
                    GlowPillButton(
                        text = L.common.install,
                        icon = Icons.Default.Download,
                        selected = true,
                        onClick = onInstall,
                        height = 34.dp,
                        modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current)
                    )
                }
            }

            Text(
                text = p.description,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = palette.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Available versions or tool bindings
            if (item.versionShas.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = L.settings.skillsAndPlugins.versions,
                        fontSize = 10.5.sp,
                        color = palette.muted.copy(alpha = 0.8f)
                    )
                    Text(
                        text = item.versionShas.keys.take(3).joinToString(", ") + if (item.versionShas.size > 3) "..." else "",
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = palette.text.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}

// ==================== SKILL DETAIL MARKDOWN DIALOG ====================

@Composable
fun SkillDetailMarkdownDialog(
    skill: SkillDefinitionDto,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "/${skill.name}",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.semantics { heading() }
                            )
                            if (!skill.displayName.isNullOrBlank()) {
                                Text(
                                    text = "• ${skill.displayName}",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }
                        Text(
                            text = skill.path.ifBlank { skill.discoveredIn },
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = L.common.close)
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                // Markdown Renderer
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (skill.content.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            MarkdownContent(content = skill.content)
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(L.settings.skillsAndPlugins.noMarkdownContentFoundInSkill, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}
