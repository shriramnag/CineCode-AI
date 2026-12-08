package ai.antigem.ui.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Dark Material You "Switch Account" & "Sync with Google Account" bottom sheet matching Chrome/Google UI.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleAccountSwitcherSheet(
    accounts: List<GoogleAccountSwitcherHelper.GoogleAccountEntry>,
    hasDeviceAccountsPermission: Boolean,
    chromeCustomTabBound: Boolean,
    profiles: List<ChromeProfileMeta>,
    activeProfileId: String,
    onDismiss: () -> Unit,
    onRequestDeviceAccountsPermission: () -> Unit,
    onSyncWithChromeCustomTab: () -> Unit,
    onSelectAccount: (GoogleAccountSwitcherHelper.GoogleAccountEntry) -> Unit,
    onOpenSystemAccountPicker: () -> Unit,
    onManageDeviceAccounts: () -> Unit,
    onManageGoogleAccount: () -> Unit,
    onAddAnotherAccountInBrowser: () -> Unit,
    onManualJoinEmail: (email: String, joinAlongside: Boolean) -> Unit,
    onSwitchProfile: (String) -> Unit,
    onAddProfile: (String) -> Unit,
    onOpenGuestProfile: () -> Unit,
    onOpenFeatureSection: (ChromeFeatureSection) -> Unit,
    onSwitchAuthUserIndex: (Int) -> Unit,
    onResetWebViewCookies: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetBg = Color(0xFF1B1C22)
    val cardBg = Color(0xFF262831)
    val borderStrokeColor = Color(0xFF3E4250)
    val accentBlue = Color(0xFF8AB4F8)

    var manualEmailDraft by remember { mutableStateOf("") }
    var showAddProfileDialog by remember { mutableStateOf(false) }
    var profileNameDraft by remember { mutableStateOf("") }

    val selected = accounts.firstOrNull { it.isSelected } ?: accounts.firstOrNull()
    val greetingName = selected?.displayName ?: "Shriram"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = Color.White,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.25f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header row: Switch Account + Close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Switch Account",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = Color.White.copy(alpha = 0.78f)
                    )
                }
            }

            // Center Profile Avatar + Greeting + Manage Account button
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF6366F1), Color(0xFFEC4899))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected != null) {
                    Text(
                        text = selected.initials,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "नमस्ते, $greetingName!",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (selected != null) {
                Text(
                    text = selected.email,
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, accentBlue.copy(alpha = 0.65f), RoundedCornerShape(50))
                    .clickable {
                        onDismiss()
                        onManageGoogleAccount()
                    }
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ManageAccounts,
                    contentDescription = null,
                    tint = accentBlue,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Manage Account",
                    color = accentBlue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(16.dp))

            // Highlighted "Sync with Google Account" Chrome Custom Tab Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF232836),
                border = BorderStroke(1.2.dp, accentBlue.copy(alpha = 0.72f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        onSyncWithChromeCustomTab()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "G",
                            color = Color(0xFF4285F4),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Sync with Google Account",
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (chromeCustomTabBound) {
                                Text(
                                    text = "Chrome Ready",
                                    color = Color(0xFF34D399),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0xFF34D399).copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Chrome सत्र से असली Flow खाता (1,050+ क्रेडिट) सीधे खोलें",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.5.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.CallMade,
                        contentDescription = null,
                        tint = accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!hasDeviceAccountsPermission) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF1F2D24),
                    border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRequestDeviceAccountsPermission() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Sync, null, tint = Color(0xFF34D399), modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "फ़ोन के सभी Gmail खाते यहाँ दिखाएं",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "दूसरी ईमेल आईडी देखने व चुनने के लिए टैप कर अनुमति दें",
                                color = Color(0xFFA7F3D0),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Accounts List Container
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                border = BorderStroke(1.dp, borderStrokeColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    if (accounts.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenSystemAccountPicker() }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(accentBlue.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.AccountCircle, null, tint = accentBlue, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "फ़ोन के सभी Gmail खाते दिखाएं",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "आधिकारिक Google सिस्टम खाता सूची खोलें",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    } else {
                        accounts.forEachIndexed { idx, entry ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 62.dp),
                                    thickness = 0.5.dp,
                                    color = borderStrokeColor
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onSelectAccount(entry)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val badgeColors = when (idx % 3) {
                                    0 -> listOf(Color(0xFF0EA5E9), Color(0xFF6366F1))
                                    1 -> listOf(Color(0xFF10B981), Color(0xFF0D9488))
                                    else -> listOf(Color(0xFFEC4899), Color(0xFF8B5CF6))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Brush.linearGradient(badgeColors)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = entry.initials,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.displayName,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.email,
                                        color = Color.White.copy(alpha = 0.68f),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (entry.isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Active",
                                        tint = accentBlue,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // "+ Add another account" card (Native System Account Chooser + Direct Email Join + AddSession)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                border = BorderStroke(1.dp, borderStrokeColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSystemAccountPicker() }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "फ़ोन से दूसरी Gmail ID चुनें / जोड़ें",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Android की आधिकारिक सभी Gmail सूची खोलता है",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 11.sp
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = borderStrokeColor)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onDismiss()
                                onAddAnotherAccountInBrowser()
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.AccountCircle, null, tint = accentBlue, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "इन-ऐप WebView में दूसरा Gmail खाता जोड़ें (AddSession)",
                            color = accentBlue,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = borderStrokeColor)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualEmailDraft,
                            onValueChange = { manualEmailDraft = it },
                            placeholder = {
                                Text(
                                    "दूसरा Gmail लिखकर सीधे जोड़ें (जैसे example@gmail.com)...",
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 11.5.sp
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = accentBlue,
                                focusedBorderColor = accentBlue,
                                unfocusedBorderColor = borderStrokeColor
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "नया स्विच करें (Fresh)",
                                color = Color(0xFF0F172A),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(accentBlue)
                                    .clickable {
                                        val mail = manualEmailDraft.trim()
                                        if (mail.contains('@')) {
                                            manualEmailDraft = ""
                                            onDismiss()
                                            onManualJoinEmail(mail, false)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                            Text(
                                text = "साथ जोड़ें (Join)",
                                color = accentBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .border(1.dp, accentBlue.copy(alpha = 0.6f), RoundedCornerShape(50))
                                    .clickable {
                                        val mail = manualEmailDraft.trim()
                                        if (mail.contains('@')) {
                                            manualEmailDraft = ""
                                            onDismiss()
                                            onManualJoinEmail(mail, true)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Quick Passwords, Settings & Manage accounts on device row (Matching Screenshots 7, 8, 9)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderStrokeColor),
                    modifier = Modifier.weight(1f).clickable {
                        onDismiss()
                        onOpenFeatureSection(ChromeFeatureSection.PASSWORDS)
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = accentBlue, modifier = Modifier.size(16.dp))
                        Text("Passwords", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderStrokeColor),
                    modifier = Modifier.weight(1f).clickable {
                        onDismiss()
                        onManageDeviceAccounts()
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.ManageAccounts, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
                        Text("Device Accounts", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Chrome Isolated Multi-Profiles ("Other People" + Guest Window, Matching Screenshot 8)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                border = BorderStroke(1.dp, borderStrokeColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chrome प्रोफ़ाइल (अलग लॉगिन सत्र)",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onOpenFeatureSection(ChromeFeatureSection.SETTINGS) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = accentBlue, modifier = Modifier.size(16.dp))
                        }
                    }
                    profiles.forEach { profile ->
                        val isCur = profile.id == activeProfileId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onSwitchProfile(profile.id)
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PersonOutline, contentDescription = null, tint = if (isCur) accentBlue else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(profile.displayName, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (isCur) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = accentBlue, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = borderStrokeColor)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.clickable {
                                onDismiss()
                                onOpenGuestProfile()
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Guest विंडो", color = Color.White, fontSize = 12.5.sp)
                        }
                        Row(
                            modifier = Modifier.clickable { showAddProfileDialog = true },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = accentBlue, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("नया प्रोफ़ाइल जोड़ें", color = accentBlue, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Multi-login authuser quick chips + Cookie reset action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0, 1, 2).forEach { slotIdx ->
                    Text(
                        text = "authuser=$slotIdx",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.5.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable {
                                onDismiss()
                                onSwitchAuthUserIndex(slotIdx)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFEF4444).copy(alpha = 0.16f))
                        .clickable {
                            onDismiss()
                            onResetWebViewCookies()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.CleaningServices, null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(14.dp))
                    Text(
                        text = "सेशन रीसेट",
                        color = Color(0xFFFCA5A5),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }

    if (showAddProfileDialog) {
        AlertDialog(
            onDismissRequest = { showAddProfileDialog = false },
            title = { Text("नया Chrome प्रोफ़ाइल बनाएँ") },
            text = {
                OutlinedTextField(
                    value = profileNameDraft,
                    onValueChange = { profileNameDraft = it },
                    label = { Text("प्रोफ़ाइल नाम (जैसे काम / दूसरा खाता)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val name = profileNameDraft.trim()
                    if (name.isNotEmpty()) {
                        profileNameDraft = ""
                        showAddProfileDialog = false
                        onDismiss()
                        onAddProfile(name)
                    }
                }) { Text("बनाएँ") }
            },
            dismissButton = {
                TextButton(onClick = { showAddProfileDialog = false }) { Text("रद्द करें") }
            }
        )
    }
}
