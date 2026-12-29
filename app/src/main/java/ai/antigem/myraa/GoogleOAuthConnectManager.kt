package ai.antigem.myraa

import android.app.Activity
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.local.LocalEnvironmentManager
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Pure JVM-testable rules for CineCode-AI Google One-Tap OAuth (`Drive`, `YouTube`, `Docs`, `Sheets`). */
object GoogleOAuthRules {
    const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    const val SCOPE_YOUTUBE_UPLOAD = "https://www.googleapis.com/auth/youtube.upload"
    const val SCOPE_YOUTUBE_READONLY = "https://www.googleapis.com/auth/youtube.readonly"
    const val SCOPE_DOCS = "https://www.googleapis.com/auth/documents"
    const val SCOPE_SHEETS = "https://www.googleapis.com/auth/spreadsheets"

    private val CLIENT_ID_REGEX = Regex("""^[0-9]+-[a-zA-Z0-9_-]+\.apps\.googleusercontent\.com$""")

    fun isValidAndroidClientId(raw: String): Boolean {
        val clean = raw.trim()
        return clean.length in 35..160 && CLIENT_ID_REGEX.matches(clean)
    }

    fun maskClientId(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.isBlank() -> ""
            clean.length < 24 -> "••••"
            else -> "${clean.take(10)}••••${clean.takeLast(14)}"
        }
    }

    fun buildScopeList(
        drive: Boolean,
        youtube: Boolean,
        docs: Boolean,
        sheets: Boolean
    ): List<String> {
        val out = mutableListOf<String>()
        if (drive) out += SCOPE_DRIVE_FILE
        if (youtube) {
            out += SCOPE_YOUTUBE_UPLOAD
            out += SCOPE_YOUTUBE_READONLY
        }
        if (docs) out += SCOPE_DOCS
        if (sheets) out += SCOPE_SHEETS
        return out
    }

    private fun jsonEscape(value: String): String = buildString(value.length + 4) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    /** Pure Kotlin JSON serializer (safe inside Android JVM unit tests without `org.json` stubs). */
    fun buildOAuthSyncJsonString(
        clientId: String,
        connectedEmail: String,
        accessToken: String,
        scopes: List<String>,
        updatedAtMs: Long
    ): String {
        val scopesJson = scopes.joinToString(",") { "\"${jsonEscape(it)}\"" }
        return buildString {
            append('{')
            append("\"schema_version\":\"1.0.0\",")
            append("\"client_id\":\"${jsonEscape(clientId.trim())}\",")
            append("\"connected_email\":\"${jsonEscape(connectedEmail.trim())}\",")
            append("\"access_token\":\"${jsonEscape(accessToken.trim())}\",")
            append("\"scopes\":[$scopesJson],")
            append("\"updated_at_ms\":$updatedAtMs")
            append('}')
        }
    }
}

/**
 * Encrypted local manager (`Android Keystore AES-256-GCM`) for **Google Connect (Colab-style One-Tap OAuth)**.
 *
 * - Zero hardcoded Client IDs, emails, secrets, or tokens in code or GitHub.
 * - Syncs private `0600` file `$HOME/.config/cinecode/google_oauth.json` for Python Drive/YouTube bridges.
 * - Uses official Google Play Services `Identity.getAuthorizationClient(...)` (`ai.cinecod` + release SHA-1).
 */
object GoogleOAuthConnectManager {
    private const val PREFS_NAME = "cinecode_google_oauth_secure"
    private const val KEY_ALIAS = "cinecode_google_oauth_aes_v1"

    private const val PREF_CLIENT_ID_ENC = "enc_client_id"
    private const val PREF_TOKEN_ENC = "enc_access_token"
    private const val PREF_EMAIL = "connected_email"
    private const val PREF_DRIVE = "scope_drive"
    private const val PREF_YOUTUBE = "scope_youtube"
    private const val PREF_DOCS = "scope_docs"
    private const val PREF_SHEETS = "scope_sheets"
    private const val PREF_UPDATED_MS = "updated_ms"

    data class ConnectState(
        val clientIdSet: Boolean,
        val maskedClientId: String,
        val connected: Boolean,
        val connectedEmail: String,
        val scopeDrive: Boolean,
        val scopeYoutube: Boolean,
        val scopeDocs: Boolean,
        val scopeSheets: Boolean,
        val updatedAtMs: Long
    ) {
        val activeScopeLabels: List<String>
            get() = buildList {
                if (scopeDrive) add("Drive")
                if (scopeYoutube) add("YouTube")
                if (scopeDocs) add("Docs")
                if (scopeSheets) add("Sheets")
            }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encryptSafe(plain: String): String = try {
        encrypt(plain)
    } catch (_: Exception) {
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(KEY_ALIAS)) store.deleteEntry(KEY_ALIAS)
        }
        encrypt(plain)
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val enc = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val iv = cipher.iv
        val joined = ByteArray(iv.size + 1 + enc.size)
        joined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, joined, 1, iv.size)
        System.arraycopy(enc, 0, joined, iv.size + 1, enc.size)
        return Base64.encodeToString(joined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        if (encoded.isBlank()) return ""
        return runCatching {
            val joined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLen = joined[0].toInt() and 0xFF
            val iv = joined.copyOfRange(1, 1 + ivLen)
            val body = joined.copyOfRange(1 + ivLen, joined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }

    fun readClientId(context: Context): String =
        decrypt(prefs(context).getString(PREF_CLIENT_ID_ENC, "").orEmpty())

    fun readAccessToken(context: Context): String =
        decrypt(prefs(context).getString(PREF_TOKEN_ENC, "").orEmpty())

    fun state(context: Context): ConnectState {
        val p = prefs(context)
        val cid = readClientId(context)
        val tok = readAccessToken(context)
        return ConnectState(
            clientIdSet = cid.isNotBlank(),
            maskedClientId = GoogleOAuthRules.maskClientId(cid),
            connected = tok.isNotBlank(),
            connectedEmail = p.getString(PREF_EMAIL, "").orEmpty(),
            scopeDrive = p.getBoolean(PREF_DRIVE, true),
            scopeYoutube = p.getBoolean(PREF_YOUTUBE, true),
            scopeDocs = p.getBoolean(PREF_DOCS, false),
            scopeSheets = p.getBoolean(PREF_SHEETS, false),
            updatedAtMs = p.getLong(PREF_UPDATED_MS, 0L)
        )
    }

    fun badge(context: Context): String {
        val st = runCatching { state(context) }.getOrNull() ?: return "Not set"
        return when {
            st.connected && st.activeScopeLabels.isNotEmpty() -> "Connected (${st.activeScopeLabels.size})"
            st.connected -> "Connected"
            st.clientIdSet -> "ID Ready"
            else -> "Not set"
        }
    }

    fun saveConfig(
        context: Context,
        rawClientId: String,
        drive: Boolean,
        youtube: Boolean,
        docs: Boolean,
        sheets: Boolean
    ): Result<ConnectState> {
        val trimmed = rawClientId.trim()
        val finalClientId = if (trimmed.isNotEmpty()) {
            if (!GoogleOAuthRules.isValidAndroidClientId(trimmed)) {
                return Result.failure(
                    IllegalArgumentException("कृपया सही Android OAuth Client ID पेस्ट करें (…apps.googleusercontent.com)।")
                )
            }
            trimmed
        } else {
            readClientId(context)
        }

        val ed = prefs(context).edit()
            .putBoolean(PREF_DRIVE, drive)
            .putBoolean(PREF_YOUTUBE, youtube)
            .putBoolean(PREF_DOCS, docs)
            .putBoolean(PREF_SHEETS, sheets)
        if (trimmed.isNotEmpty()) ed.putString(PREF_CLIENT_ID_ENC, encryptSafe(finalClientId))
        ed.apply()

        val cur = state(context)
        syncPrivateFile(context, finalClientId, cur.connectedEmail, readAccessToken(context), drive, youtube, docs, sheets, cur.updatedAtMs)
        return Result.success(cur)
    }

    fun saveAuthorizedToken(
        context: Context,
        accessToken: String,
        email: String,
        drive: Boolean,
        youtube: Boolean,
        docs: Boolean,
        sheets: Boolean
    ): ConnectState {
        val now = System.currentTimeMillis()
        val cleanTok = accessToken.trim()
        val cleanEmail = email.trim()
        prefs(context).edit()
            .putString(PREF_TOKEN_ENC, encryptSafe(cleanTok))
            .putString(PREF_EMAIL, cleanEmail)
            .putBoolean(PREF_DRIVE, drive)
            .putBoolean(PREF_YOUTUBE, youtube)
            .putBoolean(PREF_DOCS, docs)
            .putBoolean(PREF_SHEETS, sheets)
            .putLong(PREF_UPDATED_MS, now)
            .apply()
        syncPrivateFile(context, readClientId(context), cleanEmail, cleanTok, drive, youtube, docs, sheets, now)
        return state(context)
    }

    fun disconnectAndClear(context: Context, clearClientId: Boolean = false) {
        val ed = prefs(context).edit()
            .remove(PREF_TOKEN_ENC)
            .remove(PREF_EMAIL)
            .putLong(PREF_UPDATED_MS, 0L)
        if (clearClientId) ed.remove(PREF_CLIENT_ID_ENC)
        ed.apply()

        val st = state(context)
        syncPrivateFile(
            context,
            if (clearClientId) "" else readClientId(context),
            "",
            "",
            st.scopeDrive,
            st.scopeYoutube,
            st.scopeDocs,
            st.scopeSheets,
            0L
        )
    }

    private fun syncPrivateFile(
        context: Context,
        clientId: String,
        email: String,
        token: String,
        drive: Boolean,
        youtube: Boolean,
        docs: Boolean,
        sheets: Boolean,
        updatedAtMs: Long
    ) {
        val scopes = GoogleOAuthRules.buildScopeList(drive, youtube, docs, sheets)
        val json = GoogleOAuthRules.buildOAuthSyncJsonString(
            clientId = clientId,
            connectedEmail = email,
            accessToken = token,
            scopes = scopes,
            updatedAtMs = updatedAtMs
        )
        runCatching {
            val home = LocalEnvironmentManager.getHomeDir(context)
            val target = File(home, ".config/cinecode/google_oauth.json")
            target.parentFile?.mkdirs()
            writePrivateFile(target, json)

            // Also keep optional env shortcut for drive_pool_manager.py (`GDRIVE_ACCESS_TOKEN`).
            val envFile = File(home, ".config/cinecode/google_oauth.env")
            val envText = buildString {
                appendLine("# Local-only CineCode-AI Google OAuth token (never commit to git)")
                appendLine("GOOGLE_OAUTH_EMAIL=$email")
                appendLine("GDRIVE_ACCESS_TOKEN=$token")
            }
            writePrivateFile(envFile, envText)
        }
    }

    private fun writePrivateFile(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.part")
        tmp.writeText(content, Charsets.UTF_8)
        runCatching {
            tmp.setReadable(false, false)
            tmp.setWritable(false, false)
            tmp.setReadable(true, true)
            tmp.setWritable(true, true)
        }
        tmp.renameTo(target)
    }
}

@Composable
fun GoogleOAuthConnectDialog(
    onDismiss: () -> Unit,
    onUpdated: () -> Unit = {}
) {
    val context = LocalContext.current
    val palette = rememberGlowPalette()
    val initial = remember { GoogleOAuthConnectManager.state(context) }

    var clientIdInput by remember { mutableStateOf("") }
    var clientIdSaved by remember { mutableStateOf(initial.clientIdSet) }
    var maskedCid by remember { mutableStateOf(initial.maskedClientId) }
    var connected by remember { mutableStateOf(initial.connected) }
    var connectedEmail by remember { mutableStateOf(initial.connectedEmail) }
    var scopeDrive by remember { mutableStateOf(initial.scopeDrive) }
    var scopeYoutube by remember { mutableStateOf(initial.scopeYoutube) }
    var scopeDocs by remember { mutableStateOf(initial.scopeDocs) }
    var scopeSheets by remember { mutableStateOf(initial.scopeSheets) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var feedbackOk by remember { mutableStateOf(true) }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        busy = false
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            runCatching {
                val authRes = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
                val token = authRes.accessToken.orEmpty()
                if (token.isNotBlank()) {
                    val email = runCatching { authRes.toGoogleSignInAccount()?.email.orEmpty() }.getOrDefault("")
                    val st = GoogleOAuthConnectManager.saveAuthorizedToken(
                        context = context,
                        accessToken = token,
                        email = email,
                        drive = scopeDrive,
                        youtube = scopeYoutube,
                        docs = scopeDocs,
                        sheets = scopeSheets
                    )
                    connected = st.connected
                    connectedEmail = st.connectedEmail
                    feedbackOk = true
                    feedback = if (email.isNotBlank()) "कनेक्टेड: $email" else "Google खाता सफलतापूर्वक कनेक्ट हुआ!"
                    onUpdated()
                } else {
                    feedbackOk = false
                    feedback = "टोकन नहीं मिला — कृपया दोबारा प्रयास करें।"
                }
            }.onFailure { err ->
                feedbackOk = false
                val msg = if (err is ApiException) "Google त्रुटि (${err.statusCode})" else (err.message ?: "लॉगिन विफल")
                feedback = msg
            }
        } else {
            feedbackOk = false
            feedback = "लॉगिन रद्द किया गया।"
        }
    }

    fun startOneTapConnect() {
        val saveRes = GoogleOAuthConnectManager.saveConfig(
            context = context,
            rawClientId = clientIdInput,
            drive = scopeDrive,
            youtube = scopeYoutube,
            docs = scopeDocs,
            sheets = scopeSheets
        )
        saveRes.onFailure { err ->
            feedbackOk = false
            feedback = err.message ?: "Client ID सही नहीं है।"
            return
        }.onSuccess { st ->
            clientIdSaved = st.clientIdSet
            maskedCid = st.maskedClientId
            if (clientIdInput.isNotBlank()) clientIdInput = ""
        }

        val scopeUrls = GoogleOAuthRules.buildScopeList(scopeDrive, scopeYoutube, scopeDocs, scopeSheets)
        if (scopeUrls.isEmpty()) {
            feedbackOk = false
            feedback = "कम से कम 1 सेवा (Drive / YouTube / Docs / Sheets) चुनें।"
            return
        }

        busy = true
        feedbackOk = true
        feedback = "Google अनुमति पॉप-अप खुल रहा है…"

        val req = AuthorizationRequest.builder()
            .setRequestedScopes(scopeUrls.map { Scope(it) })
            .build()

        Identity.getAuthorizationClient(context)
            .authorize(req)
            .addOnSuccessListener { authRes ->
                if (authRes.hasResolution()) {
                    val pendingIntent = authRes.pendingIntent
                    if (pendingIntent != null) {
                        runCatching {
                            authLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                        }.onFailure { err ->
                            busy = false
                            feedbackOk = false
                            feedback = "पॉप-अप नहीं खुला: ${err.message ?: "पुनः प्रयास करें"}"
                        }
                    } else {
                        busy = false
                        feedbackOk = false
                        feedback = "Google पॉप-अप उपलब्ध नहीं है।"
                    }
                } else {
                    busy = false
                    val token = authRes.accessToken.orEmpty()
                    if (token.isNotBlank()) {
                        val email = runCatching { authRes.toGoogleSignInAccount()?.email.orEmpty() }.getOrDefault("")
                        val st = GoogleOAuthConnectManager.saveAuthorizedToken(
                            context = context,
                            accessToken = token,
                            email = email,
                            drive = scopeDrive,
                            youtube = scopeYoutube,
                            docs = scopeDocs,
                            sheets = scopeSheets
                        )
                        connected = st.connected
                        connectedEmail = st.connectedEmail
                        feedbackOk = true
                        feedback = if (email.isNotBlank()) "कनेक्टेड: $email" else "पहले से स्वीकृत — टोकन अपडेट हुआ!"
                        onUpdated()
                    } else {
                        feedbackOk = false
                        feedback = "टोकन खाली मिला — कृपया पुनः कनेक्ट करें।"
                    }
                }
            }
            .addOnFailureListener { err ->
                busy = false
                feedbackOk = false
                feedback = if (err is ApiException) {
                    "Google Sign-In त्रुटि (${err.statusCode}) — Test Users / SHA-1 जाँचें।"
                } else {
                    err.message ?: "Google से कनेक्ट नहीं हो सका।"
                }
            }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        CinemaAnimatedDialogCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CinemaUiPalette.Capsule)
                        .background(palette.cyan.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    text = "Google Connect (Drive + YouTube)",
                    color = palette.text,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                CinemaPulseBadge(label = if (connected) "Connected" else if (clientIdSaved) "Ready" else "Off", active = connected)
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = palette.muted,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onDismiss() }
                )
            }

            if (connected && connectedEmail.isNotBlank()) {
                Text(
                    text = "सक्रिय खाता: $connectedEmail",
                    color = palette.green,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = "Android OAuth Client ID (…apps.googleusercontent.com)",
                color = palette.text,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            CinemaCapsuleInput(
                value = clientIdInput,
                onValueChange = { clientIdInput = it },
                placeholder = if (clientIdSaved) "सेव ID: $maskedCid (बदलने के लिए नया पेस्ट करें)" else "अपना Android OAuth Client ID पेस्ट करें...",
                leadingIcon = Icons.Default.Key,
                accent = palette.gold,
                visualTransformation = PasswordVisualTransformation()
            )

            Text(
                text = "कनेक्ट होने वाली सेवाएँ चुनें (स्कोप)",
                color = palette.text,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                GlowPillButton(text = "Drive", selected = scopeDrive, onClick = { scopeDrive = !scopeDrive }, height = 32.dp)
                GlowPillButton(text = "YouTube", selected = scopeYoutube, onClick = { scopeYoutube = !scopeYoutube }, height = 32.dp)
                GlowPillButton(text = "Docs", selected = scopeDocs, onClick = { scopeDocs = !scopeDocs }, height = 32.dp)
                GlowPillButton(text = "Sheets", selected = scopeSheets, onClick = { scopeSheets = !scopeSheets }, height = 32.dp)
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.cyan.copy(alpha = 0.09f),
                border = BorderStroke(1.dp, palette.cyan.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Colab जैसा वन-टैप पॉप-अप (पैकेज: ai.cinecod)। Custom Search API को OAuth की जगह अलग API Key चाहिए।",
                        color = palette.text,
                        fontSize = 10.sp,
                        lineHeight = 13.5.sp
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = palette.green, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "AES-256-GCM निजी · फ़ोन पर ही एन्क्रिप्टेड · कोई हार्डकोड खाता नहीं",
                    color = palette.muted,
                    fontSize = 10.sp
                )
            }

            if (feedback.isNotBlank()) {
                Text(
                    text = feedback,
                    color = if (feedbackOk) palette.green else palette.gold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }

            Spacer(Modifier.height(1.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CinemaCapsuleButton(
                    text = "डिस्कनेक्ट",
                    style = CapsuleStyle.GHOST,
                    onClick = {
                        GoogleOAuthConnectManager.disconnectAndClear(context, clearClientId = false)
                        connected = false
                        connectedEmail = ""
                        feedbackOk = true
                        feedback = "Google खाता डिस्कनेक्ट किया गया (Client ID सुरक्षित है)।"
                        onUpdated()
                    }
                )
                CinemaCapsuleButton(
                    text = "ID सेव",
                    style = CapsuleStyle.CYAN,
                    onClick = {
                        val res = GoogleOAuthConnectManager.saveConfig(
                            context = context,
                            rawClientId = clientIdInput,
                            drive = scopeDrive,
                            youtube = scopeYoutube,
                            docs = scopeDocs,
                            sheets = scopeSheets
                        )
                        res.onSuccess { st ->
                            clientIdSaved = st.clientIdSet
                            maskedCid = st.maskedClientId
                            clientIdInput = ""
                            feedbackOk = true
                            feedback = if (st.clientIdSet) "Client ID व स्कोप सुरक्षित सेव हुए!" else "स्कोप अपडेट हुए (Client ID बाकी है)।"
                            onUpdated()
                        }.onFailure { err ->
                            feedbackOk = false
                            feedback = err.message ?: "सेव नहीं हो सका।"
                        }
                    }
                )
                CinemaCapsuleButton(
                    text = if (busy) "खुल रहा…" else "कनेक्ट करें",
                    style = CapsuleStyle.GOLD,
                    icon = Icons.Default.Check,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    onClick = { startOneTapConnect() }
                )
            }
        }
    }
}
