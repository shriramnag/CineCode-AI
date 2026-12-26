package ai.antigem.myraa

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
                PROVIDER_GOOGLE_FLOW -> "Google Flow"
                PROVIDER_KAGGLE_T4X2 -> if (kaggleNotebookUrl.isNotBlank()) "Kaggle T4x2" else "Kaggle Auto"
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
            return Result.failure(IllegalArgumentException("केवल https://www.kaggle.com लिंक स्वीकार किए जाते हैं (या खाली छोड़ें)।"))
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

private val KbBg = Color(0xFF0B0E16)
private val KbCard = Color(0xFF141926)
private val KbBorder = Color(0xFF263044)
private val KbGold = Color(0xFFF5A623)
private val KbAmber = Color(0xFFD97706)
private val KbCyan = Color(0xFF38BDF8)
private val KbGreen = Color(0xFF34D399)
private val KbRed = Color(0xFFF87171)
private val KbText = Color(0xFFF4F6FB)
private val KbMuted = Color(0xFF9AA4B8)
private val KbDarkInk = Color(0xFF0B0E16)

@Composable
fun KaggleVideoBridgeDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val initial = remember { KaggleVideoBridgeManager.load(context) }
    var selectedProvider by remember { mutableStateOf(initial.provider) }
    var notebookUrl by remember { mutableStateOf(initial.kaggleNotebookUrl) }
    var feedback by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(KbBg)
                .border(1.dp, KbBorder, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SmartDisplay, null, tint = KbGold, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Video Generator Bridge",
                    color = KbText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "बंद करें", tint = KbMuted, modifier = Modifier.size(18.dp))
                }
            }

            // Provider Selector: [1] Only Google Flow / [2] Only Kaggle / [3] Both (Ask in chat)
            Text("वीडियो जनरेटर मोड चुनें", color = KbMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    Triple(
                        KaggleVideoBridgeManager.PROVIDER_GOOGLE_FLOW,
                        "[1] केवल Google Flow",
                        "हमेशा आपके Google अकाउंट से वीडियो जनरेट होगा"
                    ),
                    Triple(
                        KaggleVideoBridgeManager.PROVIDER_KAGGLE_T4X2,
                        "[2] केवल Kaggle Dual T4 GPU",
                        "हमेशा LTX-2.5 → MiniMax H3 (ऑटो GPU शटडाउन सहित)"
                    ),
                    Triple(
                        KaggleVideoBridgeManager.PROVIDER_BOTH,
                        "[3] दोनों (Google Flow + Kaggle)",
                        "दोनों चालू रहेंगे — एजेंट चैट में पूछेगा: [1] Flow | [2] Kaggle"
                    )
                ).forEach { (id, title, sub) ->
                    val active = selectedProvider == id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) KbGold else KbCard)
                            .border(1.dp, if (active) KbGold else KbBorder, RoundedCornerShape(12.dp))
                            .clickable { selectedProvider = id }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(title, color = if (active) KbDarkInk else KbText, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        Text(sub, color = if (active) KbDarkInk.copy(alpha = 0.8f) else KbMuted, fontSize = 10.sp)
                    }
                }
            }

            // Optional per-user KAGGLE_NOTEBOOK_URL (empty by default)
            Text("KAGGLE_NOTEBOOK_URL (वैकल्पिक — अपना खाता)", color = KbText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = notebookUrl,
                onValueChange = { notebookUrl = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                placeholder = { Text("खाली छोड़ें → https://www.kaggle.com/code खुलेगा", color = KbMuted, fontSize = 11.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = KbCard,
                    unfocusedContainerColor = KbCard,
                    focusedBorderColor = KbCyan,
                    unfocusedBorderColor = KbBorder,
                    focusedTextColor = KbText,
                    unfocusedTextColor = KbText,
                    cursorColor = KbCyan
                )
            )

            // Privacy & Auto-Shutdown note
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(KbCard)
                    .border(1.dp, KbBorder, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Lock, null, tint = KbGreen, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "कोई निजी प्रोफ़ाइल हार्डकोड नहीं है। हर यूज़र अपने Kaggle खाते (30h मुफ़्त T4 x2) से लॉगिन करेगा (AES-256-GCM एन्क्रिप्टेड)।",
                    color = KbMuted,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(KbCard)
                    .border(1.dp, KbGold.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.WarningAmber, null, tint = KbGold, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "अनिवार्य नियम: वीडियो डाउनलोड होते ही Stop Session / Cancel Run दबाकर 'Draft Session off' की पुष्टि करें।",
                    color = KbMuted,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                )
            }

            if (feedback.isNotBlank()) {
                Text(feedback, color = if (isError) KbRed else KbGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            }

            Spacer(Modifier.height(2.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(KbCard)
                        .border(1.dp, KbBorder, RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("बंद करें", color = KbMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.horizontalGradient(listOf(KbGold, KbAmber)))
                        .clickable {
                            KaggleVideoBridgeManager.save(context, selectedProvider, notebookUrl)
                                .onSuccess { cfg ->
                                    feedback = "सुरक्षित सेव: ${cfg.badgeLabel}"
                                    isError = false
                                    onSaved()
                                }
                                .onFailure { err ->
                                    feedback = err.message ?: "गलत लिंक फ़ॉर्मैट।"
                                    isError = true
                                }
                        }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Check, null, tint = KbDarkInk, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("सेटिंग सेव करें", color = KbDarkInk, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
