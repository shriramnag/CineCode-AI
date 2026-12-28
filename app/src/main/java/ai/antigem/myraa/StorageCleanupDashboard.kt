package ai.antigem.myraa

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.local.LocalEnvironmentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class StorageBucket(
    val id: String,
    val label: String,
    val bytes: Long,
    val autoCleanSafe: Boolean
)

/**
 * Phase 4: Lightweight Auto-Cleanup Dashboard (`4 GB RAM` / low-storage Android friendly).
 * Shows real sizes of `cache`, `temp_edit_cache`, `temp_plugin_cache`, `logs (>3d)`, and
 * `uploads` (read-only — NEVER deletes user videos/skills automatically).
 */
object StorageCleanupManager {
    private const val THREE_DAYS_MS = 3L * 24L * 60L * 60L * 1000L

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    private fun oldLogsSize(home: File): Long {
        val logsDir = File(home, "logs")
        if (!logsDir.isDirectory) return 0L
        val cutoff = System.currentTimeMillis() - THREE_DAYS_MS
        return logsDir.listFiles().orEmpty()
            .filter { it.isFile && it.lastModified() < cutoff }
            .sumOf { it.length() }
    }

    fun scan(context: Context): List<StorageBucket> {
        val app = context.applicationContext
        val home = LocalEnvironmentManager.getHomeDir(app)
        val scratchRepo = File(home, ".gemini/antigravity-cli/scratch/CineCode-AI")
        return listOf(
            StorageBucket("app_cache", "App Cache (TTS/Images)", dirSize(app.cacheDir), autoCleanSafe = true),
            StorageBucket("temp_edit", "temp_edit_cache (ऑन-डिमांड)", dirSize(File(scratchRepo, "temp_edit_cache")), autoCleanSafe = true),
            StorageBucket("temp_plugin", "temp_plugin_cache (ऑन-डिमांड)", dirSize(File(scratchRepo, "temp_plugin_cache")), autoCleanSafe = true),
            StorageBucket("old_logs", "पुराने ब्रिज लॉग (>3 दिन)", oldLogsSize(home), autoCleanSafe = true),
            StorageBucket("uploads", "Uploads (सुरक्षित · मैनुअल)", dirSize(File(home, ".antigem/uploads")), autoCleanSafe = false),
            StorageBucket("scratch", "Scratch प्रोजेक्ट (सुरक्षित)", dirSize(File(home, ".gemini/antigravity-cli/scratch")), autoCleanSafe = false)
        )
    }

    fun cleanSafeCaches(context: Context): Long {
        val app = context.applicationContext
        val home = LocalEnvironmentManager.getHomeDir(app)
        val scratchRepo = File(home, ".gemini/antigravity-cli/scratch/CineCode-AI")
        var freed = 0L

        // 1. App cacheDir (skip active databases/prefs — cacheDir is strictly disposable)
        app.cacheDir.listFiles().orEmpty().forEach { f ->
            freed += dirSize(f)
            runCatching { f.deleteRecursively() }
        }
        // 2. On-demand edit & plugin temp caches
        listOf("temp_edit_cache", "temp_plugin_cache").forEach { name ->
            val d = File(scratchRepo, name)
            if (d.exists()) {
                freed += dirSize(d)
                d.listFiles().orEmpty().forEach { runCatching { it.deleteRecursively() } }
            }
        }
        // 3. Old logs (>3 days)
        val logsDir = File(home, "logs")
        val cutoff = System.currentTimeMillis() - THREE_DAYS_MS
        logsDir.listFiles().orEmpty()
            .filter { it.isFile && it.lastModified() < cutoff }
            .forEach {
                freed += it.length()
                runCatching { it.delete() }
            }
        return freed
    }

    fun summaryBadge(context: Context): String {
        val cleanable = runCatching {
            val app = context.applicationContext
            val home = LocalEnvironmentManager.getHomeDir(app)
            val repo = File(home, ".gemini/antigravity-cli/scratch/CineCode-AI")
            dirSize(app.cacheDir) + dirSize(File(repo, "temp_edit_cache")) + dirSize(File(repo, "temp_plugin_cache")) + oldLogsSize(home)
        }.getOrDefault(0L)
        return formatSize(cleanable)
    }
}

@Composable
fun StorageCleanupDashboardDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val palette = rememberGlowPalette()
    var buckets by remember { mutableStateOf<List<StorageBucket>>(emptyList()) }
    var statusNote by remember { mutableStateOf("स्कैन हो रहा है…") }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTick) {
        val scanned = withContext(Dispatchers.IO) { StorageCleanupManager.scan(context) }
        buckets = scanned
        val safeTotal = scanned.filter { it.autoCleanSafe }.sumOf { it.bytes }
        statusNote = "सुरक्षित सफ़ाई योग्य: ${StorageCleanupManager.formatSize(safeTotal)}"
    }

    val maxBytes = remember(buckets) { (buckets.maxOfOrNull { it.bytes } ?: 1L).coerceAtLeast(1L) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.card,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🧹 Auto-Cleanup Dashboard", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(text = statusNote, color = palette.cyan, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                buckets.forEach { b ->
                    GlowCapsuleBox(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        active = b.autoCleanSafe && b.bytes > 0L,
                        animateSweep = false,
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = b.label,
                                    color = palette.text,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = StorageCleanupManager.formatSize(b.bytes),
                                    color = if (b.autoCleanSafe) palette.gold else palette.muted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            GlowProgressBar(progress = (b.bytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f), height = 4.dp)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "⚠️ Uploads और प्रोजेक्ट फ़ोल्डर कभी ऑटो-डिलीट नहीं होते — केवल कैश, temp_* और 3 दिन पुराने लॉग साफ़ होंगे।",
                    color = palette.muted,
                    fontSize = 10.sp
                )
            }
        },
        confirmButton = {
            GlowPillButton(
                text = "कैश साफ़ करें",
                icon = Icons.Outlined.CleaningServices,
                selected = true,
                height = 34.dp,
                onClick = {
                    val freed = StorageCleanupManager.cleanSafeCaches(context)
                    statusNote = "✅ ${StorageCleanupManager.formatSize(freed)} सुरक्षित रूप से खाली किया गया!"
                    refreshTick++
                }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("बंद करें", color = palette.muted)
            }
        }
    )
}
