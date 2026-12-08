package ai.antigem.ui.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta
import kotlinx.coroutines.delay

/**
 * Authentic Real Working Google Chrome New Tab / Start Page:
 * - Supports Light Chrome (default `#FFFFFF` / `#E9EEF6` matching mobile Chrome), Dark Chrome (`#1F1F1F`),
 *   and real isolated Incognito Mode (`#202124`).
 * - Real editable `BasicTextField` right inside the Omnibox pill (fixes typing failure completely).
 * - Live Google Autocomplete Suggestions + local Bookmarks & History filtering while typing.
 * - ALL / IMAGES mode switcher, blue Search Submit button, Voice Search Mic, Lens, AI Mode & Incognito chips.
 * - Real Bookmarks, Shortcuts, History, Downloads & Chrome Custom Tab sync cards.
 */
@Composable
fun ChromeNewTabLandingPage(
    isDark: Boolean,
    isIncognito: Boolean,
    tabCount: Int,
    homeSearchFocusSignal: Int,
    shortcuts: List<BrowserSessionManager.SpeedDialShortcut>,
    recentHistory: List<BrowserSessionManager.TypedHistoryItem>,
    bookmarks: List<BrowserBookmarkItem>,
    activeGoogleAccount: GoogleAccountSwitcherHelper.GoogleAccountEntry?,
    activeProfile: ChromeProfileMeta,
    chromeCustomTabBound: Boolean,
    onToggleLightDarkQuick: () -> Unit,
    onOpenAccountSwitcher: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenMoreMenu: () -> Unit,
    onOpenIncognitoTab: () -> Unit,
    onOpenFeatureSection: (ChromeFeatureSection) -> Unit,
    onVoiceSearch: () -> Unit,
    onLensClick: () -> Unit,
    onSubmitQuery: (String, ChromeSearchCategory) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenInChromeCustomTab: (String) -> Unit,
    onAddShortcut: (String, String) -> Unit,
    onRemoveShortcut: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val useDarkPalette = isDark || isIncognito
    val pageBg = when {
        isIncognito -> Color(0xFF202124)
        isDark -> Color(0xFF1F1F1F)
        else -> Color(0xFFFFFFFF)
    }
    val pillBg = when {
        isIncognito -> Color(0xFF2D2E30)
        isDark -> Color(0xFF303134)
        else -> Color(0xFFE9EEF6)
    }
    val cardBg = when {
        isIncognito -> Color(0xFF28292D)
        isDark -> Color(0xFF28292D)
        else -> Color(0xFFF8F9FA)
    }
    val circleBg = if (useDarkPalette) Color(0xFF2D2E30) else Color(0xFFF1F3F4)
    val hairline = if (useDarkPalette) Color(0xFF3C4043) else Color(0xFFDADCE0)
    val primaryText = if (useDarkPalette) Color(0xFFE8EAED) else Color(0xFF1F1F1F)
    val subText = if (useDarkPalette) Color(0xFF9AA0A6) else Color(0xFF5F6368)
    val accentBlue = if (useDarkPalette) Color(0xFF8AB4F8) else Color(0xFF1A73E8)

    var showAddDialog by remember { mutableStateOf(false) }
    var shortcutToDelete by remember { mutableStateOf<BrowserSessionManager.SpeedDialShortcut?>(null) }

    var searchQuery by remember { mutableStateOf(TextFieldValue("")) }
    var searchCategory by remember { mutableStateOf(ChromeSearchCategory.ALL) }
    var isInputFocused by remember { mutableStateOf(false) }
    var liveSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    // Trigger real keyboard focus whenever user taps the bottom Search icon or requests focus
    LaunchedEffect(homeSearchFocusSignal) {
        if (homeSearchFocusSignal > 0) {
            delay(40)
            runCatching { searchFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    // Debounced live Google Autocomplete Suggestions as user types
    LaunchedEffect(searchQuery.text) {
        val q = searchQuery.text.trim()
        if (q.length < 2) {
            liveSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(180)
        liveSuggestions = ChromeBrowserStore.fetchGoogleSuggestions(q)
    }

    fun submitCurrentSearch(overrideText: String? = null, categoryOverride: ChromeSearchCategory? = null) {
        val raw = (overrideText ?: searchQuery.text).trim()
        if (raw.isBlank()) {
            if (categoryOverride == ChromeSearchCategory.AI_MODE) {
                onOpenUrl("https://www.google.com/search?udm=50")
            }
            return
        }
        val cat = categoryOverride ?: searchCategory
        searchQuery = TextFieldValue("")
        liveSuggestions = emptyList()
        keyboardController?.hide()
        onSubmitQuery(raw, cat)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1) Authentic Chrome Top Toolbar (Home / Theme + Profile Badge | Avatar + Tab Counter + 3-Dot Menu)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = { onOpenFeatureSection(ChromeFeatureSection.SETTINGS) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Home,
                        contentDescription = "Chrome Home & Settings",
                        tint = if (isIncognito) Color(0xFFE8EAED) else subText,
                        modifier = Modifier.size(21.dp)
                    )
                }
                if (!isIncognito) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = pillBg,
                        modifier = Modifier.clickable { onToggleLightDarkQuick() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isDark) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                                contentDescription = "Theme",
                                tint = accentBlue,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = activeProfile.displayName.substringBefore(" ("),
                                color = primaryText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                } else {
                    Surface(shape = RoundedCornerShape(50), color = Color(0xFF3C4043)) {
                        Text(
                            text = "Incognito प्राइवेट मोड",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Profile Avatar with Google 4-color ring (tap opens real Switch Account / Multi-Profile)
            val avatarInitial = activeGoogleAccount?.initials?.take(1)
                ?: activeProfile.displayName.firstOrNull()?.uppercase() ?: "S"
            val ringColors = listOf(
                Color(0xFF4285F4),
                Color(0xFFEA4335),
                Color(0xFFFBBC05),
                Color(0xFF34A853),
                Color(0xFF4285F4)
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .border(width = 2.2.dp, brush = Brush.sweepGradient(ringColors), shape = CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Switch Google Account", onClick = onOpenAccountSwitcher)
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(if (isIncognito) Color(0xFF3C4043) else Color(0xFF1A73E8)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = avatarInitial,
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            // Chrome Tab Counter Box
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(BorderStroke(1.8.dp, primaryText.copy(alpha = 0.85f)), RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onOpenTabSwitcher),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (tabCount > 99) ":)" else "$tabCount",
                    color = primaryText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Chrome 3-dot Menu
            IconButton(onClick = onOpenMoreMenu, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Chrome Menu",
                    tint = primaryText
                )
            }
        }

        Spacer(modifier = Modifier.height(if (isIncognito) 14.dp else 18.dp))

        // 2) ALL / IMAGES Underline Category Tabs (Matching Screenshots 1 & 2)
        if (!isIncognito) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChromeCategoryTab(
                    label = "ALL",
                    selected = searchCategory == ChromeSearchCategory.ALL,
                    accentBlue = accentBlue,
                    subText = subText,
                    onClick = { searchCategory = ChromeSearchCategory.ALL }
                )
                ChromeCategoryTab(
                    label = "IMAGES",
                    selected = searchCategory == ChromeSearchCategory.IMAGES,
                    accentBlue = accentBlue,
                    subText = subText,
                    onClick = { searchCategory = ChromeSearchCategory.IMAGES }
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // 3) Google Wordmark (4-color in Light mode, Crisp White in Dark, Incognito emblem in Private mode)
        if (isIncognito) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF303134)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "You've gone Incognito",
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "यहाँ खोजा गया इतिहास और निजी कुकीज़ मुख्य खाते में सेव नहीं होंगी।",
                color = subText,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        } else {
            val googleWordmark = remember(isDark) {
                if (isDark) {
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Color.White)) { append("Google") }
                    }
                } else {
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Color(0xFF4285F4))) { append("G") }
                        withStyle(SpanStyle(color = Color(0xFFEA4335))) { append("o") }
                        withStyle(SpanStyle(color = Color(0xFFFBBC05))) { append("o") }
                        withStyle(SpanStyle(color = Color(0xFF4285F4))) { append("g") }
                        withStyle(SpanStyle(color = Color(0xFF34A853))) { append("l") }
                        withStyle(SpanStyle(color = Color(0xFFEA4335))) { append("e") }
                    }
                }
            }
            Text(
                text = googleWordmark,
                fontSize = 42.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-1.2).sp,
                fontFamily = FontFamily.SansSerif
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 4) REAL LIVE EDITABLE CHROME OMNIBOX SEARCH PILL (Typing works right here immediately!)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    runCatching { searchFocusRequester.requestFocus() }
                    keyboardController?.show()
                },
            shape = RoundedCornerShape(27.dp),
            color = pillBg,
            border = BorderStroke(
                width = if (isInputFocused) 1.6.dp else 1.dp,
                color = if (isInputFocused) accentBlue else hairline
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GoogleGVectorMark(size = 20.dp)
                Spacer(Modifier.width(10.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = primaryText,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        cursorBrush = SolidColor(accentBlue),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Search
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = { submitCurrentSearch() },
                            onGo = { submitCurrentSearch() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .onFocusChanged { isInputFocused = it.isFocused },
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.text.isEmpty()) {
                                    Text(
                                        text = if (searchCategory == ChromeSearchCategory.IMAGES) {
                                            "Google Images में खोजें..."
                                        } else {
                                            "Search Google or type URL"
                                        },
                                        color = subText,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }

                if (searchQuery.text.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            searchQuery = TextFieldValue("")
                            liveSuggestions = emptyList()
                            runCatching { searchFocusRequester.requestFocus() }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = subText, modifier = Modifier.size(18.dp))
                    }
                    // Blue Search Go Button (Matching Screenshots 1 & 2!)
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A73E8))
                            .clickable { submitCurrentSearch() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                } else {
                    IconButton(onClick = onVoiceSearch, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Voice search",
                            tint = accentBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onLensClick, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = "Google Lens",
                            tint = Color(0xFFEA4335),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        // Live Real-Time Search Suggestions + Matching Bookmarks & History Dropdown
        val trimmedQuery = searchQuery.text.trim()
        val matchingHistory = remember(trimmedQuery, recentHistory.size) {
            if (trimmedQuery.isEmpty()) emptyList()
            else recentHistory.filter {
                it.query.contains(trimmedQuery, true) || it.url.contains(trimmedQuery, true)
            }.take(3)
        }
        val matchingBookmarks = remember(trimmedQuery, bookmarks.size) {
            if (trimmedQuery.isEmpty()) emptyList()
            else bookmarks.filter {
                it.title.contains(trimmedQuery, true) || it.url.contains(trimmedQuery, true)
            }.take(2)
        }

        if (trimmedQuery.isNotEmpty() || (isInputFocused && recentHistory.isNotEmpty())) {
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, hairline)
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    if (trimmedQuery.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { submitCurrentSearch() }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = accentBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = trimmedQuery,
                                color = primaryText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("खोजें", color = accentBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    matchingBookmarks.forEach { bm ->
                        HorizontalDivider(color = hairline.copy(alpha = 0.5f), thickness = 0.5.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    searchQuery = TextFieldValue("")
                                    keyboardController?.hide()
                                    onOpenUrl(bm.url)
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = Color(0xFFFBBC05), modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, color = primaryText, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(bm.url, color = subText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    matchingHistory.forEach { h ->
                        HorizontalDivider(color = hairline.copy(alpha = 0.5f), thickness = 0.5.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    searchQuery = TextFieldValue("")
                                    keyboardController?.hide()
                                    onOpenUrl(h.url)
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = subText, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(h.query, color = primaryText, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    liveSuggestions.forEach { suggestion ->
                        if (!suggestion.equals(trimmedQuery, ignoreCase = true)) {
                            HorizontalDivider(color = hairline.copy(alpha = 0.5f), thickness = 0.5.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { submitCurrentSearch(overrideText = suggestion) }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = subText, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(suggestion, color = primaryText, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    if (trimmedQuery.isEmpty()) {
                        recentHistory.take(4).forEach { h ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        keyboardController?.hide()
                                        onOpenUrl(h.url)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.History, contentDescription = null, tint = subText, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(h.query, color = primaryText, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // 5) "AI Mode" & "Incognito" Pill Buttons Right Under Search Pill (Matching Screenshot 3!)
        if (!isIncognito) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = pillBg,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clickable { submitCurrentSearch(categoryOverride = ChromeSearchCategory.AI_MODE) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accentBlue, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("AI Mode", color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = pillBg,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clickable(onClick = onOpenIncognitoTab)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = primaryText, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Incognito", color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 6) 4-Column Circular Quick Shortcuts Grid
        val totalCount = shortcuts.size + 1
        val columns = 4
        val rows = (totalCount + columns - 1) / columns
        for (rowIdx in 0 until rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                for (colIdx in 0 until columns) {
                    val idx = rowIdx * columns + colIdx
                    if (idx < shortcuts.size) {
                        val sc = shortcuts[idx]
                        ChromeShortcutCircleItem(
                            shortcut = sc,
                            circleBg = circleBg,
                            textColor = primaryText,
                            accentBlue = accentBlue,
                            onClick = { onOpenUrl(sc.url) },
                            onLongClick = { shortcutToDelete = sc },
                            modifier = Modifier.weight(1f)
                        )
                    } else if (idx == shortcuts.size) {
                        ChromeAddShortcutCircleItem(
                            circleBg = circleBg,
                            textColor = primaryText,
                            onClick = { showAddDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 7) Real Quick Feature Bar (Bookmarks, History, Downloads, Settings)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChromeQuickFeatureChip(
                icon = Icons.Rounded.Bookmarks,
                label = "Bookmarks",
                bg = cardBg,
                border = hairline,
                fg = primaryText,
                tint = accentBlue,
                onClick = { onOpenFeatureSection(ChromeFeatureSection.BOOKMARKS) }
            )
            ChromeQuickFeatureChip(
                icon = Icons.Rounded.History,
                label = "History",
                bg = cardBg,
                border = hairline,
                fg = primaryText,
                tint = accentBlue,
                onClick = { onOpenFeatureSection(ChromeFeatureSection.HISTORY) }
            )
            ChromeQuickFeatureChip(
                icon = Icons.Rounded.Download,
                label = "Downloads",
                bg = cardBg,
                border = hairline,
                fg = primaryText,
                tint = accentBlue,
                onClick = { onOpenFeatureSection(ChromeFeatureSection.DOWNLOADS) }
            )
            ChromeQuickFeatureChip(
                icon = Icons.Rounded.Settings,
                label = "Settings",
                bg = cardBg,
                border = hairline,
                fg = primaryText,
                tint = accentBlue,
                onClick = { onOpenFeatureSection(ChromeFeatureSection.SETTINGS) }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 8) Discover & Real Working AI Studio Cards
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = cardBg,
            border = BorderStroke(1.dp, hairline.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accentBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Discover · AI Studio & Flow",
                        color = primaryText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (chromeCustomTabBound) "Chrome Sync Ready" else "WebView Live",
                        color = if (chromeCustomTabBound) Color(0xFF10B981) else subText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenUrl(BrowserIdentity.DEFAULT_FLOW_URL) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Flow · AI वीडियो व स्टोरीबोर्ड स्टूडियो",
                            color = primaryText,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(5.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("flow.google.com", color = subText, fontSize = 11.5.sp)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(accentBlue.copy(alpha = 0.14f))
                                    .clickable { onOpenInChromeCustomTab(BrowserIdentity.DEFAULT_FLOW_URL) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, tint = accentBlue, modifier = Modifier.size(12.dp))
                                Text("Chrome Sync", color = accentBlue, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF7C3AED), Color(0xFFEC4899)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.MovieCreation, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), thickness = 0.5.dp, color = hairline)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenUrl("https://aistudio.google.com") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Google AI Studio · मुफ्त Gemini और हिंदी वॉयसओवर", color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        Text("aistudio.google.com", color = subText, fontSize = 11.5.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF065F46), Color(0xFF0284C7)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showAddDialog) {
        var newTitle by remember { mutableStateOf("") }
        var newUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(L.browser.screen.addShortcut, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text(L.common.name) },
                        placeholder = { Text("e.g. AI Studio") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        label = { Text(L.common.url) },
                        placeholder = { Text("https://aistudio.google.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newTitle.isNotBlank() && newUrl.isNotBlank()) {
                            onAddShortcut(newTitle.trim(), newUrl.trim())
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) { Text(L.common.add) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(L.common.cancel) }
            }
        )
    }

    shortcutToDelete?.let { sc ->
        AlertDialog(
            onDismissRequest = { shortcutToDelete = null },
            title = { Text(L.browser.screen.removeShortcut) },
            text = { Text(L.browser.screen.removeTitleFromYourHomeShortcuts(sc.title)) },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveShortcut(sc.id)
                        shortcutToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(L.common.remove) }
            },
            dismissButton = {
                TextButton(onClick = { shortcutToDelete = null }) { Text(L.common.cancel) }
            }
        )
    }
}

@Composable
private fun ChromeCategoryTab(
    label: String,
    selected: Boolean,
    accentBlue: Color,
    subText: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) accentBlue else subText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(2.6.dp)
                .background(if (selected) accentBlue else Color.Transparent, RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun ChromeQuickFeatureChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    bg: Color,
    border: Color,
    fg: Color,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ChromeShortcutCircleItem(
    shortcut: BrowserSessionManager.SpeedDialShortcut,
    circleBg: Color,
    textColor: Color,
    accentBlue: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isGoogle = shortcut.url.contains("google.com", ignoreCase = true) && !shortcut.url.contains("flow.", ignoreCase = true)
    val isYouTube = shortcut.url.contains("youtube.com", ignoreCase = true) || shortcut.title.contains("youtube", ignoreCase = true)
    val isFlow = shortcut.url.contains("flow.google.com", ignoreCase = true) || shortcut.title.contains("flow", ignoreCase = true)

    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = L.common.open) { onClick(); true }
                onLongClick(label = L.browser.screen.removeShortcut) { onLongClick(); true }
            }
            .pointerInput(shortcut.id) {
                detectTapGestures(onTap = { onClick() }, onLongPress = { onLongClick() })
            }
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(circleBg)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center
        ) {
            when {
                isFlow -> GoogleFlowVectorMark(size = 28.dp)
                isYouTube -> YouTubeVectorMark(size = 28.dp)
                isGoogle -> GoogleGVectorMark(size = 24.dp)
                else -> {
                    val letter = shortcut.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
                    Text(text = letter, color = accentBlue, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = shortcut.title,
            color = textColor,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ChromeAddShortcutCircleItem(
    circleBg: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(circleBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = Icons.Rounded.Add, contentDescription = L.common.add, tint = textColor, modifier = Modifier.size(24.dp))
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = "Add", color = textColor, fontSize = 11.5.sp, maxLines = 1, textAlign = TextAlign.Center)
    }
}

/** Pure Canvas multicolor Google "G" mark. */
@Composable
fun GoogleGVectorMark(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val strokeW = this.size.minDimension * 0.22f
        val pad = strokeW / 2f
        val arcSize = Size(this.size.width - strokeW, this.size.height - strokeW)
        val topLeft = Offset(pad, pad)
        drawArc(color = Color(0xFF4285F4), startAngle = -10f, sweepAngle = 100f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width = strokeW, cap = StrokeCap.Butt))
        drawArc(color = Color(0xFF34A853), startAngle = 90f, sweepAngle = 95f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width = strokeW, cap = StrokeCap.Butt))
        drawArc(color = Color(0xFFFBBC05), startAngle = 185f, sweepAngle = 55f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width = strokeW, cap = StrokeCap.Butt))
        drawArc(color = Color(0xFFEA4335), startAngle = 240f, sweepAngle = 90f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width = strokeW, cap = StrokeCap.Butt))
        drawLine(color = Color(0xFF4285F4), start = Offset(this.size.width * 0.52f, this.size.height * 0.50f), end = Offset(this.size.width - pad * 0.35f, this.size.height * 0.50f), strokeWidth = strokeW, cap = StrokeCap.Round)
    }
}

@Composable
private fun YouTubeVectorMark(size: Dp) {
    Box(
        modifier = Modifier
            .width(size)
            .height(size * 0.72f)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFFF0000)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.36f)) {
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(this@Canvas.size.width, this@Canvas.size.height / 2f)
                lineTo(0f, this@Canvas.size.height)
                close()
            }
            drawPath(path, Color.White)
        }
    }
}

@Composable
private fun GoogleFlowVectorMark(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val strokeW = this.size.minDimension * 0.24f
        val pad = strokeW / 2f
        val arcSize = Size(this.size.width - strokeW, this.size.height - strokeW)
        drawArc(
            brush = Brush.sweepGradient(
                listOf(Color(0xFF4285F4), Color(0xFF9333EA), Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853), Color(0xFF4285F4))
            ),
            startAngle = -45f,
            sweepAngle = 315f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )
        drawCircle(
            color = Color(0xFF38BDF8),
            radius = this.size.minDimension * 0.14f,
            center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
        )
    }
}
