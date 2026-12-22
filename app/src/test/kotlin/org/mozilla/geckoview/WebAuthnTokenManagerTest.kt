package org.mozilla.geckoview

import com.ujwal.colai.feature.webview.GeckoPromptDelegate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAuthnTokenManagerTest {

    @Test
    fun testExtractCreateUserDisplayInfoRejectsInvalidInputs() {
        assertNull(WebAuthnTokenManager.extractCreateUserDisplayInfo(null))
        assertNull(WebAuthnTokenManager.extractCreateUserDisplayInfo(""))
        assertNull(WebAuthnTokenManager.extractCreateUserDisplayInfo("not-json"))
        assertNull(WebAuthnTokenManager.extractCreateUserDisplayInfo("""{"rp":{"id":"chatgpt.com"}}"""))
        assertNull(WebAuthnTokenManager.buildCreateRequestBundle(null, """{"user":{"id":"u1"}}"""))
        assertNull(WebAuthnTokenManager.buildCreateRequestBundle(byteArrayOf(1), null))
    }

    @Test
    fun testExtractCreateUserDisplayInfoParsesUserFields() {
        val requestJson = """{"rp":{"id":"chatgpt.com"},"user":{"id":"u123","displayName":"User"}}"""
        val info = WebAuthnTokenManager.extractCreateUserDisplayInfo(requestJson)
        assertNotNull(info)
        assertArrayEquals(arrayOf("u123", "User"), info)

        val bundle = WebAuthnTokenManager.buildCreateRequestBundle(byteArrayOf(10, 20), requestJson)
        assertNotNull(bundle)
    }

    @Test
    fun testShouldAutoSelectGetAssertionBasedOnAllowCredentials() {
        assertNull(WebAuthnTokenManager.shouldAutoSelectGetAssertion(null))
        assertNull(WebAuthnTokenManager.shouldAutoSelectGetAssertion("invalid"))
        assertEquals(false, WebAuthnTokenManager.shouldAutoSelectGetAssertion("""{"rpId":"claude.ai"}"""))
        assertEquals(false, WebAuthnTokenManager.shouldAutoSelectGetAssertion("""{"rpId":"claude.ai","allowCredentials":[]}"""))
        assertEquals(
            true,
            WebAuthnTokenManager.shouldAutoSelectGetAssertion("""{"rpId":"claude.ai","allowCredentials":[{"id":"abc","type":"public-key"}]}""")
        )
    }

    @Test
    fun testRelatedOriginPromptAllowsHttpsWithRpIdOnly() {
        assertTrue(GeckoPromptDelegate.isRelatedOriginAllowed("https://chatgpt.com", "openai.com"))
        assertFalse(GeckoPromptDelegate.isRelatedOriginAllowed("http://chatgpt.com", "openai.com"))
        assertFalse(GeckoPromptDelegate.isRelatedOriginAllowed("https://chatgpt.com", ""))
        assertFalse(GeckoPromptDelegate.isRelatedOriginAllowed(null, "openai.com"))
    }
}
