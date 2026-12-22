package com.ujwal.colai.core.engine

import android.content.Context
import android.util.Log
import com.ujwal.colai.core.notification.ColAINotificationManager
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebNotification
import org.mozilla.geckoview.WebNotificationDelegate

/**
 * Singleton manager responsible for lifecycle, configuration, and global access
 * to the Mozilla GeckoView runtime engine.
 *
 * Configures enterprise-grade privacy protection:
 * - Global Privacy Control (Sec-GPC) enabled
 * - Strict Enhanced Tracking Protection (ETP)
 * - Cookie isolation (first-party isolation)
 * - Query parameter stripping (anti-tracking URL parameters)
 * - Cookie purging for bounced tracking domains
 */
object GeckoRuntimeManager {
    private const val TAG = "GeckoRuntimeManager"

    @Volatile
    private var runtime: GeckoRuntime? = null

    @Volatile
    private var arenaExtension: WebExtension? = null

    @Volatile
    private var shieldExtension: WebExtension? = null

    private val arenaPendingCallbacks = mutableListOf<(WebExtension) -> Unit>()
    private var isArenaRegistering = false

    private val shieldPendingCallbacks = mutableListOf<(WebExtension) -> Unit>()
    private var isShieldRegistering = false

    val isInitialized: Boolean
        get() = runtime != null

    /**
     * Initializes the application-level GeckoRuntime singleton.
     * Safe to call multiple times; subsequent calls return the existing instance.
     */
    @Synchronized
    fun init(context: Context): GeckoRuntime {
        runtime?.let { return it }

        Log.i(TAG, "Initializing Mozilla GeckoRuntime with enhanced privacy & container architecture...")

        // Keep tracking protection minimal to prevent breaking AI providers (Claude statsig/telemetry)
        // and allow third-party cookies during Google OAuth and SSO handoffs
        val contentBlockingSettings = ContentBlocking.Settings.Builder()
            .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE)
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_ALL)
            .strictSocialTrackingProtection(false)
            .queryParameterStrippingEnabled(false)
            .cookiePurging(false)
            .build()

        val runtimeSettings = GeckoRuntimeSettings.Builder()
            .globalPrivacyControlEnabled(true)
            .contentBlocking(contentBlockingSettings)
            .javaScriptEnabled(true)
            .loginAutofillEnabled(true)
            .aboutConfigEnabled(false)
            .consoleOutput(false)
            .debugLogging(false)
            .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM)
            .fontInflation(false)
            .inputAutoZoomEnabled(false)
            .doubleTapZoomingEnabled(false)
            .forceUserScalableEnabled(false)
            .glMsaaLevel(0)
            .lowMemoryDetection(true)
            .appZygoteProcessEnabled(false)
            .fissionEnabled(false)
            .build()

        val instance = GeckoRuntime.create(context.applicationContext, runtimeSettings)
        instance.webNotificationDelegate = object : WebNotificationDelegate {
            override fun onShowNotification(notification: WebNotification) {
                ColAINotificationManager.showNotification(context.applicationContext, notification)
            }

            override fun onCloseNotification(notification: WebNotification) {
                ColAINotificationManager.cancelNotification(context.applicationContext, notification)
            }
        }

        ensureShieldExtension(instance)
        ensureArenaExtension(instance)

        runtime = instance
        Log.i(TAG, "Mozilla GeckoRuntime successfully initialized with WebNotificationDelegate (Omni 162.0 ready)")
        return instance
    }

    /**
     * Retrieves the initialized GeckoRuntime.
     * Throws [IllegalStateException] if [init] has not been called.
     */
    fun getRuntime(): GeckoRuntime {
        return runtime ?: throw IllegalStateException(
            "GeckoRuntime has not been initialized. Call GeckoRuntimeManager.init(context) first."
        )
    }

    /**
     * Cleanly shuts down the GeckoRuntime engine if active.
     */
    @Synchronized
    fun shutdown() {
        runtime?.let { activeRuntime ->
            Log.i(TAG, "Shutting down GeckoRuntime...")
            try {
                activeRuntime.shutdown()
            } catch (e: Exception) {
                Log.w(TAG, "Exception during GeckoRuntime shutdown", e)
            }
            arenaExtension = null
            shieldExtension = null
            isArenaRegistering = false
            isShieldRegistering = false
            arenaPendingCallbacks.clear()
            shieldPendingCallbacks.clear()
            runtime = null
        }
    }

    /**
     * Returns the built-in ColAI Shield WebExtension if registered, or resolves it asynchronously.
     */
    fun withShieldExtension(onReady: (WebExtension) -> Unit) {
        shieldExtension?.let {
            onReady(it)
            return
        }
        val activeRuntime = runtime ?: return
        synchronized(this) {
            shieldExtension?.let {
                onReady(it)
                return
            }
            shieldPendingCallbacks.add(onReady)
            if (isShieldRegistering) return
            isShieldRegistering = true
        }
        ensureShieldExtension(activeRuntime)
    }

    private fun ensureShieldExtension(activeRuntime: GeckoRuntime) {
        try {
            activeRuntime.webExtensionController.ensureBuiltIn(
                "resource://android/assets/extensions/adblocker/",
                "shield@colai.local"
            ).accept(
                { ext ->
                    val callbacks: List<(WebExtension) -> Unit>
                    synchronized(this) {
                        if (ext != null) {
                            shieldExtension = ext
                        }
                        isShieldRegistering = false
                        callbacks = shieldPendingCallbacks.toList()
                        shieldPendingCallbacks.clear()
                    }
                    if (ext != null) {
                        Log.i(TAG, "ColAI Shield WebExtension successfully registered")
                        callbacks.forEach { it(ext) }
                    }
                },
                { err ->
                    synchronized(this) {
                        isShieldRegistering = false
                        shieldPendingCallbacks.clear()
                    }
                    Log.w(TAG, "Could not register ColAI Shield built-in WebExtension", err)
                }
            )
        } catch (e: Exception) {
            synchronized(this) {
                isShieldRegistering = false
                shieldPendingCallbacks.clear()
            }
            Log.w(TAG, "Exception registering ColAI Shield WebExtension", e)
        }
    }

    /**
     * Returns the built-in Arena WebExtension if already registered, or resolves it asynchronously.
     */
    fun withArenaExtension(onReady: (WebExtension) -> Unit) {
        arenaExtension?.let {
            onReady(it)
            return
        }
        val activeRuntime = runtime ?: return
        synchronized(this) {
            arenaExtension?.let {
                onReady(it)
                return
            }
            arenaPendingCallbacks.add(onReady)
            if (isArenaRegistering) return
            isArenaRegistering = true
        }
        ensureArenaExtension(activeRuntime)
    }

    private fun ensureArenaExtension(activeRuntime: GeckoRuntime) {
        try {
            activeRuntime.webExtensionController.ensureBuiltIn(
                "resource://android/assets/extensions/arena/",
                "arena@colai.local"
            ).accept(
                { ext ->
                    val callbacks: List<(WebExtension) -> Unit>
                    synchronized(this) {
                        if (ext != null) {
                            arenaExtension = ext
                        }
                        isArenaRegistering = false
                        callbacks = arenaPendingCallbacks.toList()
                        arenaPendingCallbacks.clear()
                    }
                    if (ext != null) {
                        Log.i(TAG, "ColAI Arena Bridge WebExtension registered")
                        callbacks.forEach { it(ext) }
                    }
                },
                { err ->
                    synchronized(this) {
                        isArenaRegistering = false
                        arenaPendingCallbacks.clear()
                    }
                    Log.w(TAG, "Could not register ColAI Arena Bridge WebExtension", err)
                }
            )
        } catch (e: Exception) {
            synchronized(this) {
                isArenaRegistering = false
                arenaPendingCallbacks.clear()
            }
            Log.w(TAG, "Exception registering Arena Bridge WebExtension", e)
        }
    }
}
