package ai.antigem.myraa

import ai.antigem.data.service.CineCodeNotificationBrand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CineCodeBrandingTest {

    private fun resolveRepoFile(relativePath: String): File {
        val stripped = relativePath.removePrefix("app/")
        val candidates = listOf(
            File(relativePath),
            File(stripped),
            File("..", relativePath),
            File("app", stripped),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun notificationAndSplashVectorsUseCineCodeLogoInsteadOfAntiGemPrism() {
        val notifXml = resolveRepoFile("app/src/main/res/drawable/ic_notif_antigem.xml").readText()
        assertTrue(notifXml.contains("CineCode-AI"))
        assertFalse("AntiGem diamond top crown path must be removed", notifXml.contains("M15,7L41,7L51,19L5,19Z"))
        assertFalse("AntiGem diamond base path must be removed", notifXml.contains("M5,24L51,24L28,49Z"))
        assertFalse("AntiGem Prism label must be removed", notifXml.contains("AntiGem \"Prism\""))

        val splashPrismXml = resolveRepoFile("app/src/main/res/drawable/splash_prism_animated.xml").readText()
        assertTrue(splashPrismXml.contains("CineCode-AI"))
        assertFalse("Splash diamond crown must be removed", splashPrismXml.contains("M41,33L67,33L77,45L31,45Z"))
        assertFalse("Splash diamond pavilion must be removed", splashPrismXml.contains("M31,50L77,50L54,75Z"))

        val wordmarkXml = resolveRepoFile("app/src/main/res/drawable/splash_wordmark.xml").readText()
        assertTrue(wordmarkXml.contains("CINECODE-AI"))
        assertFalse("ANTIGEM wordmark must be removed", wordmarkXml.contains("\"ANTIGEM\""))
    }

    @Test
    fun agentNotifierAndBrandHelperUseCineCodeDefaults() {
        val notifierKt = resolveRepoFile("app/src/main/java/ai/antigem/data/attention/AgentNotifier.kt").readText()
        assertFalse(notifierKt.contains("\"AntiGem\""))
        assertTrue(notifierKt.contains("CineCodeNotificationBrand.apply"))
        assertEquals(0xFF00C2FF.toInt(), CineCodeNotificationBrand.BRAND_COLOR)
    }
}
