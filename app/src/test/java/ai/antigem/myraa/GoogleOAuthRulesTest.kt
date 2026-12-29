package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleOAuthRulesTest {

    @Test
    fun androidClientIdValidationAndMaskingWorkStrictly() {
        val sampleId = "123456789012-abcDEF123456_xyz.apps.googleusercontent.com"
        assertTrue(GoogleOAuthRules.isValidAndroidClientId(sampleId))
        assertTrue(GoogleOAuthRules.isValidAndroidClientId("  $sampleId  "))
        assertFalse(GoogleOAuthRules.isValidAndroidClientId(""))
        assertFalse(GoogleOAuthRules.isValidAndroidClientId("not-a-google-client-id"))
        assertFalse(GoogleOAuthRules.isValidAndroidClientId("abc-123.apps.googleusercontent.com"))
        assertFalse(GoogleOAuthRules.isValidAndroidClientId("$sampleId extra"))

        val masked = GoogleOAuthRules.maskClientId(sampleId)
        assertTrue(masked.contains("••••"))
        assertFalse(masked.contains("abcDEF123456"))
    }

    @Test
    fun scopeSelectionMapsToDocumentedGoogleScopes() {
        val defaultScopes = GoogleOAuthRules.buildScopeList(drive = true, youtube = true, docs = false, sheets = false)
        assertEquals(
            listOf(
                GoogleOAuthRules.SCOPE_DRIVE_FILE,
                GoogleOAuthRules.SCOPE_YOUTUBE_UPLOAD,
                GoogleOAuthRules.SCOPE_YOUTUBE_READONLY
            ),
            defaultScopes
        )
        val allScopes = GoogleOAuthRules.buildScopeList(drive = true, youtube = true, docs = true, sheets = true)
        assertEquals(5, allScopes.size)
        assertTrue(allScopes.contains(GoogleOAuthRules.SCOPE_DOCS))
        assertTrue(allScopes.contains(GoogleOAuthRules.SCOPE_SHEETS))
        assertTrue(GoogleOAuthRules.buildScopeList(false, false, false, false).isEmpty())
    }

    @Test
    fun oauthSyncJsonUsesPureKotlinEscapingWithoutOrgJsonStubs() {
        val json = GoogleOAuthRules.buildOAuthSyncJsonString(
            clientId = "123456789012-abc.apps.googleusercontent.com",
            connectedEmail = "user@example.com",
            accessToken = "tok_\"test\"",
            scopes = listOf(GoogleOAuthRules.SCOPE_DRIVE_FILE),
            updatedAtMs = 42L
        )
        assertTrue(json.contains("\"schema_version\":\"1.0.0\""))
        assertTrue(json.contains("\"connected_email\":\"user@example.com\""))
        assertTrue(json.contains("\"access_token\":\"tok_\\\"test\\\"\""))
        assertTrue(json.contains("\"scopes\":[\"https://www.googleapis.com/auth/drive.file\"]"))
        assertTrue(json.contains("\"updated_at_ms\":42"))
    }
}
