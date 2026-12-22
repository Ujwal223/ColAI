package com.ujwal.colai.feature.onboarding

import android.content.pm.verify.domain.DomainVerificationUserState
import com.ujwal.colai.util.DeepLinkResolver
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenLinksSetupPolicyTest {

    @Test
    fun allSelectedProviderDomainsAreConfigured() {
        val selected = DeepLinkResolver.SUPPORTED_LINK_HOSTS.associateWith {
            DomainVerificationUserState.DOMAIN_STATE_SELECTED
        }

        assertTrue(OpenLinksSetupPolicy.allHostsConfigured(selected, linkHandlingAllowed = true))
    }

    @Test
    fun verifiedDomainsAlsoCountAsConfigured() {
        val verified = DeepLinkResolver.SUPPORTED_LINK_HOSTS.associateWith {
            DomainVerificationUserState.DOMAIN_STATE_VERIFIED
        }

        assertTrue(OpenLinksSetupPolicy.allHostsConfigured(verified, linkHandlingAllowed = true))
    }

    @Test
    fun missingDomainOrDisabledLinkHandlingRequiresSetup() {
        val selected = DeepLinkResolver.SUPPORTED_LINK_HOSTS
            .drop(1)
            .associateWith { DomainVerificationUserState.DOMAIN_STATE_SELECTED }

        assertFalse(OpenLinksSetupPolicy.allHostsConfigured(selected, linkHandlingAllowed = true))
        assertFalse(OpenLinksSetupPolicy.allHostsConfigured(selected, linkHandlingAllowed = false))
    }
}