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
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
 * Local-only Android Keystore (AES-256-GCM) encrypted storage for Free Assets API keys:
 *   - PIXABAY_API_KEY (stock videos, paper-cut images, overlays)
 *   - FREESOUND_API_KEY (strictly CC0 `.mp3` SFX & BGM)
 *
 * Also syncs a local `0600` `.env` file into `$HOME/.config/cinecode/free_assets.env` (and into
 * `cinecode_free_assets/.env` when the local repo exists) so `asset_fetcher.py` picks up the keys
 * automatically without ever committing them to GitHub or printing them in logs.
 */
object FreeAssetsApiKeysManager {
    private const val PREFS_NAME = "cinecode_free_assets_secure"
    private const val KEY_ALIAS = "cinecode_free_assets_aes_v1"
    private const val PREF_PIXABAY = "enc_pixabay_key"
    private const val PREF_FREESOUND = "enc_freesound_key"

    data class KeyStatus(
        val pixabaySet: Boolean,
        val freesoundSet: Boolean
    ) {
        val countSet: Int get() = (if (pixabaySet) 1 else 0) + (if (freesoundSet) 1 else 0)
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

    private fun encryptSafe(plain: String): String = try {
        encrypt(plain)
    } catch (_: Exception) {
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(KEY_ALIAS)) store.deleteEntry(KEY_ALIAS)
        }
        encrypt(plain)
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

    fun readPixabayKey(context: Context): String =
        decrypt(prefs(context).getString(PREF_PIXABAY, "").orEmpty())

    fun readFreesoundKey(context: Context): String =
        decrypt(prefs(context).getString(PREF_FREESOUND, "").orEmpty())

    fun status(context: Context): KeyStatus = KeyStatus(
        pixabaySet = readPixabayKey(context).isNotBlank(),
        freesoundSet = readFreesoundKey(context).isNotBlank()
    )

    fun saveKeys(context: Context, pixabayKey: String, freesoundKey: String) {
        val pClean = pixabayKey.trim()
        val fClean = freesoundKey.trim()
        val ed = prefs(context).edit()
        if (pClean.isNotEmpty()) ed.putString(PREF_PIXABAY, encryptSafe(pClean))
        if (fClean.isNotEmpty()) ed.putString(PREF_FREESOUND, encryptSafe(fClean))
        ed.apply()
        syncEnvFiles(context, readPixabayKey(context), readFreesoundKey(context))
    }

    fun clearKeys(context: Context) {
        prefs(context).edit()
            .remove(PREF_PIXABAY)
            .remove(PREF_FREESOUND)
            .apply()
        syncEnvFiles(context, "", "")
    }

    private fun syncEnvFiles(context: Context, pixabay: String, freesound: String) {
        val content = buildString {
            appendLine("# Local-only CineCode-AI Free Assets API keys (never commit to git)")
            appendLine("PIXABAY_API_KEY=$pixabay")
            appendLine("FREESOUND_API_KEY=$freesound")
        }
        runCatching {
            val home = LocalEnvironmentManager.getHomeDir(context)
            val cfgEnv = File(home, ".config/cinecode/free_assets.env")
            cfgEnv.parentFile?.mkdirs()
            writePrivateFile(cfgEnv, content)

            val repoModDir = File(home, ".gemini/antigravity-cli/scratch/CineCode-AI/cinecode_free_assets")
            if (repoModDir.isDirectory) {
                writePrivateFile(File(repoModDir, ".env"), content)
            }
        }
    }

    private fun writePrivateFile(file: File, content: String) {
        val tmp = File(file.parentFile, "${file.name}.part")
        tmp.writeText(content, Charsets.UTF_8)
        runCatching {
            tmp.setReadable(false, false)
            tmp.setWritable(false, false)
            tmp.setReadable(true, true)
            tmp.setWritable(true, true)
        }
        tmp.renameTo(file)
    }
}

private val KeysBg get() = CinemaUiPalette.Bg
private val KeysCard get() = CinemaUiPalette.Card
private val KeysBorder get() = CinemaUiPalette.Border
private val KeysGold get() = CinemaUiPalette.Gold
private val KeysAmber get() = CinemaUiPalette.Amber
private val KeysCyan get() = CinemaUiPalette.Cyan
private val KeysGreen get() = CinemaUiPalette.Green
private val KeysText get() = CinemaUiPalette.Text
private val KeysMuted get() = CinemaUiPalette.Muted
private val KeysDarkInk get() = CinemaUiPalette.DarkInk

@Composable
fun FreeAssetsApiKeysDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val initialStatus = remember { FreeAssetsApiKeysManager.status(context) }
    var pixabayInput by remember { mutableStateOf("") }
    var freesoundInput by remember { mutableStateOf("") }
    var pixabaySaved by remember { mutableStateOf(initialStatus.pixabaySet) }
    var freesoundSaved by remember { mutableStateOf(initialStatus.freesoundSet) }
    var feedback by remember { mutableStateOf("") }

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
                        .background(KeysGold.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = KeysGold, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    text = "Free Assets API Keys",
                    color = KeysText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                CinemaPulseBadge(
                    label = "${(if (pixabaySaved) 1 else 0) + (if (freesoundSaved) 1 else 0)}/2",
                    active = pixabaySaved || freesoundSaved
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = KeysMuted,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onDismiss() }
                )
            }

            // Pixabay Key
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Pixabay API Key", color = KeysText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                CinemaPulseBadge(label = if (pixabaySaved) "Saved" else "Not set", active = pixabaySaved)
            }
            CinemaCapsuleInput(
                value = pixabayInput,
                onValueChange = { pixabayInput = it },
                placeholder = if (pixabaySaved) "Leave blank to keep saved key" else "Paste free Pixabay key...",
                leadingIcon = Icons.Default.Key,
                accent = KeysGold,
                visualTransformation = PasswordVisualTransformation()
            )

            // Freesound Key
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Freesound API Key (CC0)", color = KeysText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                CinemaPulseBadge(label = if (freesoundSaved) "Saved" else "Not set", active = freesoundSaved)
            }
            CinemaCapsuleInput(
                value = freesoundInput,
                onValueChange = { freesoundInput = it },
                placeholder = if (freesoundSaved) "Leave blank to keep saved key" else "Paste free Freesound key...",
                leadingIcon = Icons.Default.Key,
                accent = KeysCyan,
                visualTransformation = PasswordVisualTransformation()
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = KeysGreen, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "AES-256-GCM निजी · फ़ोन पर ही एन्क्रिप्टेड · GitHub पर कभी नहीं",
                    color = KeysMuted,
                    fontSize = 10.sp
                )
            }

            if (feedback.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = KeysGreen, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(feedback, color = KeysGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(Modifier.height(1.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CinemaCapsuleButton(
                    text = "Clear",
                    style = CapsuleStyle.GHOST,
                    onClick = {
                        FreeAssetsApiKeysManager.clearKeys(context)
                        pixabayInput = ""
                        freesoundInput = ""
                        pixabaySaved = false
                        freesoundSaved = false
                        feedback = "Keys cleared."
                        onSaved()
                    }
                )
                CinemaCapsuleButton(
                    text = "Save Keys Securely",
                    style = CapsuleStyle.GOLD,
                    icon = Icons.Default.Check,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        FreeAssetsApiKeysManager.saveKeys(context, pixabayInput, freesoundInput)
                        val st = FreeAssetsApiKeysManager.status(context)
                        pixabaySaved = st.pixabaySet
                        freesoundSaved = st.freesoundSet
                        pixabayInput = ""
                        freesoundInput = ""
                        feedback = "Encrypted & synced (${st.countSet}/2 active)."
                        onSaved()
                    }
                )
            }
        }
    }
}
