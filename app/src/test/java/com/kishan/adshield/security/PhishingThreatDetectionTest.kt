package com.kishan.adshield.security

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for PhishingHeuristic, Typosquatting detection,
 * IDN homograph spoofing, and Levenshtein distance calculations.
 */
class PhishingThreatDetectionTest {

    @Test
    fun testPunycodeHomographAttackDetection() {
        // "pаypal.com" where 'а' is Cyrillic U+0430 encoded as Punycode
        val homographUrl = "https://xn--pypal-4ve.com/signin"
        val verdict = PhishingHeuristic.analyze(homographUrl)

        assertTrue("Homograph spoofing should be flagged as suspicious", verdict.isSuspicious)
        assertEquals("IDN Homograph Spoofing", verdict.threatType)
        assertTrue("Risk score should be critical", verdict.riskScore >= 95)
    }

    @Test
    fun testLevenshteinTyposquattingDetection() {
        val typosquattedUrls = listOf(
            "https://paypa1.com/verify",
            "https://g00gle.com/auth",
            "https://wellsfarg0.com/login",
            "https://b1nance.com/wallet"
        )

        for (url in typosquattedUrls) {
            val verdict = PhishingHeuristic.analyze(url)
            assertTrue("Typosquatted URL $url must be flagged", verdict.isSuspicious)
            assertTrue("Threat should have high risk score", verdict.riskScore >= 85)
        }
    }

    @Test
    fun testBrandImpersonationWithSensitiveKeywords() {
        val phishingUrls = listOf(
            "https://paypal-security-verification.com/account/login",
            "https://apple-id-verify-billing.com/signin",
            "https://chase-bank-account-suspended.com/unlock"
        )

        for (url in phishingUrls) {
            val verdict = PhishingHeuristic.analyze(url)
            assertTrue("Brand impersonation URL $url must be flagged", verdict.isSuspicious)
            assertEquals("Brand Impersonation Phishing", verdict.threatType)
        }
    }

    @Test
    fun testRawIpAddressWithAuthPath() {
        val rawIpAuthUrl = "http://192.168.1.50/login/verify-account"
        val verdict = PhishingHeuristic.analyze(rawIpAuthUrl)

        assertTrue("Raw IP serving auth forms must be flagged", verdict.isSuspicious)
        assertEquals("IP-Based Phishing", verdict.threatType)
        assertTrue("Risk score should be high", verdict.riskScore >= 90)
    }

    @Test
    fun testHighRiskTldWithAuthKeywords() {
        val suspiciousTldUrl = "https://account-update-recovery.xyz/auth"
        val verdict = PhishingHeuristic.analyze(suspiciousTldUrl)

        assertTrue("High risk TLD with sensitive keyword must be flagged", verdict.isSuspicious)
        assertEquals("Suspicious Domain Structure", verdict.threatType)
    }

    @Test
    fun testOfficialLegitimateBrandsAreNeverFlagged() {
        val cleanOfficialUrls = listOf(
            "https://www.paypal.com/signin",
            "https://accounts.google.com/signin/v2/identifier",
            "https://appleid.apple.com",
            "https://www.amazon.com/ap/signin",
            "https://github.com/login",
            "https://en.wikipedia.org/wiki/Main_Page",
            "https://developer.android.com",
            "https://chase.com"
        )

        for (url in cleanOfficialUrls) {
            val verdict = PhishingHeuristic.analyze(url)
            assertFalse("Official URL $url must NEVER be flagged as suspicious", verdict.isSuspicious)
            assertEquals(0, verdict.riskScore)
        }
    }

    @Test
    fun testLevenshteinDistanceCalculation() {
        assertEquals(0, PhishingHeuristic.levenshteinDistance("paypal", "paypal"))
        assertEquals(1, PhishingHeuristic.levenshteinDistance("paypal", "paypa1"))
        assertEquals(2, PhishingHeuristic.levenshteinDistance("google", "g00gle"))
        assertEquals(2, PhishingHeuristic.levenshteinDistance("binance", "b1nanc3"))
        assertEquals(7, PhishingHeuristic.levenshteinDistance("paypal", "paypalservice"))
    }

    @Test
    fun testCommonDictionaryWordsAreNotFlaggedAsTyposquats() {
        val benignUrls = listOf(
            "https://maple.com",
            "https://ample.com",
            "https://apply.com",
            "https://apples.com",
            "https://chaser.com",
            "https://chases.com"
        )
        for (url in benignUrls) {
            val verdict = PhishingHeuristic.analyze(url)
            assertFalse("Benign domain $url should not be flagged (got ${verdict.threatType})", verdict.isSuspicious)
        }
    }

    @Test
    fun testUserinfoSpoofingAndIpv6AuthAreFlagged() {
        val userinfoSpoof = PhishingHeuristic.analyze("https://google.com@paypa1.com/login")
        assertTrue("Userinfo spoof must be flagged", userinfoSpoof.isSuspicious)

        val ipv6Auth = PhishingHeuristic.analyze("http://[::1]/login/verify")
        assertTrue("Raw IPv6 auth URL must be flagged", ipv6Auth.isSuspicious)
        assertEquals("IP-Based Phishing", ipv6Auth.threatType)
    }

    @Test
    fun testHttpBoundedReadAndHttpsValidation() {
        val buf = okio.Buffer().writeUtf8("0123456789")
        assertEquals("0123456789", com.kishan.adshield.util.Http.readBoundedBytes(buf, 10)?.toString(Charsets.UTF_8))

        val tooBig = okio.Buffer().writeUtf8("0123456789X")
        assertNull(com.kishan.adshield.util.Http.readBoundedBytes(tooBig, 10))

        assertTrue(com.kishan.adshield.util.AdShieldPreferences.isValidHttpsUrl("https://dns.google/dns-query"))
        assertFalse(com.kishan.adshield.util.AdShieldPreferences.isValidHttpsUrl("https://"))
        assertFalse(com.kishan.adshield.util.AdShieldPreferences.isValidHttpsUrl("http://example.com/list.txt"))
        assertFalse(com.kishan.adshield.util.AdShieldPreferences.isValidHttpsUrl("https://bad host.com/list.txt"))
        assertFalse(com.kishan.adshield.util.AdShieldPreferences.isValidHttpsUrl("https://evil.com/\nfoo"))
    }
}
