package ai.antigem.ui.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.OpenInBrowser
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta

private val ChromeHomeBg = Color(0xFF1F1F1F)
private val ChromeOmniboxBg = Color(0xFF303134)
private val ChromeShortcutCircleBg = Color(0xFF2D2E30)
private val ChromeDiscoverCardBg = Color(0xFF28292D)
private val ChromeHairline = Color(0xFF3C4043)
private val ChromeSubText = Color(0xFF9AA0A6)

/**
 * Polished Google Chrome Mobile Dark New Tab Page matching native Android Chrome styling:
 * - `#1F1F1F` surface, `#303134` search pill, `#2D2E30` 4-column circular shortcut buttons
 * - Top-right 4-color Google ringed avatar opening [GoogleAccountSwitcherSheet]
 * - Omnibox pill with clickable Google G, Voice Mic (`RecognizerIntent`), and Lens/Camera
 * - Balanced Discover & CineCode Quick AI cards right below shortcuts
 */
@Composable
fun ChromeNewTabLandingPage(
    shortcuts: List<BrowserSessionManager.SpeedDialShortcut>,
    recentHistory: List<BrowserSessionManager.TypedHistoryItem>,
    activeGoogleAccount: GoogleAccountSwitcherHelper.GoogleAccountEntry?,
    chromeCustomTabBound: Boolean,
    onOpenAccountSwitcher: () -> Unit,
    onFocusSearchBar: () -> Unit,
    onVoiceSearch: () -> Unit,
    onLensClick: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenInChromeCustomTab: (String) -> Unit,
    onAddShortcut: (String, String) -> Unit,
    onRemoveShortcut: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var shortcutToDelete by remember { mutableStateOf<BrowserSessionManager.SpeedDialShortcut?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ChromeHomeBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1) Top-Right Profile Avatar with Google 4-Color Ring
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val avatarInitial = activeGoogleAccount?.initials?.take(1) ?: "A"
            val ringColors = listOf(
                Color(0xFF4285F4),
                Color(0xFFEA4335),
                Color(0xFFFBBC05),
                Color(0xFF34A853),
                Color(0xFF4285F4)
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .border(
                        width = 2.4.dp,
                        brush = Brush.sweepGradient(ringColors),
                        shape = CircleShape
                    )
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Switch Google Account",
                        onClick = onOpenAccountSwitcher
                    )
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(Color(0xFF5C4D46)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = avatarInitial,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2) Crisp White Center Google Wordmark
        Text(
            text = "Google",
            color = Color.White,
            fontSize = 40.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-1.1).sp,
            fontFamily = FontFamily.SansSerif
        )

        Spacer(modifier = Modifier.height(22.dp))

        // 3) #303134 Omnibox Search Pill (G Icon + "Search or type URL" + Mic + Lens)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(26.dp),
            color = ChromeOmniboxBg,
            border = BorderStroke(1.dp, ChromeHairline.copy(alpha = 0.7f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onOpenUrl("https://www.google.com") },
                    modifier = Modifier.size(36.dp)
                ) {
                    GoogleGVectorMark(size = 20.dp)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clickable(onClick = onFocusSearchBar)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = L.browser.screen.searchOrTypeUrl,
                        color = ChromeSubText,
                        fontSize = 15.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onVoiceSearch,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "Voice search",
                        tint = Color(0xFF8AB4F8),
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = onLensClick,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusStrong,
                        contentDescription = "Google Lens search",
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // 4) 4-Column Circular Quick Shortcuts Grid (#2D2E30 Circles)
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
                            onClick = { onOpenUrl(sc.url) },
                            onLongClick = { shortcutToDelete = sc },
                            modifier = Modifier.weight(1f)
                        )
                    } else if (idx == shortcuts.size) {
                        ChromeAddShortcutCircleItem(
                            onClick = { showAddDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 5) Sleek Dark Discover & CineCode Quick AI Cards Section (#28292D)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = ChromeDiscoverCardBg,
            border = BorderStroke(1.dp, ChromeHairline.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF8AB4F8),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Discover · AI Studio Hub",
                        color = Color(0xFFE8EAED),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (chromeCustomTabBound) "Chrome Active" else "In-App",
                        color = if (chromeCustomTabBound) Color(0xFF34D399) else ChromeSubText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Featured Card 1: Google Flow Video Generator
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenUrl(BrowserIdentity.DEFAULT_FLOW_URL) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Flow · AI वीडियो व स्टोरीबोर्ड जनरेटर",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "flow.google.com",
                                color = ChromeSubText,
                                fontSize = 11.5.sp
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFF8AB4F8).copy(alpha = 0.16f))
                                    .clickable { onOpenInChromeCustomTab(BrowserIdentity.DEFAULT_FLOW_URL) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInBrowser,
                                    contentDescription = null,
                                    tint = Color(0xFF8AB4F8),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Chrome Sync",
                                    color = Color(0xFF8AB4F8),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF1E3A8A), Color(0xFF7C3AED), Color(0xFFEC4899))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MovieCreation,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    thickness = 0.6.dp,
                    color = ChromeHairline
                )

                // Featured Card 2: Google AI Studio & Free Hindi TTS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenUrl("https://aistudio.google.com") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google AI Studio · मुफ्त Gemini और हिंदी वॉयसओवर",
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "aistudio.google.com · मल्टी-स्पीकर डायलॉग",
                            color = ChromeSubText,
                            fontSize = 11.5.sp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF065F46), Color(0xFF0284C7))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    thickness = 0.6.dp,
                    color = ChromeHairline
                )

                // Quick Tool Pills: KikiVoice & CineCode Releases
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickDiscoverChip("KikiVoice AI") { onOpenUrl("https://kikivoice.ai") }
                    QuickDiscoverChip("GitHub CineCode") { onOpenUrl("https://github.com/shriramnag/CineCode-AI/releases") }
                    recentHistory.take(2).forEach { item ->
                        QuickDiscoverChip(item.query.take(20)) { onOpenUrl(item.url) }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    // Add Bookmark Shortcut Dialog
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
                ) {
                    Text(L.common.add)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(L.common.cancel) }
            }
        )
    }

    // Delete Shortcut Dialog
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
                ) {
                    Text(L.common.remove)
                }
            },
            dismissButton = {
                TextButton(onClick = { shortcutToDelete = null }) { Text(L.common.cancel) }
            }
        )
    }
}

@Composable
private fun ChromeShortcutCircleItem(
    shortcut: BrowserSessionManager.SpeedDialShortcut,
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
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { onLongClick() }
                )
            }
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(ChromeShortcutCircleBg)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center
        ) {
            when {
                isFlow -> GoogleFlowVectorMark(size = 28.dp)
                isYouTube -> YouTubeVectorMark(size = 28.dp)
                isGoogle -> GoogleGVectorMark(size = 24.dp)
                else -> {
                    val letter = shortcut.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
                    Text(
                        text = letter,
                        color = Color(0xFF8AB4F8),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = shortcut.title,
            color = Color(0xFFE8EAED),
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ChromeAddShortcutCircleItem(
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
                .size(56.dp)
                .clip(CircleShape)
                .background(ChromeShortcutCircleBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = L.common.add,
                tint = Color(0xFFE8EAED),
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = "Add",
            color = Color(0xFFE8EAED),
            fontSize = 12.sp,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun QuickDiscoverChip(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = Color(0xFFE8EAED),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF35373E))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

/** Pure Canvas multicolor Google "G" mark. */
@Composable
fun GoogleGVectorMark(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val strokeW = this.size.minDimension * 0.22f
        val pad = strokeW / 2f
        val arcSize = Size(this.size.width - strokeW, this.size.height - strokeW)
        val topLeft = Offset(pad, pad)
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -10f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 90f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 185f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = 240f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt)
        )
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(this.size.width * 0.52f, this.size.height * 0.50f),
            end = Offset(this.size.width - pad * 0.35f, this.size.height * 0.50f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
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
                listOf(
                    Color(0xFF4285F4),
                    Color(0xFF9333EA),
                    Color(0xFFEA4335),
                    Color(0xFFFBBC05),
                    Color(0xFF34A853),
                    Color(0xFF4285F4)
                )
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
