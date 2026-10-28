package com.ujwal.colai.core.support

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SupportStateManagerTest {

    @Before
    fun setUp() {
        SupportStateManager.resetForTesting()
    }

    @Test
    fun testInitialStateIsUnsupported() {
        // App starts in non-filled / un-supported initial state
        assertFalse(SupportStateManager.isSupported())
        assertFalse(SupportStateManager.isSupported.value)
    }

    @Test
    fun testAdCompletionUnlocksSupportedState() {
        assertFalse(SupportStateManager.isSupported())

        // Simulating reward claimed after watching ad
        SupportStateManager.setSupported(true)

        assertTrue(SupportStateManager.isSupported())
        assertTrue(SupportStateManager.isSupported.value)
    }

    @Test
    fun testDonateAwayLessThan15SecondsDoesNotCount() {
        assertFalse(SupportStateManager.isSupported())

        // User goes away for 5 seconds (5,000 ms < 15,000 ms)
        SupportStateManager.testSimulateDonateAway(5_000L)

        assertFalse(SupportStateManager.isSupported())
    }

    @Test
    fun testDonateAwayFor14SecondsDoesNotCount() {
        assertFalse(SupportStateManager.isSupported())

        // User goes away for 14.999 seconds (< 15,000 ms)
        SupportStateManager.testSimulateDonateAway(14_999L)

        assertFalse(SupportStateManager.isSupported())
    }

    @Test
    fun testDonateAwayGreaterThanOrEqual15SecondsCountsAsDonated() {
        assertFalse(SupportStateManager.isSupported())

        // User goes away for 15 seconds (15,000 ms)
        SupportStateManager.testSimulateDonateAway(15_000L)

        assertTrue(SupportStateManager.isSupported())
    }

    @Test
    fun testDonateAwayFor20SecondsCountsAsDonated() {
        assertFalse(SupportStateManager.isSupported())

        // User goes away for 20 seconds (20,000 ms >= 15,000 ms)
        SupportStateManager.testSimulateDonateAway(20_000L)

        assertTrue(SupportStateManager.isSupported())
    }

    @Test
    fun testAppRestartResetsToInitialState() {
        // App becomes supported during session
        SupportStateManager.setSupported(true)
        assertTrue(SupportStateManager.isSupported())

        // App process restarts
        SupportStateManager.resetForTesting()

        // Heart icon must return to non-filled outline state
        assertFalse(SupportStateManager.isSupported())
    }
}
