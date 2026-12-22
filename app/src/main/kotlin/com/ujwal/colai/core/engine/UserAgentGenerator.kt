package com.ujwal.colai.core.engine

import android.net.Uri

/**
 * Generator and manager for client User-Agent strings.
 *
 * Provides latest stable Firefox for Android (rv:135.0) and Desktop strings
 * matching the underlying Mozilla GeckoView engine to guarantee seamless compatibility
 * with AI service providers (ChatGPT, Claude, Google Gemini, DeepSeek, Grok, Perplexity, Meta AI, Proton Lumo)
 * and unblock Google OAuth/SSO flows without triggering "This browser or app may not be secure".
 */
object UserAgentGenerator {

    /**
     * Firefox on Android (Mobile) matching the installed GeckoView 162 engine.
     * Used on Google OAuth/Sign-In and Google AI endpoints so User-Agent matches
     * GeckoView's JS engine and platform signals without spoofing mismatches.
     */
    const val FIREFOX_MOBILE_DEFAULT: String =
        "Mozilla/5.0 (Android 10; Mobile; rv:162.0) Gecko/162.0 Firefox/162.0"

    /**
     * Firefox on Windows (Desktop) - Latest Stable User-Agent for desktop mode.
     */
    const val FIREFOX_DESKTOP_DEFAULT: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:162.0) Gecko/20100101 Firefox/162.0"

    /**
     * Firefox on iOS (iPhone) — default mobile User-Agent used for non-Google AI provider sessions.
     */
    const val FIREFOX_IOS_DEFAULT: String =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 18_6_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) FxiOS/144.1 Mobile/15E148 Safari/604.1"

    /**
     * Apple Safari on iOS 18.5 (iPhone) — retained for AI Arena sessions.
     */
    const val APPLE_SAFARI_MOBILE_DEFAULT: String =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1"

    /**
     * Apple Safari on macOS maintained for desktop Safari references.
     */
    const val APPLE_SAFARI_DESKTOP_DEFAULT: String =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Safari/605.1.15"

    /**
     * User-Agent used for Google OAuth login endpoints and Gemini.
     * Matches the underlying GeckoView 162 engine so Google Sign-In does not detect UA spoofing.
     */
    const val GOOGLE_AUTH_USER_AGENT: String = FIREFOX_MOBILE_DEFAULT

    private val GOOGLE_AUTH_HOSTS = listOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "oauth2.googleapis.com",
        "gemini.google.com",
        "bard.google.com"
    )

    fun isGoogleAuthUrl(url: String?): Boolean {
        val host = extractHost(url)
        return host.isNotEmpty() && GOOGLE_AUTH_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    private fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return (try {
            java.net.URI(url).host?.lowercase()
        } catch (_: Exception) {
            null
        } ?: try {
            Uri.parse(url)?.host?.lowercase()
        } catch (_: Exception) {
            null
        }).orEmpty()
    }

    /**
     * Generates the optimal User-Agent string for the given target URL and mode.
     *
     * @param url The destination web address, or null.
     * @param isDesktopMode Whether desktop rendering is requested.
     * @return The user agent string to set on [org.mozilla.geckoview.GeckoSessionSettings].
     */
    fun getOptimizedUserAgent(url: String?, isDesktopMode: Boolean = false): String {
        if (isDesktopMode) {
            return FIREFOX_DESKTOP_DEFAULT
        }

        if (url.isNullOrBlank()) {
            return FIREFOX_IOS_DEFAULT
        }

        if (isGoogleAuthUrl(url)) {
            return GOOGLE_AUTH_USER_AGENT
        }

        return FIREFOX_IOS_DEFAULT
    }

    /**
     * Produces standard anti-detection and privacy HTTP headers.
     *
     * Injects standard client hints, Sec-GPC (Global Privacy Control),
     * and DNT (Do Not Track) headers to mitigate Cloudflare Turnstile,
     * bot scoring, and OAuth detection challenges.
     *
     * @param url The destination web address, or null.
     * @param isDesktopMode Whether desktop rendering is requested.
     * @return Map of header names to header values.
     */
    fun getAntiDetectionHeaders(url: String? = null, isDesktopMode: Boolean = false): Map<String, String> {
        val platform = if (isDesktopMode) "\"Windows\"" else "\"Android\""
        val mobile = if (isDesktopMode) "?0" else "?1"

        return mapOf(
            "Sec-CH-UA-Mobile" to mobile,
            "Sec-CH-UA-Platform" to platform,
            "Sec-GPC" to "1",
            "DNT" to "1",
            "Upgrade-Insecure-Requests" to "1",
            "Accept-Language" to "en-US,en;q=0.9"
        )
    }
}
