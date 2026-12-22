package com.ujwal.colai.feature.ad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Validates rewarded ad rules for Support ColAI (voluntary) and AI Arena (3 ads + 20s timer).
 */
class AdsterraAdFlowTest {

    @Test
    fun testAdRewardCriteria() {
        val requiredSeconds = 20

        assertFalse(isAdRewardComplete("voluntary", "loading", 20, requiredSeconds, 0))
        assertFalse(isAdRewardComplete("voluntary", "blocked", 25, requiredSeconds, 2))
        assertFalse(isAdRewardComplete("arena", "blocked", 25, requiredSeconds, 3))
        assertFalse(isAdRewardComplete("arena", "loading", 20, requiredSeconds, 3))

        assertFalse(isAdRewardComplete("voluntary", "loaded", 0, requiredSeconds, 0))
        assertFalse(isAdRewardComplete("voluntary", "loaded", 19, requiredSeconds, 0))
        assertTrue(isAdRewardComplete("voluntary", "loaded", 20, requiredSeconds, 0))

        // Arena now requires 3 ad clicks alongside the 20s timer
        assertFalse(isAdRewardComplete("arena", "loaded", 20, requiredSeconds, 0))
        assertFalse(isAdRewardComplete("arena", "loaded", 20, requiredSeconds, 2))
        assertFalse(isAdRewardComplete("arena", "loaded", 19, requiredSeconds, 3))
        assertTrue(isAdRewardComplete("arena", "loaded", 20, requiredSeconds, 3))
        assertTrue(isAdRewardComplete("arena", "loaded", 25, requiredSeconds, 3))
    }

    @Test
    fun testTimerHaltsAt15SecondsUntilAllThreeAdsClicked() {
        val requiredSeconds = 20

        // Can tick 0..14 when loaded and <3 ads clicked
        assertTrue(canAdvanceAdTimerTick("arena", "loaded", 0, requiredSeconds, 0, hasPendingClick = false, isEarlyReturnDialogVisible = false))
        assertTrue(canAdvanceAdTimerTick("arena", "loaded", 14, requiredSeconds, 2, hasPendingClick = false, isEarlyReturnDialogVisible = false))

        // Halts strictly at 15s unless all 3 ads have been clicked
        assertFalse(canAdvanceAdTimerTick("arena", "loaded", 15, requiredSeconds, 0, hasPendingClick = false, isEarlyReturnDialogVisible = false))
        assertFalse(canAdvanceAdTimerTick("arena", "loaded", 15, requiredSeconds, 1, hasPendingClick = false, isEarlyReturnDialogVisible = false))
        assertFalse(canAdvanceAdTimerTick("arena", "loaded", 15, requiredSeconds, 2, hasPendingClick = false, isEarlyReturnDialogVisible = false))

        // Unlocks progression from 15s -> 20s once all 3 ads are clicked
        assertTrue(canAdvanceAdTimerTick("arena", "loaded", 15, requiredSeconds, 3, hasPendingClick = false, isEarlyReturnDialogVisible = false))
        assertTrue(canAdvanceAdTimerTick("arena", "loaded", 19, requiredSeconds, 3, hasPendingClick = false, isEarlyReturnDialogVisible = false))
        assertFalse(canAdvanceAdTimerTick("arena", "loaded", 20, requiredSeconds, 3, hasPendingClick = false, isEarlyReturnDialogVisible = false))

        // Pauses while away on an ad click or showing early-return popup
        assertFalse(canAdvanceAdTimerTick("arena", "loaded", 10, requiredSeconds, 3, hasPendingClick = true, isEarlyReturnDialogVisible = false))
        assertFalse(canAdvanceAdTimerTick("arena", "loaded", 10, requiredSeconds, 3, hasPendingClick = false, isEarlyReturnDialogVisible = true))

        // Voluntary mode continues cleanly past 15s without requiring ad clicks
        assertTrue(canAdvanceAdTimerTick("voluntary", "loaded", 15, requiredSeconds, 0, hasPendingClick = false, isEarlyReturnDialogVisible = false))
    }

    @Test
    fun testEarlyReturnResetsToLastKnownTimeAndKeepsHaltCap() {
        val requiredSeconds = 20

        // Valid 4s stays accumulate elapsed time while capped at 15s until 3rd ad is clicked
        val step1 = resolveAdVisitReturn("arena", timerBeforeClick = 8, currentAdsClicked = 0, stayDurationMs = 4200L, requiredSeconds = requiredSeconds)
        assertFalse(step1.returnedTooEarly)
        assertEquals(1, step1.newAdsClicked)
        assertEquals(12, step1.newElapsedSeconds)

        // User at 12s with 1 ad clicked clicks 2nd ad and returns after 2.1s -> popup + reset back to 12s
        val early = resolveAdVisitReturn("arena", timerBeforeClick = 12, currentAdsClicked = 1, stayDurationMs = 2100L, requiredSeconds = requiredSeconds)
        assertTrue(early.returnedTooEarly)
        assertEquals(1, early.newAdsClicked)
        assertEquals(12, early.newElapsedSeconds)
        assertEquals(12, early.resetToSeconds)

        // Sitting long on ad #2 (only 2/3 clicks) cannot push timer past 15s halt
        val cappedAt15 = resolveAdVisitReturn("arena", timerBeforeClick = 12, currentAdsClicked = 1, stayDurationMs = 9500L, requiredSeconds = requiredSeconds)
        assertFalse(cappedAt15.returnedTooEarly)
        assertEquals(2, cappedAt15.newAdsClicked)
        assertEquals(15, cappedAt15.newElapsedSeconds)

        // Returning early when halted at 15s keeps timer halted cleanly at 15s (not below, not above)
        val earlyAt15 = resolveAdVisitReturn("arena", timerBeforeClick = 15, currentAdsClicked = 2, stayDurationMs = 1500L, requiredSeconds = requiredSeconds)
        assertTrue(earlyAt15.returnedTooEarly)
        assertEquals(2, earlyAt15.newAdsClicked)
        assertEquals(15, earlyAt15.newElapsedSeconds)

        // Clicking 3rd ad at 15s and staying 4.1s reaches 19s (timer keeps running past 15s once all 3 clicked)
        val step3 = resolveAdVisitReturn("arena", timerBeforeClick = 15, currentAdsClicked = 2, stayDurationMs = 4100L, requiredSeconds = requiredSeconds)
        assertFalse(step3.returnedTooEarly)
        assertEquals(3, step3.newAdsClicked)
        assertEquals(19, step3.newElapsedSeconds)
    }

    @Test
    fun testAdsterraInternalDomainDetection() {
        assertTrue(isAdsterraInternalDomain("https://pl18364273.effectivecpmnetwork.com/invoke.js"))
        assertTrue(isAdsterraInternalDomain("https://www.highperformanceformat.com/9923/invoke.js"))
        assertTrue(isAdsterraInternalDomain("https://cdn.show-sb.com/ad.js"))
        assertFalse(isAdsterraInternalDomain("https://example.com/landing"))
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
