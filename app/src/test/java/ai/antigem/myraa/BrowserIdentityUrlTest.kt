package ai.antigem.myraa

import ai.antigem.ui.browser.BrowserIdentity
import org.junit.Assert.assertEquals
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
}
