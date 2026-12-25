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

private val KeysBg = Color(0xFF0B0E16)
private val KeysCard = Color(0xFF141926)
private val KeysBorder = Color(0xFF263044)
private val KeysGold = Color(0xFFF5A623)
private val KeysAmber = Color(0xFFD97706)
private val KeysCyan = Color(0xFF38BDF8)
private val KeysGreen = Color(0xFF34D399)
private val KeysText = Color(0xFFF4F6FB)
private val KeysMuted = Color(0xFF9AA4B8)
private val KeysDarkInk = Color(0xFF0B0E16)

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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(KeysBg)
                .border(1.dp, KeysBorder, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = KeysGold,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Free Assets API Keys",
                    color = KeysText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = KeysMuted,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onDismiss() }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(KeysCard)
                    .border(1.dp, KeysBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = KeysCyan, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Stored encrypted on this phone only (never uploaded to GitHub). Auto-syncs to asset_fetcher.py.",
                    color = KeysMuted,
                    fontSize = 11.sp
                )
            }

            // Pixabay Key
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Pixabay API Key", color = KeysText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    text = if (pixabaySaved) "Saved" else "Not set",
                    color = if (pixabaySaved) KeysGreen else KeysMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            OutlinedTextField(
                value = pixabayInput,
                onValueChange = { pixabayInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(12.dp),
                placeholder = {
                    Text(
                        text = if (pixabaySaved) "Leave blank to keep saved key" else "Paste free Pixabay key...",
                        color = KeysMuted,
                        fontSize = 12.sp
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = KeysCard,
                    unfocusedContainerColor = KeysCard,
                    focusedBorderColor = KeysGold,
                    unfocusedBorderColor = KeysBorder,
                    focusedTextColor = KeysText,
                    unfocusedTextColor = KeysText,
                    cursorColor = KeysGold
                )
            )

            // Freesound Key
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Freesound API Key (CC0)", color = KeysText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    text = if (freesoundSaved) "Saved" else "Not set",
                    color = if (freesoundSaved) KeysGreen else KeysMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            OutlinedTextField(
                value = freesoundInput,
                onValueChange = { freesoundInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(12.dp),
                placeholder = {
                    Text(
                        text = if (freesoundSaved) "Leave blank to keep saved key" else "Paste free Freesound key...",
                        color = KeysMuted,
                        fontSize = 12.sp
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = KeysCard,
                    unfocusedContainerColor = KeysCard,
                    focusedBorderColor = KeysGold,
                    unfocusedBorderColor = KeysBorder,
                    focusedTextColor = KeysText,
                    unfocusedTextColor = KeysText,
                    cursorColor = KeysGold
                )
            )

            if (feedback.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = KeysGreen, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(feedback, color = KeysGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(KeysCard)
                        .border(1.dp, KeysBorder, RoundedCornerShape(12.dp))
                        .clickable {
                            FreeAssetsApiKeysManager.clearKeys(context)
                            pixabayInput = ""
                            freesoundInput = ""
                            pixabaySaved = false
                            freesoundSaved = false
                            feedback = "Keys cleared."
                            onSaved()
                        }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Clear", color = KeysMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.horizontalGradient(listOf(KeysGold, KeysAmber)))
                        .clickable {
                            FreeAssetsApiKeysManager.saveKeys(context, pixabayInput, freesoundInput)
                            val st = FreeAssetsApiKeysManager.status(context)
                            pixabaySaved = st.pixabaySet
                            freesoundSaved = st.freesoundSet
                            pixabayInput = ""
                            freesoundInput = ""
                            feedback = "Encrypted & synced (${st.countSet}/2 active)."
                            onSaved()
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Save Keys Securely", color = KeysDarkInk, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
