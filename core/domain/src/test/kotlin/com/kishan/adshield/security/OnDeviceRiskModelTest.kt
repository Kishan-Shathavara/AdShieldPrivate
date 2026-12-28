package com.kishan.adshield.security

import com.kishan.adshield.data.DomainDecision
import com.kishan.adshield.data.MatchSets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceRiskModelTest {

    @Test fun legitimateDomainsScoreLow() {
        val safeDomains = listOf(
            "google.com",
            "github.com",
            "amazon.com",
            "apple.com",
            "reddit.com",
            "wikipedia.org",
            "cdn.cloudflare.net",
            "api.stripe.com",
            "my-personal-blog.com",
            "login.microsoftonline.com",
            "iphone16.com",
            "s3.amazonaws.com",
            "stats.example.org",
            "www.usa.gov",
            "mit.edu"
        )
        for (domain in safeDomains) {
            val result = OnDeviceRiskModel.scoreDomain(domain)
            assertFalse(
                "Expected low risk for $domain, got ${result.riskScore} (${result.reasons})",
                result.isHighRisk
            )
            assertTrue("Expected score < 50 for $domain, got ${result.riskScore}", result.riskScore < 50)
        }
    }

    @Test fun dgaAndTrackerDomainsScoreHigh() {
        val riskyDomains = listOf(
            "a8f9k2m1x7q4z3.top",
            "trk-918273-metrics-beacon.xyz",
            "xkqpwrtv-9a8b7c6d.icu",
            "a.b.c.d.promo-offer-tracker-9281.click"
        )
        for (domain in riskyDomains) {
            val result = OnDeviceRiskModel.scoreDomain(domain)
            assertTrue(
                "Expected high risk for $domain, got ${result.riskScore} (${result.reasons})",
                result.isHighRisk
            )
            assertTrue("Expected explanation reasons for $domain", result.reasons.isNotEmpty())
        }
    }

    @Test fun phishingUrlsScoreHighWithExplanations() {
        val riskyUrls = listOf(
            "http://secure-account-login-verify-8821.icu/otp/confirm?id=999",
            "https://login-update-wallet-kyc-check.xyz/signin/verify",
            "https://trusted.com@evil-login-verify-account.top/auth"
        )
        for (url in riskyUrls) {
            val result = OnDeviceRiskModel.scoreUrl(url)
            assertTrue(
                "Expected high risk for $url, got ${result.riskScore} (${result.reasons})",
                result.isHighRisk
            )
            assertTrue("Expected reasons for $url", result.reasons.isNotEmpty())
        }
    }

    @Test fun benignUrlsStayLowRisk() {
        val safeUrls = listOf(
            "https://github.com/torvalds/linux",
            "https://developer.android.com/guide/components/services",
            "https://www.wikipedia.org/wiki/Domain_Name_System",
            "https://example.com/about"
        )
        for (url in safeUrls) {
            val result = OnDeviceRiskModel.scoreUrl(url)
            assertFalse(
                "Expected low risk for $url, got ${result.riskScore} (${result.reasons})",
                result.isHighRisk
            )
        }
    }

    @Test fun domainDecisionUsesOnDeviceModelOnlyWhenEnabled() {
        val dga = "trk-918273-metrics-beacon.xyz"
        val off = DomainDecision.decide(dga, MatchSets.EMPTY, heuristicEnabled = false)
        assertFalse(off.blocked)

        val on = DomainDecision.decide(dga, MatchSets.EMPTY, heuristicEnabled = true)
        assertTrue(on.blocked)
        assertEquals("AI-DETECTED", on.reason)
    }

    @Test fun sensitivityThresholdChangesClassification() {
        val sample = OnDeviceRiskModel.scoreDomain("trk-918273-metrics-beacon.xyz")
        assertTrue(OnDeviceRiskModel.scoreDomain("trk-918273-metrics-beacon.xyz", threshold = OnDeviceRiskModel.DOMAIN_THRESHOLD_STRICT).isHighRisk)
        assertFalse(OnDeviceRiskModel.scoreDomain("trk-918273-metrics-beacon.xyz", threshold = 101).isHighRisk)
        assertEquals(sample.riskScore, OnDeviceRiskModel.scoreDomain("trk-918273-metrics-beacon.xyz", threshold = OnDeviceRiskModel.DOMAIN_THRESHOLD_RELAXED).riskScore)
    }

    @Test fun entropyReflectsRandomness() {
        val low = OnDeviceRiskModel.shannonEntropy("aaaaaaaa")
        val med = OnDeviceRiskModel.shannonEntropy("google")
        val high = OnDeviceRiskModel.shannonEntropy("a8f9k2m1x7q4z3")
        assertTrue(low == 0.0)
        assertTrue(med < high)
        assertTrue(high > 3.5)
    }
}
