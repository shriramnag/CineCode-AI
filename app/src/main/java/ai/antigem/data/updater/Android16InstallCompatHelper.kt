package ai.antigem.data.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File

/**
 * Compatibility helper for APK installation across Android 7 (API 24) through Android 16 (API 36).
 * Keeps Termux's required `targetSdk = 28` intact while avoiding Android 14-16 sideload blocks
 * and pre-validating APK archive readability before handing off to PackageInstaller / pm.
 */
object Android16InstallCompatHelper {
    private const val TAG = "Android16InstallCompat"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    data class ApkCompatibilityReport(
        val fileExists: Boolean,
        val sizeBytes: Long,
        val archivePackageName: String?,
        val minSdkSupported: Boolean,
        val reason: String? = null
    )

    fun needsLowTargetSdkBypass(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    fun buildPmInstallCommand(
        apkLengthBytes: Long,
        sdkInt: Int = Build.VERSION.SDK_INT,
        includeBypassFlag: Boolean = needsLowTargetSdkBypass(sdkInt)
    ): String {
        val bypass = if (includeBypassFlag) " --bypass-low-target-sdk-block" else ""
        return "pm install -r$bypass -S $apkLengthBytes"
    }

    fun buildAdbInstallArgs(
        quotedPath: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
        includeBypassFlag: Boolean = needsLowTargetSdkBypass(sdkInt)
    ): String {
        val bypass = if (includeBypassFlag) "--bypass-low-target-sdk-block " else ""
        return "install -r $bypass$quotedPath"
    }

    fun shouldRetryWithoutBypassFlag(exitCode: Int, output: String): Boolean {
        if (exitCode == 0) return false
        val lower = output.lowercase()
        return lower.contains("--bypass-low-target-sdk-block") &&
            (lower.contains("unknown") ||
                lower.contains("unrecognized") ||
                lower.contains("illegal") ||
                lower.contains("bad option") ||
                lower.contains("usage:"))
    }

    @Suppress("DEPRECATION")
    fun inspectApkFile(context: Context, apkFile: File): ApkCompatibilityReport {
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return ApkCompatibilityReport(
                fileExists = false,
                sizeBytes = 0L,
                archivePackageName = null,
                minSdkSupported = false,
                reason = "APK file is missing or empty"
            )
        }
        return try {
            val pm = context.packageManager
            val flags = PackageManager.GET_ACTIVITIES
            val info = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            if (info == null) {
                ApkCompatibilityReport(
                    fileExists = true,
                    sizeBytes = apkFile.length(),
                    archivePackageName = null,
                    minSdkSupported = false,
                    reason = "Corrupt or unreadable APK archive"
                )
            } else {
                val apkMinSdk = info.applicationInfo?.minSdkVersion ?: 1
                val supported = Build.VERSION.SDK_INT >= apkMinSdk
                val reason = if (!supported) {
                    "APK requires minSdk $apkMinSdk (device is ${Build.VERSION.SDK_INT})"
                } else {
                    null
                }
                ApkCompatibilityReport(
                    fileExists = true,
                    sizeBytes = apkFile.length(),
                    archivePackageName = info.packageName,
                    minSdkSupported = supported,
                    reason = reason
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "APK pre-flight inspection warning: ${t.message}")
            ApkCompatibilityReport(
                fileExists = true,
                sizeBytes = apkFile.length(),
                archivePackageName = null,
                minSdkSupported = true,
                reason = null
            )
        }
    }

    fun buildInstallerIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    private const val MIN_SELF_UPDATE_BYTES = 5L * 1024L * 1024L

    fun isSafeVerifiedUpdateCandidate(
        versionCode: Int,
        currentVersionCode: Int,
        downloadUrl: String,
        expectedRepoPrefix: String = "https://github.com/shriramnag/CineCode-AI/"
    ): Boolean =
        versionCode > currentVersionCode &&
            downloadUrl.startsWith(expectedRepoPrefix) &&
            downloadUrl.endsWith(".apk")

    fun isSelfUpdateApkCompatible(context: Context, apkFile: File): ApkCompatibilityReport {
        val base = inspectApkFile(context, apkFile)
        if (!base.fileExists || !base.minSdkSupported) return base
        if (base.sizeBytes < MIN_SELF_UPDATE_BYTES) {
            return base.copy(
                minSdkSupported = false,
                reason = "Downloaded APK looks incomplete (${base.sizeBytes} bytes)"
            )
        }
        val pkg = base.archivePackageName
        if (!pkg.isNullOrBlank() && pkg != context.packageName) {
            return base.copy(
                minSdkSupported = false,
                reason = "Package mismatch: expected ${context.packageName}, got $pkg"
            )
        }
        return base
    }
}
