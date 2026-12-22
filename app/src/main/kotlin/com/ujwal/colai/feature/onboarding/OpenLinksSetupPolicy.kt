package com.ujwal.colai.feature.onboarding

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import com.ujwal.colai.core.security.EncryptedStorage
import com.ujwal.colai.util.DeepLinkResolver

/** Decides whether the one-time supported-link setup needs to be shown. */
object OpenLinksSetupPolicy {

    fun shouldShowPrompt(context: Context, storage: EncryptedStorage): Boolean {
        if (!storage.isOnboardingCompleted() || storage.hasSeenOpenLinksPrompt()) return false

        if (hasAllSupportedLinksConfigured(context)) {
            storage.setOpenLinksPromptSeen(true)
            return false
        }

        // Mark before display so leaving for system settings or dismissing cannot retrigger it.
        storage.setOpenLinksPromptSeen(true)
        return true
    }

    internal fun hasAllSupportedLinksConfigured(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(DomainVerificationManager::class.java) ?: return false
            val state = try {
                manager.getDomainVerificationUserState(context.packageName)
            } catch (_: Exception) {
                null
            } ?: return false

            allHostsConfigured(
                hostStates = state.hostToStateMap,
                linkHandlingAllowed = state.isLinkHandlingAllowed
            )
        } else {
            val packageManager = context.packageManager
            DeepLinkResolver.SUPPORTED_LINK_HOSTS.all { host ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://$host"))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                    ?.activityInfo
                    ?.packageName == context.packageName
            }
        }
    }

    internal fun allHostsConfigured(
        hostStates: Map<String, Int>,
        linkHandlingAllowed: Boolean
    ): Boolean {
        if (!linkHandlingAllowed) return false
        return DeepLinkResolver.SUPPORTED_LINK_HOSTS.all { host ->
            val state = hostStates[host]
            state == DomainVerificationUserState.DOMAIN_STATE_SELECTED ||
                state == DomainVerificationUserState.DOMAIN_STATE_VERIFIED
        }
    }
}