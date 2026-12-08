package ai.antigem.ui.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.theme.ClaudeTerracotta
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChromeFindInPageBar(
    query: String,
    activeMatchIndex: Int,
    totalMatches: Int,
    isDark: Boolean,
    onQueryChange: (String) -> Unit,
    onPrevMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onClose: () -> Unit
) {
    val bg = if (isDark) Color(0xFF28292D) else Color(0xFFF1F3F4)
    val fg = if (isDark) Color.White else Color(0xFF1F1F1F)
    val sub = if (isDark) Color(0xFF9AA0A6) else Color(0xFF5F6368)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = bg,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, if (isDark) Color(0xFF3C4043) else Color(0xFFDADCE0))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = sub, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = fg, fontSize = 14.5.sp),
                cursorBrush = SolidColor(Color(0xFF4285F4)),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onNextMatch() }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text("पेज में शब्द खोजें...", color = sub, fontSize = 14.sp)
                    }
                    inner()
                }
            )
            if (query.isNotEmpty()) {
                val countLabel = if (totalMatches == 0) "0/0" else "${activeMatchIndex + 1}/$totalMatches"
                Text(countLabel, color = sub, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
            IconButton(onClick = onPrevMatch, enabled = totalMatches > 0, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous", tint = fg, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onNextMatch, enabled = totalMatches > 0, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next", tint = fg, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = fg, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChromeFeatureHubSheet(
    initialSection: ChromeFeatureSection,
    currentPageTitle: String,
    currentPageUrl: String,
    activeWebView: android.webkit.WebView?,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onOpenUrl: (String, Boolean) -> Unit,
    onRestoreRecentTab: (BrowserRecentTabItem) -> Unit,
    onApplySettingsChanged: (ChromeBrowserSettings) -> Unit,
    onClearAllBrowsingData: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeSection by remember(initialSection) { mutableStateOf(initialSection) }
    var searchFilter by remember { mutableStateOf("") }

    val sheetBg = if (isDark) Color(0xFF1F1F1F) else Color(0xFFFFFFFF)
    val cardBg = if (isDark) Color(0xFF28292D) else Color(0xFFF8F9FA)
    val borderCol = if (isDark) Color(0xFF3C4043) else Color(0xFFE0E3E7)
    val primaryText = if (isDark) Color.White else Color(0xFF1F1F1F)
    val secondaryText = if (isDark) Color(0xFF9AA0A6) else Color(0xFF5F6368)
    val accentBlue = Color(0xFF1A73E8)

    var showAddBookmarkDialog by remember { mutableStateOf(false) }
    var showAddCredDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activeSection.titleHi,
                    color = primaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = secondaryText)
                }
            }

            // Category Switcher Pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChromeFeatureSection.entries.forEach { sec ->
                    val selected = sec == activeSection
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) accentBlue else cardBg,
                        border = BorderStroke(1.dp, if (selected) accentBlue else borderCol),
                        modifier = Modifier.clickable {
                            activeSection = sec
                            searchFilter = ""
                        }
                    ) {
                        Text(
                            text = sec.titleHi.substringBefore(" ("),
                            color = if (selected) Color.White else primaryText,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (activeSection != ChromeFeatureSection.SETTINGS) {
                OutlinedTextField(
                    value = searchFilter,
                    onValueChange = { searchFilter = it },
                    placeholder = { Text("सूची में खोजें...", color = secondaryText, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = secondaryText) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
            }

            when (activeSection) {
                ChromeFeatureSection.BOOKMARKS -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (currentPageUrl.isNotBlank() && currentPageUrl != "about:blank") {
                            Button(
                                onClick = {
                                    val saved = ChromeBrowserStore.toggleBookmark(context, currentPageTitle, currentPageUrl)
                                    Toast.makeText(
                                        context,
                                        if (saved) "बुकमार्क में जोड़ा गया" else "बुकमार्क से हटाया गया",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (ChromeBrowserStore.isBookmarked(currentPageUrl)) "हटाएँ" else "मौजूदा पेज सहेजें", fontSize = 12.5.sp)
                            }
                        }
                        TextButton(onClick = { showAddBookmarkDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("नया बुकमार्क", color = accentBlue)
                        }
                    }
                    val filtered = ChromeBrowserStore.bookmarks.filter {
                        searchFilter.isBlank() || it.title.contains(searchFilter, true) || it.url.contains(searchFilter, true)
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        if (filtered.isEmpty()) {
                            item { EmptySectionNotice("कोई बुकमार्क नहीं मिला", secondaryText) }
                        } else {
                            items(filtered, key = { it.id }) { item ->
                                HubUrlRow(
                                    title = item.title,
                                    subtitle = item.url,
                                    badge = item.folder,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    cardBg = cardBg,
                                    borderCol = borderCol,
                                    onOpen = {
                                        onDismiss()
                                        onOpenUrl(item.url, false)
                                    },
                                    onDelete = { ChromeBrowserStore.removeBookmark(context, item.id) }
                                )
                            }
                        }
                    }
                }

                ChromeFeatureSection.READING_LIST -> {
                    if (currentPageUrl.isNotBlank() && currentPageUrl != "about:blank") {
                        Button(
                            onClick = {
                                ChromeBrowserStore.addToReadingList(context, currentPageTitle, currentPageUrl)
                                Toast.makeText(context, "रीडिंग लिस्ट में सहेजा गया", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("वर्तमान पेज बाद में पढ़ने के लिए जोड़ें (Read Later)", fontSize = 12.5.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    val filtered = ChromeBrowserStore.readingList.filter {
                        searchFilter.isBlank() || it.title.contains(searchFilter, true) || it.url.contains(searchFilter, true)
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        if (filtered.isEmpty()) {
                            item { EmptySectionNotice("रीडिंग लिस्ट खाली है। कोई भी पेज सहेजें!", secondaryText) }
                        } else {
                            items(filtered, key = { it.id }) { item ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable {
                                            onDismiss()
                                            onOpenUrl(item.url, false)
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = cardBg,
                                    border = BorderStroke(1.dp, borderCol)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(onClick = { ChromeBrowserStore.toggleReadingItemRead(context, item.id) }) {
                                            Icon(
                                                imageVector = if (item.isRead) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = if (item.isRead) Color(0xFF34A853) else accentBlue
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(item.url, color = secondaryText, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(onClick = { ChromeBrowserStore.removeReadingItem(context, item.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = secondaryText)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ChromeFeatureSection.RECENT_TABS -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (ChromeBrowserStore.recentClosedTabs.isNotEmpty()) {
                            TextButton(onClick = { ChromeBrowserStore.clearRecentClosedTabs(context) }) {
                                Text("सब साफ़ करें", color = Color(0xFFEA4335))
                            }
                        }
                    }
                    val filtered = ChromeBrowserStore.recentClosedTabs.filter {
                        searchFilter.isBlank() || it.title.contains(searchFilter, true) || it.url.contains(searchFilter, true)
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        if (filtered.isEmpty()) {
                            item { EmptySectionNotice("हाल में कोई टैब बंद नहीं किया गया है।", secondaryText) }
                        } else {
                            items(filtered, key = { it.id }) { tab ->
                                HubUrlRow(
                                    title = tab.title,
                                    subtitle = "${tab.url} · ${formatTimestamp(tab.closedAt)}",
                                    badge = "Restore",
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    cardBg = cardBg,
                                    borderCol = borderCol,
                                    onOpen = {
                                        onDismiss()
                                        onRestoreRecentTab(tab)
                                    },
                                    onDelete = { ChromeBrowserStore.removeRecentClosedTab(context, tab.id) }
                                )
                            }
                        }
                    }
                }

                ChromeFeatureSection.HISTORY -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${ChromeBrowserStore.visitedHistory.size} विज़िट सहेजे गए", color = secondaryText, fontSize = 12.sp)
                        if (ChromeBrowserStore.visitedHistory.isNotEmpty()) {
                            TextButton(onClick = { ChromeBrowserStore.clearVisitedHistory(context) }) {
                                Text("पूरा इतिहास साफ़ करें", color = Color(0xFFEA4335))
                            }
                        }
                    }
                    val filtered = ChromeBrowserStore.visitedHistory.filter {
                        searchFilter.isBlank() || it.title.contains(searchFilter, true) || it.url.contains(searchFilter, true)
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        if (filtered.isEmpty()) {
                            item { EmptySectionNotice("इतिहास खाली है।", secondaryText) }
                        } else {
                            items(filtered, key = { it.id }) { item ->
                                HubUrlRow(
                                    title = item.title,
                                    subtitle = "${item.url} · ${formatTimestamp(item.visitedAt)}",
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    cardBg = cardBg,
                                    borderCol = borderCol,
                                    onOpen = {
                                        onDismiss()
                                        onOpenUrl(item.url, false)
                                    },
                                    onDelete = { ChromeBrowserStore.removeVisitedHistory(context, item.id) }
                                )
                            }
                        }
                    }
                }

                ChromeFeatureSection.DOWNLOADS -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure {
                                Toast.makeText(context, "सिस्टम डाउनलोड फ़ोल्डर नहीं खुल सका", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("फ़ोन डाउनलोड फ़ोल्डर खोलें", color = accentBlue)
                        }
                        if (ChromeBrowserStore.downloads.isNotEmpty()) {
                            TextButton(onClick = { ChromeBrowserStore.clearDownloads(context) }) {
                                Text("सूची साफ़ करें", color = Color(0xFFEA4335))
                            }
                        }
                    }
                    val filtered = ChromeBrowserStore.downloads.filter {
                        searchFilter.isBlank() || it.fileName.contains(searchFilter, true) || it.url.contains(searchFilter, true)
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        if (filtered.isEmpty()) {
                            item { EmptySectionNotice("अभी कोई फ़ाइल डाउनलोड नहीं की गई है।", secondaryText) }
                        } else {
                            items(filtered, key = { it.id }) { dl ->
                                HubUrlRow(
                                    title = dl.fileName,
                                    subtitle = "${dl.url.take(55)} · ${formatTimestamp(dl.startedAt)}",
                                    badge = "Open",
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    cardBg = cardBg,
                                    borderCol = borderCol,
                                    onOpen = {
                                        runCatching {
                                            if (dl.localPath.isNotBlank()) {
                                                val f = java.io.File(dl.localPath)
                                                Toast.makeText(context, "फ़ाइल सहेजी गई है: ${f.absolutePath}", Toast.LENGTH_LONG).show()
                                            } else {
                                                context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }
                                        }
                                    },
                                    onDelete = { ChromeBrowserStore.removeDownload(context, dl.id) }
                                )
                            }
                        }
                    }
                }

                ChromeFeatureSection.PASSWORDS -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("वर्तमान साइट: ${extractHost(currentPageUrl).ifBlank { "कोई नहीं" }}", color = secondaryText, fontSize = 12.sp)
                        Button(onClick = { showAddCredDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = accentBlue)) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("पासवर्ड जोड़ें", fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val filtered = ChromeBrowserStore.savedCredentials.filter {
                        searchFilter.isBlank() || it.host.contains(searchFilter, true) || it.username.contains(searchFilter, true)
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        if (filtered.isEmpty()) {
                            item { EmptySectionNotice("कोई पासवर्ड सहेजा नहीं गया है। 'पासवर्ड जोड़ें' से सेव करें और किसी भी वेबसाइट पर 1-टैप में ऑटो-भरें।", secondaryText) }
                        } else {
                            items(filtered, key = { it.id }) { cred ->
                                var showPw by remember { mutableStateOf(false) }
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    color = cardBg,
                                    border = BorderStroke(1.dp, borderCol)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Rounded.Key, contentDescription = null, tint = accentBlue, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(cred.host, color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                                Text(cred.username, color = secondaryText, fontSize = 12.sp)
                                                Text(
                                                    if (showPw) cred.password else "••••••••",
                                                    color = primaryText,
                                                    fontSize = 12.sp
                                                )
                                            }
                                            IconButton(onClick = { showPw = !showPw }) {
                                                Icon(if (showPw) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null, tint = secondaryText)
                                            }
                                            IconButton(onClick = { ChromeBrowserStore.removeCredential(context, cred.id) }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color(0xFFEA4335))
                                            }
                                        }
                                        if (activeWebView != null && currentPageUrl.isNotBlank()) {
                                            TextButton(onClick = {
                                                ChromeBrowserStore.autofillCredentialInWebView(activeWebView, cred)
                                                Toast.makeText(context, "लॉगिन विवरण भरा गया", Toast.LENGTH_SHORT).show()
                                                onDismiss()
                                            }) {
                                                Text("इस पेज पर अभी भरें (Autofill)", color = accentBlue, fontSize = 12.5.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ChromeFeatureSection.SETTINGS -> {
                    val cur = ChromeBrowserStore.settings
                    var homeDraft by remember(cur.homeUrl) { mutableStateOf(cur.homeUrl) }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(shape = RoundedCornerShape(16.dp), color = cardBg, border = BorderStroke(1.dp, borderCol)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("डिफ़ॉल्ट सर्च इंजन (Search Engine)", color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ChromeSearchEngine.entries.forEach { engine ->
                                        val sel = cur.searchEngine == engine
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (sel) accentBlue else Color.Transparent,
                                            border = BorderStroke(1.dp, if (sel) accentBlue else borderCol),
                                            modifier = Modifier.clickable {
                                                val next = cur.copy(searchEngine = engine)
                                                ChromeBrowserStore.updateSettings(context, next)
                                                onApplySettingsChanged(next)
                                            }
                                        ) {
                                            Text(engine.label, color = if (sel) Color.White else primaryText, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                                        }
                                    }
                                }
                            }
                        }

                        Surface(shape = RoundedCornerShape(16.dp), color = cardBg, border = BorderStroke(1.dp, borderCol)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("ब्राउज़र थीम (Theme)", color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ChromeThemeMode.entries.forEach { mode ->
                                        val sel = cur.themeMode == mode
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (sel) accentBlue else Color.Transparent,
                                            border = BorderStroke(1.dp, if (sel) accentBlue else borderCol),
                                            modifier = Modifier.clickable {
                                                val next = cur.copy(themeMode = mode)
                                                ChromeBrowserStore.updateSettings(context, next)
                                                onApplySettingsChanged(next)
                                            }
                                        ) {
                                            Text(mode.label, color = if (sel) Color.White else primaryText, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                                        }
                                    }
                                }
                            }
                        }

                        Surface(shape = RoundedCornerShape(16.dp), color = cardBg, border = BorderStroke(1.dp, borderCol)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SettingsToggleRow("JavaScript सक्षम रखें", "वेबसाइट और Google लॉगिन के लिए आवश्यक", cur.javaScriptEnabled, primaryText, secondaryText) { enabled ->
                                    val next = cur.copy(javaScriptEnabled = enabled)
                                    ChromeBrowserStore.updateSettings(context, next)
                                    onApplySettingsChanged(next)
                                }
                                HorizontalDivider(color = borderCol, thickness = 0.5.dp)
                                SettingsToggleRow("अनचाहे पॉप-अप रोकें (Block Popups)", "Google OAuth लॉगिन हमेशा अनुमति पाएगा", cur.blockPopups, primaryText, secondaryText) { block ->
                                    val next = cur.copy(blockPopups = block)
                                    ChromeBrowserStore.updateSettings(context, next)
                                    onApplySettingsChanged(next)
                                }
                                HorizontalDivider(color = borderCol, thickness = 0.5.dp)
                                SettingsToggleRow("नए टैब हमेशा Desktop मोड में खोलें", "कंप्यूटर जैसा पूरा दृश्य", cur.desktopDefault, primaryText, secondaryText) { desk ->
                                    val next = cur.copy(desktopDefault = desk)
                                    ChromeBrowserStore.updateSettings(context, next)
                                    onApplySettingsChanged(next)
                                }
                            }
                        }

                        Surface(shape = RoundedCornerShape(16.dp), color = cardBg, border = BorderStroke(1.dp, borderCol)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("कस्टम होमपेज URL (वैकल्पिक)", color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = homeDraft,
                                    onValueChange = { homeDraft = it },
                                    placeholder = { Text("खाली छोड़ें तो Chrome होम खुलेगा", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        val next = cur.copy(homeUrl = homeDraft.trim())
                                        ChromeBrowserStore.updateSettings(context, next)
                                        onApplySettingsChanged(next)
                                        Toast.makeText(context, "होमपेज सहेजा गया", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = accentBlue)
                                ) {
                                    Text("सेटिंग्स सहेजें")
                                }
                            }
                        }

                        Button(
                            onClick = {
                                onDismiss()
                                onClearAllBrowsingData()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEA4335)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("पूरा ब्राउज़िंग डेटा और कुकीज़ साफ़ करें")
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (showAddBookmarkDialog) {
        var titleDraft by remember { mutableStateOf(currentPageTitle.ifBlank { "" }) }
        var urlDraft by remember { mutableStateOf(currentPageUrl.ifBlank { "https://" }) }
        AlertDialog(
            onDismissRequest = { showAddBookmarkDialog = false },
            title = { Text("नया बुकमार्क जोड़ें") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = titleDraft, onValueChange = { titleDraft = it }, label = { Text("शीर्षक") }, singleLine = true)
                    OutlinedTextField(value = urlDraft, onValueChange = { urlDraft = it }, label = { Text("URL") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    ChromeBrowserStore.addBookmark(context, titleDraft, urlDraft)
                    showAddBookmarkDialog = false
                }) { Text("सहेजें") }
            },
            dismissButton = {
                TextButton(onClick = { showAddBookmarkDialog = false }) { Text("रद्द करें") }
            }
        )
    }

    if (showAddCredDialog) {
        var hostDraft by remember { mutableStateOf(extractHost(currentPageUrl)) }
        var userDraft by remember { mutableStateOf("") }
        var passDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCredDialog = false },
            title = { Text("नया लॉगिन पासवर्ड जोड़ें") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = hostDraft, onValueChange = { hostDraft = it }, label = { Text("वेबसाइट (जैसे flow.google.com)") }, singleLine = true)
                    OutlinedTextField(value = userDraft, onValueChange = { userDraft = it }, label = { Text("ईमेल / यूज़रनेम") }, singleLine = true)
                    OutlinedTextField(
                        value = passDraft,
                        onValueChange = { passDraft = it },
                        label = { Text("पासवर्ड") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (ChromeBrowserStore.saveCredential(context, hostDraft, userDraft, passDraft)) {
                        showAddCredDialog = false
                    }
                }) { Text("सहेजें") }
            },
            dismissButton = {
                TextButton(onClick = { showAddCredDialog = false }) { Text("रद्द करें") }
            }
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    primaryText: Color,
    secondaryText: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = secondaryText, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun HubUrlRow(
    title: String,
    subtitle: String,
    badge: String? = null,
    primaryText: Color,
    secondaryText: Color,
    cardBg: Color,
    borderCol: Color,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderCol)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = secondaryText, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!badge.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(50), color = Color(0xFF1A73E8).copy(alpha = 0.14f)) {
                    Text(badge, color = Color(0xFF1A73E8), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
                Spacer(Modifier.width(4.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = secondaryText, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun EmptySectionNotice(msg: String, color: Color) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
        Text(msg, color = color, fontSize = 13.sp)
    }
}

private fun formatTimestamp(ms: Long): String =
    runCatching { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(ms)) }.getOrDefault("")

private fun extractHost(url: String): String =
    runCatching { Uri.parse(url).host?.removePrefix("www.").orEmpty() }.getOrDefault("")
