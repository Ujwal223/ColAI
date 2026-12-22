package com.ujwal.colai.feature.webview

import com.ujwal.colai.core.model.AIService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies cross-service SessionState rejection and container URL isolation rules.
 */
class ServiceNavigationPolicyTest {

    private val chatgpt = AIService(id = "chatgpt", name = "ChatGPT", url = "https://chatgpt.com", faviconUrl = "https://chatgpt.com/favicon.ico")
    private val claude = AIService(id = "claude", name = "Claude", url = "https://claude.ai", faviconUrl = "https://claude.ai/favicon.ico")
    private val perplexity = AIService(id = "perplexity", name = "Perplexity", url = "https://www.perplexity.ai", faviconUrl = "https://www.perplexity.ai/favicon.ico")
    private val meta = AIService(id = "meta", name = "Meta AI", url = "https://www.meta.ai/", faviconUrl = "https://www.meta.ai/favicon.ico")

    @Test
    fun testRejectsCrossServicePoisonedSessionState() {
        val chatgptState = """{"entries":[{"uri":"https://chatgpt.com/c/123","title":"ChatGPT"}]}"""
        val perplexityState = """{"entries":[{"uri":"https://www.perplexity.ai/search/foo","title":"Perplexity"}]}"""

        // ChatGPT state is valid for ChatGPT, never for Claude
        assertTrue(ServiceNavigationPolicy.isSessionStateValidForService(chatgpt, chatgptState))
        assertFalse(ServiceNavigationPolicy.isSessionStateValidForService(claude, chatgptState))

        // Perplexity state is valid for Perplexity, never for Meta AI
        assertTrue(ServiceNavigationPolicy.isSessionStateValidForService(perplexity, perplexityState))
        assertFalse(ServiceNavigationPolicy.isSessionStateValidForService(meta, perplexityState))
    }

    @Test
    fun testAcceptsMatchingServiceAndSsoSessionState() {
        val claudeWithGoogleSso = """
            {"entries":[
                {"uri":"https://claude.ai/login","title":"Claude"},
                {"uri":"https://accounts.google.com/o/oauth2/auth","title":"Sign in"},
                {"uri":"https://claude.ai/new","title":"Claude"}
            ]}
        """.trimIndent()
        val metaWithFbSso = """
            {"entries":[
                {"uri":"https://www.meta.ai/","title":"Meta AI"},
                {"uri":"https://www.facebook.com/login.php","title":"Facebook"}
            ]}
        """.trimIndent()

        assertTrue(ServiceNavigationPolicy.isSessionStateValidForService(claude, claudeWithGoogleSso))
        assertTrue(ServiceNavigationPolicy.isSessionStateValidForService(meta, metaWithFbSso))
    }

    @Test
    fun testContainerUrlAllowancePreventsForeignServiceLeak() {
        assertTrue(ServiceNavigationPolicy.isAllowedInContainer(claude, "https://claude.ai/new"))
        assertTrue(ServiceNavigationPolicy.isAllowedInContainer(claude, "https://accounts.google.com/v3/signin"))
        assertFalse(ServiceNavigationPolicy.isAllowedInContainer(claude, "https://chatgpt.com/"))

        assertTrue(ServiceNavigationPolicy.isAllowedInContainer(meta, "https://www.meta.ai/"))
        assertTrue(ServiceNavigationPolicy.isAllowedInContainer(meta, "https://auth.meta.com/login"))
        assertFalse(ServiceNavigationPolicy.isAllowedInContainer(meta, "https://www.perplexity.ai/"))
    }
}
