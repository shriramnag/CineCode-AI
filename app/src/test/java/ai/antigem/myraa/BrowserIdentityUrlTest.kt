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

        val custom = BrowserIdentity.buildGoogleAccountChooserUrl("https://flow.google.com/project/abc")
        assertTrue(custom.contains("https%3A%2F%2Fflow.google.com%2Fproject%2Fabc"))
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
