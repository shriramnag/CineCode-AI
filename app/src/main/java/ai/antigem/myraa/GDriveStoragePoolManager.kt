package ai.antigem.myraa

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lock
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.local.LocalEnvironmentManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Multi-Account Google Drive Storage Pool Manager for CineCode-AI.
 *
 * Presets: `1_account_lite` (~12 GB), `3_account_balanced` (~36 GB), `5_account_pro` (~60 GB),
 * plus unlimited custom extra slots (`6+`).
 *
 * Zero hardcoded personal emails, folder IDs, or OAuth secrets. Stored locally inside Android
 * Keystore (`AES-256-GCM`) and synced to `$HOME/.config/cinecode/drive_pool.json` (`0600`) so
 * `drive_pool_manager.py`, `gdrive_asset_streamer.py`, and `plugin_streamer.py` share it.
 */
object GDriveStoragePoolManager {
    private const val PREFS_NAME = "cinecode_gdrive_pool_secure"
    private const val KEY_ALIAS = "cinecode_gdrive_pool_aes_v1"
    private const val PREF_CONFIG = "enc_pool_json"

    const val DEFAULT_SAFE_QUOTA_GB = 12.0
    const val AUTO_SWITCH_THRESHOLD_PERCENT = 90
    const val DEFAULT_TEMP_CACHE_LIMIT_MB = 512

    data class SlotConfig(
        val slotId: String,
        val role: String,
        val title: String,
        val rootFolder: String,
        val subfolders: List<String>,
        val accountLabel: String = "",
        val folderId: String = "",
        val safeQuotaGb: Double = DEFAULT_SAFE_QUOTA_GB,
        val usedGb: Double = 0.0
    ) {
        val isLinked: Boolean get() = folderId.isNotBlank()
        val usagePercent: Int get() = ((usedGb / safeQuotaGb.coerceAtLeast(0.1)) * 100.0).toInt().coerceIn(0, 100)
    }

    data class PresetSpec(
        val key: String,
        val shortLabel: String,
        val label: String,
        val bestFor: String,
        val slots: List<SlotConfig>
    )

    data class PoolState(
        val activePreset: String,
        val slots: List<SlotConfig>,
        val safeQuotaGb: Double = DEFAULT_SAFE_QUOTA_GB,
        val thresholdPercent: Int = AUTO_SWITCH_THRESHOLD_PERCENT,
        val tempCacheLimitMb: Int = DEFAULT_TEMP_CACHE_LIMIT_MB
    ) {
        val linkedCount: Int get() = slots.count { it.isLinked }
        val totalCount: Int get() = slots.size
        val summaryBadge: String
            get() = if (linkedCount > 0) "$linkedCount/$totalCount Linked" else "Not set"
    }

    val PRESETS: List<PresetSpec> = listOf(
        PresetSpec(
            key = "1_account_lite",
            shortLabel = "1 खाता",
            label = "लाइट (1 खाता ~12 GB)",
            bestFor = "4GB RAM मोबाइल यूज़र्स",
            slots = listOf(
                SlotConfig(
                    slotId = "slot_1",
                    role = "all_in_one_lite",
                    title = "एसेट्स + सिस्टम + हल्के मॉडल",
                    rootFolder = "CineCode_Lite_Pool",
                    subfolders = listOf(
                        "sfx/transitions", "sfx/horror", "sfx/mythology_history", "sfx/cartoon_2d",
                        "bgm/mythology_devotional", "bgm/history_documentary", "bgm/horror_suspense",
                        "visual_effects/paper_cut_overlays",
                        "CineCode_Plugins", "CineCode_Skills_Backup", "CineCode_Exports", "llm_gguf"
                    )
                )
            )
        ),
        PresetSpec(
            key = "3_account_balanced",
            shortLabel = "3 खाते",
            label = "बैलेंस्ड (3 खाते ~36 GB)",
            bestFor = "मोबाइल + पीसी दोनों",
            slots = listOf(
                SlotConfig(
                    slotId = "slot_1",
                    role = "assets_and_system",
                    title = "एसेट्स + प्लगइन्स + बैकअप",
                    rootFolder = "CineCode_Assets_System",
                    subfolders = listOf(
                        "sfx/transitions", "sfx/horror", "sfx/mythology_history",
                        "bgm/mythology_devotional", "bgm/horror_suspense",
                        "visual_effects/paper_cut_overlays",
                        "CineCode_Plugins", "CineCode_Skills_Backup", "CineCode_Exports"
                    )
                ),
                SlotConfig(
                    slotId = "slot_2",
                    role = "light_models",
                    title = "ऑफ़लाइन LLM + वॉइस + लिप-सिंक",
                    rootFolder = "CineCode_Models_Light",
                    subfolders = listOf("llm_gguf", "tts_voice", "lipsync", "whisper_stt")
                ),
                SlotConfig(
                    slotId = "slot_3",
                    role = "image_models",
                    title = "इमेज मॉडल (SD 1.5 / SDXL)",
                    rootFolder = "CineCode_Models_Image",
                    subfolders = listOf("sd15", "sdxl", "loras", "controlnet")
                )
            )
        ),
        PresetSpec(
            key = "5_account_pro",
            shortLabel = "5 खाते",
            label = "प्रो फुल स्टूडियो (5 खाते ~60 GB)",
            bestFor = "फुल क्रिएटर स्टूडियो",
            slots = listOf(
                SlotConfig(
                    slotId = "slot_1",
                    role = "assets",
                    title = "एसेट्स व ऑडियो",
                    rootFolder = "CineCode_Assets",
                    subfolders = listOf(
                        "sfx/transitions", "sfx/horror", "sfx/mythology_history", "sfx/cartoon_2d", "sfx/text_animation",
                        "bgm/mythology_devotional", "bgm/history_documentary", "bgm/horror_suspense", "bgm/storytelling_calm",
                        "visual_effects/paper_cut_overlays", "visual_effects/light_leaks_transitions",
                        "fonts", "templates"
                    )
                ),
                SlotConfig(
                    slotId = "slot_2",
                    role = "system",
                    title = "प्लगइन्स व बैकअप",
                    rootFolder = "CineCode_System",
                    subfolders = listOf("CineCode_Plugins", "CineCode_Skills_Backup", "CineCode_Manifests", "CineCode_Exports")
                ),
                SlotConfig(
                    slotId = "slot_3",
                    role = "light_models",
                    title = "हल्के मॉडल (वॉइस, लिप-सिंक, LLM)",
                    rootFolder = "CineCode_Models_Light",
                    subfolders = listOf("llm_gguf", "tts_voice", "lipsync", "whisper_stt")
                ),
                SlotConfig(
                    slotId = "slot_4",
                    role = "image_models",
                    title = "इमेज मॉडल",
                    rootFolder = "CineCode_Models_Image",
                    subfolders = listOf("sd15", "sdxl", "flux_gguf", "loras", "controlnet")
                ),
                SlotConfig(
                    slotId = "slot_5",
                    role = "video_models",
                    title = "वीडियो मॉडल",
                    rootFolder = "CineCode_Models_Video",
                    subfolders = listOf("ltx_video", "wan2_1", "animatediff", "upscalers")
                )
            )
        )
    )

    private val folderUrlRegexes = listOf(
        Regex("/drive(?:/u/\\d+)?/folders/([A-Za-z0-9_-]{10,120})"),
        Regex("/file/d/([A-Za-z0-9_-]{10,120})"),
        Regex("[?&]id=([A-Za-z0-9_-]{10,120})")
    )
    private val plainIdRegex = Regex("^[A-Za-z0-9_-]{10,120}$")

    fun extractFolderId(input: String): String {
        val raw = input.trim()
        if (raw.isEmpty()) return ""
        for (rx in folderUrlRegexes) {
            val match = rx.find(raw)
            if (match != null) return match.groupValues[1]
        }
        return if (plainIdRegex.matches(raw)) raw else raw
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

    fun presetSlots(key: String): List<SlotConfig> =
        (PRESETS.firstOrNull { it.key == key } ?: PRESETS.first()).slots

    private fun toJson(state: PoolState): JSONObject {
        val arr = JSONArray()
        for (s in state.slots) {
            val subs = JSONArray()
            s.subfolders.forEach { subs.put(it) }
            arr.put(
                JSONObject()
                    .put("slot_id", s.slotId)
                    .put("role", s.role)
                    .put("title", s.title)
                    .put("root_folder", s.rootFolder)
                    .put("subfolders", subs)
                    .put("account_label", s.accountLabel)
                    .put("folder_id", extractFolderId(s.folderId))
                    .put("safe_quota_gb", s.safeQuotaGb)
                    .put("used_gb", s.usedGb)
            )
        }
        return JSONObject()
            .put("schema_version", "1.0.0")
            .put("active_preset", state.activePreset)
            .put("default_safe_quota_gb", state.safeQuotaGb)
            .put("auto_switch_threshold_percent", state.thresholdPercent)
            .put("default_temp_cache_limit_mb", state.tempCacheLimitMb)
            .put("slots", arr)
    }

    private fun fromJson(raw: String): PoolState? = runCatching {
        val obj = JSONObject(raw)
        val preset = obj.optString("active_preset", "1_account_lite")
        val arr = obj.optJSONArray("slots") ?: JSONArray()
        val slots = mutableListOf<SlotConfig>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val subArr = o.optJSONArray("subfolders") ?: JSONArray()
            val subs = mutableListOf<String>()
            for (j in 0 until subArr.length()) {
                val v = subArr.optString(j)
                if (v.isNotBlank()) subs.add(v)
            }
            slots.add(
                SlotConfig(
                    slotId = o.optString("slot_id", "slot_${i + 1}"),
                    role = o.optString("role", "extra_storage"),
                    title = o.optString("title", "ड्राइव ${i + 1}"),
                    rootFolder = o.optString("root_folder", "CineCode_Pool_${i + 1}"),
                    subfolders = subs,
                    accountLabel = o.optString("account_label", ""),
                    folderId = o.optString("folder_id", ""),
                    safeQuotaGb = o.optDouble("safe_quota_gb", DEFAULT_SAFE_QUOTA_GB),
                    usedGb = o.optDouble("used_gb", 0.0)
                )
            )
        }
        PoolState(
            activePreset = preset,
            slots = if (slots.isNotEmpty()) slots else presetSlots(preset),
            safeQuotaGb = obj.optDouble("default_safe_quota_gb", DEFAULT_SAFE_QUOTA_GB),
            thresholdPercent = obj.optInt("auto_switch_threshold_percent", AUTO_SWITCH_THRESHOLD_PERCENT),
            tempCacheLimitMb = obj.optInt("default_temp_cache_limit_mb", DEFAULT_TEMP_CACHE_LIMIT_MB)
        )
    }.getOrNull()

    fun load(context: Context): PoolState {
        val enc = prefs(context).getString(PREF_CONFIG, "").orEmpty()
        val dec = decrypt(enc)
        return (if (dec.isNotBlank()) fromJson(dec) else null)
            ?: PoolState(activePreset = "1_account_lite", slots = presetSlots("1_account_lite"))
    }

    fun save(context: Context, state: PoolState) {
        val normalized = state.copy(
            slots = state.slots.map { it.copy(folderId = extractFolderId(it.folderId), accountLabel = it.accountLabel.trim()) }
        )
        val jsonStr = toJson(normalized).toString(2)
        prefs(context).edit().putString(PREF_CONFIG, encryptSafe(jsonStr)).apply()
        runCatching {
            val home = LocalEnvironmentManager.getHomeDir(context)
            val cfg = File(home, ".config/cinecode/drive_pool.json")
            cfg.parentFile?.mkdirs()
            val tmp = File(cfg.parentFile, "drive_pool.json.part")
            tmp.writeText(jsonStr + "\n", Charsets.UTF_8)
            runCatching {
                tmp.setReadable(false, false)
                tmp.setWritable(false, false)
                tmp.setReadable(true, true)
                tmp.setWritable(true, true)
            }
            tmp.renameTo(cfg)
        }
    }

    fun statusBadge(context: Context): String = load(context).summaryBadge
}

private val PoolBg = Color(0xFF0B0E16)
private val PoolCard = Color(0xFF141926)
private val PoolBorder = Color(0xFF263044)
private val PoolGold = Color(0xFFF5A623)
private val PoolAmber = Color(0xFFD97706)
private val PoolCyan = Color(0xFF38BDF8)
private val PoolGreen = Color(0xFF34D399)
private val PoolRed = Color(0xFFF87171)
private val PoolText = Color(0xFFF4F6FB)
private val PoolMuted = Color(0xFF9AA4B8)
private val PoolDarkInk = Color(0xFF0B0E16)

@Composable
fun GDriveStoragePoolDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val initial = remember { GDriveStoragePoolManager.load(context) }
    var activePreset by remember { mutableStateOf(initial.activePreset) }
    var slots by remember { mutableStateOf(initial.slots) }
    var expandedSlotId by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(PoolBg)
                .border(1.dp, PoolBorder, RoundedCornerShape(22.dp))
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CloudQueue, null, tint = PoolCyan, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Google Drive Storage Pool",
                    color = PoolText,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "बंद करें", tint = PoolMuted, modifier = Modifier.size(18.dp))
                }
            }

            // Honest privacy / multi-user note
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PoolCard)
                    .border(1.dp, PoolBorder, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Lock, null, tint = PoolGreen, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "हर यूज़र अपने Drive फ़ोल्डर जोड़ सकता है (AES-256-GCM एन्क्रिप्टेड · 90% पर ऑटो-स्विच · कैश सीमा 512 MB)। सिर्फ़ Gmail लिखने से Google सुरक्षा कारण से Drive नहीं खुलता — लिंक/ID पेस्ट करें या OAuth (`drive.file`) से फ़ोल्डर बनाएँ।",
                    color = PoolMuted,
                    fontSize = 10.5.sp,
                    lineHeight = 14.5.sp
                )
            }

            // Preset chips
            Text("ड्राइव पैक चुनें", color = PoolMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GDriveStoragePoolManager.PRESETS.forEach { preset ->
                    val selected = activePreset == preset.key
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) PoolGold else PoolCard)
                            .border(1.dp, if (selected) PoolGold else PoolBorder, RoundedCornerShape(12.dp))
                            .clickable {
                                activePreset = preset.key
                                val oldById = slots.associateBy { it.slotId }
                                slots = preset.slots.map { base ->
                                    val prev = oldById[base.slotId]
                                    if (prev != null) base.copy(accountLabel = prev.accountLabel, folderId = prev.folderId, usedGb = prev.usedGb) else base
                                }
                                feedback = "${preset.label} चुना गया।"
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = preset.shortLabel,
                            color = if (selected) PoolDarkInk else PoolText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = preset.bestFor,
                            color = if (selected) PoolDarkInk.copy(alpha = 0.8f) else PoolMuted,
                            fontSize = 9.5.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            // Slot cards
            slots.forEachIndexed { idx, slot ->
                val isExpanded = expandedSlotId == slot.slotId
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PoolCard)
                        .border(1.dp, if (slot.isLinked) PoolGreen.copy(alpha = 0.45f) else PoolBorder, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${slot.title}",
                                color = PoolText,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${slot.rootFolder}/ · ${slot.subfolders.size} सबफ़ोल्डर · ${String.format(Locale.US, "%.0f", slot.safeQuotaGb)} GB सुरक्षित",
                                color = PoolCyan,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                        IconButton(
                            onClick = { expandedSlotId = if (isExpanded) null else slot.slotId },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "फ़ोल्डर देखें", tint = PoolGold, modifier = Modifier.size(16.dp))
                        }
                        if (idx >= GDriveStoragePoolManager.presetSlots(activePreset).size) {
                            IconButton(
                                onClick = { slots = slots.filterNot { it.slotId == slot.slotId } },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "हटाएँ", tint = PoolRed, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    OutlinedTextField(
                        value = slot.accountLabel,
                        onValueChange = { v ->
                            slots = slots.map { if (it.slotId == slot.slotId) it.copy(accountLabel = v) else it }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        placeholder = { Text("Gmail लेबल (वैकल्पिक — सिर्फ़ आपकी पहचान हेतु)", color = PoolMuted, fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = PoolBg,
                            unfocusedContainerColor = PoolBg,
                            focusedBorderColor = PoolGold,
                            unfocusedBorderColor = PoolBorder,
                            focusedTextColor = PoolText,
                            unfocusedTextColor = PoolText,
                            cursorColor = PoolGold
                        )
                    )

                    OutlinedTextField(
                        value = slot.folderId,
                        onValueChange = { v ->
                            slots = slots.map { if (it.slotId == slot.slotId) it.copy(folderId = v) else it }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        placeholder = { Text("Drive Folder लिंक या ID पेस्ट करें...", color = PoolMuted, fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = PoolBg,
                            unfocusedContainerColor = PoolBg,
                            focusedBorderColor = PoolCyan,
                            unfocusedBorderColor = PoolBorder,
                            focusedTextColor = PoolText,
                            unfocusedTextColor = PoolText,
                            cursorColor = PoolCyan
                        )
                    )

                    if (isExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(PoolBg)
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("ऑटो फ़ोल्डर स्ट्रक्चर (${slot.rootFolder}/):", color = PoolGold, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            slot.subfolders.forEach { sf ->
                                Text("• $sf/", color = PoolMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }

            // Add extra drive slot (6+)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PoolCard)
                    .border(1.dp, PoolCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable {
                        val n = slots.size + 1
                        slots = slots + GDriveStoragePoolManager.SlotConfig(
                            slotId = "slot_$n",
                            role = "extra_storage",
                            title = "अतिरिक्त ड्राइव $n",
                            rootFolder = "CineCode_Extra_$n",
                            subfolders = listOf("backups", "exports")
                        )
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Outlined.Add, null, tint = PoolCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("अतिरिक्त Google Drive स्लॉट जोड़ें (6+)", color = PoolCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            if (feedback.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Check, null, tint = PoolGreen, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(feedback, color = PoolGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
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
                        .background(PoolCard)
                        .border(1.dp, PoolBorder, RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("बंद करें", color = PoolMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.horizontalGradient(listOf(PoolGold, PoolAmber)))
                        .clickable {
                            val newState = GDriveStoragePoolManager.PoolState(
                                activePreset = activePreset,
                                slots = slots
                            )
                            GDriveStoragePoolManager.save(context, newState)
                            val linked = GDriveStoragePoolManager.load(context).linkedCount
                            feedback = "सुरक्षित सेव व सिंक ($linked/${slots.size} जुड़े हुए)।"
                            onSaved()
                        }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Check, null, tint = PoolDarkInk, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("सुरक्षित सेव करें", color = PoolDarkInk, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
