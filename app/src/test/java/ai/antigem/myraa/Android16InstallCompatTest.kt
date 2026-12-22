package ai.antigem.myraa

import ai.antigem.data.updater.Android16InstallCompatHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies Android 7-16 installation compatibility rules, signature schemes (v1+v2+v3),
 * compileSdk = 36 alignment, and Android 14-16 low-targetSdk bypass helpers.
 */
class Android16InstallCompatTest {

    private fun findRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "app/build.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        return File(".")
    }

    @Test
    fun `bypass flag is enabled on Android 14 15 16 and omitted below Android 14`() {
        assertFalse(Android16InstallCompatHelper.needsLowTargetSdkBypass(24))
        assertFalse(Android16InstallCompatHelper.needsLowTargetSdkBypass(28))
        assertFalse(Android16InstallCompatHelper.needsLowTargetSdkBypass(33))
        assertTrue(Android16InstallCompatHelper.needsLowTargetSdkBypass(34))
        assertTrue(Android16InstallCompatHelper.needsLowTargetSdkBypass(35))
        assertTrue(Android16InstallCompatHelper.needsLowTargetSdkBypass(36))
    }

    @Test
    fun `pm and adb install commands include bypass flag cleanly when requested`() {
        assertEquals(
            "pm install -r --bypass-low-target-sdk-block -S 1024",
            Android16InstallCompatHelper.buildPmInstallCommand(1024L, sdkInt = 36)
        )
        assertEquals(
            "pm install -r -S 1024",
            Android16InstallCompatHelper.buildPmInstallCommand(1024L, sdkInt = 33)
        )
        assertEquals(
            "install -r --bypass-low-target-sdk-block '/tmp/app.apk'",
            Android16InstallCompatHelper.buildAdbInstallArgs("'/tmp/app.apk'", sdkInt = 36)
        )
        assertEquals(
            "install -r '/tmp/app.apk'",
            Android16InstallCompatHelper.buildAdbInstallArgs("'/tmp/app.apk'", sdkInt = 28)
        )
    }

    @Test
    fun `unknown bypass option output triggers clean retry without flag`() {
        assertTrue(
            Android16InstallCompatHelper.shouldRetryWithoutBypassFlag(
                1,
                "Error: unknown option --bypass-low-target-sdk-block"
            )
        )
        assertFalse(
            Android16InstallCompatHelper.shouldRetryWithoutBypassFlag(
                0,
                "Success"
            )
        )
    }

    @Test
    fun `app build gradle enables v1 v2 v3 signing while preserving minSdk 24 targetSdk 28 and safe update gate`() {
        val root = findRepoRoot()
        val appGradle = File(root, "app/build.gradle.kts").readText()
        val termGradle = File(root, "termux-terminal-emulator-build/build.gradle.kts").readText()

        assertTrue("compileSdk = 37 required by Compose BOM 2026.11.01", appGradle.contains("compileSdk = 37"))
        assertTrue("Termux targetSdk = 28 must stay intact", appGradle.contains("targetSdk = 28"))
        assertTrue("minSdk = 24 must stay intact", appGradle.contains("minSdk = 24"))
        assertTrue("V1 signing must be enabled for older Android", appGradle.contains("enableV1Signing = true"))
        assertTrue("V2 signing must be enabled", appGradle.contains("enableV2Signing = true"))
        assertTrue("V3 signing must be enabled for Android 9-16", appGradle.contains("enableV3Signing = true"))
        assertTrue("termux-terminal-emulator compileSdk must align", termGradle.contains("compileSdk = 37"))

        assertTrue(
            Android16InstallCompatHelper.isSafeVerifiedUpdateCandidate(
                versionCode = 341205,
                currentVersionCode = 341202,
                downloadUrl = "https://github.com/shriramnag/CineCode-AI/releases/download/v2.0.9-beta.16/CineCode-AI-v2.0.9-beta.16.apk"
            )
        )
        assertFalse(
            Android16InstallCompatHelper.isSafeVerifiedUpdateCandidate(
                versionCode = 341202,
                currentVersionCode = 341202,
                downloadUrl = "https://example.com/fake.apk"
            )
        )
    }
}
