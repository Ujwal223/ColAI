package com.ujwal.colai.feature.ad

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Validates voluntary rewarded ad conditions for Support ColAI.
 */
class AdsterraAdFlowTest {

    @Test
    fun testAdRewardCriteria() {
        val requiredSeconds = 20

        fun isVoluntaryComplete(elapsed: Int) = elapsed >= requiredSeconds

        assertFalse(isVoluntaryComplete(0))
        assertFalse(isVoluntaryComplete(10))
        assertFalse(isVoluntaryComplete(19))
        assertTrue(isVoluntaryComplete(20))
        assertTrue(isVoluntaryComplete(25))
    }

    @Test
    fun testAdClickDebouncing() {
        fun shouldCountClick(
            url: String,
            lastUrl: String,
            now: Long,
            lastTime: Long
        ): Boolean {
            val clean = url.trim()
            if (clean.isBlank() || clean.contains("effectivecpmnetwork.com") || clean.contains("highperformanceformat.com") || clean.startsWith("about:") || clean.startsWith("data:")) return false
            return clean != lastUrl || (now - lastTime > 1500L)
        }

        val url1 = "https://example.com/ad1"
        val url2 = "https://example.com/ad2"

        assertTrue(shouldCountClick(url1, "", 1000L, 0L))
        assertFalse(shouldCountClick(url1, url1, 1500L, 1000L))
        assertTrue(shouldCountClick(url1, url1, 3100L, 1000L))
        assertTrue(shouldCountClick(url2, url1, 1500L, 1000L))

        // Ad network URLs should never count as ad conversion clicks
        assertFalse(shouldCountClick("https://pl18364273.effectivecpmnetwork.com/invoke.js", "", 1000L, 0L))
        assertFalse(shouldCountClick("https://www.highperformanceformat.com/99233324430f9128f2b01c30b6eebc20/invoke.js", "", 1000L, 0L))
        assertFalse(shouldCountClick("about:blank", "", 1000L, 0L))
    }
}
