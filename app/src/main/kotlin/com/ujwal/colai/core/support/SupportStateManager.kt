package com.ujwal.colai.core.support

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Session-scoped in-memory manager tracking voluntary support state for the current app run.
 *
 * Invariants:
 * - Resets to initial un-supported state (outline heart) on every app process restart.
 * - Transitions to supported state (filled red heart) when a rewarded ad is completed
 *   or when the user opens the donation link and remains outside the app for >= 15 seconds.
 */
object SupportStateManager {
    const val DONATION_URL = "https://buymemomo.com/ujwal"
    const val REQUIRED_DONATE_AWAY_TIME_MS = 15_000L

    private val _isSupported = MutableStateFlow(false)
    val isSupported: StateFlow<Boolean> = _isSupported.asStateFlow()

    private var pendingDonateCheck: Boolean = false
    private var leaveAppElapsedRealtime: Long = 0L

    fun isSupported(): Boolean = _isSupported.value

    fun setSupported(supported: Boolean) {
        _isSupported.value = supported
    }

    /**
     * Called when the user clicks the "Donate" button.
     * Launches the donation webpage and starts tracking the away duration.
     */
    fun onDonateClicked(context: Context): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(DONATION_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            pendingDonateCheck = true
            leaveAppElapsedRealtime = SystemClock.elapsedRealtime()
            true
        } catch (_: Exception) {
            pendingDonateCheck = false
            leaveAppElapsedRealtime = 0L
            false
        }
    }

    /**
     * Called when the app moves to background (onPause).
     */
    fun onAppPaused() {
        if (pendingDonateCheck) {
            leaveAppElapsedRealtime = SystemClock.elapsedRealtime()
        }
    }

    /**
     * Called when the app returns to foreground (onResume).
     * If the user was away for at least 15 seconds after clicking donate, marks the app as supported.
     */
    fun onAppResumed() {
        if (pendingDonateCheck && leaveAppElapsedRealtime > 0L) {
            val awayDuration = SystemClock.elapsedRealtime() - leaveAppElapsedRealtime
            if (awayDuration >= REQUIRED_DONATE_AWAY_TIME_MS) {
                setSupported(true)
            }
            pendingDonateCheck = false
            leaveAppElapsedRealtime = 0L
        }
    }

    /**
     * Helper for unit tests to simulate timing without invoking real Android intents.
     */
    fun testSimulateDonateAway(awayDurationMs: Long) {
        pendingDonateCheck = true
        leaveAppElapsedRealtime = 10_000L
        val fakeResumeRealtime = leaveAppElapsedRealtime + awayDurationMs
        val elapsed = fakeResumeRealtime - leaveAppElapsedRealtime
        if (elapsed >= REQUIRED_DONATE_AWAY_TIME_MS) {
            setSupported(true)
        }
        pendingDonateCheck = false
        leaveAppElapsedRealtime = 0L
    }

    fun resetForTesting() {
        _isSupported.value = false
        pendingDonateCheck = false
        leaveAppElapsedRealtime = 0L
    }
}
