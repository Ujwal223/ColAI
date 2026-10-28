package com.ujwal.colai.feature.widget

import com.ujwal.colai.core.model.AIService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ServiceWidgetProviderTest {

    @Test
    fun testActionConstants() {
        assertEquals("com.ujwal.colai.action.WIDGET_CLICK", ServiceWidgetProvider.ACTION_WIDGET_CLICK)
        assertEquals("com.ujwal.colai.action.WIDGET_MIC", ServiceWidgetProvider.ACTION_WIDGET_MIC)
        assertEquals("com.ujwal.colai.action.WIDGET_SEARCH", ServiceWidgetProvider.ACTION_WIDGET_SEARCH)
        assertEquals("com.ujwal.colai.action.REFRESH_WIDGET", ServiceWidgetProvider.ACTION_REFRESH_WIDGET)
        assertEquals("extra_service_id", ServiceWidgetProvider.EXTRA_SERVICE_ID)
        assertEquals("extra_action", ServiceWidgetProvider.EXTRA_ACTION)
    }

    @Test
    fun testServiceWidgetDataModelIntegration() {
        val service = AIService(
            id = "chatgpt",
            name = "ChatGPT",
            url = "https://chatgpt.com",
            faviconUrl = "https://chatgpt.com/favicon.ico",
            widgetSessionId = "session_1"
        )
        assertNotNull(service)
        assertEquals("chatgpt", service.id)
        assertEquals("ChatGPT", service.name)
        assertEquals("session_1", service.widgetSessionId)
    }

    @Test
    fun testDarkModeLogoInversionCondition() {
        fun shouldInvertLogo(serviceId: String, isDark: Boolean): Boolean {
            return isDark && (serviceId.equals("chatgpt", ignoreCase = true) || serviceId.equals("grok", ignoreCase = true))
        }

        // Dark mode should invert ChatGPT and Grok
        org.junit.Assert.assertTrue(shouldInvertLogo("chatgpt", true))
        org.junit.Assert.assertTrue(shouldInvertLogo("ChatGPT", true))
        org.junit.Assert.assertTrue(shouldInvertLogo("grok", true))
        org.junit.Assert.assertTrue(shouldInvertLogo("Grok", true))

        // Light mode should NOT invert ChatGPT or Grok
        org.junit.Assert.assertFalse(shouldInvertLogo("chatgpt", false))
        org.junit.Assert.assertFalse(shouldInvertLogo("grok", false))

        // Other providers should NOT invert in dark mode
        org.junit.Assert.assertFalse(shouldInvertLogo("claude", true))
        org.junit.Assert.assertFalse(shouldInvertLogo("gemini", true))
        org.junit.Assert.assertFalse(shouldInvertLogo("deepseek", true))
    }
}
