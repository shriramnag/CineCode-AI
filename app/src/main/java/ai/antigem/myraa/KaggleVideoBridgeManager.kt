package ai.antigem.myraa

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.local.LocalEnvironmentManager
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Multi-User Video Generator Provider Selector & Kaggle Dual T4 GPU Bridge config.
 *
 * ZERO personal Kaggle profile URLs are hardcoded here so every user connects their own Kaggle
 * account and uses their own 30h free GPU quota. Defaults to `https://www.kaggle.com/code`.
 * Stored locally via Android Keystore (`AES-256-GCM`) and synced to `0600`
 * `$HOME/.config/cinecode/kaggle_bridge.env`.
 */
object KaggleVideoBridgeManager {
    private const val PREFS_NAME = "cinecode_kaggle_bridge_secure"
    private const val KEY_ALIAS = "cinecode_kaggle_bridge_aes_v1"
    private const val PREF_PROVIDER = "video_provider"
    private const val PREF_URL = "enc_kaggle_notebook_url"

    const val PROVIDER_GOOGLE_FLOW = "google_flow"
    const val PROVIDER_KAGGLE_T4X2 = "kaggle_t4x2"
    const val PROVIDER_BOTH = "both"
    const val DEFAULT_KAGGLE_URL = "https://www.kaggle.com/code"
    const val RUNTIME_CHAT_PROMPT_HI =
        "आप यह वीडियो किसमें जनरेट करना चाहते हैं? [1] Google Flow  |  [2] Kaggle Dual T4 GPU"

    data class Config(
        val provider: String = PROVIDER_BOTH,
        val kaggleNotebookUrl: String = ""
    ) {
        val effectiveKaggleUrl: String get() = kaggleNotebookUrl.trim().ifBlank { DEFAULT_KAGGLE_URL }
        val shouldAskInChat: Boolean get() = provider == PROVIDER_BOTH
        val badgeLabel: String
            get() = when (provider) {
                PROVIDER_GOOGLE_FLOW -> "Flow"
                PROVIDER_KAGGLE_T4X2 -> if (kaggleNotebookUrl.isNotBlank()) "Kaggle T4" else "Kaggle Auto"
                else -> "Flow + Kaggle"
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

    private fun encryptSafe(plain: String): String {
        if (plain.isBlank()) return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val enc = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            val iv = cipher.iv
            val joined = ByteArray(iv.size + 1 + enc.size)
            joined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, joined, 1, iv.size)
            System.arraycopy(enc, 0, joined, iv.size + 1, enc.size)
            Base64.encodeToString(joined, Base64.NO_WRAP)
        }.getOrDefault("")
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

    fun isValidKaggleUrlOrBlank(url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return true
        val low = clean.lowercase()
        return low.startsWith("https://www.kaggle.com") || low.startsWith("https://kaggle.com")
    }

    fun load(context: Context): Config {
        val p = prefs(context)
        val provider = p.getString(PREF_PROVIDER, PROVIDER_BOTH).orEmpty()
            .takeIf { it == PROVIDER_GOOGLE_FLOW || it == PROVIDER_KAGGLE_T4X2 || it == PROVIDER_BOTH } ?: PROVIDER_BOTH
        val url = decrypt(p.getString(PREF_URL, "").orEmpty())
        return Config(provider = provider, kaggleNotebookUrl = url)
    }

    fun save(context: Context, provider: String, rawUrl: String): Result<Config> {
        val cleanUrl = rawUrl.trim()
        if (!isValidKaggleUrlOrBlank(cleanUrl)) {
            return Result.failure(IllegalArgumentException("केवल https://www.kaggle.com लिंक स्वीकार किए जाते हैं।"))
        }
        val safeProvider = when (provider) {
            PROVIDER_GOOGLE_FLOW -> PROVIDER_GOOGLE_FLOW
            PROVIDER_KAGGLE_T4X2 -> PROVIDER_KAGGLE_T4X2
            else -> PROVIDER_BOTH
        }
        prefs(context).edit()
            .putString(PREF_PROVIDER, safeProvider)
            .putString(PREF_URL, encryptSafe(cleanUrl))
            .apply()
        val cfg = Config(provider = safeProvider, kaggleNotebookUrl = cleanUrl)
        syncEnv(context, cfg)
        return Result.success(cfg)
    }

    fun savedNotebookCount(context: Context): Int {
        val nbDir = File(LocalEnvironmentManager.getHomeDir(context), ".config/cinecode/kaggle_notebooks")
        return nbDir.listFiles()?.count { it.isFile && it.extension.equals("ipynb", ignoreCase = true) } ?: 0
    }

    private fun syncEnv(context: Context, cfg: Config) {
        val content = buildString {
            appendLine("# Local-only CineCode-AI Video Generator Bridge config (never commit to git)")
            appendLine("VIDEO_PROVIDER=${cfg.provider}")
            appendLine("KAGGLE_NOTEBOOK_URL=${cfg.kaggleNotebookUrl}")
            appendLine("KAGGLE_DEFAULT_ENTRY_URL=$DEFAULT_KAGGLE_URL")
        }
        runCatching {
            val home = LocalEnvironmentManager.getHomeDir(context)
            val envFile = File(home, ".config/cinecode/kaggle_bridge.env")
            envFile.parentFile?.mkdirs()
            val tmp = File(envFile.parentFile, "kaggle_bridge.env.part")
            tmp.writeText(content, Charsets.UTF_8)
            runCatching {
                tmp.setReadable(false, false)
                tmp.setWritable(false, false)
                tmp.setReadable(true, true)
                tmp.setWritable(true, true)
            }
            tmp.renameTo(envFile)
        }
    }

    fun badge(context: Context): String = load(context).badgeLabel
}

private val KbBg = Color(0xFF0E121B)
private val KbPillBg = Color(0xFF171D2B)
private val KbBorder = Color(0xFF2B354B)
private val KbGold = Color(0xFFF5A623)
private val KbAmber = Color(0xFFD97706)
private val KbGoldRim = Color(0xFFFCD34D)
private val KbCyan = Color(0xFF38BDF8)
private val KbGreen = Color(0xFF34D399)
private val KbRed = Color(0xFFF87171)
private val KbText = Color(0xFFF4F6FB)
private val KbMuted = Color(0xFF94A0B8)
private val KbDarkInk = Color(0xFF0B0E16)
private val CapsuleShape = RoundedCornerShape(50)

/**
 * Compact, modern CapCut / Material 3 capsule-pill Video Generator Bridge dialog.
 * Includes a single-row `[Flow] [Kaggle T4] [दोनों]` selector, slim pill URL field,
 * and direct `SKILL.md / .ipynb / .zip` upload button.
 */
@Composable
fun KaggleVideoBridgeDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val initial = remember { KaggleVideoBridgeManager.load(context) }
    var selectedProvider by remember { mutableStateOf(initial.provider) }
    var notebookUrl by remember { mutableStateOf(initial.kaggleNotebookUrl) }
    var localSkillCount by remember { mutableStateOf(LocalSkillImporter.listLocalSkills(context).size) }
    var notebookCount by remember { mutableStateOf(KaggleVideoBridgeManager.savedNotebookCount(context)) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var feedback by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    val skillOrNotebookPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            pendingImportUri = uri
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(KbBg)
                .border(1.dp, KbBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Compact Header
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CapsuleShape)
                        .background(KbGold.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.SmartDisplay, null, tint = KbGold, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Video Generator Bridge", color = KbText, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "$localSkillCount स्किल्स · $notebookCount नोटबुक लोकल सुरक्षित",
                        color = KbMuted,
                        fontSize = 10.5.sp,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "बंद करें", tint = KbMuted, modifier = Modifier.size(18.dp))
                }
            }

            // 1. Single-row rounded pill selector: [Flow] · [Kaggle T4] · [दोनों]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CapsuleShape)
                    .background(KbPillBg)
                    .border(1.dp, KbBorder, CapsuleShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    KaggleVideoBridgeManager.PROVIDER_GOOGLE_FLOW to "Flow",
                    KaggleVideoBridgeManager.PROVIDER_KAGGLE_T4X2 to "Kaggle T4",
                    KaggleVideoBridgeManager.PROVIDER_BOTH to "दोनों"
                ).forEach { (id, label) ->
                    val active = selectedProvider == id
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(CapsuleShape)
                            .then(
                                if (active) {
                                    Modifier
                                        .background(Brush.horizontalGradient(listOf(KbGold, KbAmber)))
                                        .border(1.dp, KbGoldRim, CapsuleShape)
                                } else {
                                    Modifier
                                        .background(Color.Transparent)
                                        .border(1.dp, KbBorder.copy(alpha = 0.65f), CapsuleShape)
                                }
                            )
                            .clickable { selectedProvider = id },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) KbDarkInk else KbMuted,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            // Short contextual hint for active mode
            Text(
                text = when (selectedProvider) {
                    KaggleVideoBridgeManager.PROVIDER_GOOGLE_FLOW -> "सीधा Google Flow (आपका अपना Google अकाउंट) चालू रहेगा।"
                    KaggleVideoBridgeManager.PROVIDER_KAGGLE_T4X2 -> "LTX-2.5 → MiniMax H3 · काम के बाद 'Draft Session off' अनिवार्य।"
                    else -> "दोनों चालू — वीडियो बनाने से पहले एजेंट चैट में पूछेगा: [1] Flow | [2] Kaggle"
                },
                color = KbMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // 2. Slim single-line pill KAGGLE_NOTEBOOK_URL input
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(CapsuleShape)
                    .background(KbPillBg)
                    .border(1.dp, KbBorder, CapsuleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Link, null, tint = KbCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (notebookUrl.isEmpty()) {
                        Text(
                            text = "KAGGLE_NOTEBOOK_URL (खाली → kaggle.com/code)",
                            color = KbMuted.copy(alpha = 0.8f),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = notebookUrl,
                        onValueChange = { notebookUrl = it },
                        singleLine = true,
                        textStyle = TextStyle(color = KbText, fontSize = 12.sp),
                        cursorBrush = SolidColor(KbCyan),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 3. Missing Skill / Notebook Upload Pill Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(CapsuleShape)
                    .background(KbCyan.copy(alpha = 0.11f))
                    .border(1.dp, KbCyan.copy(alpha = 0.55f), CapsuleShape)
                    .clickable { skillOrNotebookPicker.launch(arrayOf("*/*")) }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Outlined.AttachFile, null, tint = KbCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "स्किल / नोटबुक अपलोड करें (SKILL.md / .ipynb / .zip)",
                    color = KbCyan,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Compact privacy pill line
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Outlined.Lock, null, tint = KbGreen, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "AES-256-GCM निजी · कोई निजी प्रोफ़ाइल हार्डकोड नहीं",
                    color = KbMuted,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }

            if (feedback.isNotBlank()) {
                Text(
                    text = feedback,
                    color = if (isError) KbRed else KbGreen,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }

            // Compact Bottom Capsule Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(CapsuleShape)
                        .background(KbPillBg)
                        .border(1.dp, KbBorder, CapsuleShape)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("बंद करें", color = KbMuted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(CapsuleShape)
                        .background(Brush.horizontalGradient(listOf(KbGold, KbAmber)))
                        .border(1.dp, KbGoldRim.copy(alpha = 0.7f), CapsuleShape)
                        .clickable {
                            KaggleVideoBridgeManager.save(context, selectedProvider, notebookUrl)
                                .onSuccess { cfg ->
                                    feedback = "सेव हो गया: ${cfg.badgeLabel}"
                                    isError = false
                                    onSaved()
                                }
                                .onFailure { err ->
                                    feedback = err.message ?: "गलत लिंक फ़ॉर्मैट।"
                                    isError = true
                                }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Check, null, tint = KbDarkInk, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("सेव करें", color = KbDarkInk, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    pendingImportUri?.let { uri ->
        LocalSkillImportDialog(
            initialUri = uri,
            onDismiss = { pendingImportUri = null },
            onImported = { sk ->
                pendingImportUri = null
                localSkillCount = LocalSkillImporter.listLocalSkills(context).size
                notebookCount = KaggleVideoBridgeManager.savedNotebookCount(context)
                feedback = "अपलोड व सेव हो गया: ${sk.name}"
                isError = false
            }
        )
    }
}
