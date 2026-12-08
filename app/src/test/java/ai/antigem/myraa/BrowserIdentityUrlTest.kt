package ai.antigem.myraa

import ai.antigem.ui.browser.BrowserIdentity
import ai.antigem.ui.browser.GoogleAccountSwitcherHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserIdentityUrlTest {

    @Test
    fun accountChooserUrlEncodesContinueTargetSafely() {
        val def = BrowserIdentity.buildGoogleAccountChooserUrl("")
        assertTrue(def.startsWith("https://accounts.google.com/AccountChooser?continue="))
        assertTrue(def.contains("flow.google.com"))
        assertTrue(def.contains("prompt=select_account"))

        val custom = BrowserIdentity.buildGoogleAccountChooserUrl("https://flow.google.com/project/abc")
        assertTrue(custom.contains("https%3A%2F%2Fflow.google.com%2Fproject%2Fabc"))
        assertTrue(custom.contains("prompt=select_account"))
    }

    @Test
    fun targetedChooserAndAddSessionUrlsEncodeCleanly() {
        val targeted = BrowserIdentity.buildTargetedGoogleChooserUrl(
            email = "shriram.dev@gmail.com",
            continueUrl = "https://flow.google.com"
        )
        assertTrue(targeted.contains("Email=shriram.dev%40gmail.com"))
        assertTrue(targeted.contains("continue=https%3A%2F%2Fflow.google.com"))
        assertTrue(targeted.contains("prompt=select_account"))

        val addUrl = BrowserIdentity.buildAddAnotherAccountUrl("https://flow.google.com/project/1")
        assertTrue(addUrl.startsWith("https://accounts.google.com/AddSession?continue="))
        assertTrue(addUrl.contains("flow.google.com"))

        val addWithEmailUrl = BrowserIdentity.buildAddAnotherAccountUrl(
            continueUrl = "https://flow.google.com/project/1",
            email = "second.account@gmail.com"
        )
        assertTrue(addWithEmailUrl.startsWith("https://accounts.google.com/AddSession?continue="))
        assertTrue(addWithEmailUrl.contains("Email=second.account%40gmail.com"))
    }

    @Test
    fun domainLockAndIntentFallbackKeepGoogleFlowsInApp() {
        assertTrue(BrowserIdentity.isStrictInAppGoogleDomain("https://flow.google.com/project/abc"))
        assertTrue(BrowserIdentity.isStrictInAppGoogleDomain("https://accounts.google.com/v3/signin/identifier"))
        assertTrue(BrowserIdentity.isStrictInAppGoogleDomain("https://myaccount.google.com/security"))
        assertFalse(BrowserIdentity.isStrictInAppGoogleDomain("https://play.google.com/store/apps"))

        val intentWithFallback =
            "intent://accounts.google.com/v3/signin#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Faccounts.google.com%2FAccountChooser;end"
        assertEquals(
            "https://accounts.google.com/AccountChooser",
            BrowserIdentity.extractInAppFallbackUrl(intentWithFallback)
        )

        val externalIntent = "intent://some-other-site.example/app#Intent;scheme=https;end"
        assertNull(BrowserIdentity.extractInAppFallbackUrl(externalIntent))
    }

    @Test
    fun sanitizeChromeUserAgentStripsWebViewMarker() {
        val dirty = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        val clean = BrowserIdentity.sanitizeChromeUserAgent(dirty)
        assertTrue(!clean.contains("; wv"))
        assertTrue(clean.contains("Pixel 8)"))
    }

    @Test
    fun flowAuthUserUrlRewritesOrAppendsAuthUserCleanly() {
        assertEquals(
            "https://flow.google.com/?authuser=1",
            BrowserIdentity.buildGoogleFlowAuthUserUrl("https://flow.google.com", 1)
        )
        assertEquals(
            "https://flow.google.com/project/xyz?foo=bar&authuser=2",
            BrowserIdentity.buildGoogleFlowAuthUserUrl("https://flow.google.com/project/xyz?authuser=0&foo=bar", 2)
        )
    }

    @Test
    fun googleAccountSwitcherMergesDeduplicatesAndFormatsInitials() {
        val merged = GoogleAccountSwitcherHelper.mergeAccountEmails(
            systemEmails = listOf("shriram.nag@gmail.com", "khunisu@gmail.com"),
            savedEmails = listOf("Shriram.Nag@gmail.com", "backup.pro@gmail.com")
        )
        assertEquals(listOf("shriram.nag@gmail.com", "khunisu@gmail.com", "backup.pro@gmail.com"), merged)

        val (name, initials) = GoogleAccountSwitcherHelper.deriveDisplayNameAndInitials("alex.carter@gmail.com")
        assertEquals("Alex Carter", name)
        assertEquals("AC", initials)

        val entries = GoogleAccountSwitcherHelper.toAccountEntries(merged, activeEmail = "khunisu@gmail.com")
        assertEquals(3, entries.size)
        assertFalse(entries[0].isSelected)
        assertTrue(entries[1].isSelected)
        assertEquals(1, entries[1].authUserIndex)
    }
}
